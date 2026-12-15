package MirrorWorld.content;

import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.math.Mathf;
import arc.util.Time;
import mindustry.content.Fx;
import mindustry.entities.bullet.BulletType;
import mindustry.gen.Bullet;
import mindustry.graphics.Drawf;
import mindustry.type.Category;
import mindustry.world.Tile;
import mindustry.world.blocks.defense.turrets.PowerTurret;

import java.util.ArrayList;
import java.util.Iterator;

import static mindustry.Vars.tilesize;
import static mindustry.Vars.world;
import static mindustry.type.ItemStack.with;
import static MirrorWorld.content.MrItems.echoChip;
import static MirrorWorld.content.MrItems.prismLens;
import static MirrorWorld.content.MrItems.resonantAlloy;

/**
 * 矩阵炮台（矩阵·天谴）：黑客帝国风格的数字炮。
 *
 * 蓄力-攻击循环完全复用 Turret.TurretBuild 的现成字段，不自造计时器：
 *   - minWarmup = 1：热身满档才允许开火
 *   - warmupMaintainTime = 300：满档热身维持 5 秒
 *   - shoot.firstShotDelay = 300：首发延迟 5 秒 = 蓄力窗口
 *   - reloadWhileCharging = false：蓄力期间装填不推进
 *   - moveWhileCharging = false：蓄力期间炮塔不旋转
 *   - alwaysShooting = false：无目标绝不强制开火（源码注释：true 会无视目标开火）
 *
 * 视觉全部由代码绘制：
 *   - 蓄力时炮塔底部升起绿色 0/1 字符（TurretBuild.update 维护 ArrayList）
 *   - 蓄力/开火时遮暗半径 8 格（64px）内的其他建筑
 *   - 弹幕为纵向 4~6 个随机 0/1 的绿色数字长条（重写 BulletType.draw）
 */
public class MrMatrix {

    public static PowerTurret matrixTurret;

    public static void load(){
        matrixTurret = new MatrixTurret("matrix-smite"){{
            requirements(Category.turret, with(prismLens, 400, echoChip, 300, resonantAlloy, 200));

            size = 4;
            health = 2700;
            range = 420f;
            rotateSpeed = 2.2f;
            inaccuracy = 2f;
            shake = 2f;
            recoil = 2f;

            // 蓄力-攻击循环：全部使用 TurretBuild 现成字段
            minWarmup = 1f;
            warmupMaintainTime = 300f;
            reload = 1f;
            shoot.firstShotDelay = 300f;
            shoot.shotDelay = 1f;
            shoot.shots = 1;
            reloadWhileCharging = false;
            moveWhileCharging = false;
            alwaysShooting = false;

            shootType = new DigitBullet();
            consumePower(3.5f);
        }};
    }

    /** 数字炮塔：蓄力粒子 + 周围变暗 + 四管齐射。 */
    public static class MatrixTurret extends PowerTurret {
        public MatrixTurret(String name){
            super(name);
        }

        public class MatrixTurretBuild extends PowerTurretBuild {

            // 蓄力粒子：0/1 字符从炮塔底部升起
            final ArrayList<DigitParticle> particles = new ArrayList<>();
            final Color tmpColor = new Color();

            @Override
            public void update(){
                super.update();

                // 蓄力粒子生成：warmup 期间每刻 30% 概率在炮塔底部生成
                if(warmup() > 0f && Mathf.chance(0.3f)){
                    particles.add(new DigitParticle(
                        x + Mathf.range(size * 4f - 3f),
                        y - size * 4f + 2f + Mathf.random(4f),
                        Mathf.random(1) > 0.5f ? "1" : "0"
                    ));
                }

                // 粒子更新：上升 0.5/刻，上升超过 40px 后每刻衰减 0.02 透明度
                Iterator<DigitParticle> it = particles.iterator();
                while(it.hasNext()){
                    DigitParticle p = it.next();
                    p.y += 0.5f;
                    p.rise += 0.5f;
                    if(p.rise > 40f){
                        p.alpha -= 0.02f;
                    }
                    if(p.alpha <= 0f){
                        it.remove();
                    }
                }
            }

            @Override
            public void draw(){
                super.draw();

                // 周围变暗：蓄力或开火时遮暗半径 8 格（64px）内的其他建筑
                if(warmup() > 0f || isShooting()){
                    Draw.color(Color.valueOf("#000000"));
                    Draw.alpha(0.35f);
                    int r = 8;
                    for(int gx = tile.x - r; gx <= tile.x + r; gx++){
                        for(int gy = tile.y - r; gy <= tile.y + r; gy++){
                            Tile t = world.tile(gx, gy);
                            if(t == null || t.build == null || t.build == this) continue;
                            if(Mathf.within(x, y, t.worldx(), t.worldy(), 64f)){
                                Fill.rect(t.worldx(), t.worldy(), tilesize, tilesize);
                            }
                        }
                    }
                    Draw.reset();
                }

                // 上升的 0/1 粒子
                for(DigitParticle p : particles){
                    Drawf.text(p.c, p.x, p.y, tmpColor.set(MrMatrix.green).a(p.alpha), 0.35f);
                }
                Draw.reset();
            }

            /**
             * 四管齐射：按炮管索引给子弹初始位置加对角偏移。
             * 偏移为炮塔局部坐标（随炮塔旋转），单位像素：
             * 左上 (-12,-12)，右上 (12,-12)，左下 (-12,12)，右下 (12,12)。
             * 蓄力窗口 = shoot.firstShotDelay（300 刻），期间不自己造计时器。
             */
            @Override
            protected void shoot(BulletType type){
                if(shoot.firstShotDelay > 0){
                    chargeSound.at(x, y, Mathf.random(soundPitchMin, soundPitchMax));
                    type.chargeEffect.at(x, y, rotation);
                }

                for(int b = 0; b < barrelOffsets.length; b++){
                    float ox = barrelOffsets[b][0], oy = barrelOffsets[b][1];
                    queuedBullets++;
                    Time.run(shoot.firstShotDelay, () -> bullet(type, ox, oy, 0f, null));
                }

                if(consumeAmmoOnce){
                    useAmmo();
                }
                barrelCounter++;
            }
        }
    }

    /** 数字弹幕：纵向 4~6 个随机 0/1 组成的绿色长条。 */
    public static class DigitBullet extends BulletType {

        public DigitBullet(){
            super(14f, 30f);
            lifetime = 30f;
            hitColor = green;
            hitEffect = Fx.hitSquaresColor;
            despawnEffect = Fx.hitSquaresColor;
            chargeEffect = MrFx.launchEcho;
        }

        @Override
        public void draw(Bullet b){
            int n = 4 + (int)(b.id % 3); // 纵向 4~6 个字符
            float scale = 0.28f, spacing = 6f;

            for(int i = 0; i < n; i++){
                float cx = b.x, cy = b.y - i * spacing; // 头部在上，纵向排列
                // 每帧随机切换每个位置是 0 还是 1
                String s = Mathf.random(1) > 0.5f ? "1" : "0";

                // 底层：绿色低透明度描一遍
                Drawf.text(s, cx, cy, tmpColor(green, 0.25f), scale);

                // 顶层：8 向偏移（上下左右+对角线，各 1~2px）低透明度模拟模糊
                for(int k = 0; k < blurOffsets.length; k += 2){
                    Drawf.text(s, cx + blurOffsets[k], cy + blurOffsets[k + 1], tmpColor(green, 0.15f), scale);
                }

                // 最后再画一遍清晰字符
                Drawf.text(s, cx, cy, tmpColor(green, 1f), scale);
            }
            Draw.reset();
        }
    }

    /** 蓄力粒子：随机 0/1 字符，alpha 0.8 起步。 */
    static class DigitParticle {
        float x, y, rise = 0f, alpha = 0.8f;
        final String c;

        DigitParticle(float x, float y, String c){
            this.x = x;
            this.y = y;
            this.c = c;
        }
    }

    static final Color green = Color.valueOf("#00FF00");

    /** 8 向模糊偏移：上下左右 ±1.5px，对角线 ±1px。 */
    static final float[] blurOffsets = {
        -1.5f, 0f, 1.5f, 0f, 0f, -1.5f, 0f, 1.5f,
        -1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f
    };

    /** 四管对角偏移（炮塔局部坐标，像素）。 */
    static final float[][] barrelOffsets = {
        {-12f, -12f}, {12f, -12f}, {-12f, 12f}, {12f, 12f}
    };

    static final Color tmpC = new Color();

    static Color tmpColor(Color base, float a){
        return tmpC.set(base).a(a);
    }
}
