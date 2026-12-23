package MirrorWorld;

import arc.Core;
import arc.graphics.Pixmap;
import arc.graphics.Texture.TextureFilter;
import arc.graphics.g2d.Draw;
import arc.graphics.gl.FrameBuffer;
import arc.scene.ui.layout.Scl;
import arc.util.Log;
import arc.util.Time;
import mindustry.graphics.LoadRenderer;
import mindustry.graphics.Shaders;

/**
 * 镜界启动加载画面：
 * 完整沿用原版 LoadRenderer 的绘制与配色（菱形网格、进度条、文字等），
 * 仅在屏幕正中央叠加一个放大版的主界面 A 星（安通提克）矢量图。
 *
 * 每帧把原版画面先画进离屏帧缓冲，再输出到屏幕并绘制 A 星：
 * 这样加载结束 dispose() 时，缓冲里正好留下“不含 A 星的原版加载画面”，
 * 交给 {@link MrTransition} 做整屏淡出与 A 星曲速落位。
 */
public class MrBoot extends LoadRenderer {

    /** 加载页 A 星相对屏幕短边的尺寸（主界面星体为 0.19，这里放大到约 1.5 倍） */
    public static final float STAR_SCALE = 0.285f;

    private FrameBuffer frame;
    private float spin = 0f;
    private boolean disposed;
    private boolean failed;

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
                frame = new FrameBuffer(Pixmap.Format.rgba8888, w, h, true, true);
                frame.getTexture().setFilter(TextureFilter.linear);
            }

            spin += Time.delta / Time.toSeconds * 6f;

            // 原版加载画面先渲染到离屏缓冲（保留原版全部配色与版式）
            frame.begin();
            super.draw();
            frame.end();

            // 输出到屏幕
            Draw.flush();
            frame.blit(Shaders.screenspace);
            Draw.flush();

            // 正中央叠加放大版 A 星矢量图
            Draw.reset();
            Draw.proj().setOrtho(0, 0, w, h);
            float s = Scl.scl(1f);
            MrMenu.drawAntichthon(w / 2f, h / 2f, Math.min(w, h) * STAR_SCALE, s, spin, 1f);
            Draw.flush();
        }catch(Throwable t){
            try{
                FrameBuffer.unbind();
            }catch(Throwable ignored){
            }
            failed = true;
            Log.err("[MirrorWorld] loading overlay failed, fallback to vanilla: " + t);
            try{
                frame.dispose();
            }catch(Throwable ignored){
            }
            frame = null;
            super.draw();
        }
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
        super.dispose();
    }
}
