package MirrorWorld;

import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.graphics.gl.FrameBuffer;
import arc.math.Interp;
import arc.math.Mathf;
import arc.util.Time;
import mindustry.game.EventType.Trigger;
import mindustry.game.EventType.WorldLoadEvent;

/**
 * 加载页 → 主界面的丝滑过渡：
 * 1. 加载页快照整屏缓慢淡出，露出主界面；
 * 2. 主界面按钮从低处滑上来并慢慢显现；
 * 3. 加载页正中的放大版 A 星矢量图曲速平移并缩小，落到主界面 A 星的位置，
 *    期间隐藏主界面原本的 A 星，落位后无缝交回主界面渲染。
 */
public final class MrTransition {

    /** 过渡总时长（秒），刻意放慢，避免眨眼就结束 */
    public static final float DURATION = 2.4f;
    /** 按钮延迟出现与滑入时长（秒） */
    private static final float BUTTON_DELAY = 0.20f;
    private static final float BUTTON_SPAN = 1.18f;

    private static FrameBuffer snapshot;
    private static final TextureRegion snapshotRegion = new TextureRegion();
    private static boolean active, inited;
    private static float elapsed, loadSpin;

    private MrTransition(){
    }

    /** 注册更新与清理钩子（只执行一次）。 */
    public static void init(){
        if(inited) return;
        inited = true;
        Events.run(Trigger.update, MrTransition::update);
        Events.on(WorldLoadEvent.class, e -> finish());
    }

    /** 加载页面销毁时把最后一帧（不含 A 星）交给过渡层继续显示。 */
    static void begin(FrameBuffer frame, float spin){
        finish();
        if(frame == null) return;
        snapshot = frame;
        snapshotRegion.set(frame.getTexture());
        active = true;
        elapsed = 0f;
        loadSpin = spin;
    }

    private static void update(){
        if(!active) return;
        elapsed += Time.delta / Time.toSeconds;
        if(elapsed >= DURATION){
            finish();
        }
    }

    public static void finish(){
        active = false;
        elapsed = 0f;
        if(snapshot != null){
            try{
                snapshot.dispose();
            }catch(Throwable ignored){
            }
            snapshot = null;
        }
    }

    public static boolean active(){
        return active;
    }

    public static float progress(){
        return active ? Mathf.clamp(elapsed / DURATION, 0f, 1f) : 1f;
    }

    /** 主界面按钮 / 装饰的显现进度（0~1），延迟起步，缓出滑入。 */
    public static float appear(){
        if(!active) return 1f;
        float p = Mathf.clamp((progress() - BUTTON_DELAY) / BUTTON_SPAN, 0f, 1f);
        return Interp.pow3Out.apply(p);
    }

    /** 落位交回主界面渲染时，主界面 A 星从透明淡入的进度（0~1），避免层级切换跳变。 */
    public static float landAlpha(){
        if(!active) return 1f;
        float p = Mathf.clamp((progress() - 0.88f) / 0.10f, 0f, 1f);
        return Interp.smooth.apply(p);
    }

    /** 过渡层中“曲速平移 A 星”剩余的可见度（0~1），落位时与主界面 A 星交叉淡化。 */
    public static float flightAlpha(){
        if(!active) return 1f;
        return 1f - landAlpha();
    }

    /** 按钮文字 / 图标的不透明度（0~1），比滑入稍晚一些显现。 */
    public static float buttonAlpha(){
        if(!active) return 1f;
        float p = Mathf.clamp((progress() - 0.24f) / 1.06f, 0f, 1f);
        return Interp.smooth.apply(p);
    }

    /** 加载页快照的剩余不透明度（0~1）：平滑慢速淡出。 */
    public static float fadeAlpha(){
        if(!active) return 0f;
        return Mathf.clamp(1f - Interp.smooth.apply(progress()), 0f, 1f);
    }

    /** 在主界面最上层绘制加载页快照与曲速平移的 A 星矢量图。 */
    public static void drawOverlay(float w, float h, float s){
        if(!active || snapshot == null) return;
        try{
            float p = progress();

            // 1. 加载画面缓慢淡出
            float alpha = fadeAlpha();
            if(alpha > 0.002f){
                Draw.color(1f, 1f, 1f, alpha);
                Draw.rect(snapshotRegion, w / 2f, h / 2f, w, h);
                Draw.color();
            }

            // 2. A 星矢量图：从屏幕正中放大版，平滑缩小并平移到主界面 A 星位置
            float flight = flightAlpha();
            if(flight > 0.002f){
                float move = Interp.smooth2.apply(Mathf.clamp(p / 0.92f, 0f, 1f));
                float[] m = MrMenu.planetMetrics(w, h);
                // 起点与加载页 A 星完全一致（同一套布局计算）
                float[] start = MrBoot.starLayout(w, h, s);
                float cx = Mathf.lerp(start[0], m[0], move);
                float cy = Mathf.lerp(start[1], m[1], move);
                float cr = Mathf.lerp(start[2], m[2], move);

                // 取最短角度差，落位时与主界面星体自转无缝衔接
                float from = loadSpin;
                float diff = ((MrMenu.spin - from) % 360f + 540f) % 360f - 180f;
                float spin = Mathf.lerp(from, from + diff, move);

                MrMenu.drawAntichthon(cx, cy, cr, s, spin, flight);
            }
        }catch(Throwable ignored){
        }
    }
}
