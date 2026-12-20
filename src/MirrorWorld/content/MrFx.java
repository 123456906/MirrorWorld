package MirrorWorld.content;

import MirrorWorld.MrPostFx;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.Interp;
import arc.math.Mathf;
import arc.math.Rand;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.entities.Effect;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;

import static arc.math.Angles.randLenVectors;
import static arc.graphics.g2d.Lines.lineAngle;

/**
 * 镜潮（Mirror Tide）特效表。
 *
 * 统一模仿原版「行星际发射终端」的几何风格：
 *   - 多边形 / 菱形等几何形体
 *   - 暗部偏黄、亮部纯白，暗亮两层分离
 *   - 暗层用软光晕近似高斯模糊，亮层降低不透明度
 *   - 所有形体随时间持续旋转 / 缩放，呈现不断变动感
 *
 * 配色：
 *   darkAmber  = #ffb02e（暗部琥珀黄）
 *   darkYellow = #ffd24a（暗部亮黄）
 *   亮层统一使用 Color.white（纯白，低不透明度）
 */
public class MrFx {

    public static final Color darkAmber = Color.valueOf("c5862f");
    public static final Color darkYellow = Color.valueOf("f2c66d");
    /** 冷静的冰蓝副色：用于迁越、召唤与轮廓光，与暖金形成冷暖对比 */
    public static final Color iceBlue = Color.valueOf("9fe4ff");
    /** 深色底芯：模仿 NewHorizon 的黑色内核，让亮层在强光下仍有清晰对比 */
    public static final Color voidInk = Color.valueOf("06080c");

    private static final Rand rand = new Rand();

    /** 通用几何爆发：暗层黄晕 + 亮层纯白描边，随时间旋转缩放 */
    public static final Effect
        polyBurst = new Effect(30f, e -> geom(e, 4, 30f, 2.5f)),

        craftFlash = new Effect(18f, e -> geom(e, 4, 16f, 3.2f)),

        /** 多边形拖尾：用于自制弹药尾迹 */
        polyTrail = new Effect(20f, e -> {
            float r = 10f * e.fout();
            blurUnderlay(e.x, e.y, 4, r, e.rotation + Time.time * 3f, Color.white);
            Drawf.light(e.x, e.y, r * 1.3f, darkYellow, 0.5f * e.fout());

            Draw.color(Color.white, 0.7f * e.fout());
            Lines.stroke(1.6f * e.fout() + 0.3f);
            Lines.poly(e.x, e.y, 4, r, e.rotation + Time.time * 3f);
            Draw.reset();
        }).layer(Layer.effect),

        /** 迁越·离场：内收菱形 + 暖金/冰蓝双层辉光 + 随机射线 */
        mirrorWarp = new Effect(42f, e -> {
            float fade = e.fout();
            float rot = e.rotation + Time.time * 2.2f;
            float r = 46f * fade;

            blurUnderlay(e.x, e.y, 4, r, rot, darkAmber);
            Drawf.light(e.x, e.y, r * 1.6f, darkAmber, 0.65f * fade);
            if(detailed()) glowBloom(e.x, e.y, r * 1.9f, iceBlue, 0.16f * fade);

            Draw.blend(Blending.additive);
            Draw.color(Color.white, 0.9f * fade);
            Lines.stroke(2.6f * fade + 0.4f);
            Lines.poly(e.x, e.y, 4, r, rot);

            Draw.color(iceBlue, 0.75f * fade);
            Lines.stroke(1.3f * fade + 0.2f);
            Lines.poly(e.x, e.y, 4, r * 0.72f, rot + 45f);

            Draw.color(Color.white, 0.5f * fade);
            Lines.stroke(1.2f * fade);
            Lines.poly(e.x, e.y, 4, r * 0.45f, -rot);
            Draw.blend();

            randLenVectors(e.id, detailed() ? 18 : 8, r * 1.05f, (x, y) -> lineAngle(e.x + x, e.y + y, Mathf.angle(x, y), fade * 5f + 1f));
            Draw.reset();
        }).layer(Layer.effect),

        /** 迁越·到场：外扩菱形 + 冰蓝裂隙 + 暖金辉光 */
        mirrorWarpIn = new Effect(44f, e -> {
            float p = e.fin(Interp.pow3Out);
            float fade = e.fout();
            float rot = e.rotation + Time.time * 2.2f;
            float r = 46f * p;

            blurUnderlay(e.x, e.y, 6, r, rot, darkAmber);
            Drawf.light(e.x, e.y, r * 1.6f, darkAmber, 0.65f * fade);
            Drawf.light(e.x, e.y, r * 0.8f, darkYellow, 0.7f * fade);
            if(detailed()) glowBloom(e.x, e.y, r * 2f, iceBlue, 0.18f * fade);

            Draw.blend(Blending.additive);
            Draw.color(Color.white, 0.92f * fade);
            Lines.stroke(2.6f * fade + 0.4f);
            Lines.poly(e.x, e.y, 4, r, rot);

            Draw.color(iceBlue, 0.7f * fade);
            Lines.stroke(1.4f * fade + 0.2f);
            Lines.poly(e.x, e.y, 6, r * 0.66f, -rot);

            Draw.color(Color.white, 0.5f * fade);
            Lines.stroke(1.1f * fade);
            Lines.poly(e.x, e.y, 4, r * 0.36f, rot * 1.5f);
            Draw.blend();

            Draw.reset();
        }).layer(Layer.effect),

        /** 核心召唤·迁越裂隙：召唤单位时使用，六边形 + 内菱形 + 竖直裂隙 + 射线 */
        summonRift = new Effect(64f, e -> {
            float p = e.fin(Interp.pow3Out);
            float fade = e.fout();
            float rot = e.rotation + Time.time * 3f + e.fin() * 90f;

            blurUnderlay(e.x, e.y, 6, 60f * p, rot, darkAmber);
            Drawf.light(e.x, e.y, 72f * p, darkAmber, 0.7f * fade);
            Drawf.light(e.x, e.y, 40f * p, darkYellow, 0.8f * fade);
            if(detailed()) glowBloom(e.x, e.y, 110f * p, darkYellow, 0.2f * fade);

            Draw.blend(Blending.additive);
            Draw.color(Color.white, 0.9f * fade);
            Lines.stroke(3f * fade + 0.5f);
            Lines.poly(e.x, e.y, 6, 60f * p, rot);

            Draw.color(iceBlue, 0.7f * fade);
            Lines.stroke(1.6f * fade);
            Lines.poly(e.x, e.y, 4, 34f * p, -rot);

            // 召唤光柱：菱形裂隙中心的细长竖光
            Draw.color(Color.white, 0.55f * fade);
            Lines.stroke(2.2f * fade + 0.3f);
            Lines.line(e.x, e.y - 84f * p, e.x, e.y + 84f * p);
            Draw.blend();

            randLenVectors(e.id, detailed() ? 22 : 10, 74f * p, (x, y) -> lineAngle(e.x + x, e.y + y, Mathf.angle(x, y), fade * 6f + 1f));
            Draw.reset();
        }).layer(Layer.effect),

        /** 发射终端回声：外扩六边形 + 内嵌菱形 + 冰蓝回声，用于多配方工厂 / 发射类建筑 */
        launchEcho = new Effect(28f, e -> {
            float p = e.fin(Interp.pow3Out);
            float fade = e.fout();
            float rot = e.rotation + Time.time * 1.5f;
            float r = 4f + p * 130f;

            blurUnderlay(e.x, e.y, 6, r, rot, darkYellow);
            Drawf.light(e.x, e.y, r, darkYellow, 0.45f * fade);
            if(detailed()) glowBloom(e.x, e.y, r * 1.2f, darkYellow, 0.12f * fade);

            Draw.blend(Blending.additive);
            Draw.color(Color.white, 0.75f * fade);
            Lines.stroke(2f * fade + 0.3f);
            Lines.poly(e.x, e.y, 6, r, rot);

            Draw.color(iceBlue, 0.55f * fade);
            Lines.stroke(1.2f * fade);
            Lines.poly(e.x, e.y, 4, r * 0.7f, e.rotation + Time.time * 2f);
            Draw.blend();

            Draw.reset();
        }).layer(Layer.effect),

        /** 打印单位：自下而上扫描的层叠菱形 + 底座方框，无任何圆形 */
        unitPrint = new Effect(42f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 2.5f;

            blurUnderlay(e.x, e.y, 4, 20f * p, rot, darkAmber);
            Drawf.light(e.x, e.y, 42f * p, darkAmber, 0.5f * e.fout());

            // 三层菱形自下而上扫描，像打印机逐层成形
            for(int i = 0; i < 3; i++){
                float h = (e.fin() + i / 3f) % 1f;
                float yy = e.y - 26f + h * 52f;
                float w = 16f * (1f - Math.abs(h - 0.5f) * 1.4f);

                Draw.color(Color.white, 0.85f * e.fout() * (1f - Math.abs(h - 0.5f)));
                Lines.stroke(1.8f);
                Lines.poly(e.x, yy, 4, Math.max(w, 0.5f), rot + i * 30f);
            }

            // 底座方框
            Draw.color(Color.white, 0.5f * e.fout());
            Lines.stroke(1.4f);
            Lines.square(e.x, e.y - 26f, 24f * p, 45f);

            Draw.reset();
        }).layer(Layer.effect),

        /** 贯穿直线：三条平行白/金直线沿弹道方向瞬间延伸（快速贯穿类武器统一特效） */
        railLines = new Effect(15f, e -> {
            float len = 60f + 150f * e.fin();
            float dx = Mathf.cosDeg(e.rotation), dy = Mathf.sinDeg(e.rotation);
            float px = -dy, py = dx;
            for(int i = 0; i < 3; i++){
                float off = (i - 1) * 6.5f;
                Draw.color(i == 1 ? Color.white : darkYellow, (i == 1 ? 0.95f : 0.55f) * e.fout());
                Lines.stroke(i == 1 ? 2.4f : 1.4f);
                Lines.line(e.x + px * off, e.y + py * off,
                        e.x + px * off + dx * len, e.y + py * off + dy * len);
            }
            Drawf.light(e.x, e.y, 60f, darkYellow, 0.5f * e.fout());
            Draw.reset();
        }).layer(Layer.effect + 0.01f),

        /** 电磁弹射导轨：两条平行亮线 + 前端 V 形箭头，沿 rotation 方向 */
        catapult = new Effect(22f, e -> {
            float len = 90f * e.finpow();
            float dx = Mathf.cosDeg(e.rotation), dy = Mathf.sinDeg(e.rotation);
            float px = -dy, py = dx;

            blurUnderlay(e.x, e.y, 4, 12f, e.rotation, darkYellow);
            Drawf.light(e.x, e.y, 40f, darkYellow, 0.45f * e.fout());

            for(int s = -1; s <= 1; s += 2){
                float ox = px * 8f * s, oy = py * 8f * s;
                Draw.color(Color.white, 0.75f * e.fout());
                Lines.stroke(2.2f);
                Lines.line(e.x + ox, e.y + oy, e.x + ox + dx * len, e.y + oy + dy * len);
            }

            float hx = e.x + dx * len, hy = e.y + dy * len;
            Draw.color(Color.white, 0.85f * e.fout());
            Lines.stroke(2f);
            Lines.line(hx - dx * 10f + px * 8f, hy - dy * 10f + py * 8f, hx, hy);
            Lines.line(hx - dx * 10f - px * 8f, hy - dy * 10f - py * 8f, hx, hy);

            Draw.reset();
        }).layer(Layer.effect),

        /** 地形改造闪光：菱形 + 内接方形 */
        terraform = new Effect(30f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 1.5f;

            blurUnderlay(e.x, e.y, 4, 30f * p, rot, darkYellow);
            Drawf.light(e.x, e.y, 36f * p, darkYellow, 0.6f * e.fout());

            Draw.color(Color.white, 0.85f * e.fout());
            Lines.stroke(2.2f * e.fout() + 0.3f);
            Lines.poly(e.x, e.y, 4, 30f * p, rot);

            Draw.color(Color.white, 0.5f * e.fout());
            Lines.stroke(1f * e.fout());
            Lines.square(e.x, e.y, 24f * p, rot + 45f);

            Draw.reset();
        }).layer(Layer.effect),

        /* ================= 新增：几何风格特效（任务 5） ================= */

        /** 六边形爆发 */
        hexBurst = new Effect(28f, e -> {
            float p = e.finpow();
            float r = 34f * p;
            float rot = e.rotation + Time.time * 2.4f;
            blurUnderlay(e.x, e.y, 6, r, rot, darkAmber);
            Drawf.light(e.x, e.y, r * 1.4f, darkYellow, 0.5f * e.fout());
            Draw.color(Color.white, 0.9f * e.fout());
            Lines.stroke(2.2f * e.fout() + 0.3f);
            Lines.poly(e.x, e.y, 6, r, rot);
            Draw.color(Color.white, 0.45f * e.fout());
            Lines.stroke(1.2f);
            Lines.poly(e.x, e.y, 6, r * 0.6f, -rot);
            Draw.reset();
        }).layer(Layer.effect),

        /** 三角形脉冲 */
        triPulse = new Effect(24f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 3.2f;
            float r = 26f * p;
            blurUnderlay(e.x, e.y, 3, r, rot, darkYellow);
            Draw.color(Color.white, 0.85f * e.fout());
            Lines.stroke(2f * e.fout() + 0.3f);
            Lines.poly(e.x, e.y, 3, r, rot);
            Draw.reset();
        }).layer(Layer.effect),

        /** 菱形冲击波 */
        diamondShock = new Effect(30f, e -> {
            float p = e.finpow();
            float rot = e.rotation + 45f + Time.time * 1.8f;
            float r = 40f * p;
            blurUnderlay(e.x, e.y, 4, r, rot, darkAmber);
            Drawf.light(e.x, e.y, r * 1.3f, darkAmber, 0.45f * e.fout());
            Draw.color(Color.white, 0.8f * e.fout());
            Lines.stroke(2.4f * e.fout() + 0.4f);
            Lines.poly(e.x, e.y, 4, r, rot);
            Draw.color(Color.white, 0.4f * e.fout());
            Lines.stroke(1.1f);
            Lines.poly(e.x, e.y, 4, r * 0.55f, rot);
            Draw.reset();
        }).layer(Layer.effect),

        /** 方形波纹 */
        squareWave = new Effect(26f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 2f;
            float r = 30f * p;
            blurUnderlay(e.x, e.y, 4, r, rot + 45f, darkYellow);
            Draw.color(Color.white, 0.8f * e.fout());
            Lines.stroke(2f * e.fout() + 0.3f);
            Lines.square(e.x, e.y, r, rot);
            Draw.reset();
        }).layer(Layer.effect),

        /** 棱镜扫射：三条放射线旋转 */
        prismSweep = new Effect(24f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 5f;
            float r = 42f * p;
            blurUnderlay(e.x, e.y, 6, r * 0.7f, rot, darkAmber);
            Draw.color(Color.white, 0.75f * e.fout());
            Lines.stroke(1.6f);
            for(int i = 0; i < 3; i++){
                Lines.lineAngle(e.x, e.y, rot + i * 120f, r);
            }
            Draw.reset();
        }).layer(Layer.effect),

        /** 星芒闪光 */
        starFlash = new Effect(30f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 1.2f;
            float r = 36f * p;
            blurUnderlay(e.x, e.y, 4, r * 0.8f, rot, darkYellow);
            Draw.color(Color.white, 0.9f * e.fout());
            Lines.stroke(2f * e.fout() + 0.3f);
            Lines.poly(e.x, e.y, 4, r, rot);
            Lines.lineAngle(e.x, e.y, rot, r * 1.4f);
            Lines.lineAngle(e.x, e.y, rot + 90f, r * 1.4f);
            Draw.reset();
        }).layer(Layer.effect),

        /** 六边形冲击波 */
        hexShockwave = new Effect(34f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 0.9f;
            blurUnderlay(e.x, e.y, 6, 44f * p, rot, darkAmber);
            Draw.color(Color.white, 0.7f * e.fout());
            Lines.stroke(2.2f * e.fout() + 0.3f);
            Lines.poly(e.x, e.y, 6, 48f * p, rot);
            Draw.color(Color.white, 0.35f * e.fout());
            Lines.stroke(1.2f);
            Lines.poly(e.x, e.y, 6, 26f * p, -rot);
            Draw.reset();
        }).layer(Layer.effect),

        /** 镜片飞散：五片菱形向外散开 */
        mirrorShards = new Effect(34f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 4f;
            blurUnderlay(e.x, e.y, 4, 18f * p, rot, darkYellow);
            for(int i = 0; i < 5; i++){
                float ang = rot + i * 72f;
                float d = 26f * p;
                float sx = e.x + Mathf.cosDeg(ang) * d;
                float sy = e.y + Mathf.sinDeg(ang) * d;
                Draw.color(Color.white, 0.8f * e.fout());
                Lines.stroke(1.5f * e.fout() + 0.2f);
                Lines.poly(sx, sy, 4, 8f * p, ang);
            }
            Draw.reset();
        }).layer(Layer.effect),

        /** 极光爆发：多层六边形错位扩散 */
        auroraBurst = new Effect(40f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 1.1f;
            blurUnderlay(e.x, e.y, 6, 40f * p, rot, darkAmber);
            for(int i = 0; i < 3; i++){
                Draw.color(Color.white, (0.55f - i * 0.15f) * e.fout());
                Lines.stroke(1.8f * e.fout() + 0.2f);
                Lines.poly(e.x, e.y, 6, (30f + i * 12f) * p, rot + i * 30f);
            }
            Draw.reset();
        }).layer(Layer.effect),

        /** 回声脉冲：双六边形环 */
        echoPulse = new Effect(30f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 1.6f;
            float r = 14f + 46f * p;
            blurUnderlay(e.x, e.y, 6, r, rot, darkYellow);
            Draw.color(Color.white, 0.6f * e.fout());
            Lines.stroke(1.8f * e.fout() + 0.2f);
            Lines.poly(e.x, e.y, 6, r, rot);
            Lines.poly(e.x, e.y, 6, r * 0.72f, -rot);
            Draw.reset();
        }).layer(Layer.effect),

        /** 虚空裂隙：双层菱形反向旋转 */
        voidRift = new Effect(46f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 2.8f;
            blurUnderlay(e.x, e.y, 4, 30f * p, rot, darkAmber);
            Draw.color(Color.white, 0.85f * e.fout());
            Lines.stroke(2.2f * e.fout() + 0.4f);
            Lines.poly(e.x, e.y, 4, 36f * p, rot);
            Draw.color(Color.white, 0.5f * e.fout());
            Lines.stroke(1.2f);
            Lines.poly(e.x, e.y, 4, 20f * p, -rot);
            Draw.reset();
        }).layer(Layer.effect),

        /** 十字闪光 */
        crossFlash = new Effect(22f, e -> {
            float p = e.finpow();
            float rot = e.rotation + Time.time * 3f;
            float r = 34f * p;
            blurUnderlay(e.x, e.y, 4, r * 0.5f, rot, darkYellow);
            Draw.color(Color.white, 0.9f * e.fout());
            Lines.stroke(2f * e.fout() + 0.3f);
            Lines.lineAngle(e.x, e.y, rot, r);
            Lines.lineAngle(e.x, e.y, rot + 90f, r);
            Lines.lineAngle(e.x, e.y, rot + 180f, r);
            Lines.lineAngle(e.x, e.y, rot + 270f, r);
            Draw.reset();
        }).layer(Layer.effect),

        /** 点击涟漪：屏幕任意点击处绽开的小菱形，镜潮几何风格 */
        tapPulse = new Effect(16f, e -> {
            float p = e.finpow();
            float rot = Time.time * 4f;
            float r = 6f + 16f * p;

            blurUnderlay(e.x, e.y, 4, r * 0.6f, rot, darkYellow);

            Draw.color(Color.white, 0.75f * e.fout());
            Lines.stroke(1.6f * e.fout() + 0.2f);
            Lines.poly(e.x, e.y, 4, r, rot);

            Draw.color(darkYellow, 0.5f * e.fout());
            Lines.stroke(1f * e.fout());
            Lines.poly(e.x, e.y, 4, r * 0.55f, -rot + 45f);

            Draw.reset();
        }).layer(Layer.effect);

    /** 全息投影·放置：六边形从内向外绽放 + 上层冻结菱形 */
    public static final Effect holoPlace = new Effect(26f, e -> {
        float p = e.finpow();
        float rot = e.rotation + Time.time * 2.4f;
        float r = 30f * p;
        blurUnderlay(e.x, e.y, 6, r, rot, darkYellow);
        Drawf.light(e.x, e.y, r * 1.5f, darkYellow, 0.45f * e.fout());

        Draw.color(Color.white, 0.85f * e.fout());
        Lines.stroke(2f * e.fout() + 0.3f);
        Lines.poly(e.x, e.y, 6, r, rot);

        Draw.color(Color.white, 0.45f * e.fout());
        Lines.stroke(1.1f);
        Lines.poly(e.x, e.y, 4, r * 0.55f, -rot * 1.4f);
        Draw.reset();
    }).layer(Layer.effect);

    /** 全息投影·移除：六边形向内坍缩成一点 */
    public static final Effect holoRemove = new Effect(22f, e -> {
        float p = 1f - e.fin();
        float rot = e.rotation + Time.time * 3f;
        float r = 26f * p;
        blurUnderlay(e.x, e.y, 6, r * 0.8f, rot, darkAmber);

        Draw.color(Color.white, 0.7f * e.fout());
        Lines.stroke(1.8f * e.fout() + 0.2f);
        Lines.poly(e.x, e.y, 6, r, rot);
        Lines.poly(e.x, e.y, 6, r * 0.5f, -rot);
        Draw.reset();
    }).layer(Layer.effect);

    /** 废土金属火花：撞击时迸射的三向斜线 + 锈色底光 */
    public static final Effect rustSparks = new Effect(18f, e -> {
        float rot = e.rotation + Time.time * 2f;
        float r = 22f * e.finpow();
        blurUnderlay(e.x, e.y, 4, r * 0.45f, rot, darkAmber);
        Draw.color(Color.white, 0.8f * e.fout());
        Lines.stroke(1.6f * e.fout() + 0.3f);
        for(int i = 0; i < 3; i++){
            Lines.lineAngle(e.x, e.y, rot + i * 120f, r);
        }
        Draw.color(Color.valueOf("c0783c"), 0.45f * e.fout());
        Fill.square(e.x, e.y, 5f * e.fout() + 1f, 45f);
        Draw.reset();
    }).layer(Layer.effect);

    /** 金属锻压：重锤式双环冲击 */
    public static final Effect metalImpact = new Effect(26f, e -> {
        float p = e.finpow();
        blurUnderlay(e.x, e.y, 4, 24f * p, e.rotation + 45f, darkAmber);
        Draw.color(Color.valueOf("c9cdd4"), 0.85f * e.fout());
        Lines.stroke(2.4f * e.fout() + 0.3f);
        Lines.poly(e.x, e.y, 4, 26f * p, 45f);
        Draw.color(Color.white, 0.5f * e.fout());
        Lines.stroke(1f);
        Lines.poly(e.x, e.y, 4, 16f * p, 0f);
        Draw.reset();
    }).layer(Layer.effect);

    /** 废土尘尾：拖尾用，斜向菱形余尘 */
    public static final Effect wasteTrail = new Effect(26f, e -> {
        float a = e.fout();
        Draw.color(Color.valueOf("c0783c"), 0.4f * a);
        Fill.square(e.x, e.y, 4.5f * a + 0.8f, 45f);
        Draw.color(Color.gray, 0.3f * a);
        Fill.square(e.x + Mathf.range(3f), e.y + Mathf.range(3f), 2.5f * a, 45f);
        Draw.reset();
    }).layer(Layer.flyingUnit + 0.01f);

    /** 星战式能量射弹：菱形爆闪 + 十字光斑 */
    public static final Effect blasterBolt = new Effect(14f, e -> {
        float p = e.finpow();
        Draw.color(Color.white, 0.9f * e.fout());
        Lines.stroke(1.4f * e.fout() + 0.2f);
        Lines.poly(e.x, e.y, 4, 16f * p, 45f);
        Draw.color(Color.valueOf("ffb35c"), 0.5f * e.fout());
        Fill.square(e.x, e.y, 5f * e.fout() + 1f, 45f);
        Draw.reset();
    }).layer(Layer.effect);

    /** 六边形软光晕：替代 Drawf.circles 的圆形光晕，保持镜潮几何风格 */
    public static void polyGlow(float x, float y, float radius, Color color){
        Draw.color(color);
        for(int i = 0; i < 3; i++){
            Lines.stroke(Math.max(0.6f, 2.2f - i * 0.5f));
            Lines.poly(x, y, 6, radius * (1f - i * 0.10f), Time.time * 0.5f + i * 20f);
        }
        Draw.reset();
    }

    /** 六边形范围框：替代 Drawf.dashCircle / Lines.circle 的圆形范围显示 */
    public static void hexRing(float x, float y, float radius, Color color){
        Draw.color(color);
        Lines.stroke(2f);
        Lines.poly(x, y, 6, radius, Time.time * 0.35f);
        Draw.reset();
    }

    /** 航母载机指示：围绕圆心均匀分布 max 个小菱形，已装载的用亮色填充 */
    public static void carrierPips(float x, float y, float radius, int loaded, int max, Color color){
        if(max <= 0) return;
        for(int i = 0; i < max; i++){
            float ang = -90f + i * (360f / max) + Time.time * 0.4f;
            float px = x + Mathf.cosDeg(ang) * radius;
            float py = y + Mathf.sinDeg(ang) * radius;
            if(i < loaded){
                Draw.color(color, 0.95f);
                Fill.poly(px, py, 4, 3.2f, ang);
            }else{
                Draw.color(color, 0.35f);
                Lines.stroke(1f);
                Lines.poly(px, py, 4, 3.2f, ang);
            }
        }
        Draw.reset();
    }

    /** 直线进度条：几何风格，替代圆形进度环。位于 (x, y) 处，以中心点居中 */
    public static void bar(float x, float y, float width, float progress, Color color){
        float h = 4f;
        Draw.color(Color.black, 0.45f);
        Fill.rect(x, y, width + 2f, h + 2f);
        Draw.color(color);
        Fill.rect(x - width / 2f + width * progress / 2f, y, width * progress, h);
        Draw.reset();
    }


    /** 高细节开关：低性能设备可在 设置 → 图形 关闭附加辉光与粒子 */
    public static boolean detailed(){
        return MrPostFx.detailsEnabled();
    }

    /** 加色径向辉光：比多层平面多边形更接近 NewHorizon 的 bloom 质感 */
    public static void glowBloom(float x, float y, float radius, Color color, float alpha){
        if(radius <= 0.1f || alpha <= 0.002f) return;
        Blending prev = Draw.getBlend();
        Draw.blend(Blending.additive);
        Fill.light(x, y, 24, radius, Tmp.c1.set(color).a(Mathf.clamp(alpha)), Color.clear);
        Fill.light(x, y, 16, radius * 0.42f,
                Tmp.c2.set(Color.white).lerp(color, 0.45f).a(Mathf.clamp(alpha * 0.9f)), Color.clear);
        Draw.blend(prev);
        Draw.reset();
    }

    /**
     * 分层底衬（大改革版）：
     *   1. 深色内核：在特效中心压出暗底，让白色亮层在明亮地形上也能读出来；
     *   2. 加色外晕：多层半透明多边形叠加，模拟 bloom；
     *   3. 冰蓝轮廓：一圈冷色反向旋转，与暖金形成冷暖层次。
     * 现有所有几何特效都会自动获得这套层次。
     */
    public static void blurUnderlay(float x, float y, int sides, float radius, float rotation, Color color){
        if(radius <= 0.05f) return;

        Draw.color(voidInk, 0.38f * Mathf.clamp(radius / 22f, 0f, 1f));
        Fill.poly(x, y, sides, radius * 0.88f, rotation);

        if(detailed()){
            Blending prev = Draw.getBlend();
            Draw.blend(Blending.additive);
            for(int i = 1; i <= 5; i++){
                float k = i / 5f;
                Draw.color(color, 0.13f * (1f - k * 0.72f));
                Fill.poly(x, y, sides, radius + radius * 0.19f * i + i * 1.8f, rotation + i * 4f);
            }
            Draw.color(iceBlue, 0.045f);
            Fill.poly(x, y, sides, radius * 1.24f + 4f, -rotation - 12f);
            Draw.blend(prev);
        }else{
            // 低细节模式不切换混合模式，避免批处理刷新开销
            for(int i = 1; i <= 3; i++){
                Draw.color(color, 0.055f / i);
                Fill.poly(x, y, sides, radius + i * 2.6f, rotation + i * 3f);
            }
        }
        Draw.reset();
    }

    /** 通用几何特效核心：暗底 + 加色 bloom + 旋转冲击环 + 纯白亮层 + 散落碎光 */
    private static void geom(Effect.EffectContainer e, int sides, float baseRadius, float spin){
        float p = e.fin(Interp.pow3Out);
        float fade = e.fout();
        float rot = e.rotation + Time.time * spin + e.fin() * 60f;
        float r = baseRadius * p;

        blurUnderlay(e.x, e.y, sides, r, rot, darkAmber);
        if(detailed()) glowBloom(e.x, e.y, baseRadius * 2.4f * fade, darkYellow, 0.16f * fade);

        Drawf.light(e.x, e.y, baseRadius * 1.8f * p, darkAmber, 0.55f * fade);
        Drawf.light(e.x, e.y, baseRadius * 0.95f * p, darkYellow, 0.7f * fade);

        Blending prev = Draw.getBlend();
        Draw.blend(Blending.additive);

        // 外层扩散环：比本体膨胀更快，形成清晰的冲击波读感
        Draw.color(darkYellow, 0.55f * fade);
        Lines.stroke(2.2f * fade + 0.25f);
        Lines.poly(e.x, e.y, sides, r * 1.32f, -rot * 0.65f);

        // 冷色夹层
        Draw.color(iceBlue, 0.5f * fade);
        Lines.stroke(1.2f * fade + 0.15f);
        Lines.poly(e.x, e.y, sides, r * 0.86f, rot + 180f / sides);

        // 白色主亮层
        Draw.color(Color.white, 0.86f * fade);
        Lines.stroke(2.4f * fade + 0.3f);
        Lines.poly(e.x, e.y, sides, r, rot);

        Draw.color(Color.white, 0.45f * fade);
        Lines.stroke(1.2f * fade);
        Lines.poly(e.x, e.y, sides, r * 0.62f, rot + 180f / sides);
        Draw.blend(prev);

        if(detailed() && baseRadius >= 24f){
            randLenVectors(e.id, 8, r * 1.1f, (x, y) -> {
                Draw.color(Color.white, 0.65f * fade);
                Lines.stroke(1.2f * fade + 0.15f);
                lineAngle(e.x + x, e.y + y, Mathf.angle(x, y), 3f + fade * 4f);
            });
        }
        Draw.reset();
    }

    /** 撞击火花：多方向短射线 + 菱形碎晶，替代单调的圆形小爆点 */
    public static final Effect impactSpark = new Effect(22f, e -> {
        float p = e.fin(Interp.pow2Out);
        float fade = e.fout();
        rand.setSeed(e.id);

        Draw.blend(Blending.additive);
        Draw.color(Color.white, 0.85f * fade);
        Lines.stroke(1.8f * fade + 0.2f);
        randLenVectors(e.id, detailed() ? 10 : 6, 5f + 30f * p, (x, y) -> {
            lineAngle(e.x + x, e.y + y, Mathf.angle(x, y), 3f + fade * 6f);
        });

        Draw.color(iceBlue, 0.6f * fade);
        Lines.stroke(1.1f * fade);
        Lines.poly(e.x, e.y, 4, 5f + 15f * p, e.rotation + 45f + Time.time * 3f);

        Draw.color(darkYellow, 0.55f * fade);
        for(int i = 0; i < 5; i++){
            float ang = rand.random(360f);
            float dist = (4f + rand.random(18f)) * p;
            Fill.poly(e.x + Mathf.cosDeg(ang) * dist, e.y + Mathf.sinDeg(ang) * dist,
                    4, (1.4f + rand.random(1.4f)) * fade, ang + Time.time * 60f);
        }
        Draw.blend();
        Draw.reset();
    }).layer(Layer.effect);

    /** 弹道碎晶拖尾：轻量菱形残影，适用于所有自制子弹 */
    public static final Effect shardTrail = new Effect(22f, e -> {
        float fade = e.fout();
        float r = 7f * fade + 1.2f;
        float rot = e.rotation + Time.time * 5f;

        // 拖尾数量大，保持普通混合以避免频繁切换批处理
        Draw.color(darkYellow, 0.24f * fade);
        Fill.poly(e.x, e.y, 4, r * 1.5f, rot);
        Draw.color(Color.white, 0.62f * fade);
        Lines.stroke(1.2f * fade + 0.2f);
        Lines.poly(e.x, e.y, 4, r, rot);
        Draw.color(iceBlue, 0.45f * fade);
        Fill.poly(e.x, e.y, 4, r * 0.42f, -rot);
        Draw.reset();
    }).layer(Layer.effect);

    /** 传国玉玺完成转换：大范围多层爆闪 + 垂直光柱 + 碎菱飞散 + 冰蓝余波 */
    public static final Effect sealBurst = new Effect(72f, e -> {
        float p = e.fin(Interp.pow3Out);
        float fade = e.fout();
        float rot = e.rotation + Time.time * 1.6f;

        if(detailed()) glowBloom(e.x, e.y, 170f * fade + 20f, darkYellow, 0.32f * fade);

        // 深色底芯
        Draw.color(voidInk, 0.55f * fade);
        Fill.poly(e.x, e.y, 4, 46f * p, rot + 45f);

        Draw.blend(Blending.additive);

        // 双层冲击波
        Draw.color(darkYellow, 0.75f * fade);
        Lines.stroke(3.4f * fade + 0.6f);
        Lines.poly(e.x, e.y, 8, 26f + 104f * p, rot);

        Draw.color(iceBlue, 0.65f * fade);
        Lines.stroke(1.9f * fade + 0.25f);
        Lines.poly(e.x, e.y, 4, 18f + 72f * p, -rot * 1.4f);

        Draw.color(Color.white, 0.9f * fade);
        Lines.stroke(2.4f * fade + 0.4f);
        Lines.poly(e.x, e.y, 4, 14f + 48f * p, rot + 45f);

        // 垂直光柱：象征“受命于天”的升格瞬间
        for(int s = -1; s <= 1; s += 2){
            float off = s * 7f * fade;
            Draw.color(Color.white, 0.72f * fade);
            Lines.stroke(2.2f * fade + 0.4f);
            Lines.line(e.x + off, e.y - 130f * p, e.x + off, e.y + 130f * p);
        }

        // 碎菱飞散
        rand.setSeed(e.id);
        int shards = detailed() ? 18 : 10;
        for(int i = 0; i < shards; i++){
            float ang = rand.random(360f);
            float dist = (18f + rand.random(96f)) * p;
            float sx = e.x + Mathf.cosDeg(ang) * dist;
            float sy = e.y + Mathf.sinDeg(ang) * dist;
            Draw.color(i % 3 == 0 ? iceBlue : Color.white, 0.8f * fade);
            Lines.stroke(1.4f * fade + 0.15f);
            Lines.poly(sx, sy, 4, 3f + 4f * fade, ang + Time.time * 80f);
        }
        Draw.blend();

        Drawf.light(e.x, e.y, 160f * fade + 30f, darkYellow, 0.75f * fade);
        Draw.reset();
    }).layer(Layer.effect + 0.02f);

    /** 小型环状脉冲：用于建筑待机/充能提示 */
    public static final Effect corePulse = new Effect(26f, e -> {
        float p = e.fin(Interp.pow3Out);
        float fade = e.fout();
        float rot = e.rotation + Time.time * 2f;
        Draw.blend(Blending.additive);
        Draw.color(darkYellow, 0.6f * fade);
        Lines.stroke(1.8f * fade + 0.25f);
        Lines.poly(e.x, e.y, 4, 8f + 28f * p, rot);
        Draw.color(Color.white, 0.65f * fade);
        Lines.stroke(1.1f * fade);
        Lines.poly(e.x, e.y, 4, 5f + 18f * p, rot + 45f);
        Draw.blend();
        Draw.reset();
    }).layer(Layer.effect);
}
