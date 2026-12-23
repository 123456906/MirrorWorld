package MirrorWorld.content;

import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.Angles;
import arc.math.Mathf;
import arc.util.Time;
import mindustry.entities.Units;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.entities.bullet.BulletType;
import mindustry.gen.Building;
import mindustry.world.blocks.storage.CoreBlock;

/**
 * 方舟核心系列的特殊能力方块（5 代核心：微光→回声→唤起→镜面→辉环）。
 *
 *   二代 回声：纳米修复——持续修复半径内最近的受损建筑；
 *   三代 唤起：顶部炮台——核心上方架设几何炮塔自动索敌射击；
 *   四代 镜面：核心护盾（实现在 CoreMirrorBlock）＋单位生产；
 *   五代 辉环：全能力强化（更大容量、更快打印，继承护盾与单位生产）。
 *
 * 视觉统一走「饱和度 0 + 暖色」风格：几何线条、无圆角、暖灰主色。
 */
public class MrCores {

    /** 核心能力主题色：低饱和暖灰 */
    public static final Color coreWarm = Color.valueOf("#d8c8a8");
    public static final Color coreWarmPale = Color.valueOf("#efe6d4");

    /** 二代核心（回声）：纳米修复。 */
    public static class RepairCoreBlock extends CoreBlock {
        /** 修复半径（世界像素） */
        public float repairRange = 88f;
        /** 每刻修复量（乘 edelta） */
        public float repairSpeed = 14f;

        public RepairCoreBlock(String name){
            super(name);
            update = true;
        }

        public class RepairCoreBuild extends CoreBuild {

            @Override
            public void updateTile(){
                super.updateTile();
                Building b = Units.findDamagedTile(team, x, y);
                if(b != null && b.within(x, y, repairRange)){
                    b.heal(repairSpeed * edelta());
                }
            }

            @Override
            public void draw(){
                super.draw();
                // 修复目标标记：双层旋转方框（无圆角几何）
                Building b = Units.findDamagedTile(team, x, y);
                if(b != null && b.within(x, y, repairRange)){
                    float f = 0.6f + Mathf.absin(Time.time, 3f, 0.4f);
                    Draw.color(coreWarm, 0.4f * f);
                    Lines.stroke(1.5f);
                    float sec = Time.time / Time.toSeconds;
                    Lines.square(b.x, b.y, 9f, sec * 18f);
                    Lines.square(b.x, b.y, 13f, -sec * 14f);
                    Draw.reset();
                }
            }
        }
    }

    /** 三代核心（唤起）：顶部几何炮塔，自动索敌射击。 */
    public static class TurretCoreBlock extends CoreBlock {
        public float turretRange = 220f;
        public float turretReload = 40f;
        public boolean targetAir = true, targetGround = true;
        public BulletType turretBullet = new BasicBulletType(8f, 16f){{
            lifetime = 28f;
            hitColor = MrCores.coreWarm;
        }};

        public TurretCoreBlock(String name){
            super(name);
            update = true;
        }

        public class TurretCoreBuild extends CoreBuild {
            public float reload;
            public float rotation = 90f;

            @Override
            public void updateTile(){
                super.updateTile();
                reload -= edelta();
                var target = Units.closestTarget(team, x, y, turretRange,
                        u -> u != null && u.checkTarget(targetAir, targetGround),
                        b -> b != null && b.team != team);
                if(target != null){
                    float aim = angleTo(target);
                    rotation = Mathf.slerpDelta(rotation, aim, 0.18f);
                    if(reload <= 0f && Angles.angleDist(rotation, aim) < 20f){
                        turretBullet.create(this, team, x, y, rotation);
                        reload = turretReload;
                    }
                }
            }

            @Override
            public void draw(){
                super.draw();
                // 顶部几何炮塔：对齐目标的菱形基座 + 炮管 + 高光小菱形
                Draw.color(coreWarm, 0.9f);
                Fill.poly(x, y, 4, 10f, rotation);
                Lines.stroke(2f);
                Lines.lineAngle(x, y, rotation, 15f);
                Draw.color(coreWarmPale, 0.7f);
                Fill.poly(x, y, 4, 5.5f, rotation + 45f);
                Draw.reset();
            }
        }
    }
}
