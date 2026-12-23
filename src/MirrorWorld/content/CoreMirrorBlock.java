package MirrorWorld.content;

import arc.Events;
import arc.audio.Sound;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.Mathf;
import arc.util.Nullable;
import arc.util.Time;
import mindustry.entities.Effect;
import mindustry.game.EventType.UnitCreateEvent;
import mindustry.gen.Groups;
import mindustry.gen.Sounds;
import mindustry.gen.Unit;
import mindustry.graphics.Layer;
import mindustry.type.UnitType;
import mindustry.world.blocks.storage.CoreBlock;

/**
 * 镜面核心（最终核心）＝ 原版单位工厂缝合版。
 *
 * 在原版 CoreBlock 的全部行为之上，新增"单位工厂"逻辑：
 *   - 周期性打印一个辅助空中单位（默认 MrUnits.cargo，货舱蜂）；
 *   - 同一核心同一时刻只维持一个打印单位，打印期间闲置待命；
 *   - 单位死亡 / 失效后自动重新开始打印（没了就重新打印）；
 *   - 存档加载后若单位还在核心附近，会自动认领，不会重复打印。
 *
 * 与原版 UnitFactory 的差异（有意为之）：
 *   - 不消耗物品与电力：核心本身是资源仓库，打印作为核心的固有能力，
 *     只用时间成本平衡（printTime），避免改动原版核心的存储 / 电力语义；
 *   - 不经过 payload 流程，打印完成后直接从核心上方放出单位。
 */
public class CoreMirrorBlock extends CoreBlock {
    /** 缝合的"单位工厂"：要打印的辅助空中单位 */
    public UnitType supportUnit;
    /** 打印一个单位所需时间（帧） */
    public float printTime = 60f * 12f;
    /** 打印完成特效 */
    public Effect printEffect = MrFx.unitPrint;
    /** 打印完成音效 */
    public Sound createSound = Sounds.unitCreate;
    /** 存档加载后认领已有单位的搜索半径（世界单位） */
    public float claimRange = 480f;
    /** 四代起：核心护盾（照 ShieldWall 机制） */
    public float shieldHealth = 5000f;
    /** 护盾回充速度 */
    public float regenSpeed = 2.5f;

    public CoreMirrorBlock(String name){
        super(name);
        update = true;
        solid = true;
    }

    @SuppressWarnings("unchecked")
    public class MirrorBuild extends CoreBuild {
        public float printProgress;
        /** 打印动画速度（原版 speedScl 只在 UnitBuild 上，这里自建一份） */
        public float animScl;
        public @Nullable Unit printed;
        /** 当前护盾值（初始化满盾） */
        public float shield = shieldHealth;

        @Override
        public void damage(float amount){
            // 护盾优先吸收
            if(shield > 0f){
                float absorb = Math.min(shield, amount);
                shield -= absorb;
                amount -= absorb;
            }
            if(amount > 0f){
                super.damage(amount);
            }
        }

        @Override
        public void updateTile(){
            // 护盾回充
            shield = Mathf.clamp(shield + regenSpeed * edelta(), 0f, shieldHealth);

            super.updateTile();

            if(supportUnit == null) return;

            // 已打印单位失效（死亡 / 无效 / 被夺走）→ 视为"没了"，重新打印
            if(printed != null && (printed.dead || !printed.isValid() || printed.team != team)){
                printed = null;
            }

            if(printed != null){
                // 只维持一个：单位存活期间暂停打印
                animScl = Mathf.lerpDelta(animScl, 0f, 0.05f);
                printProgress = 0f;
                return;
            }

            // 存档加载后核心不记得旧单位：在附近找一个同类单位认领，避免重复打印
            if(printProgress <= 0f){
                Unit near = Groups.unit.find(u ->
                        u != null && u.isValid() && u.team == team && u.type == supportUnit
                                && u.within(x, y, claimRange));
                if(near != null){
                    printed = near;
                    return;
                }
            }

            printProgress += edelta();
            animScl = Mathf.lerpDelta(animScl, 1f, 0.05f);

            if(printProgress >= printTime){
                printProgress = 0f;

                Unit unit = supportUnit.create(team);
                unit.set(x, y);
                unit.rotation = rotdeg() - 90f;
                unit.add();
                printed = unit;

                if(createSound != null) createSound.at(this, 1f + Mathf.range(0.06f));
                if(printEffect != null) printEffect.at(x, y, 0f);
                Events.fire(new UnitCreateEvent(unit, this));
            }
        }

        @Override
        public void draw(){
            // 核心护盾：饱和度 0 + 暖色六边形，随护盾值改变透明度
            if(shield > 0.001f){
                float sh = shield / shieldHealth;
                float rad = block.size * 4f + 10f;
                float rot = Time.time / Time.toSeconds * 14f;
                Draw.color(MrCores.coreWarm, (0.10f + 0.10f * sh) * (0.8f + 0.2f * Mathf.absin(Time.time, 4f, 1f)));
                Fill.poly(x, y, 6, rad, rot);
                Draw.color(MrCores.coreWarmPale, 0.35f * sh);
                Lines.stroke(1.5f);
                Lines.poly(x, y, 6, rad, rot);
                Draw.reset();
            }

            super.draw();

            // 打印动画：纯几何光束（不使用 Drawf.construct —— 它会在批量排序渲染中切换 shader 导致崩溃）
            if(printed == null && supportUnit != null && printProgress > 0f){
                float f = Mathf.clamp(printProgress / printTime);
                float z = Draw.z();
                Draw.z(Layer.blockAdditive);

                // 上升光柱
                Draw.color(MrCores.coreWarm, 0.22f + 0.35f * animScl * f);
                Fill.rect(x, y + 4f + 22f * f, 4f, 30f * f + 6f);
                // 底座菱形
                Draw.color(MrCores.coreWarmPale, 0.35f + 0.25f * f);
                Fill.poly(x, y, 4, block.size * 4f * (0.45f + 0.18f * f), 45f);
                // 双层旋转方框
                Lines.stroke(1.4f);
                Draw.color(MrCores.coreWarmPale, 0.55f * animScl);
                float sec = Time.time / Time.toSeconds;
                Lines.square(x, y, block.size * 4f * 0.72f, 45f + sec * 20f);
                Lines.stroke(0.9f);
                Draw.color(MrCores.coreWarm, 0.45f * animScl);
                Lines.square(x, y, block.size * 4f * 0.9f, 45f - sec * 15f);

                Draw.reset();
                Draw.z(z);
            }
        }
    }
}
