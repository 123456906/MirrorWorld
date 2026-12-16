package MirrorWorld;

import arc.graphics.Color;
import arc.scene.style.Drawable;
import arc.util.Log;
import mindustry.graphics.Pal;
import mindustry.ui.Styles;

/**
 * 镜界 UI 主题：
 *   - 不再在启动时程序化生成任何贴图（已移除 Pixmap 切角九宫格），
 *     直接复用原版图集样式（Styles.black6 / black3 / flatDown），零额外显存、安卓安全；
 *   - 把全局强调色改为暖色（ffd37f），配合暖灰低饱和的整体风格。
 */
public final class MrUI {

    /** 暖色强调 */
    public static final Color mirrorAccent = Color.valueOf("ffd37f");
    /** 面板填充色（中性灰，饱和度 0） */
    public static final Color glassFill = Color.valueOf("242424");
    /** 面板亮层填充色 */
    public static final Color glassFillOver = Color.valueOf("2f2f2f");
    /** 边框白 */
    public static final Color frameWhite = Color.valueOf("f2f2f2");
    /** 竖边黑 */
    public static final Color edgeBlack = Color.valueOf("000000");

    public static Drawable panelGlass;
    public static Drawable panelGlassDim;
    public static Drawable btnGlass;
    public static Drawable btnGlassOver;
    public static Drawable btnGlassDown;

    private static boolean inited;

    private MrUI(){
    }

    public static void init(){
        if(inited) return;
        inited = true;

        // 直接使用原版图集样式，启动时不再生成任何运行时贴图
        panelGlass = Styles.black6;
        panelGlassDim = Styles.black3;
        btnGlass = Styles.black6;
        btnGlassOver = Styles.black3;
        btnGlassDown = Styles.flatDown;

        applyTheme();
    }

    /** 只保留全局强调色调整，样式全部沿用原版。 */
    private static void applyTheme(){
        try {
            Pal.accent.set(mirrorAccent);
        }catch(Throwable t){
            Log.err("[MirrorWorld] accent theme failed: " + t);
        }
    }
}
