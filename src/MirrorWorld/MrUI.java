package MirrorWorld;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.Texture.TextureFilter;
import arc.graphics.g2d.NinePatch;
import arc.graphics.g2d.TextureRegion;
import arc.scene.style.Drawable;
import arc.scene.style.NinePatchDrawable;
import arc.util.Log;
import mindustry.graphics.Pal;
import mindustry.ui.Styles;

import java.nio.ByteBuffer;

/**
 * 镜潮 UI 主题：
 *   - 运行时生成“玻璃圆角”九宫格贴图（半透明深色填充 + 冰蓝描边），
 *     桌面与安卓均安全（ClientLoadEvent 位于 GL 线程，Pixmap/CPU 侧生成）；
 *   - 将全局 Styles 的黑底面板替换为玻璃面板，按钮替换为玻璃按钮，
 *     并把全局强调色改为镜潮冰蓝，让整个游戏 UI 统一换成科幻风格；
 *   - 全部带异常保护，生成失败时自动回退原版样式。
 */
public final class MrUI {

    /** 镜潮强调色 */
    public static final Color mirrorAccent = Color.valueOf("ffd37f");
    /** 玻璃面板填充色 */
    public static final Color glassFill = Color.valueOf("0d1117");
    /** 玻璃面板亮层填充色 */
    public static final Color glassFillOver = Color.valueOf("1a2230");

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

        boolean ok = false;
        try {
            panelGlass = rounded(glassFill.cpy().a(0.86f), mirrorAccent.cpy().a(0.72f), 12);
            panelGlassDim = rounded(glassFill.cpy().a(0.62f), mirrorAccent.cpy().a(0.38f), 12);
            btnGlass = rounded(Color.valueOf("161d2a").cpy().a(0.88f), mirrorAccent.cpy().a(0.45f), 10);
            btnGlassOver = rounded(glassFillOver.cpy().a(0.9f), mirrorAccent.cpy().a(0.8f), 10);
            btnGlassDown = rounded(Color.valueOf("070a10").cpy().a(0.92f), Color.white.cpy().a(0.75f), 10);
            ok = true;
        }catch(Throwable t){
            Log.err("[MirrorWorld] glass texture generation failed, falling back to vanilla styles", t);
        }

        if(!ok){
            panelGlass = Styles.black6;
            panelGlassDim = Styles.black3;
            btnGlass = Styles.black6;
            btnGlassOver = Styles.black3;
            btnGlassDown = Styles.flatDown;
        }

        applyTheme();
    }

    /** 把全局样式替换为玻璃风格。全部 try/catch，失败不影响游戏启动。 */
    private static void applyTheme(){
        // 全局强调色：冰蓝
        try {
            Pal.accent.set(mirrorAccent);
        }catch(Throwable t){
            Log.err("[MirrorWorld] accent theme failed: " + t);
        }

        // 全局面板底：玻璃化（对话框、tooltip、HUD 面板等所有引用处生效）
        if(ok()){
            try {
                Styles.black6 = panelGlass;
                Styles.black5 = panelGlassDim;
                Styles.black3 = panelGlassDim;
            }catch(Throwable t){
                Log.err("[MirrorWorld] panel theme failed: " + t);
            }
        }

        // 全局默认按钮：玻璃化
        if(ok()){
            try {
                Styles.defaultt.up = btnGlass;
                Styles.defaultt.over = btnGlassOver;
                Styles.defaultt.down = btnGlassDown;
                Styles.defaultt.checked = btnGlassDown;
            }catch(Throwable t){
                Log.err("[MirrorWorld] button theme failed: " + t);
            }
        }
    }

    private static boolean ok(){
        return panelGlass != null && !(panelGlass == Styles.black6);
    }

    /**
     * 生成一张带描边的 45° 斜切（六边形宝石轮廓）贴图并包装为九宫格。
     * 内部使用 SDF 逐像素着色：斜边严格 45° 且近乎贯通——
     * 左右竖边仅剩 1px（肉眼不可见），整体呈上下短边 + 左右长斜边的六边形。
     */
    private static Drawable rounded(Color fill, Color border, int radius){
        int size = 64;
        int borderW = 2;
        float half = size / 2f;
        float ih = half - 1f - borderW;
        // 切角近乎贯通：竖边 = ih - ch = 1px，视觉上完全去掉左右竖边
        float ch = ih - 1f;

        Pixmap pm = new Pixmap(size, size);
        ByteBuffer buf = pm.pixels;
        int borderRgba = border.rgba8888();
        int fillRgba = fill.rgba8888();

        for(int y = 0; y < size; y++){
            for(int x = 0; x < size; x++){
                float px = x - half + 0.5f;
                float py = y - half + 0.5f;

                // 六边形 SDF：上下直边 + 45° 贯通斜边（无左右竖边分量）
                float d1 = Math.abs(py) - ih;
                float d2 = (Math.abs(px) + Math.abs(py) - (2f * ih - ch)) * 0.70710678f;
                float d = Math.max(d1, d2);

                int rgba8888;
                if(d < -borderW){
                    rgba8888 = fillRgba;
                }else if(d < 0f){
                    rgba8888 = borderRgba;
                }else if(d < 1f){
                    rgba8888 = border.cpy().a(1f - d).rgba8888();
                }else{
                    rgba8888 = 0;
                }

                if(rgba8888 != 0){
                    // rgba8888() 返回 0xAARRGGBB；缓冲区按 R,G,B,A 逐字节存储
                    int idx = (y * size + x) * 4;
                    buf.put(idx, (byte)((rgba8888 >> 16) & 0xff));
                    buf.put(idx + 1, (byte)((rgba8888 >> 8) & 0xff));
                    buf.put(idx + 2, (byte)(rgba8888 & 0xff));
                    buf.put(idx + 3, (byte)((rgba8888 >> 24) & 0xff));
                }
            }
        }

        Texture tex = new Texture(pm);
        tex.setFilter(TextureFilter.linear, TextureFilter.linear);
        pm.dispose();

        // 左右 pad 覆盖贯通斜边区（x ∈ [1, 31]），中心保留 2px 可拉伸；
        // 上下 pad 仅覆盖直边框与抗锯齿。
        NinePatchDrawable d = new NinePatchDrawable(
                new NinePatch(new TextureRegion(tex), 31, 31, 6, 6));
        d.setMinWidth(0f);
        d.setMinHeight(0f);
        return d;
    }
}
