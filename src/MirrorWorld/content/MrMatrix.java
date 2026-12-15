package MirrorWorld.content;

import arc.Core;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.math.Mathf;
import arc.util.Time;
import mindustry.content.Fx;
import mindustry.entities.Effect;
import mindustry.entities.bullet.BulletType;
import mindustry.gen.Bullet;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.type.Category;
import mindustry.world.Tile;
import mindustry.world.blocks.defense.turrets.PowerTurret;
import mindustry.world.draw.DrawTurret;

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
 *   - warmupMaintainTime = 120：满档热身维持 2 秒
 *   - shoot.firstShotDelay = 120：首发延迟 2 秒 = 蓄力窗口
 *   - reloadWhileCharging = false：蓄力期间装填不推进
 *   - moveWhileCharging = false：蓄力期间炮塔不旋转
 *   - alwaysShooting = false：无目标绝不强制开火
 *
 * 视觉全部由代码绘制（不自制贴图，炮塔贴图回退原版 cyclone）：
 *   - 蓄力时炮塔底部升起绿色 0/1 字符（TurretBuild.update 维护 ArrayList）
 *   - 蓄力/开火时遮暗半径 8 格（64px）内的其他建筑
 *   - 弹幕为纵向 4~6 个放大后的随机 0/1 数字长条，背后有高斯模糊黑色小矩形背景
 *   - 射击时镜头分 6 条高度不同的横带做 RGB 色差偏移，每 0.5 秒复位重新随机
 */
public class MrMatrix {

    /** 主题色 */
    static final Color green = Color.valueOf("#00FF00");
    static final Color black = Color.valueOf("#000000");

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

            // 蓄力-攻击循环：全部使用 TurretBuild 现成字段（蓄力 2 秒）
            // 关键：linearWarmup=false 时热身用 lerpDelta 指数渐近，数学上永远到不了 1.0，
            // minWarmup=1 会导致永久无法开火；linearWarmup=true 用 approachDelta 可精确到达 1
            linearWarmup = true;
            shootWarmupSpeed = 1f / 120f; // 2 秒线性热身到满档
            minWarmup = 1f;
            warmupMaintainTime = 120f;
            reload = 1f;
            shoot.firstShotDelay = 120f;
            shoot.shotDelay = 1f;
            shoot.shots = 1;
            reloadWhileCharging = false;
            moveWhileCharging = false;
            alwaysShooting = false;

            shootType = new DigitBullet();
            consumePower(2.5f);
        }};
    }

    /** 数字炮塔：蓄力粒子 + 周围变暗 + 四管齐射。 */
    public static class MatrixTurret extends PowerTurret {
        public MatrixTurret(String name){
            super(name);
        }

        @Override
        public void load(){
            super.load();
            // 不自己绘制贴图：优先使用模组贴图（用户可自行放入 sprites/turrets/），
            // 没有时回退到原版 cyclone（同为 4 格能量炮塔）
            DrawTurret d = (DrawTurret)drawer;
            d.preview = Core.atlas.find(name, Core.atlas.find("cyclone"));
            d.base = Core.atlas.find(name + "-base", Core.atlas.find("cyclone-base"));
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
                    Draw.color(black);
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
                    Drawf.text(p.c, p.x, p.y, tmpColor.set(green).a(p.alpha), 0.45f);
                }
                Draw.reset();
            }

            /**
             * 四管齐射：按炮管索引给子弹初始位置加对角偏移。
             * 偏移为炮塔局部坐标（随炮塔旋转），单位像素：
             * 左上 (-12,-12)，右上 (12,-12)，左下 (-12,12)，右下 (12,12)。
             * 蓄力窗口 = shoot.firstShotDelay（120 刻 = 2 秒），不自造计时器。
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

                // 射击瞬间：镜头 RGB 色差偏移，每 0.5 秒复位重新随机
                Time.run(shoot.firstShotDelay, () -> rgbSplit.at(x, y));

                if(consumeAmmoOnce){
                    useAmmo();
                }
                barrelCounter++;
            }
        }
    }

    /**
     * 射击时的全屏 RGB 色差偏移。
     * 镜头沿高度分成 6 条高度不同的长方形，每条的三原色各自水平随机偏移
     * 20~60 像素；每 0.5 秒复位并重新随机偏移一次。
     * 用叠加混合的半透明三色横带近似通道位移（2D 管线无屏幕后处理）。
     */
    static final Effect rgbSplit = new Effect(150f, 4000f, e -> {
        float w = Core.camera.width, h = Core.camera.height;
        float cx = Core.camera.position.x, cy = Core.camera.position.y;
        int win = (int)(e.time / 30f); // 每 0.5 秒换一次随机种子
        Mathf.randomSeed(e.id * 31 + win);
        float top = cy + h / 2f, y1 = cy - h / 2f;

        for(int i = 0; i < 6 && y1 < top; i++){
            float bandH = Mathf.random(h / 8f, h / 3f); // 高度不相同
            float y0 = y1;
            y1 = Math.min(y0 + bandH, top);
            float mid = (y0 + y1) / 2f, bh = y1 - y0;

            Draw.blend(Blending.additive);
            Draw.color(Color.valueOf("#FF0000"), 0.09f);
            Fill.rect(cx + Mathf.range(Mathf.random(20f, 60f)), mid, w, bh);
            Draw.color(Color.valueOf("#00FF00"), 0.09f);
            Fill.rect(cx + Mathf.range(Mathf.random(20f, 60f)), mid, w, bh);
            Draw.color(Color.valueOf("#0000FF"), 0.09f);
            Fill.rect(cx + Mathf.range(Mathf.random(20f, 60f)), mid, w, bh);
            Draw.blend(); // 叠加混合必须用无参 blend 复位，Draw.reset 不复位混合模式
        }
        Draw.reset();
    }).layer(Layer.end);

    /** 数字弹幕：放大后的纵向 4~6 个随机 0/1 长条 + 高斯模糊黑色背景小矩形。 */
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
            float scale = 0.5f, spacing = 10f;
            float barH = n * spacing;
            float midY = b.y - barH / 2f + spacing / 2f;

            // 背景小长方形：由大到小堆叠矩形 + 中心实层模拟高斯模糊
            Draw.color(black);
            for(int k = 5; k >= 1; k--){
                Draw.alpha(0.06f);
                Fill.rect(b.x, midY, 12f + k * 2.4f, barH + 6f + k * 2.4f);
            }
            Draw.alpha(0.34f);
            Fill.rect(b.x, midY, 12f, barH + 6f);
            Draw.reset();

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
