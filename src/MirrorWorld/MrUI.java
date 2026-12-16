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
 *   - 运行时生成「八角切角」九宫格贴图（白色外框 + 45° 斜切四角 + 深炭灰面板），
 *     桌面与安卓均安全（ClientLoadEvent 位于 GL 线程，Pixmap/CPU 侧生成）；
 *   - 将全局 Styles 的黑底面板替换为切角面板，按钮替换为切角按钮，
 *     并把全局强调色改为镜潮淡黄，让整个游戏 UI 统一风格；
 *   - 全部带异常保护，生成失败时自动回退原版样式。
 */
public final class MrUI {

    /** 镜潮强调色（暖色） */
    public static final Color mirrorAccent = Color.valueOf("ffd37f");
    /** 面板填充色（中性灰，饱和度 0） */
    public static final Color glassFill = Color.valueOf("242424");
    /** 面板亮层填充色 */
    public static final Color glassFillOver = Color.valueOf("2f2f2f");
    /** 边框白 */
    public static final Color frameWhite = Color.valueOf("f2f2f2");
    /** 左右两条竖边的黑色 */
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

        boolean ok = false;
        try {
            // 面板：白色外框 + 45° 切角 + 中性灰内芯（不透明度整体提高）
            panelGlass = octPanel(glassFill.cpy().a(0.97f), frameWhite.cpy().a(0.92f),
                    192, 96, 22, 28, 20);
            panelGlassDim = octPanel(glassFill.cpy().a(0.88f), frameWhite.cpy().a(0.55f),
                    192, 96, 22, 28, 20);
            // 按钮三态：默认白边 / 悬停黄边亮面 / 按下黄边深面（底图灰色、不透明度提高）
            btnGlass = octPanel(Color.valueOf("2b2b2b").cpy().a(0.98f), frameWhite.cpy().a(0.92f),
                    96, 72, 18, 24, 20);
            btnGlassOver = octPanel(glassFillOver.cpy().a(0.98f), mirrorAccent.cpy().a(0.98f),
                    96, 72, 18, 24, 20);
            btnGlassDown = octPanel(Color.valueOf("161616").cpy().a(0.99f), mirrorAccent.cpy(),
                    96, 72, 18, 24, 20);
            ok = true;
        }catch(Throwable t){
            Log.err("[MirrorWorld] cut-corner texture generation failed, falling back to vanilla styles", t);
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

    /** 把全局样式替换为切角风格。全部 try/catch，失败不影响游戏启动。 */
    private static void applyTheme(){
        // 全局强调色：淡黄
        try {
            Pal.accent.set(mirrorAccent);
        }catch(Throwable t){
            Log.err("[MirrorWorld] accent theme failed: " + t);
        }

        // 全局面板底：切角化（对话框、tooltip、HUD 面板等所有引用处生效）
        if(ok()){
            try {
                Styles.black6 = panelGlass;
                Styles.black5 = panelGlassDim;
                Styles.black3 = panelGlassDim;
            }catch(Throwable t){
                Log.err("[MirrorWorld] panel theme failed: " + t);
            }
        }

        // 全局默认按钮：切角化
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
     * 生成八角切角面板贴图并包装为九宫格。
     * 形状：矩形四角各切一个 45° 斜角（八角形轮廓），
     * 白色外框包住深色内芯，切角处完全透明；
     * 左右两条竖直边使用独立颜色（黑色）。
     *
     * @param W, H    贴图像素尺寸
     * @param cut     四角 45° 切角的直角边长（像素）
     * @param padX/padY 九宫格左右 / 上下 pad，须 ≥ cut 以保证切角不被拉伸
     */
    private static Drawable octPanel(Color fill, Color border, int W, int H, int cut, int padX, int padY){
        // 边框宽度：原始 3px 的 2.5 倍
        float borderW = 7.5f;
        float hx = W / 2f - 0.5f;
        float hy = H / 2f - 0.5f;
        float k = cut;
        // 45° 切角约束的边界值：|px|+|py| <= hx+hy-k，换算成近似欧氏距离需乘 √2/2
        float cLim = hx + hy - k;

        Pixmap pm = new Pixmap(W, H);
        ByteBuffer buf = pm.pixels;
        int borderRgba = border.rgba8888();
        int sideRgba = edgeBlack.rgba8888();
        int fillRgba = fill.rgba8888();

        for(int y = 0; y < H; y++){
            for(int x = 0; x < W; x++){
                float ax = Math.abs(x - W / 2f + 0.5f);
                float ay = Math.abs(y - H / 2f + 0.5f);

                float dX = ax - hx;
                float dY = ay - hy;
                float dC = (ax + ay - cLim) * 0.70710678f;
                float d = Math.max(dX, Math.max(dY, dC));

                if(d >= 1f) continue; // 切角外完全透明

                // 左右竖直边区域：|y-中心| <= hy-k（斜切角起点以下），其余边（上下边+斜角）用白色
                boolean sideEdge = ay <= hy - k + 0.5f;
                Color bc = sideEdge ? edgeBlack : border;

                int rgba8888;
                if(d < -borderW){
                    rgba8888 = fillRgba;
                }else if(d < 0f){
                    rgba8888 = bc.rgba8888();
                }else{
                    rgba8888 = bc.cpy().a(bc.a * (1f - d)).rgba8888();
                }

                if(rgba8888 != 0){
                    // rgba8888() 返回 0xAARRGGBB；缓冲区按 R,G,B,A 逐字节存储
                    int idx = (y * W + x) * 4;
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

        NinePatchDrawable d = new NinePatchDrawable(
                new NinePatch(new TextureRegion(tex), padX, padX, padY, padY));
        d.setMinWidth(0f);
        d.setMinHeight(0f);
        return d;
    }
}
