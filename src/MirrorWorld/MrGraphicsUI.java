package MirrorWorld;

import arc.Core;
import arc.scene.ui.TextButton;
import arc.util.Log;
import mindustry.Vars;
import mindustry.graphics.Pal;
import mindustry.ui.Styles;

/**
 * 阶段2 UI：设置 → 图形 里加入四档画质切换。
 * 选中即生效（运行时切换），并显示光追降级提示。
 */
final class MrGraphicsUI {

    private MrGraphicsUI(){
    }

    static void init(){
        try{
            // 直接构建: 依次按钮式单选（Mindustry settings 没有原生 radio，用 4 个 boolean pref 行等价实现）
            for(GraphicsQuality.Mode m : GraphicsQuality.Mode.values()){
                Vars.ui.settings.graphics.checkPref(m.title(), GraphicsQuality.mode() == m, v -> {
                    if(v) GraphicsQuality.setMode(m);
                });
            }
            Log.info("[MirrorWorld] graphics UI ready");
        }catch(Throwable t){
            Log.err("[MirrorWorld] graphics UI failed: " + t);
        }
    }
}
