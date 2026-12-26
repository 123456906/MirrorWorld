package MirrorWorld;

import arc.*;
import arc.func.*;
import arc.fx.*;
import arc.fx.filters.*;
import arc.graphics.*;
import arc.graphics.Pixmap.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.FrameBuffer;
import arc.graphics.gl.GLVersion.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.core.*;
import mindustry.graphics.*;
import mindustry.graphics.g3d.*;

import static arc.Core.*;

/**
 * 镜界启动加载画面：
 * 直接复制原版 LoadRenderer 的绘制代码再修改：
 *   1. 背景菱形网格、四角面板、进度条、状态文字与 Bloom 全部沿用原版；
 *   2. 中间进度条和文字额外在全屏最上层重画一次，保证永远不会被 A 星挡住；
 *   3. 在进度条正下方放一个矢量 A 星（安通提克），位置与大小由 {@link #starLayout}
 *      按原版四角面板的几何公式计算：横屏落在左右下方面板之间的梯形空白里，
 *      竖屏落在左右面板之间的中央竖列里，既不挡进度也不被进度条或面板挡住；
 *   4. 每帧整幅画面先画进离屏帧缓冲并强制 alpha=1（Bloom 着色器只写 rgb、
 *      alpha 为 0，不修复的话快照淡出时会近乎透明），再输出到屏幕；
 *      加载结束 dispose() 时把这块缓冲交给 {@link MrTransition} 做整屏淡出。
 */
public class MrBoot extends LoadRenderer {

    /* ============================================================
     *  以下常量 / 字段 / Bar 均复制自原版 LoadRenderer
     * ============================================================ */

    private static final Color color = new Color(Pal.accent).lerp(Color.black, 0.5f);
    private static final Color colorRed = Pal.breakInvalid.cpy().lerp(Color.black, 0.3f);
    private static final String red = "[#" + colorRed + "]";
    private static final String orange = "[#" + color + "]";
    private static final FloatSeq floats = new FloatSeq();
    private static final boolean preview = false;

    private float testprogress = 0f;
    private StringBuilder assetText = new StringBuilder();
    private Bar[] bars;
    private Mesh mesh = MeshBuilder.buildPlanetGrid(PlanetGrid.create(2), colorRed, 1f);
    private Camera3D cam = new Camera3D();
    private int lastLength = -1;
    private FxProcessor fx;
    private WindowedMean renderTimes = new WindowedMean(20);
    private BloomFilter bloom;
    private boolean renderStencil = true;
    private long lastFrameTime;

    /* ============================================================
     *  模组新增：离屏快照 + A 星
     * ============================================================ */

    private FrameBuffer frame;
    private float spin = 0f;
    private boolean disposed;
    private boolean failed;

    {
        //some systems don't support rgba8888 w/ a stencil buffer
        try{
            fx = new FxProcessor(Format.rgba8888, 2, 2, false, true);
        }catch(Exception e){
            try{
                fx = new FxProcessor(Format.rgb565, 2, 2, false, true);
            }catch(Exception awful){
                renderStencil = false;
                fx = new FxProcessor(Format.rgba8888, 2, 2, false, false);
            }
        }

        //vignetting is probably too much
        //fx.addEffect(new VignettingFilter(false));
        fx.addEffect(bloom = new BloomFilter());

        bars = new Bar[]{
            new Bar("s_proc#", OS.cores / 16f, OS.cores < 4),
            new Bar("c_aprog", () -> assets != null, () -> assets.getProgress(), () -> false),
            new Bar("g_vtype", graphics.getGLVersion().type == GlType.GLES ? 0.5f : 1f, graphics.getGLVersion().type == GlType.GLES),
            new Bar("s_mem#", () -> true, () -> Core.app.getJavaHeap() / 1024f / 1024f / 200f, () -> Core.app.getJavaHeap() > 1024 * 1024 * 110),
            new Bar("v_ver#", () -> Version.build != 0, () -> Version.build == -1 ? 0.3f : (Version.build - 103f) / 10f, () -> !Version.modifier.equals("release")),
            new Bar("s_osv", OS.isWindows ? 0.35f : OS.isLinux ? 0.9f : OS.isMac ? 0.5f : 0.2f, OS.isMac),
            new Bar("v_worlds#", () -> Vars.control != null && Vars.control.saves != null, () -> Vars.control.saves.getSaveSlots().size / 30f, () -> Vars.control.saves.getSaveSlots().size > 30),
            new Bar("c_datas#", () -> settings.keySize() > 0, () -> settings.keySize() / 50f, () -> settings.keySize() > 20),
            new Bar("v_alterc", () -> Vars.mods != null, () -> (Vars.mods.list().size + 1) / 6f, () -> Vars.mods.list().size > 0),
            new Bar("g_vcomp#", (graphics.getGLVersion().majorVersion + graphics.getGLVersion().minorVersion / 10f) / 4.6f, !graphics.getGLVersion().atLeast(3, 2)),
        };
    }

    @Override
    public void draw(){
        if(Core.graphics == null || Core.graphics.getWidth() <= 0 || Core.graphics.getHeight() <= 0) return;

        int w = Core.graphics.getWidth(), h = Core.graphics.getHeight();
        if(w < 2 || h < 2) return;

        if(failed){
            super.draw();
            return;
        }

        try{
            if(frame == null || frame.getWidth() != w || frame.getHeight() != h){
                if(frame != null) frame.dispose();
                frame = new FrameBuffer(Format.rgba8888, w, h, true, true);
                frame.getTexture().setFilter(Texture.TextureFilter.linear);
            }

            float s = Scl.scl();
            spin += Time.delta / Time.toSeconds * 6f;
            float progress = assets.getProgress();
            if(preview) progress = testprogress;

            // 1. 完整原版加载画面画进离屏缓冲（背景 + 四角面板 + 进度条 + 文字），不含 A 星
            frame.begin();
            drawLoading(s, progress);
            // 2. 修复快照透明度：Bloom 的着色器只写 rgb，alpha 通道为 0，快照淡出时会几乎透明；
            //    这里只把 alpha 通道刷成 1，rgb 保持不变
            Gl.colorMask(false, false, false, true);
            Gl.clearColor(1f, 1f, 1f, 1f);
            Gl.clear(Gl.colorBufferBit);
            Gl.colorMask(true, true, true, true);
            frame.end();

            // 3. 输出到屏幕
            Draw.flush();
            frame.blit(Shaders.screenspace);
            Draw.flush();

            // 4. 屏幕空间：先画算好位置的矢量 A 星，再把进度条与文字重画到最上层
            Draw.reset();
            Gl.viewport(0, 0, w, h);
            Draw.proj().setOrtho(0, 0, w, h);

            float[] star = starLayout(w, h, s);
            MrMenu.drawAntichthon(star[0], star[1], star[2], s, spin, 1f);
            Draw.flush();

            drawMiddleBand(w, h, s, progress);
            Draw.flush();
        }catch(Throwable t){
            try{
                FrameBuffer.unbind();
            }catch(Throwable ignored){
            }
            failed = true;
            Log.err("[MirrorWorld] loading overlay failed, fallback to vanilla: " + t);
            try{
                if(frame != null) frame.dispose();
            }catch(Throwable ignored){
            }
            frame = null;
            super.draw();
        }
    }

    /** 原版 LoadRenderer.draw() 的完整绘制流程（不含最后交给离屏缓冲的输出切换）。 */
    private void drawLoading(float s, float progress){
        if(!preview){
            if(lastFrameTime == 0){
                lastFrameTime = Time.millis();
            }

            float timespace = Time.timeSinceMillis(lastFrameTime) / 1000f;
            renderTimes.add(timespace);
            lastFrameTime = Time.millis();
        }

        if(fx.getWidth() != graphics.getWidth() || fx.getHeight() != graphics.getHeight()){
            fx.resize(graphics.getWidth(), graphics.getHeight());
        }

        fx.begin();

        if(assets.getLoadedAssets() != lastLength){
            assetText.setLength(0);
            for(String name : assets.getAssetNames()){
                boolean isRed = name.toLowerCase().contains("mod") || assets.getAssetType(name).getSimpleName().toLowerCase().contains("mod") || name.contains("preview");
                assetText
                .append(isRed ? red : orange)
                .append(name.replace(OS.username, "<<host>>").replace("/", "::")).append(red).append("::[]")
                .append(assets.getAssetType(name).getSimpleName()).append("\n");
            }

            lastLength = assets.getLoadedAssets();
        }

        Core.graphics.clear(Color.black);

        float w = Core.graphics.getWidth(), h = Core.graphics.getHeight();
        //s = 2f;

        Draw.proj().setOrtho(0, 0, Core.graphics.getWidth(), Core.graphics.getHeight());

        int lightVerts = 20;
        float lightRad = Math.max(w, h)*0.6f;
        float stroke = 5f * s;

        //light
        Fill.light(w/2, h/2, lightVerts, lightRad, Tmp.c1.set(color).a(0.15f), Color.clear);

        float space = s*(60);
        int dotw = (int)(w / space)/2 + 1;
        int doth = (int)(h / space)/2 + 1;

        //preview : no frametime
        if(preview){
            testprogress += Time.delta / (60f * 3);
            progress = testprogress;
            if(input.keyTap(KeyCode.space)){
                testprogress = 0;
            }
        }


        //square matrix
        Draw.color(Pal.accent, Color.black, 0.9f);

        Lines.stroke(stroke);

        for(int cx = -dotw; cx <= dotw; cx++){
            for(int cy = -doth; cy <= doth; cy++){
                float dx = cx * space + w/2f, dy = cy * space + h/2f;

                Lines.poly(dx, dy, 4, space/2f);
            }
        }

        Draw.flush();

        float aspect = 1.94f;

        Vec2 size = Scaling.fit.apply(graphics.getWidth(), graphics.getWidth() / aspect, graphics.getWidth(), graphics.getHeight());

        int viewportWidth = (int)size.x, viewportHeight = (int)size.y, viewportX = (int)(graphics.getWidth()/2f - size.x/2f), viewportY = (int)(graphics.getHeight()/2f - size.y/2f);

        //portrait? no viewport
        if(graphics.getHeight() > graphics.getWidth()){
            viewportHeight = graphics.getHeight();
            viewportWidth = graphics.getWidth();
            viewportX = viewportY = 0;
        }

        w = viewportWidth;
        h = viewportHeight;

        Gl.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
        Draw.proj().setOrtho(0, 0, viewportWidth, viewportHeight);

        //background text and indicator
        float rads = 110 * s;
        float rad = Math.min(Math.min(w, h) / 3.1f, Math.min(w, h)/2f - rads);
        float rad2 = rad + rads;
        float epad = 60f * s;
        float mpad = 100f * s;

        Draw.color(color);
        Lines.stroke(stroke);

        Lines.poly(w/2, h/2, 4, rad);
        Lines.poly(w/2, h/2, 4, rad2);

        if(assets.isLoaded("tech") && renderStencil){
            Font font = assets.get("tech");
            font.getData().markupEnabled = true;

            int panei = 0;

            for(int sx : Mathf.signs){
                for(int sy : Mathf.signs){
                    float y1 = h/2f + sy*rad2, y2 = h/2f + sy*120f;
                    //if(sy < 0) y1 = Math.min(y2, y1);
                    floats.clear();

                    if(w > h){ //non-portrait
                        floats.add(w/2f + sx*mpad, y1);
                        floats.add(w/2f + (w/2f-epad)*sx, y1);
                        floats.add(w/2f + (w/2f-epad)*sx, y2);
                        floats.add(w/2f + sx*mpad + sx*Math.abs(y2-y1), y2);
                    }else{ //portrait
                        float py2 = h/2f + (h/2f-epad)*sy;
                        float testval = sy < 0 ? Math.min(y2, y1) : Math.max(y2, y1);

                        if(py2*sy < testval*sy){
                            continue;
                        }

                        floats.add(w/2f + sx*mpad, y1);
                        floats.add(w/2f + sx*mpad, py2);
                        floats.add(Mathf.clamp(w/2f + sx*(mpad + Math.abs(y2-y1)), stroke/2f, w - stroke/2f), py2);
                        floats.add(Mathf.clamp(w/2f + sx*(mpad + Math.abs(y2-y1)), stroke/2f, w - stroke/2f), y2);
                    }

                    float minx = Float.MAX_VALUE, miny = Float.MAX_VALUE, maxx = 0, maxy = 0;
                    for(int i = 0; i < floats.size; i+= 2){
                        float x = floats.items[i], y = floats.items[i + 1];
                        minx = Math.min(x, minx);
                        miny = Math.min(y, miny);

                        maxx = Math.max(x, maxx);
                        maxy = Math.max(y, maxy);
                    }

                    Draw.flush();
                    Gl.clear(Gl.stencilBufferBit);
                    Draw.beginStencil();

                    Fill.poly(floats);

                    Draw.beginStenciled();

                    GlyphLayout layout = GlyphLayout.obtain();
                    float pad = 4;

                    if(panei == 0){
                        layout.setText(font, assetText);
                        font.draw(assetText, minx + pad, maxy - pad + Math.max(0, layout.height - (maxy - miny)));
                    }else if(panei == 1){
                        float height = maxy - miny;
                        float barpad = s * 8f;

                        int barsUsed = Math.min((int)((height - barpad) / (font.getLineHeight() * 1.4f)), bars.length);

                        float barspace = (height - barpad) / barsUsed;
                        float barheight = barspace * 0.8f;

                        for(int i = 0; i < barsUsed; i++){
                            Bar bar = bars[i];
                            if(bar.valid()){
                                Draw.color(bar.red() ? colorRed : color);
                                float y = maxy - i * barspace - barpad - barheight;
                                float width = Mathf.clamp(bar.value());
                                float baseWidth = Core.graphics.isPortrait() ? maxx - minx : (maxx - minx) - (maxy - y) - barpad * 2f - s * 4;
                                float cx = minx + barpad, cy = y, topY = cy + barheight, botY = cy;

                                Lines.square(cx + barheight / 2f, botY + barheight / 2f, barheight / 2f);

                                Fill.quad(
                                cx + barheight, cy,
                                cx + barheight, topY,
                                cx + width * baseWidth + barheight, topY,
                                cx + width * baseWidth, botY
                                );

                                Draw.color(Color.black);

                                Fill.quad(
                                cx + width * baseWidth + barheight, topY,
                                cx + width * baseWidth, botY,
                                cx + baseWidth, botY,
                                cx + baseWidth + barheight, topY);

                                font.setColor(Color.black);
                                layout.setText(font, bar.text);
                                font.draw(bar.text, cx + barheight * 1.5f, botY + barheight / 2f + layout.height / 2f);
                            }
                        }

                        Draw.color(color);
                    }else if(panei == 2){

                        float barw = 30f*s;
                        float barspace = 40f*s;
                        float barpad = 10f*s;
                        int bars = (int)(maxx - minx / barspace) + 1;
                        int barmax = (int)((maxy - miny) / barspace);

                        for(int i = 0; i < bars; i++){
                            int index = i % renderTimes.getWindowSize();
                            float val = renderTimes.get(index);
                            float scale = Mathf.clamp(!renderTimes.hasEnoughData() ? Mathf.randomSeed(i) : (val / renderTimes.mean() - 0.5f));

                            Color dst = scale > 0.8f ? colorRed : color;
                            Draw.color(dst);
                            int height = Math.max((int)(scale * barmax), 1);
                            float cx = maxx - barw/2f - barpad - i*barspace;
                            for(int j = 0; j < barmax; j++){
                                if(j >= height){
                                    Draw.color(color, Color.black, 0.7f);
                                }else{
                                    Draw.color(dst);
                                }
                                Fill.square(cx, miny + j * barspace + barw/2f + barpad, barw/2f);
                            }
                        }
                        Draw.color(color);

                    }else if(panei == 3){
                        Draw.flush();

                        float vx = floats.get(6), vy = floats.get(7), vw = (maxx - vx), vh = (maxy - vy), cx = vx + vw/2f, cy = vy + vh/2f;
                        float vpad = 30*s;
                        float vcont = Math.min(vw, vh);
                        float vsize = vcont - vpad*2;
                        int rx = (int)(vx + vw/2f - vsize/2f), ry = (int)(vy + vh/2f - vsize/2f), rw = (int)vsize, rh = (int)vsize;

                        float vrad = vsize/2f + vpad;

                        //planet + bars
                        if(!graphics.isPortrait()){

                            String text = "<<ready>>";
                            layout.setText(font, text);

                            //draw only when text fits
                            if(layout.width * 1.5f < vw){
                                Lines.circle(cx, cy, vsize/2f);

                                if(rw > 0 && rh > 0){
                                    Gl.viewport(viewportX + rx, viewportY + ry, rw, rh);

                                    cam.position.set(2, 0, 2);
                                    cam.resize(rw, rh);
                                    cam.lookAt(0, 0, 0);
                                    cam.fov = 42f;
                                    cam.update();
                                    Shaders.mesh.bind();
                                    Shaders.mesh.setUniformMatrix4("u_proj", cam.combined.val);
                                    mesh.render(Shaders.mesh, Gl.lines);

                                    //restore viewport
                                    Gl.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
                                }

                                int points = 4;
                                for(int i = 0; i < points; i++){
                                    float ang = i * 360f / points + 45;
                                    Fill.poly(cx + Angles.trnsx(ang, vrad), cy + Angles.trnsy(ang, vrad), 3, 20 * s, ang);
                                }

                                Draw.color(Color.black);
                                Fill.rect(cx, cy, layout.width + 14f * s, layout.height + 14f * s);

                                font.setColor(color);
                                font.draw(text, cx - layout.width / 2f, cy + layout.height / 2f);

                                Draw.color(color);

                                Lines.square(cx, cy, vcont / 2f);

                                Lines.line(vx, vy, vx, vy + vh);


                                float pspace = 70f * s;
                                int pcount = (int)(vh / pspace / 2) + 2;
                                float pw = (vw - vcont) / 2f;
                                float slope = pw / 2f;

                                //side bars for planet
                                for(int i : Mathf.signs){

                                    float px = cx + i * (vcont / 2f + pw / 2f);
                                    float xleft = px - pw / 2f, xright = px + pw / 2f;

                                    for(int j = -2; j < pcount * 2; j++){
                                        float py = vy + j * pspace * 2, ybot = py - slope, ytop = py + slope;
                                        Fill.quad(
                                        xleft, ybot,
                                        xleft, ybot + pspace,
                                        xright, ytop + pspace,
                                        xright, ytop
                                        );
                                    }
                                }
                            }else{
                                //X
                                Lines.line(vx, vy, vx + vw, vy + vh);
                                Lines.line(vx, vy + vh, vx + vw, vy);
                            }

                        }

                        //fill the triangle with some stuff
                        float trispace = 70f*s, tpad = 5f*s;
                        int tris = (int)(vh / trispace) + 1;
                        for(int tx = 0; tx < tris; tx++){
                            for(int ty = 0; ty < tris; ty++){
                                float trix = vx - trispace/2f - trispace*tx - tpad, triy = vy + vh - trispace/2f - trispace*ty -tpad;

                                Draw.color(Mathf.randomSeed(Pack.longInt(tx + 91, ty + 55)) < 0.5 * (preview ? 1f : 1f - progress) ? colorRed : color);
                                Fill.square(trix, triy, trispace/2.5f, 0);
                                Draw.color(Color.black);
                                Fill.square(trix, triy, trispace/2.5f / Mathf.sqrt2, 0);
                            }
                        }
                        Draw.color(color);
                    }

                    layout.free();


                    Draw.endStencil();

                    Lines.polyline(floats, true);

                    panei ++;

                }
            }
        }

        // 中间进度条与文字（与原版一致，全屏坐标）
        drawMiddleBand(graphics.getWidth(), graphics.getHeight(), s, progress);

        Draw.flush();

        fx.end();

        fx.applyEffects();
        fx.render();
    }

    /** 中间进度条 + 状态文字：原版实现，抽成独立方法，便于在 A 星之上重画。 */
    private void drawMiddleBand(float w, float h, float s, float progress){
        //middle display always has correct ratio, ignores viewport
        Draw.flush();
        Gl.viewport(0, 0, (int)w, (int)h);
        Draw.proj(0, 0, w, h);

        float stroke = 5f * s;

        //middle display

        float bspace = s * 100f;
        float bsize = s * 80f;
        int bars = (int)(w / bspace / 2) + 1;
        float pscale = 1f / bars;
        float barScale = 1.5f;

        Draw.color(Color.black);
        Fill.rect(w/2, h/2, w, bsize * barScale);
        Lines.stroke(stroke);
        Draw.color(color);
        Lines.rect(0, h/2 - bsize * barScale/2f, w, bsize * barScale, 10, 0);

        for(int i = 1; i < bars; i++){
            float cx = i * bspace;
            float fract = 1f - (i - 1) / (float)(bars - 1);
            float alpha = progress >= fract ? 1f : Mathf.clamp((pscale - (fract - progress)) / pscale);
            Draw.color(Color.black, color, alpha);

            for(int dir : Mathf.signs){
                float width = bsize/1.7f;
                float skew = bsize/2f;

                float v = w / 2 + cx * dir - width / 2f;
                Fill.rects(v + dir*skew, h/2f, width, bsize/2f, -dir*skew);
                Fill.rects(v, h/2f - bsize/2f, width, bsize/2f, dir*skew);
            }

        }

        //centerpiece has different rendering
        float fract = 1f - (-1) / (float)(bars - 1);
        float alpha = progress >= fract ? 1f : Mathf.clamp((pscale - (fract - progress)) / pscale);
        Draw.color(Color.black, color, alpha);
        Fill.square(w/2f, h/2f, bsize/3f, 45);

        //note for translators: this text is unreadable and for debugging/show anyway, so it's not translated
        if(assets.isLoaded("tech")){
            String name = assets.getCurrentLoading() != null ? assets.getCurrentLoading().fileName.toLowerCase() : "system";

            String key = name.contains("script") ? "scripts" : name.contains("content") ? "content" : name.contains("mod") ? "mods" : name.contains("msav") ||
            name.contains("maps") ? "map" : name.contains("ogg") || name.contains("mp3") ? "sound" : name.contains("png") ? "image" : "system";

            Font font = assets.get("tech");
            font.getData().markupEnabled = true;
            font.setColor(Pal.accent);
            Draw.color(Color.black);
            font.draw(red + "[[[[ " + key + " ]]\n" + orange + "<" + Version.modifier + "  " + (Version.build == 0 ? "[init]" : Version.buildString()) + ">", w/2f, h/2f + 110*s, Align.center);
        }
    }

    /* ============================================================
     *  加载页 A 星布局计算
     * ============================================================ */

    /** A 星外环最外圈半径系数（与 MrMenu.ringBand 的最外层一致） */
    private static final float STAR_RING_OUT = 2.24f;
    /** A 星环带纵向压扁系数（与 MrMenu.ringBand 一致） */
    private static final float STAR_RING_SQUASH = 0.42f;
    /** A 星环带倾角（度，与 MrMenu.drawAntichthon 一致） */
    private static final float STAR_TILT = -20f;

    /**
     * 计算加载页 A 星的 {cx, cy, radius}（屏幕坐标，原点在左下角）。
     * 无论横屏还是竖屏，A 星都放在进度条正下方的空白区域：
     * 从原版四角面板的几何公式（1.94 视口 / 竖屏全屏、rad/rad2、面板内缘）推出
     * 可用边界，再用二分求能放下的最大半径，保证不压住进度条、文字与四角面板。
     * 横屏：|y| ∈ [120s, rad2] 是 45° 斜边梯形，超出 rad2 后是视口外空白，全宽可用；
     * 竖屏：|y| ∈ [120s, rad2] 同样是斜边梯形，超出 rad2 后是左右面板之间的中央竖列。
     */
    public static float[] starLayout(float w, float h, float s){
        float cx = w / 2f, cy = h / 2f;
        float bandHalf = 60f * s;   // 原版进度条半高：bsize(80s) * barScale(1.5) / 2
        float margin = 10f * s;

        if(w <= 0f || h <= 0f){
            return new float[]{cx, cy, Math.max(1f, Math.min(w, h) * 0.10f)};
        }

        boolean portrait = h > w;

        // 原版视口与面板参数（与 drawLoading 中完全一致）
        float aspect = 1.94f;
        float vw, vh;
        if(portrait){
            vw = w;
            vh = h;
        }else{
            vw = w;
            vh = w / aspect;
            if(vh > h){
                vh = h;
                vw = h * aspect;
            }
        }
        float minDim = Math.min(vw, vh);
        float rads = 110f * s;
        float rad = Math.min(minDim / 3.1f, minDim / 2f - rads);
        float rad2 = rad + rads;
        float mpad = 100f * s;
        float paneInner = 120f * s;

        // 星体最高点不能越过进度条下缘
        float topLimit = -bandHalf - margin;

        float lo = 0f, hi = Math.min(w, h) * 0.5f;
        if(rad2 > paneInner + 6f * s){
            for(int i = 0; i < 24; i++){
                float mid = (lo + hi) / 2f;
                if(starFits(mid, topLimit, rad2, paneInner, mpad, margin, w, h, portrait)){
                    lo = mid;
                }else{
                    hi = mid;
                }
            }
        }

        if(lo < 4f * s){
            // 极端窗口（面板几乎贴到进度条）：只受屏幕与进度条边界约束，放一个尽量大的
            float availH = Math.max(0f, h / 2f - margin - (bandHalf + margin));
            float maxByH = availH / (2f * starMaxDy(1f));
            float maxByW = Math.max(0f, w / 2f - margin) / 2.14f;
            lo = Math.max(1f, Math.min(maxByH, maxByW));
        }

        float oy = topLimit - starMaxDy(lo);
        return new float[]{cx, cy + oy, lo};
    }

    /** A 星旋转压扁后的纵向半高（外环椭圆 y 方向半轴）。 */
    private static float starMaxDy(float pr){
        float a = STAR_RING_OUT * pr;
        float b = STAR_RING_OUT * STAR_RING_SQUASH * pr;
        float sin = Mathf.sinDeg(STAR_TILT), cos = Mathf.cosDeg(STAR_TILT);
        return (float)Math.sqrt(a * a * sin * sin + b * b * cos * cos);
    }

    /** 以半径 pr 放在进度条正下方时，整颗星（外环 + 本体）是否都落在空白区域内。 */
    private static boolean starFits(float pr, float topLimit, float rad2, float paneInner, float mpad, float margin, float w, float h, boolean portrait){
        float maxDy = starMaxDy(pr);
        float oy = topLimit - maxDy;
        if(oy - maxDy < -h / 2f + margin) return false; // 不超出屏幕下缘
        float cosR = Mathf.cosDeg(STAR_TILT), sinR = Mathf.sinDeg(STAR_TILT);

        // 外环椭圆（最外圈）
        for(int i = 0; i < 64; i++){
            float a = i / 64f * 360f;
            float ex = Mathf.cosDeg(a) * STAR_RING_OUT * pr;
            float ey = Mathf.sinDeg(a) * STAR_RING_OUT * STAR_RING_SQUASH * pr;
            float x = ex * cosR - ey * sinR;
            float y = oy + ex * sinR + ey * cosR;
            if(!starPointFits(x, y, rad2, paneInner, mpad, margin, w, h, portrait)) return false;
        }
        // 12 边形本体
        for(int i = 0; i < 12; i++){
            float a = i * 30f;
            float x = Mathf.cosDeg(a) * pr;
            float y = oy + Mathf.sinDeg(a) * pr;
            if(!starPointFits(x, y, rad2, paneInner, mpad, margin, w, h, portrait)) return false;
        }
        return true;
    }

    /** 星体上的点（相对屏幕中心）是否落在进度条下方的空白区域内。 */
    private static boolean starPointFits(float x, float y, float rad2, float paneInner, float mpad, float margin, float w, float h, boolean portrait){
        float ax = Math.abs(x), ay = Math.abs(y);
        if(ay > h / 2f - margin) return false;              // 不超出屏幕
        if(ay < paneInner) return ax <= w / 2f - margin;    // 面板内缘之间整行都是空的
        if(ay <= rad2) return ax <= mpad + (rad2 - ay) - margin; // 面板斜边以内
        // 超出 rad2：竖屏是左右面板之间的中央竖列，横屏已离开视口（无面板）
        return portrait ? ax <= mpad - margin : ax <= w / 2f - margin;
    }

    @Override
    public void dispose(){
        if(disposed) return;
        disposed = true;

        FrameBuffer keep = frame;
        frame = null;
        if(keep != null){
            try{
                MrTransition.begin(keep, spin);
            }catch(Throwable t){
                try{
                    keep.dispose();
                }catch(Throwable ignored){
                }
            }
        }

        try{
            mesh.dispose();
        }catch(Throwable ignored){
        }
        try{
            fx.dispose();
        }catch(Throwable ignored){
        }
        try{
            bloom.dispose();
        }catch(Throwable ignored){
        }
        super.dispose();
    }

    static class Bar{
        final Floatp value;
        final Boolp red, valid;
        final String text;

        public Bar(String text, float value, boolean red){
            this.value = () -> value;
            this.red = () -> red;
            this.valid = () -> true;
            this.text = text;
        }

        public Bar(String text, Boolp valid, Floatp value, Boolp red){
            this.valid = valid;
            this.value = value;
            this.red = red;
            this.text = text;
        }

        boolean valid(){
            return valid.get();
        }

        boolean red(){
            return red.get();
        }

        float value(){
            return Mathf.clamp(value.get());
        }
    }
}
