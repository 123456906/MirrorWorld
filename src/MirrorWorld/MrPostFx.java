package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.files.Fi;
import arc.graphics.g2d.Draw;
import arc.graphics.gl.FrameBuffer;
import arc.graphics.gl.Shader;
import arc.math.Mathf;
import arc.util.Log;
import arc.util.Time;
import mindustry.Vars;
import mindustry.game.EventType.StateChangeEvent;
import mindustry.game.EventType.Trigger;
import mindustry.game.EventType.WorldLoadEvent;
import mindustry.graphics.Layer;
import mindustry.graphics.Shaders;
import mindustry.mod.Mods;

/**
 * 镜潮屏幕后处理：
 * 借鉴 NewHorizon 的 ScreenShaderDrawer 思路，在世界渲染阶段用帧缓冲捕获整帧，
 * 再通过 mirror_tide.frag 叠加径向涟漪、切片错位与边缘色散。
 * 仅在传国玉玺充能、迁越或核心脉冲时启用，其余时间零开销。
 */
public final class MrPostFx {

    /** 设置项：屏幕后处理开关 */
    public static final String SETTING_ENABLE = "mirrorworld-postfx";
    /** 设置项：高细节特效开关 */
    public static final String SETTING_DETAILS = "mirrorworld-fx-details";

    private static FrameBuffer buffer;
    private static TideShader shader;
    private static boolean initing, capturing, failed, hooks;
    private static float charge, current, pulse;

    private MrPostFx(){
    }

    public static void init(){
        if(initing || hooks || Vars.headless) return;
        initing = true;
        try{
            shader = new TideShader();
            if(!shader.isCompiled()){
                failed = true;
                Log.err("[MirrorWorld] mirror_tide shader compile failed: " + shader.getLog());
                return;
            }
            Log.info("[MirrorWorld] post fx ready");
            hooks = true;
            Events.run(Trigger.drawOver, () -> {
                if(!active()) return;
                Draw.draw(Layer.min, MrPostFx::beginCapture);
                Draw.draw(Layer.max, MrPostFx::endCapture);
            });
            Events.on(WorldLoadEvent.class, e -> reset());
            Events.on(StateChangeEvent.class, e -> reset());
        }catch(Throwable t){
            failed = true;
            Log.err("[MirrorWorld] post fx unavailable: " + t);
        }finally{
            initing = false;
        }
    }

    /** 高细节特效是否开启（手机性能不足时可在 设置 → 图形 关闭）。 */
    public static boolean detailsEnabled(){
        try{
            return Core.settings == null || Core.settings.getBool(SETTING_DETAILS, true);
        }catch(Throwable t){
            return true;
        }
    }

    public static boolean enabled(){
        try{
            return !failed && (Core.settings == null || Core.settings.getBool(SETTING_ENABLE, true));
        }catch(Throwable t){
            return !failed;
        }
    }

    /** 传国玉玺充能进度 0~1。 */
    public static void setCharge(float progress){
        charge = Mathf.clamp(progress, 0f, 1f);
    }

    /** 一次性屏幕脉冲（迁越 / 转换完成）。 */
    public static void pulse(float strength){
        pulse = Math.max(pulse, Mathf.clamp(strength, 0f, 1.5f));
    }

    public static void reset(){
        charge = 0f;
        pulse = 0f;
        current = 0f;
    }

    private static float target(){
        return Mathf.clamp(charge * 0.7f + pulse * 0.85f, 0f, 1.2f);
    }

    private static boolean active(){
        return enabled() && (current > 0.004f || target() > 0.004f);
    }

    private static void beginCapture(){
        float goal = target();
        if(!active() || goal <= 0.0001f && current <= 0.004f){
            capturing = false;
            return;
        }
        try{
            int w = Math.max(2, Core.graphics.getWidth());
            int h = Math.max(2, Core.graphics.getHeight());
            if(buffer == null) buffer = new FrameBuffer(w, h);
            else if(buffer.getWidth() != w || buffer.getHeight() != h) buffer.resize(w, h);

            // 充能时快速上升，结束后约 0.5 秒平滑回落
            current = Mathf.lerpDelta(current, goal, goal > current ? 0.28f : 0.16f);
            if(pulse > 0f) pulse = Math.max(0f, pulse - Time.delta * 0.022f);

            buffer.begin();
            capturing = true;
        }catch(Throwable t){
            failed = true;
            capturing = false;
            Log.err("[MirrorWorld] post fx begin failed: " + t);
        }
    }

    private static void endCapture(){
        if(!capturing || buffer == null) return;
        capturing = false;
        try{
            buffer.end();
            if(current > 0.004f){
                buffer.blit(shader);
            }else{
                Draw.blit(buffer, Shaders.screenspace);
            }
        }catch(Throwable t){
            failed = true;
            try{
                FrameBuffer.unbind();
            }catch(Throwable ignored){
            }
            Log.err("[MirrorWorld] post fx blit failed: " + t);
        }
    }

    private static class TideShader extends Shader {
        TideShader(){
            super(getShaderFi("screenspace.vert"), getShaderFi("mirror_tide.frag"));
        }

        @Override
        public void apply(){
            setUniformf("u_time", Time.time / Time.toSeconds);
            setUniformf("u_intensity", current);
            setUniformf("u_texsize", Core.graphics.getWidth(), Core.graphics.getHeight());
        }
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
}
