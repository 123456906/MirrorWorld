package MirrorWorld;

import arc.util.Log;
import mindustry.Vars;

/**
 * 图形设置入口。所有选项注册在 设置 → 图形 里：
 *  - 「画面风格」滑块 0-3：简约/经典/灵动视效/光线追踪
 *  - 「3D引擎」开关（Relief3D 整屏接管，F9 游戏内切换 / Alt+鼠标 旋转视角，
 *    手机端双指旋转/倾斜；详见 设置 → Relief 3D 分类）
 */
final class MrGraphicsUI {

    private MrGraphicsUI(){
    }

    static void init(){
        try{
            var g = Vars.ui.settings.graphics;

            // 画质档位：滑块 0..3，带档位名后缀；松手即生效，无需重启
            g.sliderPref("mirrorworld-quality", modeIndex(GraphicsQuality.mode()), 0, 3, 1, v -> {
                GraphicsQuality.Mode m = modeFor(v);
                if(m != GraphicsQuality.mode()) GraphicsQuality.setMode(m);
                return m.title();
            });

            // 真3D引擎（Relief3D 整屏接管）：默认开，GPU 不支持自动留在 2D
            g.checkPref(Mr3DEngine.SETTING_3D, Mr3DEngine.enabled(), Mr3DEngine::setEnabled);

            Log.info("[MirrorWorld] graphics UI ready");
        }catch(Throwable t){
            Log.err("[MirrorWorld] graphics UI failed: " + t);
        }
    }

    private static int modeIndex(GraphicsQuality.Mode m){
        return switch(m){
            case simple -> 0;
            case fancy -> 1;
            case vibrant -> 2;
            case raytraced -> 3;
        };
    }

    private static GraphicsQuality.Mode modeFor(int i){
        return switch(Math.max(0, Math.min(3, i))){
            case 0 -> GraphicsQuality.Mode.simple;
            case 2 -> GraphicsQuality.Mode.vibrant;
            case 3 -> GraphicsQuality.Mode.raytraced;
            default -> GraphicsQuality.Mode.fancy;
        };
    }
}
