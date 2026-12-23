package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.files.Fi;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.Gl;
import arc.graphics.Pixmap;
import arc.graphics.Texture.TextureFilter;
import arc.graphics.g2d.Draw;
import arc.graphics.gl.FrameBuffer;
import arc.graphics.gl.Shader;
import arc.util.Log;
import arc.util.Time;
import mindustry.Vars;
import mindustry.game.EventType.Trigger;
import mindustry.graphics.Layer;
import mindustry.graphics.Shaders;
import mindustry.mod.Mods;

/**
 * 镜潮特效光晕层（真实高斯模糊辉光）。
 *
 * 参考原版 / NewHorizon 的屏幕后处理做法：
 * 1. 在独立图层区间捕获所有镜界特效，得到“原图层”；
 * 2. 将原图层缩到半分辨率，做横向 + 纵向高斯模糊（两轮），得到“模糊光晕层”；
 * 3. 合成：模糊层以加色混合叠加，原图层降低不透明度后叠加。
 *
 * 注意：镜界特效统一放在 {@link #LAYER}，位于原版 bloom 捕获区间
 * （Layer.bullet - 0.02 ~ Layer.effect + 0.02）之上，互不干扰。
 */
public final class MrFxGlow {

    /** 镜界特效统一图层：在原版 bloom 区间结束之后、飞空单位之前 */
    public static final float LAYER = Layer.effect + 0.12f;
    /** 捕获区间起点（必须晚于原版 bloom 的 Layer.effect + 0.02） */
    private static final float CAPTURE_BEGIN = Layer.effect + 0.05f;
    /** 捕获区间终点（早于 Layer.flyingUnit = 115） */
    private static final float CAPTURE_END = Layer.effect + 0.38f;

    /** 模糊层叠加强度 */
    private static final float GLOW_INTENSITY = 1.15f;
    /** 原图层保留的不透明度（其余交给模糊光晕） */
    private static final float ORIGINAL_OPACITY = 0.78f;
    /** 模糊半径（半分辨率像素倍率），两轮叠加 */
    private static final float BLUR_RADIUS = 1.35f;

    private static FrameBuffer capture, blurA, blurB;
    private static BlurShader blurShader;
    private static AddShader addShader;
    private static boolean capturing, installed, failed;

    private MrFxGlow(){
    }

    public static void init(){
        if(installed || failed || Vars.headless) return;
        try{
            blurShader = new BlurShader(getShaderFi("screenspace.vert"), getShaderFi("glow_blur.frag"));
            addShader = new AddShader(getShaderFi("screenspace.vert"), getShaderFi("glow_add.frag"));
            if(!blurShader.isCompiled() || !addShader.isCompiled()){
                failed = true;
                Log.err("[MirrorWorld] glow shader compile failed");
                return;
            }
            Events.run(Trigger.drawOver, () -> {
                if(!enabled()) return;
                Draw.draw(CAPTURE_BEGIN, MrFxGlow::beginCapture);
                Draw.draw(CAPTURE_END, MrFxGlow::endCapture);
            });
            installed = true;
            Log.info("[MirrorWorld] fx glow layer ready");
        }catch(Throwable t){
            failed = true;
            Log.err("[MirrorWorld] fx glow unavailable: " + t);
        }
    }

    public static boolean enabled(){
        if(failed || !installed) return false;
        try{
            return Core.settings == null || Core.settings.getBool(MrPostFx.SETTING_DETAILS, true);
        }catch(Throwable t){
            return true;
        }
    }

    private static void beginCapture(){
        if(capturing) return;
        try{
            int w = Math.max(2, Core.graphics.getWidth());
            int h = Math.max(2, Core.graphics.getHeight());
            if(capture == null || capture.getWidth() != w || capture.getHeight() != h){
                if(capture != null) capture.dispose();
                capture = new FrameBuffer(Pixmap.Format.rgba8888, w, h, false, false);
                capture.getTexture().setFilter(TextureFilter.linear);
            }
            capture.begin(Color.clear);
            capturing = true;
        }catch(Throwable t){
            failed = true;
            capturing = false;
            Log.err("[MirrorWorld] fx glow capture failed: " + t);
        }
    }

    private static void endCapture(){
        if(!capturing || capture == null) return;
        capturing = false;
        try{
            capture.end();

            int w = capture.getWidth(), h = capture.getHeight();
            int bw = Math.max(2, w / 2), bh = Math.max(2, h / 2);
            if(blurA == null || blurA.getWidth() != bw || blurA.getHeight() != bh){
                if(blurA != null) blurA.dispose();
                if(blurB != null) blurB.dispose();
                blurA = new FrameBuffer(Pixmap.Format.rgba8888, bw, bh, false, false);
                blurB = new FrameBuffer(Pixmap.Format.rgba8888, bw, bh, false, false);
                blurA.getTexture().setFilter(TextureFilter.linear);
                blurB.getTexture().setFilter(TextureFilter.linear);
            }

            Gl.disable(Gl.blend);

            // 第一轮：原图层 -> 半分辨率横向、纵向高斯模糊
            blurPass(capture, blurA, 1f / w, 0f);
            blurPass(blurA, blurB, 0f, 1f / bh);
            // 第二轮：扩大光晕范围，让辉光更柔和
            blurPass(blurB, blurA, 1f / bw, 0f);
            blurPass(blurA, blurB, 0f, 1f / bh);

            Draw.flush();
            Gl.enable(Gl.blend);
            Gl.blendFunc(Gl.one, Gl.one);

            // 模糊光晕层（加色）
            addShader.intensity = GLOW_INTENSITY;
            blurB.blit(addShader);
            // 原图层（降低不透明度）
            addShader.intensity = ORIGINAL_OPACITY;
            capture.blit(addShader);

            Blending.normal.apply();
        }catch(Throwable t){
            failed = true;
            try{
                FrameBuffer.unbind();
            }catch(Throwable ignored){
            }
            Log.err("[MirrorWorld] fx glow composite failed: " + t);
        }
    }

    private static void blurPass(FrameBuffer from, FrameBuffer to, float stepX, float stepY){
        to.begin(Color.clear);
        blurShader.stepX = stepX * BLUR_RADIUS;
        blurShader.stepY = stepY * BLUR_RADIUS;
        from.blit(blurShader);
        to.end();
    }

    private static Fi getShaderFi(String file){
        try{
            Mods.LoadedMod mod = Vars.mods == null ? null : Vars.mods.getMod(MirrorWorld.class);
            if(mod != null){
                Fi shaders = mod.root.child("shaders");
                if(shaders.exists() && shaders.child(file).exists()) return shaders.child(file);
            }
        }catch(Throwable ignored){
        }
        return Shaders.getShaderFi(file);
    }

    private static class BlurShader extends Shader {
        float stepX = 0f, stepY = 0f;

        BlurShader(Fi vert, Fi frag){
            super(vert, frag);
        }

        @Override
        public void apply(){
            setUniformf("u_step", stepX, stepY);
        }
    }

    private static class AddShader extends Shader {
        float intensity = 1f;

        AddShader(Fi vert, Fi frag){
            super(vert, frag);
        }

        @Override
        public void apply(){
            setUniformf("u_intensity", intensity);
        }
    }
}
