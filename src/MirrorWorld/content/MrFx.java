package MirrorWorld.content;

import MirrorWorld.MrFxGlow;
import MirrorWorld.MrPostFx;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.Angles;
import arc.math.Interp;
import arc.math.Mathf;
import arc.math.Rand;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.entities.Effect;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;

import static arc.math.Angles.randLenVectors;

/**
 * 镜潮特效库（NewHorizon 风格重制版）。
 *
 * 设计原则对照 NH 的 FxPresets / FxBuilder / DrawFunc：
 * - 通用特效以柔和圆形、实心锥形光条（tapered triangle）、火花与扩散环为主；
 * - 靠多层延迟（e.scaled）、颜色由白向主题色过渡、Drawf.light 照明做出层次；
 * - 不再在全屏到处画旋转的线框多边形，避免“廉价几何旋转”的观感；
 * - 六边形/菱形只保留在少数主题性不强的场合，并且不随时间高速自旋；
 * - 所有效果统一放在 {@link MrFxGlow#LAYER}，由光晕层做“复制图层 → 高斯模糊 → 降低原层不透明度”的真实辉光；
 * - 持续时间按原版 / NH 的手感调慢（多数 0.4~2 秒，60 刻 = 1 秒），避免高速旋转和瞬移；
 * - 粒子数量由 detailed() 控制，低性能设备自动减半。
 */
public final class MrFx {
    public static final Color darkAmber = Color.valueOf("c5862f");
    public static final Color darkYellow = Color.valueOf("ffd58a");
    public static final Color iceBlue = Color.valueOf("9fe4ff");
    public static final Color voidInk = Color.valueOf("06080c");

    private static final Color rustHot = Color.valueOf("ffb35c");
    private static final Color rustPale = Color.valueOf("ffd9a0");
    private static final Color boneSteel = Color.valueOf("cfd6de");
    private static final Color wasteBrown = Color.valueOf("b99472");
    private static final Color wasteGrey = Color.valueOf("6f6a66");

    private static final Rand rand = new Rand();

    private MrFx(){
    }

    /* ============================================================
     *  基础绘制工具
     * ============================================================ */

    /** 锥形光条：NH DrawFunc.tri 风格，从 (x,y) 沿 angle 方向延伸 length。 */
    public static void tri(float x, float y, float width, float length, float angle){
        float wx = Angles.trnsx(angle + 90f, width), wy = Angles.trnsy(angle + 90f, width);
        Fill.tri(x + wx, y + wy, x - wx, y - wy, Angles.trnsx(angle, length) + x, Angles.trnsy(angle, length) + y);
    }

    /** 主题色：外部传白色时回退为暖金；其他颜色保持调用方传入的色。 */
    private static Color warm(Effect.EffectContainer e){
        return e.color == null || e.color.equals(Color.white) ? darkYellow : e.color;
    }

    /** 主题色：外部传白色时回退为冰蓝。 */
    private static Color cool(Effect.EffectContainer e){
        return e.color == null || e.color.equals(Color.white) ? iceBlue : e.color;
    }

    /** 加色径向辉光：比多层平面多边形更接近 NewHorizon 的 bloom 质感。 */
    public static void glowBloom(float x, float y, float radius, Color color, float alpha){
        if(radius <= 0.1f || alpha <= 0.002f) return;
        Blending prev = Draw.getBlend();
        Draw.blend(Blending.additive);
        Draw.color();
        Fill.light(x, y, 24, radius, Tmp.c1.set(color).a(Mathf.clamp(alpha)), Color.clear);
        Fill.light(x, y, 16, radius * 0.42f,
                Tmp.c2.set(Color.white).lerp(color, 0.45f).a(Mathf.clamp(alpha * 0.9f)), Color.clear);
        Draw.blend(prev);
        Draw.reset();
    }

    /** 轻量版本：低细节模式下减少分段数。 */
    private static void softGlow(float x, float y, float radius, Color color, float alpha){
        if(radius <= 0.1f || alpha <= 0.002f) return;
        Blending prev = Draw.getBlend();
        Draw.blend(Blending.additive);
        Draw.color();
        Fill.light(x, y, detailed() ? 24 : 12, radius, Tmp.c1.set(color).a(Mathf.clamp(alpha)), Color.clear);
        Draw.blend(prev);
        Draw.reset();
    }

    private static void ring(float x, float y, float radius, float stroke, Color color, float alpha){
        if(radius <= 0.05f || alpha <= 0.002f) return;
        Draw.color(color, Mathf.clamp(alpha));
        Lines.stroke(Math.max(0.08f, stroke));
        Lines.circle(x, y, radius);
    }

    /** 中心白热核：小而亮，避免大块纯白糊在屏幕上。 */
    private static void core(float x, float y, float radius, float alpha){
        if(radius <= 0.05f || alpha <= 0.002f) return;
        Draw.color(Color.white, Mathf.clamp(alpha));
        Fill.circle(x, y, radius);
    }

    /** 放射火花：沿随机方向散开的细线，NH hitSpark 风格。 */
    private static void sparks(long seed, float x, float y, int amount, float baseLen, float spread, float stroke, Color color, float alpha){
        if(alpha <= 0.002f) return;
        Draw.color(color, Mathf.clamp(alpha));
        Lines.stroke(Math.max(0.08f, stroke));
        randLenVectors(seed, amount, spread, (dx, dy) -> {
            float len = baseLen + randLen(seed, dx, dy) * 0.5f;
            Lines.lineAngle(x + dx, y + dy, Mathf.angle(dx, dy), len);
        });
    }

    private static float randLen(long seed, float dx, float dy){
        rand.setSeed(seed ^ Float.floatToIntBits(dx) ^ (Float.floatToIntBits(dy) << 1));
        return rand.random(4f, 10f);
    }

    /** 四角碎晶：菱形小碎片，不随时间自旋。 */
    private static void shard(float x, float y, float size, float angle, Color color, float alpha){
        if(size <= 0.05f || alpha <= 0.002f) return;
        Draw.color(color, Mathf.clamp(alpha));
        Fill.poly(x, y, 4, size, angle + 45f);
    }

    /* ============================================================
     *  方块 / 制造特效
     * ============================================================ */

    /** 通用爆散：柔和光环 + 火花 + 白热核心。用于方块破坏 / 弹出等。 */
    public static final Effect polyBurst = new Effect(46f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        softGlow(e.x, e.y, 46f * fade + 8f, c, 0.20f * fade);
        Drawf.light(e.x, e.y, 72f * fade, c, 0.62f * fade);

        ring(e.x, e.y, 6f + 34f * fin, 2.4f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.35f), 0.85f * fade);
        if(detailed()){
            ring(e.x, e.y, 2f + 20f * e.fin(Interp.pow2Out), 1.2f * fade, iceBlue, 0.55f * fade);
            sparks(e.id, e.x, e.y, 7, 5f + 5f * fade, 16f + 26f * fin, 1.4f * fade + 0.1f, c, 0.7f * fade);
        }
        core(e.x, e.y, 3.5f * fade + 1f, 0.85f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 制造完成闪光：比 polyBurst 更克制，适合高频触发。 */
    public static final Effect craftFlash = new Effect(36f, e -> {
        float fin = e.fin(Interp.circleOut), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        softGlow(e.x, e.y, 26f * fade + 4f, c, 0.16f * fade);
        Drawf.light(e.x, e.y, 32f * fade, c, 0.45f * fade);

        ring(e.x, e.y, 4f + 16f * fin, 1.8f * fade + 0.1f, Tmp.c1.set(c).lerp(Color.white, 0.25f), 0.8f * fade);
        core(e.x, e.y, 2.2f * fade + 0.4f, 0.8f * fade);
        if(detailed()){
            randLenVectors(e.id, 3, 10f, (dx, dy) -> Fill.circle(e.x + dx, e.y + dy - 4f * fin, 1.3f * fade));
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 机器运行中的细微光尘：替换原先旋转的线框三角。 */
    public static final Effect updateMotes = new Effect(78f, e -> {
        float fin = e.fin(Interp.linear), fade = e.fout(Interp.pow2Out);
        randLenVectors(e.id, detailed() ? 3 : 2, 7f, (dx, dy) -> {
            float px = e.x + dx * 0.55f;
            float py = e.y - 2f + dy * 0.45f + 10f * fin;
            Draw.color(iceBlue, 0.48f * fade);
            Fill.circle(px, py, 1.25f * fade + 0.2f);
            if(detailed()){
                Draw.color(darkYellow, 0.28f * fade);
                Fill.circle(px, py, 2.5f * fade + 0.3f);
            }
        });
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 锈蚀工厂运行中的暖色尘屑：漂移上升的柔和小圆点。 */
    public static final Effect updateDust = new Effect(86f, e -> {
        float fin = e.fin(Interp.linear), fade = e.fout(Interp.pow2Out);
        randLenVectors(e.id, detailed() ? 2 : 1, 5f, (dx, dy) -> {
            float px = e.x + dx, py = e.y + dy + 9f * fin;
            Draw.color(wasteBrown, 0.26f * fade);
            Fill.circle(px, py, 2.0f + 2.0f * fin);
            if(detailed()){
                Draw.color(wasteGrey, 0.16f * fade);
                Fill.circle(px + 1.2f, py + 1.0f, 1.6f + 1.6f * fin);
            }
        });
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 蒸汽/烟尘：给发电与冷却类方块做柔和的灰白汽团。 */
    public static final Effect updateSteam = new Effect(98f, e -> {
        float fin = e.fin(Interp.linear), fade = e.fout(Interp.pow2Out);
        randLenVectors(e.id, detailed() ? 2 : 1, 5f, (dx, dy) -> {
            float px = e.x + dx + Mathf.sin(e.time * 0.08f + dx) * 2f;
            float py = e.y + dy + 14f * fin;
            Draw.color(0.78f, 0.86f, 0.95f, 0.12f * fade);
            Fill.circle(px, py, 2.6f + 3.3f * fin);
        });
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 弹道拖尾：轻量柔光圆点。 */
    public static final Effect polyTrail = new Effect(28f, e -> {
        float fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        Draw.color(c, 0.38f * fade);
        Fill.circle(e.x, e.y, 2.6f * fade + 0.4f);
        core(e.x, e.y, 1.15f * fade, 0.7f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 碎晶弹拖尾：小碎晶 + 冷色柔光，不随时间旋转。 */
    public static final Effect shardTrail = new Effect(30f, e -> {
        float fade = e.fout(Interp.pow2Out);
        Draw.color(iceBlue, 0.30f * fade);
        Fill.circle(e.x, e.y, 3.4f * fade + 0.5f);
        shard(e.x, e.y, 1.7f * fade + 0.4f, e.rotation, Color.white, 0.62f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /* ============================================================
     *  迁越 / 传送 / 召唤
     * ============================================================ */

    /** 迁越离开：向中心收缩的能量环 + 被吸向核心的碎光。 */
    public static final Effect mirrorWarp = new Effect(58f, e -> {
        float fin = e.fin(Interp.pow2In), fade = e.fout(Interp.pow2Out);
        Color c = cool(e);
        softGlow(e.x, e.y, 44f * fade + 6f, c, 0.16f * fade);
        Drawf.light(e.x, e.y, 72f * fade, c, 0.65f * fade);

        ring(e.x, e.y, 32f * (1f - fin) + 2f, 2.0f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.35f), 0.85f * fade);
        if(detailed()){
            ring(e.x, e.y, 15f * (1f - fin) + 1f, 1.1f * fade, Color.white, 0.45f * fade);
            Draw.color(Color.white, 0.7f * fade);
            Lines.stroke(1.2f * fade + 0.1f);
            randLenVectors(e.id, 10, 34f, (dx, dy) -> {
                float k = 1f - fin;
                Lines.lineAngle(e.x + dx * k, e.y + dy * k, Mathf.angle(-dx, -dy), 4f + fade * 4f);
            });
        }
        core(e.x, e.y, 2.2f * fade + 0.4f, 0.85f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 迁越抵达：白色闪光 + 扩散环 + 放射锥形光条。 */
    public static final Effect mirrorWarpIn = new Effect(68f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = cool(e);
        softGlow(e.x, e.y, 56f * fade + 10f, c, 0.22f * fade);
        Drawf.light(e.x, e.y, 112f * fade, c, 0.72f * fade);

        ring(e.x, e.y, 4f + 40f * fin, 2.6f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.45f), 0.9f * fade);
        e.scaled(26f, s -> {
            float sf = s.fin(Interp.pow3Out);
            ring(s.x, s.y, 2f + 24f * sf, 1.4f * s.fout() + 0.1f, Color.white, 0.5f * s.fout());
        });

        rand.setSeed(e.id);
        Draw.color(Color.white, 0.7f * fade);
        int n = detailed() ? 8 : 4;
        for(int i = 0; i < n; i++){
            float ang = rand.random(360f);
            float d = 12f + rand.random(18f) + 22f * fin;
            tri(e.x + Angles.trnsx(ang, d), e.y + Angles.trnsy(ang, d), 1.3f * fade + 0.4f, 6f + 8f * fade, ang);
        }
        core(e.x, e.y, 4f * fade + 1f, 0.9f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 召唤阵：垂直光柱 + 地面扩散环 + 上升光点。 */
    public static final Effect summonRift = new Effect(108f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        softGlow(e.x, e.y, 80f * fade + 15f, c, 0.20f * fade);
        Drawf.light(e.x, e.y, 150f * fade, c, 0.75f * fade);

        float beam = (detailed() ? 110f : 70f) * fin;
        Draw.color(c, 0.16f * fade);
        Lines.stroke(12f * fade + 0.3f);
        Lines.line(e.x, e.y - beam, e.x, e.y + beam, false);
        Draw.color(c, 0.30f * fade);
        Lines.stroke(5f * fade + 0.2f);
        Lines.line(e.x, e.y - beam, e.x, e.y + beam, false);
        Draw.color(Color.white, 0.82f * fade);
        Lines.stroke(1.6f * fade + 0.15f);
        Lines.line(e.x, e.y - beam, e.x, e.y + beam, false);

        ring(e.x, e.y, 10f + 52f * fin, 2.4f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.4f), 0.88f * fade);
        e.scaled(40f, s -> {
            ring(s.x, s.y, 6f + 30f * s.fin(Interp.pow3Out), 1.4f * s.fout() + 0.1f, iceBlue, 0.5f * s.fout());
        });

        randLenVectors(e.id, detailed() ? 14 : 7, 60f, (dx, dy) -> {
            Draw.color(Color.white, 0.5f * fade);
            Fill.circle(e.x + dx * 0.7f, e.y + dy * 0.5f + 20f * fin, 1.4f * fade + 0.3f);
        });
        core(e.x, e.y, 3.5f * fade + 0.5f, 0.75f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 工厂产出一波：大范围但柔和的双环。 */
    public static final Effect launchEcho = new Effect(46f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        Drawf.light(e.x, e.y, 80f * fade, c, 0.45f * fade);
        ring(e.x, e.y, 6f + 46f * fin, 2.2f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.35f), 0.85f * fade);
        if(detailed()){
            ring(e.x, e.y, 3f + 27f * e.fin(Interp.pow2Out), 1.1f * fade, iceBlue, 0.45f * fade);
            randLenVectors(e.id, 6, 25f * fin, (dx, dy) -> Fill.circle(e.x + dx, e.y + dy, 1.2f * fade));
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 单位打印：上升扫描环 + 地面光圈，替代原先旋转的菱形框。 */
    public static final Effect unitPrint = new Effect(64f, e -> {
        float fin = e.fin(Interp.pow2Out), fade = e.fout(Interp.pow2Out);
        Color c = cool(e);
        softGlow(e.x, e.y - 16f, 36f * fade + 6f, c, 0.14f * fade);
        Drawf.light(e.x, e.y, 58f * fade, c, 0.52f * fade);

        for(int i = 0; i < 3; i++){
            float k = (e.fin() + i / 3f) % 1f;
            float yy = e.y - 20f + k * 40f;
            float rr = 12f * (1f - Math.abs(k - 0.5f) * 1.2f);
            float a = 0.5f * fade * (1f - Math.abs(k - 0.5f) * 1.4f);
            if(rr > 0.5f && a > 0.01f){
                ring(e.x, yy, rr, 1.3f, iceBlue, a);
            }
        }
        ring(e.x, e.y - 20f, 10f + 14f * fin, 1.4f * fade + 0.1f, Color.white, 0.6f * fade);
        if(detailed()){
            randLenVectors(e.id, 5, 18f, (dx, dy) -> Fill.circle(e.x + dx, e.y - 12f + dy * 0.4f, 1.2f * fade));
        }
        core(e.x, e.y - 20f, 2.2f * fade + 0.4f, 0.82f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /* ============================================================
     *  弹道 / 炮口 / 命中
     * ============================================================ */

    /** 轨道炮/激光类：三层叠线模拟柔和辉光，带白色芯线。 */
    public static final Effect railLines = new Effect(24f, e -> {
        float fin = e.fin(Interp.pow2Out), fade = e.fout(Interp.pow2Out);
        float len = 60f + 180f * fin;
        float ang = e.rotation;
        Color c = cool(e);

        Drawf.light(e.x, e.y, 55f * fade, c, 0.55f * fade);
        Draw.color(c, 0.22f * fade);
        Lines.stroke(8f * fade + 0.5f);
        Lines.lineAngle(e.x, e.y, ang, len);
        Draw.color(c, Color.white, 0.55f * fade);
        Lines.stroke(2.4f * fade + 0.2f);
        Lines.lineAngle(e.x, e.y, ang, len);
        Draw.color(Color.white, 0.85f * fade);
        Lines.stroke(1.0f * fade + 0.1f);
        Lines.lineAngle(e.x, e.y, ang, len);

        float ex = e.x + Angles.trnsx(ang, len), ey = e.y + Angles.trnsy(ang, len);
        core(ex, ey, 2.5f * fade + 0.4f, 0.8f * fade);
        core(e.x, e.y, 2.0f * fade + 0.3f, 0.75f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 弹射轨道：双导轨 + 前向锥形闪光。 */
    public static final Effect catapult = new Effect(34f, e -> {
        float fin = e.fin(Interp.pow2Out), fade = e.fout(Interp.pow2Out);
        float len = 40f + 70f * fin;
        float ang = e.rotation;
        Color c = warm(e);

        Drawf.light(e.x, e.y, 45f * fade, c, 0.5f * fade);
        for(int s = -1; s <= 1; s += 2){
            float ox = Angles.trnsx(ang + 90f, s * 7f), oy = Angles.trnsy(ang + 90f, s * 7f);
            Draw.color(c, 0.65f * fade);
            Lines.stroke(1.8f * fade + 0.15f);
            Lines.line(e.x + ox, e.y + oy, e.x + ox + Angles.trnsx(ang, len), e.y + oy + Angles.trnsy(ang, len), false);
        }
        float hx = e.x + Angles.trnsx(ang, len), hy = e.y + Angles.trnsy(ang, len);
        Draw.color(Color.white, 0.8f * fade);
        tri(hx, hy, 4.5f * fade, 16f * fade, ang);
        core(hx, hy, 1.8f * fade, 0.8f * fade);
        core(e.x, e.y, 2.4f * fade, 0.7f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 炮口焰：三束前向锥形光条 + 白热核心（也可以作为全息/召唤炮台的射击特效）。 */
    public static final Effect triPulse = new Effect(22f, e -> {
        float fade = e.fout(Interp.pow2Out);
        float ang = e.rotation;
        Color c = warm(e);

        Drawf.light(e.x, e.y, 32f * fade, c, 0.4f * fade);
        Draw.color(c, Color.white, 0.4f * fade);
        tri(e.x, e.y, 2.8f * fade + 0.4f, 16f * fade + 2f, ang - 22f);
        tri(e.x, e.y, 2.8f * fade + 0.4f, 16f * fade + 2f, ang + 22f);
        Draw.color(Color.white, 0.85f * fade);
        tri(e.x, e.y, 2.0f * fade + 0.3f, 20f * fade + 2f, ang);
        core(e.x, e.y, 2.0f * fade + 0.3f, 0.82f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 棱镜炮蓄力/散射：三束扇形光条 + 冷色边线。 */
    public static final Effect prismSweep = new Effect(32f, e -> {
        float fade = e.fout(Interp.pow2Out), fin = e.fin(Interp.pow2Out);
        float ang = e.rotation;
        Color c = iceBlue;

        Drawf.light(e.x, e.y, 60f * fade, c, 0.55f * fade);
        softGlow(e.x, e.y, 36f * fade, c, 0.14f * fade);
        Draw.color(Color.white, 0.72f * fade);
        for(int i = -1; i <= 1; i++){
            float a = ang + i * 16f;
            tri(e.x, e.y, 2.2f * fade + 0.3f, (26f + 10f * (1 - Math.abs(i))) * fin + 4f, a);
        }
        Draw.color(iceBlue, 0.75f * fade);
        Lines.stroke(1.6f * fade + 0.1f);
        for(int s : Mathf.signs){
            Lines.lineAngle(e.x, e.y, ang + s * 24f, 34f * fin);
        }
        core(e.x, e.y, 2.5f * fade + 0.4f, 0.8f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 冲击波（霰弹/近距离）：环形冲击 + 火花。 */
    public static final Effect squareWave = new Effect(42f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        softGlow(e.x, e.y, 34f * fade + 5f, c, 0.14f * fade);
        Drawf.light(e.x, e.y, 52f * fade, c, 0.5f * fade);
        ring(e.x, e.y, 5f + 30f * fin, 2.3f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.3f), 0.82f * fade);
        if(detailed()){
            ring(e.x, e.y, 2f + 16f * e.fin(Interp.pow2Out), 1.1f * fade, iceBlue, 0.45f * fade);
            sparks(e.id, e.x, e.y, 5, 4f + 4f * fade, 18f * fin, 1.2f * fade + 0.1f, c, 0.65f * fade);
        }
        core(e.x, e.y, 2.4f * fade + 0.4f, 0.78f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 六边形充能脉冲：只保留静态朝向的单层六边形扩散环，不再自旋。 */
    public static final Effect hexBurst = new Effect(46f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        softGlow(e.x, e.y, 34f * fade, c, 0.12f * fade);
        Drawf.light(e.x, e.y, 50f * fade, c, 0.42f * fade);
        Draw.color(Tmp.c1.set(c).lerp(Color.white, 0.35f), 0.8f * fade);
        Lines.stroke(1.9f * fade + 0.15f);
        Lines.poly(e.x, e.y, 6, 6f + 26f * fin, e.rotation);
        core(e.x, e.y, 2.2f * fade + 0.3f, 0.65f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 爆裂冲击：白闪 + 主环 + 放射短火花。 */
    public static final Effect diamondShock = new Effect(44f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        softGlow(e.x, e.y, 44f * fade + 6f, c, 0.18f * fade);
        Drawf.light(e.x, e.y, 76f * fade, c, 0.62f * fade);
        ring(e.x, e.y, 4f + 34f * fin, 2.4f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.4f), 0.85f * fade);
        e.scaled(10f, s -> core(s.x, s.y, 8f * s.fout() + 1f, 0.85f * s.fout()));
        if(detailed()){
            sparks(e.id, e.x, e.y, 8, 5f + 5f * fade, 12f + 28f * fin, 1.4f * fade + 0.1f, c, 0.7f * fade);
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 合金熔炉/炮台充能冲击：主环 + 延迟冷环 + 散落光点。 */
    public static final Effect hexShockwave = new Effect(58f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        softGlow(e.x, e.y, 64f * fade + 8f, c, 0.20f * fade);
        Drawf.light(e.x, e.y, 90f * fade, c, 0.68f * fade);
        ring(e.x, e.y, 8f + 44f * fin, 2.4f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.35f), 0.88f * fade);
        e.scaled(22f, s -> ring(s.x, s.y, 4f + 26f * s.fin(Interp.pow2Out), 1.2f * s.fout() + 0.1f, iceBlue, 0.52f * s.fout()));
        core(e.x, e.y, 3.4f * fade + 0.5f, 0.8f * fade);
        if(detailed()){
            randLenVectors(e.id, 10, 26f + 30f * fin, (dx, dy) -> {
                Draw.color(c, 0.62f * fade);
                Fill.circle(e.x + dx, e.y + dy, 1.5f * fade + 0.3f);
            });
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 十字星闪：四个方向的锥形星芒，适合命中与制造脉冲。 */
    public static final Effect starFlash = new Effect(42f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        softGlow(e.x, e.y, 40f * fade + 6f, c, 0.16f * fade);
        Drawf.light(e.x, e.y, 55f * fade, c, 0.52f * fade);
        Draw.color(Tmp.c1.set(c).lerp(Color.white, 0.45f), 0.8f * fade);
        for(int i = 0; i < 4; i++){
            if(i % 2 == 0) Lines.stroke(1.6f * fade + 0.1f);
            Lines.lineAngle(e.x, e.y, e.rotation + i * 45f, 10f + 24f * fin);
        }
        core(e.x, e.y, 2.4f * fade + 0.4f, 0.82f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 双色星芒（星辉炮）：冷蓝主星 + 暖金细芒。 */
    public static final Effect auroraBurst = new Effect(64f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        softGlow(e.x, e.y, 58f * fade + 8f, iceBlue, 0.16f * fade);
        Drawf.light(e.x, e.y, 80f * fade, iceBlue, 0.58f * fade);

        ring(e.x, e.y, 6f + 40f * fin, 2.2f * fade + 0.15f, Tmp.c1.set(iceBlue).lerp(Color.white, 0.25f), 0.85f * fade);
        e.scaled(26f, s -> ring(s.x, s.y, 4f + 24f * s.fin(Interp.pow2Out), 1.4f * s.fout() + 0.1f, darkYellow, 0.5f * s.fout()));

        Draw.color(iceBlue, 0.8f * fade);
        tri(e.x, e.y, 2.2f * fade + 0.3f, 20f + 26f * fin, e.rotation);
        tri(e.x, e.y, 2.2f * fade + 0.3f, 20f + 26f * fin, e.rotation + 180f);
        Draw.color(darkYellow, 0.7f * fade);
        tri(e.x, e.y, 1.5f * fade + 0.2f, 12f + 16f * fin, e.rotation + 90f);
        tri(e.x, e.y, 1.5f * fade + 0.2f, 12f + 16f * fin, e.rotation - 90f);
        core(e.x, e.y, 2.8f * fade + 0.4f, 0.78f * fade);

        if(detailed()){
            randLenVectors(e.id, 8, 30f * fin, (dx, dy) -> {
                Draw.color(dx > 0 ? iceBlue : darkYellow, 0.5f * fade);
                Fill.circle(e.x + dx, e.y + dy, 1.4f * fade + 0.2f);
            });
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 回响脉冲：单主环 + 延迟副环，适合作为长 CD 大事件的点缀。 */
    public static final Effect echoPulse = new Effect(50f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        Drawf.light(e.x, e.y, 70f * fade, c, 0.48f * fade);
        ring(e.x, e.y, 10f + 44f * fin, 1.8f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.25f), 0.8f * fade);
        e.scaled(20f, s -> ring(s.x, s.y, 8f + 28f * s.fin(Interp.pow2Out), 1.0f * s.fout() + 0.1f, Color.white, 0.35f * s.fout()));
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 虚空裂隙：暗色内核 + 亮边环 + 被吸入的光点。 */
    public static final Effect voidRift = new Effect(70f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        softGlow(e.x, e.y, 58f * fade + 8f, iceBlue, 0.14f * fade);

        Draw.color(voidInk, 0.55f * fade);
        Fill.circle(e.x, e.y, 12f * (1f - fin * 0.7f) + 2f);
        ring(e.x, e.y, 16f + 30f * fin, 2.2f * fade + 0.15f, Tmp.c1.set(iceBlue).lerp(Color.white, 0.35f), 0.82f * fade);
        ring(e.x, e.y, 8f + 18f * fin, 1.0f * fade, Color.white, 0.65f * fade);
        Drawf.light(e.x, e.y, 70f * fade, iceBlue, 0.55f * fade);

        if(detailed()){
            randLenVectors(e.id, 7, 28f * (1f - fin * 0.5f), (dx, dy) -> {
                float d = 0.7f + 0.3f * fin;
                Draw.color(Color.white, 0.62f * fade);
                Fill.circle(e.x + dx * d, e.y + dy * d, 1.3f * fade);
            });
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 十字闪光：短促四向星芒，适合命中点。 */
    public static final Effect crossFlash = new Effect(30f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        Drawf.light(e.x, e.y, 44f * fade, c, 0.5f * fade);
        Draw.color(Color.white, 0.82f * fade);
        tri(e.x, e.y, 2.6f * fade + 0.3f, 16f + 16f * fin, e.rotation);
        tri(e.x, e.y, 2.6f * fade + 0.3f, 16f + 16f * fin, e.rotation + 180f);
        Draw.color(c, 0.75f * fade);
        tri(e.x, e.y, 1.8f * fade + 0.2f, 8f + 10f * fin, e.rotation + 90f);
        tri(e.x, e.y, 1.8f * fade + 0.2f, 8f + 10f * fin, e.rotation - 90f);
        core(e.x, e.y, 2.4f * fade + 0.4f, 0.82f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 碎晶迸射：菱形碎片向外散开 + 火花，替代原来的旋转菱形环。 */
    public static final Effect mirrorShards = new Effect(46f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        Drawf.light(e.x, e.y, 42f * fade, c, 0.48f * fade);
        e.scaled(8f, s -> core(s.x, s.y, 5f * s.fout() + 1f, 0.82f * s.fout()));

        rand.setSeed(e.id);
        int n = detailed() ? 7 : 4;
        for(int i = 0; i < n; i++){
            float ang = rand.random(360f);
            float d = 4f + rand.random(26f) * fin;
            shard(e.x + Angles.trnsx(ang, d), e.y + Angles.trnsy(ang, d),
                    (1.6f + rand.random(1.8f)) * fade, ang, Tmp.c1.set(c).lerp(Color.white, 0.25f), 0.82f * fade);
        }
        if(detailed()){
            sparks(e.id + 7, e.x, e.y, 5, 4f + 4f * fade, 10f + 22f * fin, 1.3f * fade + 0.1f, Color.white, 0.65f * fade);
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 金属撞击：冷白主环 + 暖色火花 + 白闪。 */
    public static final Effect metalImpact = new Effect(40f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        softGlow(e.x, e.y, 32f * fade + 4f, boneSteel, 0.14f * fade);
        Drawf.light(e.x, e.y, 50f * fade, boneSteel, 0.48f * fade);
        ring(e.x, e.y, 4f + 26f * fin, 2.2f * fade + 0.15f, Color.white, 0.8f * fade);
        e.scaled(10f, s -> core(s.x, s.y, 5f * s.fout() + 1f, 0.85f * s.fout()));
        if(detailed()){
            sparks(e.id, e.x, e.y, 7, 4f + 4f * fade, 10f + 22f * fin, 1.3f * fade + 0.1f, rustPale, 0.72f * fade);
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 锈蚀火花（命中）：暖色短射线 + 灰烟圆点。 */
    public static final Effect rustSparks = new Effect(30f, e -> {
        float fin = e.fin(Interp.pow2Out), fade = e.fout(Interp.pow2Out);
        Drawf.light(e.x, e.y, 30f * fade, rustHot, 0.38f * fade);
        Draw.color(rustPale, Color.white, 0.35f * fade);
        Lines.stroke(1.5f * fade + 0.1f);
        randLenVectors(e.id, detailed() ? 9 : 5, 8f + 20f * fin, (dx, dy) -> {
            Lines.lineAngle(e.x + dx, e.y + dy, Mathf.angle(dx, dy), 3f + 4f * fade);
        });
        core(e.x, e.y, 2.2f * fade + 0.3f, 0.8f * fade);
        if(detailed()){
            Draw.color(wasteBrown, 0.5f * fade);
            randLenVectors(e.id + 5, 4, 16f * fin, (dx, dy) -> Fill.circle(e.x + dx, e.y + dy + 4f * fin, 1.6f * fade));
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 冲击火花（通用命中）：NH hitSparkDynamic 风格，彩色射线 + 白色核心。 */
    public static final Effect impactSpark = new Effect(32f, e -> {
        float fin = e.fin(Interp.pow2Out), fade = e.fout(Interp.pow2Out);
        Color base = e.color == null || e.color.equals(Color.white) ? darkYellow : e.color;
        Drawf.light(e.x, e.y, 34f * fade, base, 0.42f * fade);
        Draw.color(base, Color.white, 0.35f * fade);
        Lines.stroke(1.5f * fade + 0.1f);
        randLenVectors(e.id, detailed() ? 10 : 6, 6f + 24f * fin, (dx, dy) -> {
            Lines.lineAngle(e.x + dx, e.y + dy, Mathf.angle(dx, dy), 3f + 5f * fade);
        });
        core(e.x, e.y, 2.4f * fade + 0.4f, 0.84f * fade);
        if(detailed()){
            Draw.color(iceBlue, 0.6f * fade);
            randLenVectors(e.id + 3, 4, 18f * fin, (dx, dy) -> Fill.circle(e.x + dx, e.y + dy, 1.3f * fade));
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 废土尾烟：柔和灰褐圆团，替代原来的方块烟。 */
    public static final Effect wasteTrail = new Effect(54f, e -> {
        float fin = e.fin(Interp.linear), fade = e.fout(Interp.pow2Out);
        rand.setSeed(e.id);
        float ang = rand.random(360f), d = rand.random(6f);
        float px = e.x + Angles.trnsx(ang, d) * fin, py = e.y + Angles.trnsy(ang, d) * fin + 6f * fin;
        Draw.color(wasteBrown, 0.24f * fade);
        Fill.circle(px, py, 2.6f + 2.4f * fin);
        Draw.color(wasteGrey, 0.16f * fade);
        Fill.circle(px + 1.2f, py + 1.0f, 1.8f + 2f * fin);
        Draw.reset();
    }).layer(MrFxGlow.LAYER + 0.01f);

    /** 铳口焰（废土铳）：暖色锥形喷焰 + 白芯。 */
    public static final Effect blasterBolt = new Effect(20f, e -> {
        float fade = e.fout(Interp.pow2Out);
        float ang = e.rotation;
        Draw.color(rustPale, 0.82f * fade);
        tri(e.x, e.y, 2.6f * fade + 0.4f, 16f * fade + 2f, ang - 20f);
        tri(e.x, e.y, 2.6f * fade + 0.4f, 16f * fade + 2f, ang + 20f);
        Draw.color(Color.white, 0.78f * fade);
        tri(e.x, e.y, 1.6f * fade + 0.2f, 20f * fade + 2f, ang);
        core(e.x, e.y, 2.0f * fade + 0.3f, 0.8f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /* ============================================================
     *  领地 / 全息 / 界面反馈
     * ============================================================ */

    /** 地形同化：柔和扩散环 + 地面碎光。 */
    public static final Effect terraform = new Effect(52f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color c = warm(e);
        Drawf.light(e.x, e.y, 50f * fade, c, 0.46f * fade);
        ring(e.x, e.y, 8f + 26f * fin, 2.0f * fade + 0.15f, Tmp.c1.set(c).lerp(Color.white, 0.2f), 0.78f * fade);
        ring(e.x, e.y, 4f + 15f * fin, 1.0f * fade, iceBlue, 0.42f * fade);
        if(detailed()){
            randLenVectors(e.id, 5, 22f * fin, (dx, dy) -> {
                Draw.color(Color.white, 0.5f * fade);
                Fill.circle(e.x + dx, e.y + dy, 1.3f * fade);
            });
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 全息投影落位：冷色光环 + 四角小碎晶。 */
    public static final Effect holoPlace = new Effect(40f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Color col = e.color == null || e.color.equals(Color.white) ? iceBlue : e.color;
        softGlow(e.x, e.y, 34f * fade, col, 0.14f * fade);
        Drawf.light(e.x, e.y, 40f * fade, col, 0.5f * fade);
        ring(e.x, e.y, 6f + 24f * fin, 1.8f * fade + 0.12f, Tmp.c1.set(col).lerp(Color.white, 0.25f), 0.82f * fade);
        for(int i = 0; i < 4; i++){
            float ang = 45f + i * 90f;
            float d = 10f + 18f * fin;
            shard(e.x + Angles.trnsx(ang, d), e.y + Angles.trnsy(ang, d), 2.4f * fade + 0.4f, ang, Color.white, 0.72f * fade);
        }
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 全息投影收回：收缩环 + 渐隐核心。 */
    public static final Effect holoRemove = new Effect(34f, e -> {
        float fin = 1f - e.fin(Interp.pow2In), fade = e.fout(Interp.pow2Out);
        Color col = e.color == null || e.color.equals(Color.white) ? iceBlue : e.color;
        ring(e.x, e.y, 4f + 20f * fin, 1.6f * fade + 0.12f, col, 0.68f * fade);
        Draw.color(Color.white, 0.55f * fade);
        Fill.circle(e.x, e.y, 2.2f * fin * fade + 0.2f);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 世界点击涟漪：单层圆环 + 柔光点。 */
    public static final Effect tapPulse = new Effect(28f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        ring(e.x, e.y, 4f + 18f * fin, 1.6f * fade + 0.15f, darkYellow, 0.58f * fade);
        ring(e.x, e.y, 2f + 8f * fin, 0.9f * fade, Color.white, 0.62f * fade);
        core(e.x, e.y, 1.6f * fade + 0.3f, 0.68f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /** 核心脉冲：小范围柔和双环。 */
    public static final Effect corePulse = new Effect(40f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);
        Drawf.light(e.x, e.y, 38f * fade, darkYellow, 0.42f * fade);
        ring(e.x, e.y, 6f + 26f * fin, 1.6f * fade + 0.12f, Tmp.c1.set(darkYellow).lerp(Color.white, 0.25f), 0.75f * fade);
        ring(e.x, e.y, 3f + 12f * fin, 0.9f * fade, Color.white, 0.45f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER);

    /* ============================================================
     *  大型演出
     * ============================================================ */

    /** 传国玉玺 / 大范围转换完成：NH 式多阶段大爆散（白闪 → 双环 → 光柱 → 碎晶）。 */
    public static final Effect sealBurst = new Effect(130f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);

        softGlow(e.x, e.y, 170f * fade + 30f, darkYellow, 0.20f * fade);
        softGlow(e.x, e.y, 90f * fade + 15f, iceBlue, 0.12f * fade);
        Drawf.light(e.x, e.y, 220f * fade + 40f, darkYellow, 0.75f * fade);

        // 初始白闪
        e.scaled(18f, s -> {
            float sf = s.fin(Interp.pow3Out);
            Draw.color(Color.white, 0.8f * s.fout());
            Fill.circle(s.x, s.y, 26f * sf);
            ring(s.x, s.y, 20f + 110f * sf, 3f * s.fout() + 0.3f, Color.white, 0.75f * s.fout());
        });

        // 主环 + 延迟冷色环
        ring(e.x, e.y, 30f + 120f * fin, 3.4f * fade + 0.2f, Tmp.c1.set(darkYellow).lerp(Color.white, 0.35f), 0.85f * fade);
        e.scaled(40f, s -> ring(s.x, s.y, 20f + 90f * s.fin(Interp.pow3Out), 1.8f * s.fout() + 0.15f, iceBlue, 0.65f * s.fout()));

        // 柔光柱
        float h = 150f * fin;
        Draw.color(darkYellow, 0.14f * fade);
        Lines.stroke(14f * fade + 0.3f);
        Lines.line(e.x, e.y - h, e.x, e.y + h, false);
        Draw.color(darkYellow, 0.26f * fade);
        Lines.stroke(5f * fade + 0.2f);
        Lines.line(e.x, e.y - h, e.x, e.y + h, false);
        Draw.color(Color.white, 0.78f * fade);
        Lines.stroke(1.8f * fade + 0.15f);
        Lines.line(e.x, e.y - h, e.x, e.y + h, false);

        // 向外飞散的碎晶
        rand.setSeed(e.id);
        int shards = detailed() ? 22 : 12;
        for(int i = 0; i < shards; i++){
            float ang = rand.random(360f);
            float dist = 16f + rand.random(90f) * fin;
            shard(e.x + Angles.trnsx(ang, dist), e.y + Angles.trnsy(ang, dist),
                    (1.6f + rand.random(2.2f)) * fade, ang, (i & 1) == 0 ? iceBlue : Color.white, 0.78f * fade);
        }

        // 上升光点
        randLenVectors(e.id + 9, detailed() ? 14 : 7, 110f, (dx, dy) -> {
            Draw.color(Color.white, 0.45f * fade);
            Fill.circle(e.x + dx * 0.5f, e.y + Math.abs(dy) * 0.6f + 30f * fin, 1.3f * fade + 0.2f);
        });
        Draw.reset();
    }).layer(MrFxGlow.LAYER + 0.03f);

    /** 镜潮脉冲（主动技能）：大范围冷色冲击环 + 放射光条 + 碎晶。 */
    public static final Effect mirrorPulse = new Effect(80f, e -> {
        float fin = e.fin(Interp.pow3Out), fade = e.fout(Interp.pow2Out);

        softGlow(e.x, e.y, 120f * fade + 20f, iceBlue, 0.18f * fade);
        Drawf.light(e.x, e.y, 180f * fade, iceBlue, 0.72f * fade);

        ring(e.x, e.y, 18f + 110f * fin, 3f * fade + 0.2f, Tmp.c1.set(iceBlue).lerp(Color.white, 0.35f), 0.88f * fade);
        e.scaled(30f, s -> ring(s.x, s.y, 10f + 64f * s.fin(Interp.pow3Out), 1.7f * s.fout() + 0.15f, Color.white, 0.6f * s.fout()));

        // 放射光条
        rand.setSeed(e.id);
        int rays = detailed() ? 16 : 8;
        for(int i = 0; i < rays; i++){
            float ang = rand.random(360f);
            float d = 26f + rand.random(60f) * fin;
            float px = e.x + Angles.trnsx(ang, d), py = e.y + Angles.trnsy(ang, d);
            Draw.color(i % 3 == 0 ? darkYellow : Color.white, 0.68f * fade);
            tri(px, py, 1.8f * fade + 0.3f, 10f * fade + 2f, ang);
        }

        // 向上飘散的细碎光点
        randLenVectors(e.id + 4, detailed() ? 10 : 5, 90f * fin, (dx, dy) -> {
            Draw.color(iceBlue, 0.5f * fade);
            Fill.circle(e.x + dx, e.y + dy, 1.4f * fade + 0.2f);
        });
        core(e.x, e.y, 4f * fade + 0.8f, 0.85f * fade);
        Draw.reset();
    }).layer(MrFxGlow.LAYER + 0.02f);

    /* ============================================================
     *  HUD / 世界标记辅助
     * ============================================================ */

    /** 六边形范围框：替代 Drawf.dashCircle 的圆形范围显示。 */
    public static void hexRing(float x, float y, float radius, Color color){
        Draw.color(color);
        Lines.stroke(2f);
        Lines.poly(x, y, 6, radius, Time.time / Time.toSeconds * 18f);
        Draw.reset();
    }

    /** 航母载机指示：围绕圆心均匀分布 max 个小菱形，已装载的用亮色填充。 */
    public static void carrierPips(float x, float y, float radius, int loaded, int max, Color color){
        if(max <= 0) return;
        for(int i = 0; i < max; i++){
            float ang = -90f + i * (360f / max) + Time.time / Time.toSeconds * 15f;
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

    /** 直线进度条：几何风格。位于 (x, y) 处，以中心点居中。 */
    public static void bar(float x, float y, float width, float progress, Color color){
        float h = 4f;
        Draw.color(Color.black, 0.45f);
        Fill.rect(x, y, width + 2f, h + 2f);
        Draw.color(color);
        Fill.rect(x - width / 2f + width * progress / 2f, y, width * progress, h);
        Draw.reset();
    }

    /** 高细节开关：低性能设备可在 设置 → 图形 关闭附加辉光与粒子。 */
    public static boolean detailed(){
        return MrPostFx.detailsEnabled();
    }

    /**
     * 兼容旧接口：现在是柔和圆形暗衬 + 加色 bloom，不再叠旋转多边形。
     */
    public static void blurUnderlay(float x, float y, int sides, float radius, float rotation, Color color){
        if(radius <= 0.05f || !detailed()) return;
        glowBloom(x, y, Math.max(radius * 2.2f, 22f), color, 0.12f * Mathf.clamp(radius / 24f, 0.2f, 1f));
    }

    /** 兼容旧接口：柔和圆形辉光。 */
    public static void polyGlow(float x, float y, int sides, float radius, float rotation, Color color, float alpha){
        glowBloom(x, y, Math.max(radius * 1.8f, 12f), color, alpha * 0.8f);
    }

    @SuppressWarnings("unused")
    private static void legacyBlurPlaceholder(){
    }
}
