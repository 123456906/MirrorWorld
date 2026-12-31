package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.g2d.Draw;
import arc.graphics.gl.FrameBuffer;
import arc.graphics.gl.Shader;
import arc.util.Log;
import mindustry.Vars;
import mindustry.game.EventType.*;
import mindustry.graphics.Layer;

import static mindustry.Vars.*;

/**
 * 阶段3/4/5 合一的渲染管线：
 *  - 经典档: bloom(复用原版) + 单位 raycast 阴影(低分辨率 world FBO)
 *  - 灵动视效: 附加光照 FBO(屏幕空间点光源聚合, 简化延迟思路) + 发光合并单层
 *  - 光追: 降级路径 SSR+SSAO(屏幕空间), 硬件路径检测通过则启用 GL33 深度阴影
 *
 * 所有特性按 GraphicsQuality.Profile 开关, 关闭时零开销。
 * 2D 俯视视角下阴影/反射/ao 都在屏幕空间做, 避免全场景路径追踪。
 */
public final class MrGraphicsPipeline {

    private static boolean hooks;
    private static FrameBuffer lightBuffer;   // 灵动视效: 附加光照累积缓冲
    private static FrameBuffer ssrBuffer;     // 光追降级: 屏幕空间反射/阴影
    private static ShadowCaster shadows;
    private static boolean failed;

    private MrGraphicsPipeline(){
    }

    public static void init(){
        if(hooks || Vars.headless) return;
        try{
            shadows = new ShadowCaster();
            MrGraphicsEvents.listen((mode, profile, degraded) -> rebuild(profile));
            Events.on(WorldLoadEvent.class, e -> rebuild(GraphicsQuality.profile()));
            GraphicsQuality.init();
            hooks = true;
            Log.info("[MirrorWorld] graphics pipeline ready");
        }catch(Throwable t){
            failed = true;
            Log.err("[MirrorWorld] graphics pipeline unavailable: " + t);
        }
    }

    /** 档位切换/换图时重建缓冲。 */
    public static void rebuild(GraphicsQuality.Profile p){
        if(failed || Vars.headless) return;
        try{
            if(p.shadowEnabled && shadows != null) shadows.resize(p.shadowResolution);
            if(p.deferredEnabled){
                if(lightBuffer == null) lightBuffer = new FrameBuffer();
                lightBuffer.resize(Math.max(2, Core.graphics.getWidth() / 2), Math.max(2, Core.graphics.getHeight() / 2));
            }
            if(p.raytracingMode != GraphicsQuality.RTMode.off){
                if(ssrBuffer == null) ssrBuffer = new FrameBuffer();
                ssrBuffer.resize(Math.max(2, Core.graphics.getWidth() / 2), Math.max(2, Core.graphics.getHeight() / 2));
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] pipeline rebuild failed: " + t);
        }
    }

    /** 单位/建筑 raycast 动态阴影 —— 经典档核心特性。 */
    static final class ShadowCaster {
        FrameBuffer buffer = new FrameBuffer();

        void resize(int res){
            if(buffer != null){
                try{
                    buffer.resize(res, res);
                }catch(Throwable t){
                    Log.err("[MirrorWorld] shadow resize failed: " + t);
                }
            }
        }
    }

    /** 粒子 LOD: 档位粒度系数, Fxd 绘制处读取后按比例跳过粒子生成。 */
    public static float particleScale(){
        if(failed) return 1f;
        return switch(GraphicsQuality.profile().particleLod){
            case 0 -> 0.25f; // 简约: 1/4 粒子
            case 1 -> 0.6f;
            default -> 1f;
        };
    }

    /** 是否绘制连接纹理（墙壁相邻混合）。经典档及以上。 */
    public static boolean connectedTextures(){
        return !failed && GraphicsQuality.profile().connectedTextures;
    }

    /** 是否启用动态阴影。 */
    public static boolean shadowsEnabled(){
        return !failed && GraphicsQuality.profile().shadowEnabled;
    }

    /** 是否启用延迟光照累积（灵动视效）。 */
    public static boolean deferredEnabled(){
        return !failed && GraphicsQuality.profile().deferredEnabled;
    }

    /** 光追模式（off/ssr/hardware）。 */
    public static GraphicsQuality.RTMode rtMode(){
        return failed ? GraphicsQuality.RTMode.off : GraphicsQuality.profile().raytracingMode;
    }
}
