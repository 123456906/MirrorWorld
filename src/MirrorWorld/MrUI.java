package MirrorWorld;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.NinePatch;
import arc.graphics.g2d.TextureRegion;
import arc.scene.style.Drawable;
import arc.scene.style.NinePatchDrawable;
import arc.util.Log;
import mindustry.Vars;
import mindustry.graphics.Pal;
import mindustry.ui.Styles;

/**
 * 镜界 UI 主题：
 *   - 八角 45° 切角边框（白色外框 + 黑色左右竖边 + 深灰内芯）；
 *     主界面按钮 5px 边框，其余 UI 面板 3px 边框；
 *     原版自带样式（Styles.*）不做任何改动；
 *   - 全局强调色为暖色（ffd37f）。
 */
public final class MrUI {

    /** 暖色强调 */
    public static final Color mirrorAccent = Color.valueOf("ffd37f");
    /** 面板填充色（深灰，饱和度 0） */
    public static final Color glassFill = Color.valueOf("141414");
    /** 面板亮层填充色 */
    public static final Color glassFillOver = Color.valueOf("1f1f1f");
    /** 边框白 */
    public static final Color frameWhite = Color.valueOf("f2f2f2");
    /** 竖边黑 */
    public static final Color edgeBlack = Color.valueOf("000000");

    /** 主界面按钮（粗边框，原样恢复） */
    public static Drawable btnGlass;
    public static Drawable btnGlassOver;
    public static Drawable btnGlassDown;
    /** 其它 UI 面板（细边框） */
    public static Drawable panelGlass;
    public static Drawable panelGlassDim;
    /** 世界处理器对话框面板（更低不透明度） */
    public static Drawable dialogGlass;

    /** 主界面边框厚度（像素） */
    private static final int MAIN_BORDER = 5;
    /** 其余 UI 边框厚度（像素） */
    private static final int SUB_BORDER = 3;

    private static boolean inited;

    private MrUI(){
    }

    /** 读取本地化文本；缺失时回退到默认值，避免界面硬编码单一语言。 */
    public static String tr(String key, String def){
        try{
            if(Core.bundle != null && Core.bundle.has(key)) return Core.bundle.get(key);
        }catch(Throwable ignored){
        }
        return def;
    }

    /** 读取带参数的本地化文本；缺失时回退到默认值。 */
    public static String tr(String key, String def, Object... args){
        try{
            if(Core.bundle != null && Core.bundle.has(key)) return Core.bundle.format(key, args);
        }catch(Throwable ignored){
        }
        return def;
    }

    public static void init(){
        if(inited) return;
        inited = true;

        if(Vars.headless){
            panelGlass = Styles.black6;
            panelGlassDim = Styles.black3;
            dialogGlass = Styles.black6;
            btnGlass = Styles.black6;
            btnGlassOver = Styles.black3;
            btnGlassDown = Styles.flatDown;
            return;
        }

        try{
            // 主界面按钮：粗边框；底图层亮度略高、不透明度 50%
            btnGlass = octPanel(Color.valueOf("2e2e2e").a(0.5f), frameWhite, MAIN_BORDER, 18);
            btnGlassOver = octPanel(Color.valueOf("3c3c3c").a(0.5f), mirrorAccent, MAIN_BORDER, 18);
            btnGlassDown = octPanel(Color.valueOf("1e1e1e").a(0.5f), mirrorAccent, MAIN_BORDER, 18);
            // 其余 UI 面板：细边框
            panelGlass = octPanel(glassFill, frameWhite, SUB_BORDER, 20);
            panelGlassDim = octPanel(Color.valueOf("0f0f0f"), Color.valueOf("8c8c8c"), SUB_BORDER, 20);
            // 对话框底图层：降低不透明度
            dialogGlass = octPanel(Color.valueOf("141414").a(0.55f), frameWhite, SUB_BORDER, 20);
        }catch(Throwable t){
            Log.err("[MirrorWorld] oct border init failed, fallback to vanilla styles: " + t);
            panelGlass = Styles.black6;
            panelGlassDim = Styles.black3;
            dialogGlass = Styles.black6;
            btnGlass = Styles.black6;
            btnGlassOver = Styles.black3;
            btnGlassDown = Styles.flatDown;
        }

        applyTheme();
    }

    /** 只调整全局强调色，原版样式保持原样。 */
    private static void applyTheme(){
        try {
            Pal.accent.set(mirrorAccent);
        }catch(Throwable t){
            Log.err("[MirrorWorld] accent theme failed: " + t);
        }
    }

    /**
     * 生成八角切角九宫格：45° 切角、白色外框、纯色内芯。
     * 九宫格中心可拉伸，四角保持切角形状。
     */
    private static Drawable octPanel(Color fill, Color border, int borderWidth, int chamfer){
        int pad = 2; // 留出透明外边，避免线性采样串色
        int size = chamfer * 2 + pad * 2 + 8;
        Pixmap p = new Pixmap(size, size);
        p.fill(Color.rgba8888(0f, 0f, 0f, 0f));

        int fillColor = Color.rgba8888(fill.r, fill.g, fill.b, fill.a);
        int borderColor = Color.rgba8888(border.r, border.g, border.b, border.a);
        int edgeColor = Color.rgba8888(edgeBlack.r, edgeBlack.g, edgeBlack.b, edgeBlack.a);
        int innerChamfer = Math.max(1, chamfer - borderWidth);
        int verticalTop = pad + chamfer, verticalBottom = size - 1 - pad - chamfer;

        for(int y = 0; y < size; y++){
            for(int x = 0; x < size; x++){
                if(!inOct(x, y, size, pad, chamfer)) continue;
                if(inOct(x, y, size, pad + borderWidth, innerChamfer)){
                    p.set(x, y, fillColor);
                }else{
                    // 左右两条竖边用黑色，其余描边（上下边与四角斜边）保持指定颜色
                    boolean vertical = (x < pad + borderWidth || x > size - 1 - pad - borderWidth)
                            && y >= verticalTop && y <= verticalBottom;
                    p.set(x, y, vertical ? edgeColor : borderColor);
                }
            }
        }

        Texture tex = new Texture(p);
        p.dispose();

        int split = pad + chamfer + 2;
        TextureRegion region = new TextureRegion(tex);
        return new NinePatchDrawable(new NinePatch(region, split, split, split, split));
    }

    /** 判断 (x,y) 是否落在带 45° 切角的八边形内。 */
    private static boolean inOct(int x, int y, int size, int margin, int chamfer){
        int x0 = margin, y0 = margin, x1 = size - 1 - margin, y1 = size - 1 - margin;
        if(x < x0 || x > x1 || y < y0 || y > y1) return false;
        if((x - x0) + (y - y0) < chamfer) return false;
        if((x1 - x) + (y - y0) < chamfer) return false;
        if((x - x0) + (y1 - y) < chamfer) return false;
        if((x1 - x) + (y1 - y) < chamfer) return false;
        return true;
    }
}
