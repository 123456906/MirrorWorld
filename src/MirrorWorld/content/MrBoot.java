package MirrorWorld;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Font;
import arc.graphics.g2d.Lines;
import arc.math.Angles;
import arc.math.Mathf;
import arc.scene.ui.layout.Scl;
import arc.util.Align;
import arc.util.Strings;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.graphics.LoadRenderer;
import mindustry.ui.Fonts;

import static arc.Core.*;

/**
 * 镜界启动加载画面：
 * 完全替换原版 LoadRenderer 的绘制，采用几何深色 + 45° 斜线风格。
 *
 * 原理：mod 构造器在加载管线中运行，此时 ClientLauncher.loader（原版加载渲染器）
 * 仍然每帧被调用；通过反射将私有字段 loader 换成本类，加载剩余部分的每一帧
 * 都会渲染本类的画面。原版带 Bloom 的后处理被彻底绕开（更稳、更快、安卓安全）。
 *
 * 所有 GL 资源均为即时绘制，无 FrameBuffer，无自定义着色器。
 */
public class MrBoot extends LoadRenderer {

    private static final Color accent = Color.valueOf("9fd8ff");
    private static final Color accentPale = Color.valueOf("cfe8ff");
    private static final Color amber = Color.valueOf("ffb35c");
    private static final Color bg = Color.valueOf("05070d");

    private long lastFrame = 0L;
    private float time = 0f;

    @Override
    public void draw(){
        if(Core.graphics == null || Core.graphics.getWidth() <= 0 || Core.graphics.getHeight() <= 0) return;

        if(lastFrame == 0L) lastFrame = Time.millis();
        time += Time.timeSinceMillis(lastFrame) / 1000f;
        lastFrame = Time.millis();

        float w = graphics.getWidth(), h = graphics.getHeight(), s = Scl.scl(1f);
        float prog = assets == null ? 0f : assets.getProgress();

        graphics.clear(bg);
        Draw.proj().setOrtho(0, 0, w, h);
        Draw.color();

        /* ============ 背景：45° 双向网格 ============ */
        float gap = 64f * s;
        Lines.stroke(1.2f * s);
        Draw.color(accent, 0.045f);
        for(float x = -h; x < w + h; x += gap){
            Lines.line(x, 0f, x + h, h);
        }
        Draw.color(accent, 0.025f);
        for(float x = -h; x < w + h; x += gap){
            Lines.line(x, h, x + h, 0f);
        }

        /* ============ 45° 扫描光带 ============ */
        float span = w + h + 600f * s;
        float sweep = ((time * 130f * s) % span) - 300f * s;
        Draw.color(accent, 0.05f);
        Fill.quad(sweep, 0f, sweep + h, h, sweep + h + 90f * s, h, sweep + 90f * s, 0f);
        Draw.color(accentPale, 0.03f);
        Fill.quad(sweep + 30f * s, 0f, sweep + 30f * s + h, h, sweep + 30f * s + h + 40f * s, h, sweep + 70f * s, 0f);

        /* ============ 中央徽记：静态 45° 嵌套方框（脉冲缩放） ============ */
        float cx = w / 2f, cy = h * 0.60f;
        float r1 = Math.min(w, h) * 0.11f;
        float pulse = 1f + 0.03f * Mathf.absin(time, 5f, 1f);

        Draw.color(accent, 0.9f);
        Lines.stroke(2.4f * s);
        Lines.poly(cx, cy, 4, r1 * pulse, 45f);

        Draw.color(accentPale, 0.45f);
        Lines.stroke(1.4f * s);
        Lines.poly(cx, cy, 4, r1 * 0.74f * pulse, 0f);

        Draw.color(accent, 0.30f);
        Lines.stroke(1.2f * s);
        Lines.poly(cx, cy, 4, r1 * 0.52f * pulse, 45f);

        // 中心菱形 + 四角小三角（星战式琥珀色）
        Fill.square(cx, cy, 9f * s * (0.9f + 0.1f * Mathf.absin(time, 4f, 1f)), 45f);
        Draw.color(amber, 0.85f);
        for(int i = 0; i < 4; i++){
            float ang = i * 90f + 45f;
            float tr = r1 * 1.22f;
            Fill.poly(cx + Angles.trnsx(ang, tr), cy + Angles.trnsy(ang, tr), 3, 8f * s, ang);
        }

        // 柔和中心辉光
        Fill.light(cx, cy, 40, r1 * 2.6f, Tmp.c1.set(accent).a(0.10f), Color.clear);

        /* ============ 四角 45° 切角括号 ============ */
        float m = 26f * s, len = 64f * s, cut = len * 0.35f;
        Lines.stroke(2.2f * s);
        Draw.color(accent, 0.75f);
        corner(0, 0, w, h, m, len, cut, 1, 1);
        corner(1, 0, w, h, m, len, cut, -1, 1);
        corner(0, 1, w, h, m, len, cut, 1, -1);
        corner(1, 1, w, h, m, len, cut, -1, -1);

        /* ============ 加载进度条：45° 平行四边形分段 ============ */
        float bw = Math.min(w * 0.62f, 680f * s);
        float bh = 22f * s;
        float bx = w / 2f - bw / 2f, by = h * 0.34f;
        int segs = 28;
        float segw = bw / segs;

        Lines.stroke(1.6f * s);
        Draw.color(accent, 0.5f);
        // 外框（45° 切角）
        frame(bx - 10f * s, by - 8f * s, bw + 20f * s, bh + 16f * s, 10f * s);

        for(int i = 0; i < segs; i++){
            float f0 = i / (float)segs, f1 = (i + 1) / (float)segs;
            boolean full = prog >= f1;
            boolean part = !full && prog > f0;
            float a = full ? 0.85f : part ? Mathf.clamp((prog - f0) / (f1 - f0)) * 0.45f + 0.1f : 0.10f;
            Draw.color(accent, a);
            Fill.rects(bx + i * segw, by, segw * 0.72f, bh, bh);
        }

        /* ============ 文本 ============ */
        String stage = stageName();
        drawText(accentPale, 1f,
                "[accent][[ " + Strings.fixed(prog * 100f, 1) + "% ][]  " + stage,
                cx, by - 34f * s, Align.center);

        drawText(accent, 0.95f, "MIRROR WORLD",
                m + len + 16f * s, h - m - 6f * s, Align.left);
        drawText(Color.lightGray, 0.75f,
                "antichthon // ringed mirror planet",
                m + len + 16f * s, h - m - 30f * s, Align.left);

        if(assets != null){
            drawText(Color.gray, 0.7f,
                    assets.getLoadedAssets() + " assets",
                    w - m - len - 16f * s, m + 20f * s, Align.right);
        }

        Draw.flush();
    }

    /** 像原版一样把当前资源归类为简短阶段名。 */
    private String stageName(){
        try{
            if(assets == null || assets.getCurrentLoading() == null) return "system";
            String name = assets.getCurrentLoading().fileName.toLowerCase();
            if(name.contains("script")) return "scripts";
            if(name.contains("content")) return "content";
            if(name.contains("mod")) return "mods";
            if(name.contains("msav") || name.contains("map")) return "maps";
            if(name.contains("ogg") || name.contains("mp3")) return "audio";
            if(name.contains("png")) return "sprites";
            return "system";
        }catch(Throwable t){
            return "system";
        }
    }

    /** 安全绘制标记文本；字体未就绪时跳过。 */
    private void drawText(Color color, float scale, String text, float x, float y, int align){
        try{
            if(assets == null || !assets.isLoaded("outline")) return;
            Font f = Fonts.outline;
            if(f == null) return;
            f.getData().markupEnabled = true;
            f.setColor(color);
            f.draw(text, x, y, align);
        }catch(Throwable t){
            //忽略：字体尚未就绪或绘制失败
        }
    }

    /** 四角括号：两条边 + 45° 切角。 */
    private void corner(int cx, int cy, float w, float h, float m, float len, float cut, int sx, int sy){
        float ox = cx == 0 ? 0f : w, oy = cy == 0 ? 0f : h;
        float bx = ox + sx * m, by = oy + sy * m;

        Lines.beginLine();
        Lines.linePoint(bx, by + sy * len);
        Lines.linePoint(bx, by + sy * cut);
        Lines.linePoint(bx + sx * cut, by);
        Lines.linePoint(bx + sx * len, by);
        Lines.endLine();
    }

    /** 45° 切角矩形外框。 */
    private void frame(float x, float y, float w, float h, float c){
        Lines.beginLine();
        Lines.linePoint(x, y + h - c);
        Lines.linePoint(x, y);
        Lines.linePoint(x + c, y);
        Lines.linePoint(x + w - c, y);
        Lines.linePoint(x + w, y);
        Lines.linePoint(x + w, y + h - c);
        Lines.linePoint(x + w - c, y + h);
        Lines.linePoint(x + c, y + h);
        Lines.linePoint(x, y + h);
        Lines.linePoint(x, y + h - c);
        Lines.endLine();
    }

    @Override
    public void dispose(){
        //本类不创建任何 GL 资源；释放继承自原版 LoadRenderer 初始化块但从未使用的资源
        try{
            super.dispose();
        }catch(Throwable ignored){
        }
    }
}
