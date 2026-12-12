package MirrorWorld;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.util.Log;
import mindustry.Vars;
import mindustry.ctype.MappableContent;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.distribution.Conveyor;
import mindustry.world.blocks.liquid.Conduit;
import mindustry.world.blocks.power.Battery;
import mindustry.world.blocks.power.BeamNode;
import mindustry.world.blocks.power.PowerGenerator;
import mindustry.world.blocks.power.PowerNode;
import mindustry.world.blocks.production.Drill;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.environment.OverlayFloor;
import mindustry.world.blocks.production.Pump;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.blocks.storage.StorageBlock;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.blocks.defense.Wall;
import mindustry.world.blocks.environment.Floor;

/**
 * 批量程序化贴图：为所有没有美术资源的模组方块生成几何玻璃风格贴图，
 * 并注入图集（mirror-world-<name>）。科技树 / 建造菜单 / 战役界面
 * 的图标与世界渲染全部受益。
 *
 * 在 loadContent 阶段调用（GL 就绪、先于原版 loadIcon 缓存），
 * 任何异常都只跳过该方块，绝不影响启动。
 */
public class MrSprites {

    static boolean done;

    /* ---------- 主题色 ---------- */
    static final Color PANEL = Color.valueOf("0b0e14");
    static final Color PANEL_IN = Color.valueOf("10151d");
    static final Color EDGE = Color.valueOf("233043");
    static final Color C_CORE = Color.valueOf("00ff9d");
    static final Color C_TURRET = Color.valueOf("ffd37f");
    static final Color C_WALL = Color.valueOf("9aa7b8");
    static final Color C_DRILL = Color.valueOf("55d9c0");
    static final Color C_DIST = Color.valueOf("8fb7d9");
    static final Color C_LIQUID = Color.valueOf("5aa8ff");
    static final Color C_POWER = Color.valueOf("ffb35c");
    static final Color C_CRAFT = Color.valueOf("d98a55");
    static final Color C_UNIT = Color.valueOf("b88fd9");
    static final Color C_STORE = Color.valueOf("c9a07a");
    static final Color C_EFFECT = Color.valueOf("e6f2ff");

    public static void injectAll(){
        if(done || Vars.headless) return;
        try{
            int count = 0;
            for(Block b : Vars.content.blocks()){
                if(b == null || !(b instanceof MappableContent)) continue;
                if(!b.isModded()) continue; // 只处理模组内容
                String region = "mirror-world-" + b.name;
                if(Core.atlas.has(region)) continue; // 已有贴图（matrix-smite 等）不覆盖
                try{
                    Pixmap p = paint(b);
                    Texture tex = new Texture(p);
                    Core.atlas.addRegion(region, new TextureRegion(tex));
                    p.dispose();
                    count++;
                }catch(Throwable t){
                    Log.err("[MirrorWorld] sprite failed: " + b.name, t);
                }
            }
            Log.info("[MirrorWorld] procedural sprites injected: " + count);
            done = true;
        }catch(Throwable t){
            Log.err("[MirrorWorld] sprite injection failed", t);
        }
    }

    /* ============================================================
     *  分类绘制
     * ============================================================ */

    static Pixmap paint(Block b){
        int px = Math.max(1, b.size) * 32;
        Pixmap p = new Pixmap(px, px);
        int seed = b.name.hashCode();

        try{
            if(b instanceof OverlayFloor){
                paintOre(p, (OverlayFloor)b, seed);
            }else if(b instanceof Floor){
                paintFloor(p, (Floor)b, seed);
            }else if(b instanceof CoreBlock){
                paintCore(p, seed, px);
            }else if(b instanceof Turret){
                paintTurret(p, seed, px);
            }else if(b instanceof Wall){
                paintWall(p, seed, px);
            }else if(b instanceof Drill){
                paintDrill(p, seed, px);
            }else if(b instanceof Pump){
                paintPump(p, seed, px);
            }else if(b instanceof Conveyor){
                paintBelt(p, seed, px);
            }else if(b instanceof Conduit){
                paintPipe(p, seed, px);
            }else if(b instanceof PowerNode || b instanceof BeamNode){
                paintNode(p, seed, px);
            }else if(b instanceof Battery){
                paintBattery(p, seed, px);
            }else if(b instanceof PowerGenerator){
                paintGenerator(p, seed, px);
            }else if(b instanceof StorageBlock){
                paintStorage(p, seed, px);
            }else if(b instanceof UnitFactory){
                paintFactory(p, seed, px);
            }else if(b instanceof GenericCrafter){
                paintCrafter(p, seed, px);
            }else{
                paintPanel(p, seed, px);
            }
        }catch(Throwable t){
            // 任何绘制异常：保底纯面板
            fillRect(p, 0, 0, px, px, PANEL);
        }
        return p;
    }

    static Color categoryColor(Block b){
        if(b instanceof CoreBlock) return C_CORE;
        if(b instanceof Turret) return C_TURRET;
        if(b instanceof Wall) return C_WALL;
        if(b instanceof Drill) return C_DRILL;
        if(b instanceof Conveyor) return C_DIST;
        if(b instanceof Conduit) return C_LIQUID;
        if(b instanceof PowerNode || b instanceof BeamNode) return C_POWER;
        if(b instanceof Battery) return C_POWER;
        if(b instanceof PowerGenerator) return C_POWER;
        if(b instanceof StorageBlock) return C_STORE;
        if(b instanceof UnitFactory) return C_UNIT;
        if(b instanceof GenericCrafter) return C_CRAFT;
        return C_EFFECT;
    }

    /* ---------- 矿石：地板色底 + 菱形晶簇 ---------- */
    static void paintOre(Pixmap p, OverlayFloor ore, int seed){
        Color mc = ore.mapColor != null ? new Color(ore.mapColor) : Color.valueOf("3a3f4a");
        mc.a = 1f;
        fillRect(p, 0, 0, p.getWidth(), p.getHeight(), mc.rgba());
        Color cc = Color.valueOf("8fd9ff");
        for(int i = 0; i < 5; i++){
            int cx = 6 + Mathf.randomSeed(seed + i, 2, p.getWidth() - 8);
            int cy = 6 + Mathf.randomSeed(seed + i * 31 + 7, 2, p.getHeight() - 8);
            int r = 3 + (i % 2);
            diamond(p, cx, cy, r, cc);
            diamond(p, cx - 1, cy - 1, Math.max(1, r / 2), Color.valueOf("ffffff"));
        }
    }

    /* ---------- 地板：mapColor 底 + 微噪点 ---------- */
    static void paintFloor(Pixmap p, Floor f, int seed){
        Color mc = f.mapColor != null ? new Color(f.mapColor) : Color.valueOf("3a3f4a");
        mc.a = 1f;
        int base = mc.rgba();
        fillRect(p, 0, 0, p.getWidth(), p.getHeight(), base);
        for(int i = 0; i < 26; i++){
            int x = Mathf.randomSeed(seed + i, 0, p.getWidth() - 1);
            int y = Mathf.randomSeed(seed + i * 17 + 3, 0, p.getHeight() - 1);
            int c = (i % 3 == 0) ? lighten(base, 1.35f) : darken(base, 0.72f);
            p.set(x, y, c);
        }
        // 边缘微暗，拼接时有板块感
        darkenBorder(p, 0.82f);
    }

    /* ---------- 核心：同心 12 边形环 + 四向标线（几何风，无圆角） ---------- */
    static void paintCore(Pixmap p, int seed, int px){
        int c = px / 2;
        basePlate(p, px, C_CORE);
        ring12(p, c, c, px * 42 / 100, 3, C_CORE, PANEL_IN);
        ring12(p, c, c, px * 30 / 100, 2, C_CORE, PANEL_IN);
        poly12(p, c, c, px * 16 / 100, C_CORE);
        poly12(p, c - 1, c - 1, px * 7 / 100, Color.valueOf("ccffe8"));
        // 四向短线
        int arm = px * 46 / 100;
        for(int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}){
            fillRect(p, c + d[0] * (px * 36 / 100), c + d[1] * (px * 36 / 100) - (d[1] != 0 ? 1 : 0),
                    d[0] != 0 ? arm - px * 36 / 100 : 2, d[1] != 0 ? arm - px * 36 / 100 : 2, C_CORE);
        }
    }

    /* ---------- 炮塔：12 边形底座 + 三根上向炮管 ---------- */
    static void paintTurret(Pixmap p, int seed, int px){
        int c = px / 2;
        basePlate(p, px, C_TURRET);
        poly12(p, c, c, px * 38 / 100, PANEL_IN);
        ring12(p, c, c, px * 38 / 100, 2, C_TURRET, PANEL_IN);
        // 三根炮管朝上
        int bw = Math.max(3, px / 12);
        for(int i = -1; i <= 1; i++){
            int bx = c + i * px * 22 / 100;
            fillRect(p, bx - bw / 2, c - px * 44 / 100, bw, px * 44 / 100, rgba(24, 33, 46));
            fillRect(p, bx - bw / 2, c - px * 46 / 100, bw, Math.max(2, px / 20), C_TURRET);
        }
        poly12(p, c, c, px * 14 / 100, C_TURRET);
    }

    /* ---------- 墙：面板 + 网格 + 切角 ---------- */
    static void paintWall(Pixmap p, int seed, int px){
        fillRect(p, 0, 0, px, px, PANEL);
        fillRect(p, 1, 1, px - 2, px - 2, PANEL_IN);
        for(int i = 0; i < px; i += Math.max(6, px / 5)){
            fillRect(p, i, 1, 1, px - 2, EDGE);
            fillRect(p, 1, i, px - 2, 1, EDGE);
        }
        rectBorder(p, 0, 0, px, px, C_WALL);
        // 对角切角亮点
        fillRect(p, 2, 2, Math.max(3, px / 8), Math.max(3, px / 8), C_WALL);
        fillRect(p, px - 2 - Math.max(3, px / 8), px - 2 - Math.max(3, px / 8), Math.max(3, px / 8), Math.max(3, px / 8), C_WALL);
    }

    /* ---------- 钻头：钻塔 + 向下钻杆 ---------- */
    static void paintDrill(Pixmap p, int seed, int px){
        int c = px / 2;
        basePlate(p, px, C_DRILL);
        // 支架
        fillRect(p, c - px * 30 / 100, c - px * 20 / 100, 3, px * 40 / 100, C_DRILL);
        fillRect(p, c + px * 30 / 100, c - px * 20 / 100, 3, px * 40 / 100, C_DRILL);
        fillRect(p, c - px * 30 / 100, c - px * 22 / 100, px * 60 / 100 + 3, 3, C_DRILL);
        // 钻杆
        fillRect(p, c - 2, c - px * 12 / 100, 4, px * 30 / 100, Color.valueOf("d5e6f2"));
        // 钻头尖
        for(int i = 0; i < 4; i++){
            int w = 8 - i * 2;
            fillRect(p, c - w / 2, c + px * 18 / 100 + i * 2, w, 2, C_DRILL);
        }
    }

    /* ---------- 泵：12 边形窗 + 水滴（棱面滴形） ---------- */
    static void paintPump(Pixmap p, int seed, int px){
        int c = px / 2;
        basePlate(p, px, C_LIQUID);
        ring12(p, c, c, px * 34 / 100, 2, C_LIQUID, PANEL_IN);
        // 棱面水滴：12 边形主体 + 下向尖角
        poly12(p, c, c + px * 6 / 100, px * 14 / 100, C_LIQUID);
        for(int i = 0; i < px * 12 / 100; i++){
            int w = Math.max(1, px * 12 / 100 - i);
            fillRect(p, c - w / 2, c + px * 16 / 100 + i, w, 1, C_LIQUID);
        }
    }

    /* ---------- 传送带：双箭头方向带 ---------- */
    static void paintBelt(Pixmap p, int seed, int px){
        fillRect(p, 0, 0, px, px, rgba(16, 20, 28));
        rectBorder(p, 0, 0, px, px, EDGE);
        int c = px / 2;
        for(int k = -1; k <= 1; k += 2){
            int y = c + k * px * 22 / 100;
            for(int i = 0; i < 3; i++){
                int x = c - px * 20 / 100 + i * px * 22 / 100;
                // 右向箭头
                fillRect(p, x, y - 1, px * 10 / 100, 2, C_DIST);
                fillRect(p, x + px * 10 / 100, y - 3, 2, 6, C_DIST);
            }
        }
        fillRect(p, 0, c - 1, px, 2, EDGE);
    }

    /* ---------- 导管：管道 + 流向 ---------- */
    static void paintPipe(Pixmap p, int seed, int px){
        fillRect(p, 0, 0, px, px, rgba(14, 18, 26));
        rectBorder(p, 0, 0, px, px, EDGE);
        int c = px / 2;
        fillRect(p, 0, c - px * 14 / 100, px, px * 28 / 100, rgba(26, 36, 50));
        fillRect(p, 0, c - px * 14 / 100, px, 2, C_LIQUID);
        fillRect(p, 0, c + px * 14 / 100 - 2, px, 2, C_LIQUID);
        circle(p, c, c, px * 10 / 100, C_LIQUID);
    }

    /* ---------- 电力节点：星形连线 ---------- */
    static void paintNode(Pixmap p, int seed, int px){
        int c = px / 2;
        fillRect(p, 0, 0, px, px, PANEL);
        rectBorder(p, 0, 0, px, px, EDGE);
        // 四向连接线
        for(int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}){
            for(int i = 0; i < px * 30 / 100; i++){
                p.set(c + d[0] * (px * 16 / 100 + i), c + d[1] * (px * 16 / 100 + i), C_POWER);
            }
        }
        ring12(p, c, c, px * 14 / 100, 2, C_POWER, PANEL);
        poly12(p, c, c, px * 8 / 100, C_POWER);
    }

    /* ---------- 电池：电容板 ---------- */
    static void paintBattery(Pixmap p, int seed, int px){
        int c = px / 2;
        basePlate(p, px, C_POWER);
        fillRect(p, c - px * 8 / 100, c - px * 26 / 100, px * 16 / 100, px * 52 / 100, PANEL_IN);
        fillRect(p, c - px * 16 / 100, c - px * 20 / 100, px * 32 / 100, 3, C_POWER);
        fillRect(p, c - px * 16 / 100, c + px * 20 / 100 - 3, px * 32 / 100, 3, C_POWER);
        fillRect(p, c - 1, c - px * 18 / 100, 2, px * 36 / 100, C_POWER);
    }

    /* ---------- 发电机：六边形反应堆 ---------- */
    static void paintGenerator(Pixmap p, int seed, int px){
        int c = px / 2;
        basePlate(p, px, C_POWER);
        poly(p, c, c, px * 34 / 100, 6, 90f, PANEL_IN);
        polyBorder(p, c, c, px * 34 / 100, 6, 90f, C_POWER);
        // 闪电
        int z0 = c - px * 18 / 100;
        fillRect(p, c + px * 4 / 100, z0, 3, px * 14 / 100, C_POWER);
        fillRect(p, c - px * 6 / 100, z0 + px * 12 / 100, 3, px * 14 / 100, C_POWER);
        fillRect(p, c - px * 2 / 100, z0 + px * 24 / 100, 3, px * 14 / 100, C_POWER);
        fillRect(p, c - px * 6 / 100, z0 + px * 12 / 100, px * 10 / 100, 2, C_POWER);
    }

    /* ---------- 存储：箱体 ---------- */
    static void paintStorage(Pixmap p, int seed, int px){
        basePlate(p, px, C_STORE);
        int c = px / 2;
        rectBorder(p, c - px * 28 / 100, c - px * 28 / 100, px * 56 / 100, px * 56 / 100, C_STORE);
        fillRect(p, c - px * 28 / 100, c - 1, px * 56 / 100, 2, C_STORE);
        fillRect(p, c - 1, c - px * 28 / 100, 2, px * 56 / 100, C_STORE);
    }

    /* ---------- 单位工厂：门框 ---------- */
    static void paintFactory(Pixmap p, int seed, int px){
        int c = px / 2;
        basePlate(p, px, C_UNIT);
        rectBorder(p, c - px * 30 / 100, c - px * 38 / 100, px * 60 / 100, px * 76 / 100, C_UNIT);
        fillRect(p, c - px * 16 / 100, c - px * 24 / 100, px * 32 / 100, px * 48 / 100, PANEL_IN);
        fillRect(p, c - px * 16 / 100, c - px * 24 / 100, px * 32 / 100, 3, C_UNIT);
        fillRect(p, c - 2, c + px * 10 / 100, 4, px * 14 / 100, C_UNIT);
    }

    /* ---------- 制造机：12 边形熔炉 + 出料口 ---------- */
    static void paintCrafter(Pixmap p, int seed, int px){
        int c = px / 2;
        basePlate(p, px, C_CRAFT);
        poly12(p, c, c - px * 6 / 100, px * 22 / 100, PANEL_IN);
        ring12(p, c, c - px * 6 / 100, px * 22 / 100, 2, C_CRAFT, PANEL_IN);
        // 炉口火花
        poly12(p, c, c - px * 6 / 100, px * 9 / 100, C_CRAFT);
        fillRect(p, c - px * 10 / 100, c + px * 24 / 100, px * 20 / 100, 3, C_CRAFT);
    }

    /* ---------- 默认：几何面板 ---------- */
    static void paintPanel(Pixmap p, int seed, int px){
        basePlate(p, px, C_EFFECT);
        int c = px / 2;
        fillRect(p, c - px * 10 / 100, c - px * 10 / 100, 2, px * 20 / 100, C_EFFECT);
        fillRect(p, c - px * 10 / 100, c - 1, px * 20 / 100, 2, C_EFFECT);
    }

    /* ============================================================
     *  底板与绘图工具
     * ============================================================ */

    /** 通用底板：深色面板 + 类别色边线 + 45° 切角细节 */
    static void basePlate(Pixmap p, int px, Color theme){
        fillRect(p, 0, 0, px, px, PANEL);
        fillRect(p, 1, 1, px - 2, px - 2, PANEL_IN);
        // 45° 斜线纹理
        int step = Math.max(7, px / 5);
        for(int i = 2; i < px - 2; i += step){
            for(int k = 0; k < Math.min(i, px - 4 - i); k++){
                if(i + k < px - 2 && k < px - 2){
                    p.set(i + k, px - 3 - k, EDGE);
                }
            }
        }
        rectBorder(p, 0, 0, px, px, theme);
    }

    static int rgba(int r, int g, int b){
        return (255 << 24) | (r << 16) | (g << 8) | b;
    }

    static int lighten(int argb, float f){
        int r = (int)Math.min(255, ((argb >> 16) & 0xFF) * f);
        int g = (int)Math.min(255, ((argb >> 8) & 0xFF) * f);
        int b = (int)Math.min(255, (argb & 0xFF) * f);
        return (255 << 24) | (r << 16) | (g << 8) | b;
    }

    static int darken(int argb, float f){
        int r = (int)(((argb >> 16) & 0xFF) * f);
        int g = (int)(((argb >> 8) & 0xFF) * f);
        int b = (int)((argb & 0xFF) * f);
        return (255 << 24) | (r << 16) | (g << 8) | b;
    }

    static void fillRect(Pixmap p, int x, int y, int w, int h, Color c){
        fillRect(p, x, y, w, h, c.rgba());
    }

    static void fillRect(Pixmap p, int x, int y, int w, int h, int rgba){
        for(int j = 0; j < h; j++){
            for(int i = 0; i < w; i++){
                int px = x + i, py = y + j;
                if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                    p.set(px, py, rgba);
                }
            }
        }
    }

    static void circle(Pixmap p, int cx, int cy, int r, Color c){
        fillCircle(p, cx, cy, r, c.rgba());
    }

    /** 正 12 边形填充（几何风，无圆角） */
    static void poly12(Pixmap p, int cx, int cy, int r, Color c){
        poly(p, cx, cy, r, 12, 0f, c);
    }

    /** 12 边形环：外环填色后内部回填底色 */
    static void ring12(Pixmap p, int cx, int cy, int r, int thickness, Color c, Color innerFill){
        poly(p, cx, cy, r, 12, 0f, c);
        poly(p, cx, cy, Math.max(1, r - thickness), 12, 0f, innerFill);
    }

    /** 菱形（45° 方块） */
    static void diamond(Pixmap p, int cx, int cy, int r, Color c){
        int rgba = c.rgba();
        for(int y = -r; y <= r; y++){
            int w = r - Math.abs(y);
            for(int x = -w; x <= w; x++){
                int px = cx + x, py = cy + y;
                if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                    p.set(px, py, rgba);
                }
            }
        }
    }

    static void fillCircle(Pixmap p, int cx, int cy, int r, int rgba){
        for(int y = -r; y <= r; y++){
            for(int x = -r; x <= r; x++){
                if(x * x + y * y <= r * r){
                    int px = cx + x, py = cy + y;
                    if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                        p.set(px, py, rgba);
                    }
                }
            }
        }
    }

    static void ring(Pixmap p, int cx, int cy, int r, int thickness, Color c){
        int inner = r - thickness;
        int rgba = c.rgba();
        for(int y = -r; y <= r; y++){
            for(int x = -r; x <= r; x++){
                int d2 = x * x + y * y;
                if(d2 <= r * r && d2 >= inner * inner){
                    int px = cx + x, py = cy + y;
                    if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                        p.set(px, py, rgba);
                    }
                }
            }
        }
    }

    static void rectBorder(Pixmap p, int x, int y, int w, int h, Color c){
        fillRect(p, x, y, w, 1, c);
        fillRect(p, x, y + h - 1, w, 1, c);
        fillRect(p, x, y, 1, h, c);
        fillRect(p, x + w - 1, y, 1, h, c);
    }

    /** 正多边形（填充） */
    static void poly(Pixmap p, int cx, int cy, int r, int sides, float rotDeg, Color c){
        int rgba = c.rgba();
        float side = 360f / sides;
        float inR = (float)(r * Math.cos(Math.toRadians(side / 2f)));
        for(int y = -r; y <= r; y++){
            for(int x = -r; x <= r; x++){
                float d = Mathf.dst(x, y);
                if(d > r) continue;
                float ang = Mathf.atan2(y, x) * Mathf.radiansToDegrees;
                float local = Math.abs(Mathf.mod(ang - rotDeg + side / 2f, side) - side / 2f);
                float limit = inR / (float)Math.max(0.01, Math.cos(Math.toRadians(local)));
                if(d <= limit){
                    int px = cx + x, py = cy + y;
                    if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                        p.set(px, py, rgba);
                    }
                }
            }
        }
    }

    static void polyBorder(Pixmap p, int cx, int cy, int r, int sides, float rotDeg, Color c){
        // 简化：先填充大一号颜色，再填充内部面板色
        poly(p, cx, cy, r, sides, rotDeg, c);
        poly(p, cx, cy, r - 2, sides, rotDeg, PANEL_IN);
    }

    static void darkenBorder(Pixmap p, float f){
        int w = p.getWidth(), h = p.getHeight();
        for(int i = 0; i < w; i++){
            p.set(i, 0, darken(p.get(i, 0), f));
            p.set(i, h - 1, darken(p.get(i, h - 1), f));
        }
        for(int j = 0; j < h; j++){
            p.set(0, j, darken(p.get(0, j), f));
            p.set(w - 1, j, darken(p.get(w - 1, j), f));
        }
    }
}
