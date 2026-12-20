package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.input.KeyCode;
import arc.math.Angles;
import arc.math.Mathf;
import arc.math.Mat;
import arc.scene.Group;
import arc.scene.Element;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import arc.scene.event.Touchable;
import arc.scene.style.Drawable;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.WidgetGroup;
import arc.struct.FloatSeq;
import arc.struct.IntSeq;
import arc.struct.Seq;
import arc.util.Align;
import arc.util.Log;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.Vars;
import mindustry.game.EventType.ResizeEvent;
import mindustry.gen.Icon;
import mindustry.graphics.MenuRenderer;
import mindustry.type.SectorPreset;
import mindustry.ui.Fonts;
import mindustry.ui.fragments.MenuFragment;
import mindustry.ui.fragments.MenuFragment.MenuButton;

import MirrorWorld.content.MirrorSystemPlanets;
import MirrorWorld.content.MrFx;

import java.lang.reflect.Field;

import static mindustry.Vars.*;

/**
 * 镜界主界面重构：
 *   1. MrMenu 背景渲染器：几何深色 + 45° 斜线的星空场景，
 *      可自转行星 + 倾斜 20° 的木星式立体星环；
 *   2. 行星可拖拽转动（鼠标 / 触屏），上面实时标记已占领的区块；
 *   3. 桌面端菜单按钮整体重建 + 全屏 45° 几何装饰层；
 *   4. UI 主题色：原版淡黄（ffd37f）。
 */
public class MrMenu extends MenuRenderer {

    public static final Color accent = Color.valueOf("ffd37f");
    public static final Color accentPale = Color.valueOf("ffe9c0");
    public static final Color amber = Color.valueOf("ffb35c");
    public static final Color accentDim = Color.valueOf("8a7a54");
    private static final Color bg = Color.valueOf("0a0d12");
    private static final Color planetFill = Color.valueOf("12161f");

    /** 行星自转角（度）——由渲染器与交互层共享 */
    static float spin = 0f;
    /** 距上次拖拽的空闲时间：超时后恢复自动旋转 */
    static float idleTime = 999f;

    /** 已占领区块标记：{lon, lat, hasBase} */
    static final Seq<float[]> sectorMarks = new Seq<>();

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

        // 空闲时缓慢自转；拖拽后暂停，静置 3 秒恢复
        idleTime += Time.delta;
        if(idleTime > 3f) spin += Time.delta * 7f;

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

        /* 5. 镜界行星：自转 + 倾斜 20° 的木星式立体星环 */
        drawRingedPlanet(w, h, s);

        Draw.flush();
        Draw.proj(proj);
        Draw.color();
    }

    /** 行星位置参数：渲染器与交互层共用，保证区块标记与行星对齐。 */
    static float[] planetMetrics(float w, float h){
        boolean portrait = Core.graphics.isPortrait();
        float px = portrait ? w * 0.5f : w * 0.72f;
        float py = portrait ? h * 0.78f : h * 0.55f;
        float pr = Math.min(w, h) * (portrait ? 0.16f : 0.19f);
        return new float[]{px, py, pr};
    }

    /** 行星本体（自转斑块）+ 倾斜 20° 木星式立体环带。 */
    private void drawRingedPlanet(float w, float h, float s){
        float[] m = planetMetrics(w, h);
        float px = m[0], py = m[1], pr = m[2];
        float rot = -20f; // 星环倾角：20°

        float cosR = Mathf.cosDeg(rot), sinR = Mathf.sinDeg(rot);

        // 远半环（画在行星后面）
        ringBand(px, py, pr, cosR, sinR, s, true);

        // 行星本体：12 边形晶体盘 + 边缘光（几何风，无圆角）
        Fill.light(px, py, 36, pr * 1.7f, Tmp.c1.set(accent).a(0.10f), Color.clear);
        Draw.color(Tmp.c1.set(planetFill).a(0.96f));
        Fill.poly(px, py, 12, pr, 0f);
        // 自转斑块：伪大陆随 spin 移动，球缘淡出
        drawContinents(px, py, pr);

        Draw.color(accent, 0.65f);
        Lines.stroke(2f * s);
        Lines.poly(px, py, 12, pr, 0f);
        // 内部 12 边形高光轮廓（旋转 15° 错位）
        Draw.color(accentPale, 0.22f);
        Lines.stroke(1.2f * s);
        Lines.poly(px, py, 12, pr * 0.82f, 15f);

        // 近半环（前景）
        ringBand(px, py, pr, cosR, sinR, s, false);
    }

    /** 自转的伪大陆斑块：经纬均布，随 spin 移动，背面不画。 */
    private void drawContinents(float px, float py, float pr){
        for(int i = 0; i < 14; i++){
            int seed = Mathf.randomSeed(i * 7919 + 13, 0, 1000);
            float lon = i * 137.5f;
            float lat = Mathf.sinDeg(i * 67f + 11f) * 55f;
            float cl = Mathf.cosDeg(lon + spin);
            if(cl < 0.02f) continue;

            float cx = px + pr * cl * Mathf.cosDeg(lat);
            float cy = py + pr * Mathf.sinDeg(lat);
            float size = pr * (0.14f + (seed % 7) * 0.03f) * Mathf.clamp(cl + 0.35f);

            Draw.color(accentDim, (0.16f + 0.10f * cl));
            Fill.quad(
                    cx - size, cy - size * 0.55f,
                    cx - size * 0.4f, cy + size * 0.6f,
                    cx + size, cy + size * 0.35f,
                    cx + size * 0.45f, cy - size * 0.7f);
        }
        Draw.reset();
    }

    /** 木星式立体环带：内尘环 / 主环 / 外环三层 + 高光缘线，far=true 画远半环。 */
    private void ringBand(float px, float py, float pr, float cosR, float sinR, float s, boolean far){
        // 层定义：{内半径系数, 外半径系数, 亮度}——整体加大，且与行星拉开明显距离
        float[][] bands = {
                {1.28f, 1.46f, 0.30f},   // 内尘环
                {1.46f, 1.92f, 0.85f},   // 主环
                {2.00f, 2.24f, 0.22f}    // 外环
        };
        int segs = 64;
        Lines.stroke(1f * s);

        for(float[] band : bands){
            float rin = pr * band[0], rout = pr * band[1];
            float bright = band[2];

            for(int i = 0; i < segs; i++){
                float a0 = i / (float)segs * 360f, a1 = (i + 1) / (float)segs * 360f;
                float am = (a0 + a1) / 2f;
                boolean upper = Mathf.sinDeg(am) < 0f;
                if(upper != far) continue;

                int seed = Mathf.randomSeed(Pack2(i, 7, 3), 0, 1000);
                if(seed % 11 == 0) continue; // 人造环的空缺段

                float depth = Mathf.clamp(0.35f + 0.65f * Math.abs(Mathf.sinDeg(am)));
                // 背阳阴影：光源在右上（方位 35°），阴影弧带位于对侧 215° 方位，±85° 平滑过渡
                float da = Angles.angleDist(am, 215f);
                float st = Mathf.clamp(da / 85f, 0f, 1f);
                float shadow = 0.20f + 0.80f * st * st * (3f - 2f * st);
                // 主环段偶发琥珀面板，配合淡黄主题
                Color col = (band[2] > 0.5f && seed % 13 == 5) ? amber : accent;
                Draw.color(col, bright * depth * (far ? 0.4f : 0.85f) * shadow);

                float ix0 = Mathf.cosDeg(a0) * rin, iy0 = Mathf.sinDeg(a0) * rin * 0.42f;
                float ix1 = Mathf.cosDeg(a1) * rin, iy1 = Mathf.sinDeg(a1) * rin * 0.42f;
                float ox0 = Mathf.cosDeg(a0) * rout, oy0 = Mathf.sinDeg(a0) * rout * 0.42f;
                float ox1 = Mathf.cosDeg(a1) * rout, oy1 = Mathf.sinDeg(a1) * rout * 0.42f;

                float x1 = px + ix0 * cosR - iy0 * sinR, y1 = py + ix0 * sinR + iy0 * cosR;
                float x2 = px + ix1 * cosR - iy1 * sinR, y2 = py + ix1 * sinR + iy1 * cosR;
                float x3 = px + ox1 * cosR - oy1 * sinR, y3 = py + ox1 * sinR + oy1 * cosR;
                float x4 = px + ox0 * cosR - oy0 * sinR, y4 = py + ox0 * sinR + oy0 * cosR;

                Fill.quad(x1, y1, x2, y2, x3, y3, x4, y4);
            }

            // 环缘高光线（立体感）
            pts.clear();
            float rad = pr * band[0], radY = pr * band[0] * 0.42f;
            for(int i = 0; i <= 64; i++){
                float a = i / 64f * 360f;
                float ex = Mathf.cosDeg(a) * rad, ey = Mathf.sinDeg(a) * radY;
                pts.add(px + ex * cosR - ey * sinR, py + ex * sinR + ey * cosR);
            }
            Draw.color(accentPale, far ? 0.12f : 0.4f);
            Lines.polyline(pts, false);
        }
        Draw.reset();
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

        // 自绘按钮层（桌面 / 横屏 / 竖屏统一处理）
        installButtons();
        hideVanillaButtons();
    }

    /** 隐藏原版桌面/手机按钮容器（延迟重试，等 UI 构建完成）。 */
    static void hideVanillaButtons(){
        try{
            MenuFragment frag = Vars.ui.menufrag;
            if(frag == null) return;
            Field cf = MenuFragment.class.getDeclaredField("container");
            cf.setAccessible(true);
            Object obj = cf.get(frag);
            if(obj instanceof arc.scene.Element){
                ((arc.scene.Element)obj).visible = false;
            }else{
                // container 尚未创建（UI 未构建完），稍后重试
                Time.run(30f, MrMenu::hideVanillaButtons);
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] hide vanilla buttons failed: " + t);
        }
    }

    /* ============================================================
     *  自绘按钮层：从左到右、至上而下网格排列
     *  - 桌面 / 横屏：左上区域，4 列网格，按钮 230x64
     *  - 竖屏手机：底部居中，4 列网格，按钮 96x46
     *  - 悬停（鼠标）：背景变亮 + 平滑右移 4px（translation 不影响布局）
     *  - 触屏：按下时同样变亮 + 右移
     * ============================================================ */

    private static class GlassAction {
        String key;
        String text;
        Drawable icon;
        Runnable run;

        GlassAction(String key, Drawable icon, Runnable run){
            this.key = key;
            this.icon = icon;
            this.run = run;
            // 解析 bundle key（@ 前缀 = 原版词条，其余 = 模组词条）；
            // 自绘文字不经过 scene2d，必须手动取翻译，否则按键上全是内部名
            this.text = key.startsWith("@")
                    ? Core.bundle.get(key.substring(1), key)
                    : Core.bundle.get(key, key);
        }
    }

    static final Seq<GlassAction> actions = new Seq<>();
    static final FloatSeq offsets = new FloatSeq();
    static final FloatSeq rects = new FloatSeq(); // 每 4 个：x, y, w, h
    static final IntSeq rectMap = new IntSeq();   // rect 序号 -> action 序号（跳过 null 项）
    static int pressedIdx = -1;
    /** 「镜界导览」按钮索引：长按打开彩蛋页面 */
    static int guideIdx = -1;
    static int longPressIdx = -1;
    static boolean longPressFired = false;
    static long longPressStart = 0L;
    static final long LONG_PRESS_MILLIS = 1000L;
    static final float[] mouse = { -999f, -999f };
    /** 主界面点击涟漪：每 3 个一组 {x, y, 计时}，与游戏内 tapPulse 同风格 */
    static final FloatSeq ripples = new FloatSeq();
    static final float rippleLife = 16f;

    static void installButtons(){
        try{
            if(actions.isEmpty()){
                actions.addAll(
                        // 按重要程度从上到下排列：继续游戏 → 战役 → 新游戏 → 多人 → 编辑器
                        // → 蓝图 → 数据库 → 模组 → 创意工坊 → 导览 → 设置 → 退出
                        new GlassAction("@loadgame", Icon.download, () -> guarded(() -> ui.load.show())),
                        new GlassAction("@campaign", Icon.play, () -> guarded(() -> {
                            // 模组战役以 A 星为起点：跳过原版二选一界面，直接定位到 A 星 96 号
                            // “受命于天”第一关，避免玩家只看到 Serpulo / Erekir 而找不到关卡
                            Core.settings.put("campaignselect", true);
                            if(MirrorSystemPlanets.antichthon != null){
                                ui.planet.state.planet = MirrorSystemPlanets.antichthon;
                                Core.settings.put("lastplanet", MirrorSystemPlanets.antichthon.name);
                            }
                            ui.planet.show();
                        })),
                        new GlassAction("@customgame", Icon.terrain, () -> guarded(() -> ui.custom.show())),
                        new GlassAction("@joingame", Icon.add, () -> guarded(() -> ui.join.show())),
                        new GlassAction("@editor", Icon.terrain, () -> guarded(() -> ui.maps.show())),
                        new GlassAction("@schematics", Icon.paste, () -> ui.schematics.show()),
                        new GlassAction("@database.button", Icon.book, () -> ui.database.show()),
                        new GlassAction("@mods", Icon.book, () -> ui.mods.show()),
                        steam ? new GlassAction("@workshop", Icon.steam, () -> platform.openWorkshop()) : null,
                        new GlassAction("mirror-world.menu.button", Icon.star, MirrorWorld::openIntro),
                        new GlassAction("@settings", Icon.settings, () -> ui.settings.show()),
                        new GlassAction("@quit", Icon.exit, Core.app::exit)
                );
                for(int i = 0; i < actions.size; i++) offsets.add(0f);
            }

            guideIdx = -1;
            for(int i = 0; i < actions.size; i++){
                GlassAction a = actions.get(i);
                if(a != null && "mirror-world.menu.button".equals(a.key)){
                    guideIdx = i;
                    break;
                }
            }

            Group btnLayer = new WidgetGroup();
            btnLayer.setFillParent(true);

            btnLayer.addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    pressedIdx = hitButton(x, y);
                    longPressFired = false;
                    longPressIdx = (guideIdx >= 0 && pressedIdx == guideIdx) ? pressedIdx : -1;
                    if(longPressIdx >= 0) longPressStart = Time.millis();
                    return pressedIdx >= 0;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    int hit = hitButton(x, y);
                    if(hit != pressedIdx) pressedIdx = hit; // 拖出即取消
                    if(pressedIdx != longPressIdx) longPressIdx = -1;
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    int hit = hitButton(x, y);
                    long held = pressedIdx >= 0 ? Time.millis() - longPressStart : 0L;
                    if(hit >= 0 && hit == pressedIdx && !longPressFired){
                        // 导览：只有按下不足长按时才执行普通点击（打开导览）；
                        // 达到长按时间则由这里补触发彩蛋，避免快速点击误触发
                        if(hit == guideIdx && held >= LONG_PRESS_MILLIS){
                            MrEasterEgg.show();
                        }else{
                            GlassAction a = actions.get(hit);
                            if(a != null && a.run != null) a.run.run();
                        }
                    }
                    pressedIdx = -1;
                    longPressIdx = -1;
                    longPressFired = false;
                }

                @Override
                public boolean mouseMoved(InputEvent event, float x, float y){
                    mouse[0] = x;
                    mouse[1] = y;
                    return false;
                }

                @Override
                public void exit(InputEvent event, float x, float y, int pointer, arc.scene.Element toActor){
                    mouse[0] = -999f;
                    mouse[1] = -999f;
                    pressedIdx = -1;
                    longPressIdx = -1;
                    longPressFired = false;
                }
            });

            btnLayer.fill((x, y, w, h) -> drawButtons(w, h, Scl.scl(1f)));
            btnLayer.update(MrMenu::checkLongPress);
            ui.menuGroup.addChild(btnLayer);

            // 主界面点击特效：捕获监听挂在 menuGroup 上（捕获阶段先于一切子元素），
            // 点任何位置都生效——按钮、行星拖拽区、空白处；返回 false 不拦截任何交互
            ui.menuGroup.addCaptureListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    try{
                        ripples.add(event.stageX, event.stageY, 0f);
                    }catch(Throwable ignored){
                    }
                    return false;
                }
            });

            Log.info("[MirrorWorld] glass buttons installed");
        }catch(Throwable t){
            Log.err("[MirrorWorld] glass button install failed: " + t);
        }
    }

    /** 命中检测：返回按钮（action）索引，未命中返回 -1。 */
    static int hitButton(float x, float y){
        for(int i = 0; i * 4 + 3 < rects.size; i++){
            float bx = rects.get(i * 4), by = rects.get(i * 4 + 1);
            float bw = rects.get(i * 4 + 2), bh = rects.get(i * 4 + 3);
            if(x >= bx && x <= bx + bw && y >= by && y <= by + bh){
                return i < rectMap.size ? rectMap.get(i) : -1;
            }
        }
        return -1;
    }

    /** 悬停判定（按 rect 序号）。 */
    static boolean over(int ri){
        return mouse[0] >= rects.get(ri * 4) && mouse[0] <= rects.get(ri * 4) + rects.get(ri * 4 + 2)
                && mouse[1] >= rects.get(ri * 4 + 1) && mouse[1] <= rects.get(ri * 4 + 1) + rects.get(ri * 4 + 3);
    }

    /** 长按「镜界导览」达到时限后打开彩蛋页面。 */
    static void checkLongPress(){
        if(longPressIdx >= 0 && pressedIdx == longPressIdx && !longPressFired
                && Time.millis() - longPressStart >= LONG_PRESS_MILLIS){
            longPressFired = true;
            longPressIdx = -1;
            pressedIdx = -1;
            MrEasterEgg.show();
        }
    }

    static void drawButtons(float w, float h, float s){
        try{
            boolean portrait = Core.graphics.isPortrait();

            /* ===== 三套布局，数值照搬原版 MenuFragment（scene = 物理像素，不再乘缩放） ===== */
            int cols;
            float bw, bh, gap, mx;
            float my = 0f; // 竖屏时由顶部锚定逻辑统一计算

            if(!mobile){
                // 电脑：原版 desktop 数值（按钮 230x70），置于 logo 下方
                cols = 4;
                bw = 230f; bh = 70f; gap = 14f; mx = 30f;
                my = h - 290f - bh; // 整体下移一点
                bw = Math.min(bw, (w - 2f * mx - (cols - 1) * gap) / cols);
            }else if(!portrait){
                // 手机横屏：整体左移（贴左侧）、放大按钮，并整体上移一点
                float u = Scl.scl(1f);
                cols = 4;
                bw = Math.min(150f * u, (w - 2f * 30f * u - (cols - 1) * 12f * u) / cols);
                bh = 66f * u; gap = 12f * u;
                mx = 30f * u;
                my = h - 230f * u - bh;         // 向下移一点：顶部锚点 200 → 230 逻辑像素
            }else{
                // 手机竖屏：两列网格，水平居中、垂直位于屏幕中央偏下
                float u = Scl.scl(1f);
                cols = 2;
                bh = 74f * u; gap = 8f * u;
                bw = Math.min(160f * u, (w - 2f * 24f * u - gap) / cols);
                mx = Math.max(8f, (w - (cols * bw + (cols - 1) * gap)) / 2f);
            }
            if(my < 30f) my = 30f;

            // 竖屏：顶部锚定（重要按键排在最上面）；放不下时按比例收缩间距与按钮高度
            boolean stackUp = mobile && portrait;
            int rows = (actions.size + cols - 1) / cols;
            float needed = (rows - 1) * (bh + gap) + bh;
            if(stackUp){
                if(needed > h - 40f){
                    float k = (h - 40f) / needed;
                    gap = Math.max(4f, gap * k);
                    bh = Math.max(40f, bh * k);
                    needed = (rows - 1) * (bh + gap) + bh;
                }
                // 手机竖屏：水平居中，垂直放在屏幕中央偏下（y 轴向上，0.44h 略低于中线）
                float centerY = h * 0.44f;
                my = Math.max(20f, Math.min(centerY - needed / 2f, h - 10f - needed));
            }else if(mobile){
                // 手机横屏：最底行不越出屏幕下缘（上移一点：30 → 70）
                my = Math.max(my, 70f + (rows - 1) * (bh + gap));
            }

            rects.clear();
            rectMap.clear();

            for(int i = 0; i < actions.size; i++){
                GlassAction a = actions.get(i);
                if(a == null) continue;

                try{
                    int row = i / cols, col = i % cols;
                    float bx = mx + col * (bw + gap);
                    float by;
                    if(stackUp){
                        // 视觉顺序反转：第 0 行（继续游戏等）贴顶，往下依次排
                        by = my + needed - bh - row * (bh + gap);
                    }else{
                        by = my - row * (bh + gap);
                    }
                    if(by < 30f) continue; // 超出屏幕的行不画
                    int ri = rects.size / 4;
                    rects.add(bx, by, bw, bh);
                    rectMap.add(i);

                    boolean hot = over(ri) || pressedIdx == i;
                    boolean down = pressedIdx == i;

                    // 偏移动画：目标 4px（随 DPI 缩放），平滑趋近（translation 不参与布局）
                    float target = hot ? 4f * s : 0f;
                    float cur = i < offsets.size ? offsets.get(i) : 0f;
                    cur += (target - cur) * Mathf.clamp(0.18f * Time.delta);
                    if(i < offsets.size) offsets.set(i, cur);

                    float dx = bx + cur;

                    // 背景：三态玻璃——默认白边 / 悬停黄边亮面 / 按下黄边深面
                    Drawable bg = down ? MrUI.btnGlassDown : hot ? MrUI.btnGlassOver : MrUI.btnGlass;
                    if(bg != null){
                        bg.draw(dx, by, bw, bh);
                    }else{
                        Draw.color(0f, 0f, 0f, 0.75f);
                        Fill.crect(dx, by, bw, bh);
                        Draw.color(accent, 0.4f);
                        Fill.crect(dx, by, bw, 1f);
                        Draw.reset();
                    }

                    // 图标（随按钮高度自适应）
                    if(a.icon != null){
                        float isz = bh * 0.52f;
                        a.icon.draw(dx + 12f, by + (bh - isz) / 2f, isz, isz);
                    }

                    // 文字：setColor + 3 参 draw（原版最稳路径），失败不影响其余按钮
                    if(a.text != null){
                        try{
                            Fonts.outline.getData().setScale(Mathf.clamp(s * 0.85f, 0.6f, 1.6f));
                            Fonts.outline.setColor(down ? accent : hot ? accentPale : Color.white);
                            Fonts.outline.draw(a.text, dx + 12f + bh * 0.52f + 10f, by + bh / 2f - 10f, Align.left);
                            Fonts.outline.setColor(Color.white);
                            Fonts.outline.getData().setScale(1f);
                        }catch(Throwable te){
                            Log.err("[MirrorWorld] button text draw failed: " + te);
                        }
                    }
                }catch(Throwable t){
                    Log.err("[MirrorWorld] button draw failed #" + i + ": " + t);
                }
            }

            drawRipples(s);
            Draw.reset();
        }catch(Throwable t){
            // 按钮层异常不干扰主菜单
        }
    }

    /** 主界面点击涟漪：旋转菱形 + 黄晕，与游戏内 MrFx.tapPulse 同款。 */
    static void drawRipples(float s){
        for(int i = ripples.size / 3 - 1; i >= 0; i--){
            float t = ripples.get(i * 3 + 2) + Time.delta;
            if(t > rippleLife){
                ripples.removeRange(i * 3, i * 3 + 2);
                continue;
            }
            ripples.set(i * 3 + 2, t);

            float rx = ripples.get(i * 3), ry = ripples.get(i * 3 + 1);
            float p = t / rippleLife;
            float fp = 1f - (1f - p) * (1f - p); // finpow
            float rot = Time.time * 4f;
            // 游戏外触屏特效整体放大 2.5 倍
            float r = (15f + 40f * fp) * s;

            try{
                // 黄色软光晕（模糊层）
                for(int k = 1; k <= 4; k++){
                    Draw.color(MrFx.darkYellow, 0.055f / k);
                    Fill.poly(rx, ry, 4, r * 0.6f + k * 6.5f * s, rot + k * 3f);
                }

                // 亮层：白色菱形描边
                Draw.color(Color.white, 0.75f * (1f - p));
                Lines.stroke((3.2f * (1f - p) + 0.4f) * s);
                Lines.poly(rx, ry, 4, r, rot);

                // 内层：反向旋转的黄菱形
                Draw.color(MrFx.darkYellow, 0.5f * (1f - p));
                Lines.stroke(2f * (1f - p) * s);
                Lines.poly(rx, ry, 4, r * 0.55f, -rot + 45f);
            }catch(Throwable ignored){
            }
            Draw.reset();
        }
    }

    /** 菜单装饰层：绘制已占领区块标记 + 行星拖拽交互，仅主菜单可见。 */
    public static void installDeco(){
        try{
            loadSectorMarks();

            Group deco = new WidgetGroup();
            deco.setFillParent(true);
            // 关键修复：deco 自身不参与命中测试（只算子元素），
            // 否则这个全屏层会把点击全部吞掉，横屏按钮点不动
            deco.touchable = Touchable.childrenOnly;

            // 行星拖拽层：只在行星附近的圆形区域内参与命中测试
            Element grab = new Element(){
                @Override
                public Element hit(float x, float y, boolean touchable){
                    if(!touchable || this.touchable == Touchable.disabled) return null;
                    // 点击落在菜单按钮上时让位——竖屏行星拖拽圈与按钮重叠，
                    // 之前拖拽圈吞掉触摸导致竖屏上半部分按钮点不动
                    if(hitButton(x, y) >= 0) return null;
                    float[] m = planetMetrics(Core.graphics.getWidth(), Core.graphics.getHeight());
                    return Mathf.within(x, y, m[0], m[1], m[2] * 2.6f) ? this : null;
                }
            };
            grab.setFillParent(true);
            grab.touchable = Touchable.enabled;
            final float[] dragX = {0f};
            grab.addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    dragX[0] = x;
                    idleTime = 0f;
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    spin += (x - dragX[0]) * 0.45f;
                    dragX[0] = x;
                    idleTime = 0f;
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    // 松手后静置一会儿再恢复自动旋转
                }
            });
            deco.addChild(grab);

            // 标记绘制层：四角装饰 + 已占领区块 + 交互提示
            deco.fill((x, y, w, h) -> {
                drawDeco(w, h, Scl.scl(1f));
                drawSectorMarks(w, h, Scl.scl(1f));
            });
            deco.visible(() -> state.isMenu() && !ui.editor.isShown());
            ui.menuGroup.addChild(deco);
            Log.info("[MirrorWorld] menu decoration layer installed");
        }catch(Throwable t){
            Log.err("[MirrorWorld] menu decoration install failed: " + t);
        }
    }

    /** 读取 antichthon 行星的全部区块（战役 preset）与占领状态。 */
    static void loadSectorMarks(){
        try{
            sectorMarks.clear();
            int n = 0;
            for(SectorPreset p : content.sectors()){
                if(p == null || p.sector == null || p.sector.planet != MirrorSystemPlanets.antichthon) continue;
                n++;
            }
            int i = 0;
            for(SectorPreset p : content.sectors()){
                if(p == null || p.sector == null || p.sector.planet != MirrorSystemPlanets.antichthon) continue;
                float lon = 360f * i / (float)Math.max(1, n) + 22f;
                float lat = Mathf.sinDeg(i * 81f + 15f) * 48f;
                boolean base = p.sector.hasBase();
                sectorMarks.add(new float[]{lon, lat, base ? 1f : 0f});
                i++;
            }
            Log.info("[MirrorWorld] menu sector marks: " + sectorMarks.size);
        }catch(Throwable t){
            Log.err("[MirrorWorld] sector mark load failed", t);
        }
    }

    /** 在行星上绘制区块标记（随自转移动，背面隐藏）+ 交互提示。 */
    static void drawSectorMarks(float w, float h, float s){
        try{
            float[] m = planetMetrics(w, h);
            float px = m[0], py = m[1], pr = m[2];
            Lines.stroke(1.2f * s);

            int captured = 0;
            for(float[] mark : sectorMarks){
                float lon = mark[0] + spin;
                float lat = mark[1];
                float cl = Mathf.cosDeg(lon);
                if(cl < 0.14f) continue; // 背面不显示

                float sx = px + pr * cl * Mathf.cosDeg(lat);
                float sy = py + pr * Mathf.sinDeg(lat);
                if(Mathf.within(sx, sy, px, py, pr * 0.96f) == false) continue;

                boolean base = mark[2] > 0.5f;
                if(base) captured++;

                float alpha = Mathf.clamp((cl - 0.14f) * 1.4f) * 0.95f;
                if(base){
                    float pulse = 0.75f + 0.25f * Mathf.absin(Time.time * 2f + mark[0], 2.4f, 1f);
                    Draw.color(amber, alpha * pulse);
                    Fill.square(sx, sy, 5.2f * s, 45f);
                    Draw.color(accentPale, alpha * 0.8f);
                    Lines.square(sx, sy, 8.4f * s, 0f);
                }else{
                    Draw.color(Color.gray, alpha * 0.8f);
                    Fill.square(sx, sy, 3.4f * s, 0f);
                    Draw.color(accentDim, alpha * 0.55f);
                    Lines.square(sx, sy, 5f * s, 0f);
                }
            }
            Draw.reset();

            // 交互提示：已占领 n / 总数
            if(sectorMarks.size > 0){
                String text = "// 拖动行星查看区块 · 已占领 " + captured + " / " + sectorMarks.size + " //";
                try{
                    Fonts.outline.getData().setScale(0.72f);
                    Fonts.outline.setColor(Tmp.c2.set(accentPale).a(0.75f));
                    Fonts.outline.draw(text, px - pr, py - pr - 16f * s, Align.left);
                    Fonts.outline.setColor(Color.white);
                    Fonts.outline.getData().setScale(1f);
                }catch(Throwable te){
                    Log.err("[MirrorWorld] sector hint text draw failed: " + te);
                }
            }
        }catch(Throwable t){
            // 装饰层任何异常不干扰主菜单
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
    /* ============================================================
     *  动作守卫：内容有错误时不允许进入战役
     * ============================================================ */

    private static void guarded(Runnable r){
        if(!mods.hasContentErrors()){
            r.run();
        }else{
            ui.showInfo("@mod.noerrorplay");
        }
    }
}
