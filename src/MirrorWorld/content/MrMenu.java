package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.Angles;
import arc.math.Mathf;
import arc.math.Mat;
import arc.scene.Group;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.style.Drawable;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.WidgetGroup;
import arc.struct.FloatSeq;
import arc.struct.Seq;
import arc.util.Log;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.Vars;
import mindustry.game.EventType.ResizeEvent;
import mindustry.gen.Icon;
import mindustry.graphics.MenuRenderer;
import mindustry.ui.fragments.MenuFragment;
import mindustry.ui.fragments.MenuFragment.MenuButton;

import java.lang.reflect.Field;

import static mindustry.Vars.*;

/**
 * 镜界主界面重构：
 *   1. MrMenu 背景渲染器：几何深色 + 45° 斜线的星空/星环场景，
 *      通过反射替换 MenuFragment 内部的原版 MenuRenderer；
 *   2. 桌面端菜单按钮整体重建（功能与原版一致 + 新增“镜界导览”）；
 *   3. 全屏 45° 几何装饰层（四角切角括号、斜线组、菱形光标）。
 *
 * 保持原版基本交互与布局习惯，仅替换视觉层。
 */
public class MrMenu extends MenuRenderer {

    public static final Color accent = Color.valueOf("9fd8ff");
    public static final Color accentPale = Color.valueOf("cfe8ff");
    public static final Color amber = Color.valueOf("ffb35c");
    private static final Color bg = Color.valueOf("060a12");
    private static final Color planetFill = Color.valueOf("0c1420");

    private float time = 0f;
    private final Mat proj = new Mat();
    private final FloatSeq pts = new FloatSeq();

    public MrMenu(){
        super();
    }

    /* ============================================================
     *  背景：几何深色 45° 场景
     * ============================================================ */

    @Override
    public void render(){
        time += Time.delta;
        float w = Core.graphics.getWidth(), h = Core.graphics.getHeight(), s = Scl.scl(1f);
        if(w <= 0 || h <= 0) return;

        proj.set(Draw.proj());
        Draw.flush();
        Draw.proj().setOrtho(0, 0, w, h);

        Core.graphics.clear(bg);

        /* 1. 深空渐变底色 */
        Draw.color(Tmp.c1.set(bg).lerp(Color.black, 0.6f));
        Fill.crect(0, 0, w, h);
        Fill.light(w * 0.62f, h * 0.52f, 40, Math.max(w, h) * 0.55f, Tmp.c1.set(accent).a(0.05f), Color.clear);

        /* 2. 三层视差星域（45° 漂移，全部为 0°/45° 方块与菱形） */
        for(int l = 0; l < 3; l++){
            float gap = 120f + l * 80f;
            float speed = (3f + l * 4f) * s;
            float alpha = 0.10f + l * 0.06f;
            float off = (time * speed) % gap;
            int nx = (int)(w / gap) + 2, ny = (int)(h / gap) + 2;

            for(int gx = -1; gx < nx; gx++){
                for(int gy = -1; gy < ny; gy++){
                    int seed = Mathf.randomSeed(Pack2(gx, gy, l), 0, 1000);
                    if(seed % 7 == 0) continue;
                    float x = gx * gap + off, y = gy * gap + off;
                    float size = (1.4f + (seed % 5) * 0.7f) * s;
                    float tw = 0.55f + 0.45f * Mathf.absin(time + seed * 1.7f, 3.5f, 1f);
                    Color sc = seed % 17 == 3 ? amber : (seed % 11 == 0 ? accentPale : Color.white);
                    Draw.color(sc, alpha * tw);
                    if(seed % 3 == 0){
                        Fill.square(x, y, size * 1.6f, 45f);
                    }else{
                        Fill.square(x, y, size, 0f);
                    }
                }
            }
        }

        /* 3. 45° 斜向扫光 */
        float span = w + h + 500f * s;
        float sweep = ((time * 34f * s) % span) - 250f * s;
        Draw.color(accent, 0.035f);
        Fill.quad(sweep, 0f, sweep + h, h, sweep + h + 110f * s, h, sweep + 110f * s, 0f);

        /* 4. 极淡的 45° 全屏网格 */
        float gap2 = 110f * s;
        Lines.stroke(1f * s);
        Draw.color(accent, 0.030f);
        for(float x = -h; x < w + h; x += gap2){
            Lines.line(x, 0f, x + h, h);
        }
        Draw.color(accent, 0.018f);
        for(float x = -h; x < w + h; x += gap2){
            Lines.line(x, h, x + h, 0f);
        }

        /* 5. 镜界行星 + 人造星环（45° 倾斜椭圆，双面遮挡） */
        drawRingedPlanet(w, h, s);

        Draw.flush();
        Draw.proj(proj);
        Draw.color();
    }

    /** 行星本体 + 双半环（远半环画在行星后面，近半环画在前面）。 */
    private void drawRingedPlanet(float w, float h, float s){
        boolean portrait = Core.graphics.isPortrait();
        float px = portrait ? w * 0.5f : w * 0.72f;
        float py = portrait ? h * 0.78f : h * 0.55f;
        float pr = Math.min(w, h) * (portrait ? 0.16f : 0.19f);
        float rx = pr * 1.55f, ry = pr * 0.42f, rot = -22f;

        float cosR = Mathf.cosDeg(rot), sinR = Mathf.sinDeg(rot);

        //远半环（局部 sin < 0 的上半段，先画，被行星遮挡）
        Draw.color(accent, 0.35f);
        ringBand(px, py, rx, ry, cosR, sinR, s, true);

        //行星本体：暗色圆盘 + 边缘光
        Fill.light(px, py, 36, pr * 1.7f, Tmp.c1.set(accent).a(0.10f), Color.clear);
        Draw.color(Tmp.c1.set(planetFill).a(0.96f));
        Fill.circle(px, py, pr);
        Draw.color(accent, 0.65f);
        Lines.stroke(2f * s);
        Lines.circle(px, py, pr);
        //内部 45° 高光弧
        Draw.color(accentPale, 0.22f);
        Lines.stroke(1.2f * s);
        Lines.arc(px, py, pr * 0.82f, rot + 120f, 70f);

        //近半环（前景）
        Draw.color(accent, 0.75f);
        ringBand(px, py, rx, ry, cosR, sinR, s, false);
    }

    /** 星环带：分段面板感的椭圆环。far=true 画远半环。 */
    private void ringBand(float px, float py, float rx, float ry, float cosR, float sinR, float s, boolean far){
        int segs = 60;
        float inner = 0.72f, outer = 1.0f;
        Lines.stroke(1f * s);

        for(int i = 0; i < segs; i++){
            float a0 = i / (float)segs * 360f, a1 = (i + 1) / (float)segs * 360f;
            boolean upper = Mathf.sinDeg((a0 + a1) / 2f) < 0f;
            if(upper != far) continue;

            int seed = Mathf.randomSeed(Pack2(i, 7, 3), 0, 1000);
            if(seed % 9 == 0) continue; //人造环的空缺段

            float band = 0.35f + 0.4f * ((seed % 5) / 5f);
            // 星战式琥珀色面板段穿插在冰蓝环带中
            Draw.color(seed % 13 == 5 ? amber : accent, band * (far ? 0.35f : 0.8f));

            float ix0 = Mathf.cosDeg(a0) * rx * inner, iy0 = Mathf.sinDeg(a0) * ry * inner;
            float ix1 = Mathf.cosDeg(a1) * rx * inner, iy1 = Mathf.sinDeg(a1) * ry * inner;
            float ox0 = Mathf.cosDeg(a0) * rx * outer, oy0 = Mathf.sinDeg(a0) * ry * outer;
            float ox1 = Mathf.cosDeg(a1) * rx * outer, oy1 = Mathf.sinDeg(a1) * ry * outer;

            float x1 = px + ix0 * cosR - iy0 * sinR, y1 = py + ix0 * sinR + iy0 * cosR;
            float x2 = px + ix1 * cosR - iy1 * sinR, y2 = py + ix1 * sinR + iy1 * cosR;
            float x3 = px + ox1 * cosR - oy1 * sinR, y3 = py + ox1 * sinR + oy1 * cosR;
            float x4 = px + ox0 * cosR - oy0 * sinR, y4 = py + ox0 * sinR + oy0 * cosR;

            Fill.quad(x1, y1, x2, y2, x3, y3, x4, y4);
        }

        //环的边缘细线
        Draw.color(accentPale, far ? 0.18f : 0.45f);
        pts.clear();
        float rad = far ? rx * inner : rx * outer;
        float radY = far ? ry * inner : ry * outer;
        for(int i = 0; i <= 64; i++){
            float a = i / 64f * 360f;
            float ex = Mathf.cosDeg(a) * rad, ey = Mathf.sinDeg(a) * radY;
            pts.add(px + ex * cosR - ey * sinR, py + ex * sinR + ey * cosR);
        }
        Lines.polyline(pts, false);
    }

    private static int Pack2(int a, int b, int c){
        return (a * 73856093) ^ (b * 19349663) ^ (c * 83492791);
    }

    /* ============================================================
     *  安装：反射替换背景渲染器 + 桌面按钮重建 + 装饰层
     * ============================================================ */

    public static void install(){
        try{
            MenuFragment frag = Vars.ui.menufrag;
            Field rf = MenuFragment.class.getDeclaredField("renderer");
            rf.setAccessible(true);
            Object old = rf.get(frag);
            rf.set(frag, new MrMenu());
            if(old instanceof arc.util.Disposable){
                try{
                    ((arc.util.Disposable)old).dispose();
                }catch(Throwable ignored){
                }
            }
            Log.info("[MirrorWorld] menu background replaced");
        }catch(Throwable t){
            Log.err("[MirrorWorld] menu background replacement failed: " + t);
        }

        if(!Vars.mobile){
            try{
                Vars.ui.menufrag.desktopButtons = buildDesktopButtons();
                Events.fire(new ResizeEvent());
                Log.info("[MirrorWorld] desktop menu buttons rebuilt");
            }catch(Throwable t){
                Log.err("[MirrorWorld] desktop menu rebuild failed: " + t);
            }
        }
    }

    /** 菜单装饰层：加入 menuGroup 顶层，仅主菜单可见。 */
    public static void installDeco(){
        try{
            Group deco = new WidgetGroup();
            deco.setFillParent(true);
            deco.touchable = Touchable.disabled;
            deco.visible(() -> state.isMenu() && !ui.editor.isShown());
            deco.fill((x, y, w, h) -> drawDeco(w, h, Scl.scl(1f)));
            ui.menuGroup.addChild(deco);
            Log.info("[MirrorWorld] menu decoration layer installed");
        }catch(Throwable t){
            Log.err("[MirrorWorld] menu decoration install failed: " + t);
        }
    }

    private static void drawDeco(float w, float h, float s){
        float m = 22f * s, len = 58f * s, cut = len * 0.35f;
        Lines.stroke(2f * s);
        Draw.color(accent, 0.55f);
        //右上角与右下角括号（避开左侧按钮面板）
        corner(w - m, h - m, len, cut, -1, -1);
        corner(w - m, m, len, cut, -1, 1);
        //右下斜线组
        Draw.color(accent, 0.30f);
        Lines.stroke(1.4f * s);
        float bx = w - m - len - 40f * s, by = m + 4f * s;
        for(int i = 0; i < 3; i++){
            Lines.line(bx + i * 16f * s, by, bx + i * 16f * s + 44f * s, by + 44f * s);
        }
        Draw.color(accentPale, 0.8f);
        Fill.square(bx + 8f * s, by + 2f * s, 4.5f * s, 45f);
    }

    private static void corner(float ox, float oy, float len, float cut, int sx, int sy){
        Lines.beginLine();
        Lines.linePoint(ox, oy + sy * len);
        Lines.linePoint(ox, oy + sy * cut);
        Lines.linePoint(ox + sx * cut, oy);
        Lines.linePoint(ox + sx * len, oy);
        Lines.endLine();
    }

    /* ============================================================
     *  桌面菜单按钮：与原版一致 + 镜界导览
     * ============================================================ */

    private static void guarded(Runnable r){
        if(!mods.hasContentErrors()){
            r.run();
        }else{
            ui.showInfo("@mod.noerrorplay");
        }
    }

    private static Seq<MenuButton> buildDesktopButtons(){
        String mwTitle = Core.bundle.get("mirror-world.menu.button", "Mirror World");

        Seq<MenuButton> list = new Seq<>();
        list.add(new MenuButton("@play", Icon.play, () -> {}, new MenuButton[]{
                new MenuButton("@campaign", Icon.play, () -> guarded(() -> ui.planet.show())),
                new MenuButton("@joingame", Icon.add, () -> guarded(() -> ui.join.show())),
                new MenuButton("@customgame", Icon.terrain, () -> guarded(() -> ui.custom.show())),
                new MenuButton("@loadgame", Icon.download, () -> guarded(() -> ui.load.show()))
        }));
        list.add(new MenuButton("@database.button", Icon.menu, () -> {}, new MenuButton[]{
                new MenuButton("@schematics", Icon.paste, () -> ui.schematics.show()),
                new MenuButton("@database", Icon.book, () -> ui.database.show()),
                new MenuButton("@about.button", Icon.info, () -> ui.about.show())
        }));
        list.add(new MenuButton("@editor", Icon.terrain, () -> guarded(() -> ui.maps.show())));
        if(steam){
            list.add(new MenuButton("@workshop", Icon.steam, () -> platform.openWorkshop()));
        }
        list.add(new MenuButton("@mods", Icon.book, () -> ui.mods.show()));
        list.add(new MenuButton("@settings", Icon.settings, () -> ui.settings.show()));
        list.add(new MenuButton(mwTitle, Icon.star, () -> MirrorWorld.openIntro()));
        list.add(new MenuButton("@quit", Icon.exit, Core.app::exit));
        return list;
    }
}
