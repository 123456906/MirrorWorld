package MirrorWorld;

import arc.util.Log;

/**
 * 档位切换事件总线：GraphicsQuality.setMode() 触发，渲染侧监听并重建缓冲。
 */
public final class MrGraphicsEvents {

    public interface ModeListener {
        /** @param degraded 光追档降级到 SSR 时为 true */
        void onModeChanged(GraphicsQuality.Mode mode, GraphicsQuality.Profile profile, boolean degraded);
    }

    private static final arc.struct.Seq<ModeListener> listeners = new arc.struct.Seq<>();

    private MrGraphicsEvents(){
    }

    public static void listen(ModeListener l){
        listeners.add(l);
    }

    public static void fireModeChanged(GraphicsQuality.Mode mode, GraphicsQuality.Profile profile, boolean degraded){
        for(ModeListener l : listeners){
            try{
                l.onModeChanged(mode, profile, degraded);
            }catch(Throwable t){
                Log.err("[MirrorWorld] mode listener failed: " + t);
            }
        }
    }
}
