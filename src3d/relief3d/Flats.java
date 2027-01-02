package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import java.util.Arrays;
import mindustry.entities.part.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.draw.*;

import static mindustry.Vars.*;

/**
 * 去 Relief3D 风格化：墙 / 建筑 / 单位在启动时按原版贴图生成为"方块体"，
 * 注册进 Reliefs 的模型表（同名覆盖），绘制、摆放、阴影、雾、发光照走
 * Scene 既有管线。风格 = 立方像素（顶面 = 原贴图，四侧 = 原贴图四边
 * 边缘像素竖向拉伸），走 Relief3D 简单漫反射着色器，不做 PBR。
 *
 * 高度完全固定（不受 r3d-height / r3d-wall 滑条影响）：
 *   墙 50px（6.25 格），建筑主体 32px（4 格），建筑附加件 16px（2 格），
 *   单位身体 24px（3 格）+ 黑色描边底座 8px（1 格）。
 * 树木 / 岩石 / 水晶等环境装饰保留 Relief3D 原模型。
 */
final class Flats{
    /** 固定高度，单位 = 游戏格（顶点 z 通道直接是格）：墙 50px=6.25、建筑 32px=4、
     *  部件 16px=2、单位身体 24px=3、描边底座 8px=1。 */
    static final float WALL_H = 6.25f, BUILD_H = 4f, PART_H = 2f, UNIT_H = 3f, BASE_H = 1f;

    private Flats(){}

    /** 这是不是 Flats 生成的方块体（顶点高度已是格，绘制时不再乘高度倍率）。 */
    static boolean flat(Relief r){ return r != null && r.plainModel; }

    /** Scene 构造时调用一次（atlas 与 lib 均已就绪）。 */
    static void generate(Reliefs lib){
        for(Block b : content.blocks()){
            if(b == null) continue;
            try{
                if(b instanceof Cliff) continue; //悬崖无独立贴图，贴地处理
                if(b instanceof StaticWall) wall(lib, b);
                else if(b instanceof StaticTree) tree(lib, b);
                else if(b instanceof Prop) prop(lib, b); //环境装饰也用方块体（baked 模型已删）
                else if(b.synthetic()) building(lib, b);
            }catch(Throwable t){
                Log.err("Flats: block @: @", b.name, t);
            }
        }
        for(UnitType t : content.units()){
            if(t == null) continue;
            try{ unit(lib, t); }catch(Throwable e){ Log.err("Flats: unit @: @", t.name, e); }
        }
    }

    // --------------------------------------------------------------- 建模

    /** 当前要写的顶点 AO（0..255），quad/side 写顶点时使用。 */
    static float ao = 255f;

    /**
     * 造一个盒子模型。顶面贴 region（宽高 = 贴图原尺寸），四侧壁用 region
     * 四边最后一排/列像素竖向拉伸。顶点顺序、绕序与法线逐字对齐 Pack.box()（本管线
     * 唯一权威参照，保证面剔除下全部可见）；数据布局与 Pack.plain 分支一致
     * （6 通道各自成块 + 法线 3 字节 + 顶点号差值）。
     * @param w,h 顶面尺寸（像素）  height 盒高（格）
     */
    private static Pack box(TextureRegion r, int w, int h, float height){
        int points = 20; //顶面4 + 四侧各4
        FloatSeq vx = new FloatSeq(points * 8); //x,y,z,u,v,nx,ny,nz（打包前中间态）
        //顶面：与 Pack.box 顶面完全同序（(0,h)→(w,h)→(w,0)→(0,0)，法线 (0,0,1)），UV = 顶点 xy
        //顶面 z 略低 0.001 格：相邻同高墙共面 z-fight 会闪出缺角
        ao = 235f;
        quad(vx, 0, h, height - 0.001f, w, h, height - 0.001f, w, 0, height - 0.001f, 0, 0, height - 0.001f, 0f, 0f, 1f,
             0f, h, w, h, w, 0f, 0f, 0f);
        //四壁：与 Pack.box 四壁同序同法线；贴图 u 沿边行程、v 固定在边缘半像素处
        //（与 baked 模型的侧壁 UV 惯例一致：duo 西壁 u=定值列、v=y；南壁 u=x、v=定值行）
        side(vx, 0, h, w, h, height, 0f, -1f, h - 0.5f);   //南壁（世界 -y）：贴图底排
        side(vx, w, h, w, 0, height, 1f, 0f, w - 0.5f);    //东壁：贴图 x=w-0.5 一列
        side(vx, w, 0, 0, 0, height, 0f, 1f, 0.5f);        //北壁（世界 +y）：贴图顶排
        side(vx, 0, 0, 0, h, height, -1f, 0f, 0.5f);       //西壁：贴图 x=0.5 一列
        //写扁平布局：6 通道各为 little-endian short 终值（plain 分支按通道成块直读）
        byte[] flat = new byte[points * 15];
        int o = 0;
        int[][] cur = new int[points][6];
        for(int i = 0; i < points; i++){
            float x = vx.items[i * 8], y = vx.items[i * 8 + 1], z = vx.items[i * 8 + 2], u = vx.items[i * 8 + 3], v = vx.items[i * 8 + 4];
            cur[i][0] = (int)Math.round(x * 16);
            cur[i][1] = (int)Math.round(y * 16);
            cur[i][2] = (int)Math.round(z * 256);
            cur[i][3] = (int)ao;
            cur[i][4] = (int)Math.round(u * 16);
            cur[i][5] = (int)Math.round(v * 16);
        }
        for(int c = 0; c < 6; c++) for(int i = 0; i < points; i++){
            int e = Mathf.clamp(cur[i][c], Short.MIN_VALUE, Short.MAX_VALUE);
            flat[o++] = (byte)e; flat[o++] = (byte)(e >> 8);
        }
        for(int i = 0; i < points; i++){
            flat[o++] = (byte)Math.round(vx.items[i * 8 + 5] * 127);
            flat[o++] = (byte)Math.round(vx.items[i * 8 + 6] * 127);
            flat[o++] = (byte)Math.round(vx.items[i * 8 + 7] * 127);
        }
        //顶点号：unfold 里 k=0 视为"新顶点"（id = next++），k>0 表示 id = next - k。
        //5 个四边形面，每面扇形三角 (f, f+1, f+2, f, f+2, f+3)：每个面发射 k = [0,0,0, 3,1,0]
        short[] ids = new short[30]; //5 面 × 2 三角
        for(int f = 0; f < 30; f += 6){
            ids[f] = 0; ids[f + 1] = 0; ids[f + 2] = 0;
            ids[f + 3] = 3; ids[f + 4] = 1; ids[f + 5] = 0;
        }
        return Pack.from(flat, ids);
    }

    /** 一个四边形面：4 顶点（位置、UV）+ 共用法线，绕序三角 (0,1,2)/(0,2,3)。 */
    private static void quad(FloatSeq vx, float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4,
                             float nx, float ny, float nz,
                             float u1, float v1, float u2, float v2, float u3, float v3, float u4, float v4){
        vx.addAll(x1, y1, z1, u1, v1, nx, ny, nz);
        vx.addAll(x2, y2, z2, u2, v2, nx, ny, nz);
        vx.addAll(x3, y3, z3, u3, v3, nx, ny, nz);
        vx.addAll(x4, y4, z4, u4, v4, nx, ny, nz);
    }

    /** 一个侧面：底边 (ax,ay)→(bx,by)，法线 (nx,ny)（世界朝外），底两端 + 顶两端。
     *  贴图 u 沿底边行程（= 边另一轴的局部坐标）、v 固定在边缘行/列 fix。
     *  顶点顺序与 Pack.box 对应壁完全一致（含两端先后）。
     *  AO：底边暗（150）顶边亮（230）—— 墙脚缝隙处自然变暗。 */
    private static void side(FloatSeq vx, float ax, float ay, float bx, float by, float h, float nx, float ny, float fix){
        //Pack.box 的南壁：(0,h)→(w,h)→(w,h,T)→(0,h,T)，u 沿 +x，v = h-e（底排）
        //东壁：(w,h)→(w,0)→(w,0,T)→(w,h,T)，u = w-e（定值列）……纵向壁 u 固定、v 沿边
        boolean alongX = Math.abs(bx - ax) > Math.abs(by - ay);
        ao = 150f;
        if(alongX){
            //横向壁：u = 局部 x（沿边）、v = fix
            vx.addAll(ax, ay, 0f, ax, fix, nx, ny, 0f);
            vx.addAll(bx, by, 0f, bx, fix, nx, ny, 0f);
            ao = 230f;
            vx.addAll(bx, by, h, bx, fix, nx, ny, 0f);
            vx.addAll(ax, ay, h, ax, fix, nx, ny, 0f);
        }else{
            //纵向壁：u = fix、v = 局部 y（沿边）
            vx.addAll(ax, ay, 0f, fix, ay, nx, ny, 0f);
            vx.addAll(bx, by, 0f, fix, by, nx, ny, 0f);
            ao = 230f;
            vx.addAll(bx, by, h, fix, by, nx, ny, 0f);
            vx.addAll(ax, ay, h, fix, ay, nx, ny, 0f);
        }
    }

    // --------------------------------------------------------------- 注册

    private static void put(Reliefs lib, String name, int w, int h, Pack p, float topH, TextureRegion reg, boolean whole){
        put(lib, name, w, h, p, topH, reg, whole, false);
    }

    private static void put(Reliefs lib, String name, int w, int h, Pack p, float topH, TextureRegion reg){
        put(lib, name, w, h, p, topH, reg, true, false);
    }

    /** unitFlag: 单位的身体/描边/武器部件 —— stand() 的 r.unit 分支按贴地/飞行高度摆放，
     *  不设这个标志会被当成建筑部件用 support() 计算位置而错位。 */
    private static void put(Reliefs lib, String name, int w, int h, Pack p, float topH, TextureRegion reg, boolean whole, boolean unitFlag){
        byte[] grid = new byte[((w + 3) / 4) * ((h + 3) / 4)];
        Arrays.fill(grid, (byte)Math.min(255, (int)(topH / 0.05f)));
        Relief r = new Relief(name, w, h, (w + 3) / 4, (h + 3) / 4, grid, p);
        r.peak = topH; r.top = topH; r.dense = 1; r.whole = whole; r.plainModel = true; //whole: 整体缩放贴地，不随高度滑条抬升
        r.unit = unitFlag;
        if(unitFlag) r.edge = 0f; //unit 部件底面高度（stand() 用 alt - edge*T 贴地）
        r.region = reg != null && reg.found() ? reg : Core.atlas.white();
        lib.byName.put(name, r);
    }

    // --------------------------------------------------------------- 墙

    private static void wall(Reliefs lib, Block b){
        //墙的 atlas 名带 variant 后缀（copper-wall1/2/3…）：每个实际绘制的 region
        //各注册一个模型，index() 才能按 region 名匹配上（主名匹配不上 variant）
        if(b instanceof StaticWall s && s.variants > 0 && s.variantRegions.length > 0){
            for(TextureRegion reg : s.variantRegions){
                if(reg == null || !reg.found()) continue;
                String pn = atlasName(reg);
                if(pn == null) pn = b.name + "-wall";
                int w = Math.max(reg.width, 1), h = Math.max(reg.height, 1);
                put(lib, pn, w, h, box(reg, w, h, WALL_H), WALL_H, reg);
            }
        }
        //大墙 -large 2x2：游戏把 64×64 贴图 split 成四块 32×32 画。注册整图模型（名字=…-large，
        //与 atlas region 同名），Reliefs.index() 会把它 split 成四块并按 quadrant 注册——
        //绘制时 Cmd 的 UV 正是 split 子块的 UV，即可命中
        if(b instanceof StaticWall s && s.large != null && s.large.found()){
            TextureRegion lg = s.large;
            int w = Math.max(lg.width, 1), h = Math.max(lg.height, 1);
            put(lib, b.name + "-large", w, h, box(lg, w, h, WALL_H), WALL_H, lg);
        }
        if(!(b instanceof StaticWall s2 && s2.variants > 0 && s2.variantRegions.length > 0)){
            TextureRegion reg = b.region;
            if(reg == null || !reg.found()) return;
            String pn = atlasName(reg);
            if(pn == null) pn = b.name;
            int w = Math.max(reg.width, 1), h = Math.max(reg.height, 1);
            put(lib, pn, w, h, box(reg, w, h, WALL_H), WALL_H, reg);
        }
    }

    /** 树木：树冠贴图方块（整株一个盒，高度走 WALL_H）。 */
    private static void tree(Reliefs lib, Block b){
        TextureRegion reg = b.variants > 0 && b.variantRegions.length > 0 ? b.variantRegions[0] : b.region;
        if(reg == null || !reg.found()) return;
        int w = Math.max(reg.width, 1), h = Math.max(reg.height, 1);
        put(lib, b.name, w, h, box(reg, w, h, WALL_H), WALL_H, reg);
    }

    /** 环境装饰（岩石/植物）：贴图方块，高度按贴图大小取 2~6 格。 */
    private static void prop(Reliefs lib, Block b){
        if(b.variants > 0 && b.variantRegions.length > 0){
            for(TextureRegion reg : b.variantRegions){
                if(reg == null || !reg.found()) continue;
                String pn = atlasName(reg);
                if(pn == null || lib.byName.containsKey(pn)) continue;
                int w = Math.max(reg.width, 1), h = Math.max(reg.height, 1);
                float ph = Math.min(6f, Math.max(2f, Math.max(w, h) / 16f));
                put(lib, pn, w, h, box(reg, w, h, ph), ph, reg, false);
            }
        }else{
            TextureRegion reg = b.region;
            if(reg == null || !reg.found()) return;
            String pn = atlasName(reg);
            if(pn == null) pn = b.name;
            int w = Math.max(reg.width, 1), h = Math.max(reg.height, 1);
            float ph = Math.min(6f, Math.max(2f, Math.max(w, h) / 16f));
            put(lib, pn, w, h, box(reg, w, h, ph), ph, reg, false);
        }
    }

    // --------------------------------------------------------------- 建筑

    private static void building(Reliefs lib, Block b){
        if(b.size <= 0) return;
        TextureRegion main = b.region != null && b.region.found() ? b.region : b.getGeneratedIcons().length > 0 ? b.getGeneratedIcons()[0] : null;
        if(main == null) return;
        int w = Math.max(main.width, 1), h = Math.max(main.height, 1);
        put(lib, b.name, w, h, box(main, w, h, BUILD_H), BUILD_H, main);
        //附加件：命名部件贴图（-top、炮塔头、旋转件），各 16px 方块
        Seq<TextureRegion> parts = new Seq<>();
        for(DrawPart part : turretParts(b)) partRegions(part, parts);
        for(TextureRegion r : parts){
            if(r == null || !r.found() || r.width < 8 || r.height < 8) continue;
            String pn = atlasName(r);
            if(pn == null || lib.byName.containsKey(pn)) continue;
            put(lib, pn, r.width, r.height, box(r, r.width, r.height, PART_H), PART_H, r, false);
        }
    }

    private static Seq<DrawPart> turretParts(Block b){
        Seq<DrawPart> out = new Seq<>();
        for(DrawBlock d : drawersOf(b)){
            if(d instanceof DrawTurret dt) out.addAll(dt.parts);
        }
        return out;
    }

    /** 建筑的绘制器（drawer 字段在 Turret / GenericCrafter 等子类上，反射统一取）。 */
    private static Seq<DrawBlock> drawersOf(Block b){
        Seq<DrawBlock> out = new Seq<>();
        try{
            java.lang.reflect.Field f = null;
            for(Class<?> c = b.getClass(); c != null && c != mindustry.ctype.UnlockableContent.class; c = c.getSuperclass()){
                try{ f = c.getDeclaredField("drawer"); break; }catch(NoSuchFieldException ignored){}
            }
            if(f == null) return out;
            f.setAccessible(true);
            Object d = f.get(b);
            if(d instanceof DrawBlock db) out.add(db);
        }catch(Throwable ignored){}
        return out;
    }

    private static void partRegions(DrawPart p, Seq<TextureRegion> out){
        if(p instanceof RegionPart rp){
            for(TextureRegion r : rp.regions) if(r != null && r.found()) out.add(r);
        }
    }

    private static String atlasName(TextureRegion r){
        return r instanceof TextureAtlas.AtlasRegion a ? a.name : null;
    }

    // --------------------------------------------------------------- 单位

    private static void unit(Reliefs lib, UnitType t){
        if(t.region == null || !t.region.found()) return;
        int w = Math.max(t.region.width, 1), h = Math.max(t.region.height, 1);
        put(lib, t.name, w, h, box(t.region, w, h, UNIT_H), UNIT_H, t.region, true, true);
        //黑描边底座：贴单位轮廓贴图，7px 高
        if(t.outlineRegion != null && t.outlineRegion.found()){
            int ow = Math.max(t.outlineRegion.width, 1), oh = Math.max(t.outlineRegion.height, 1);
            put(lib, t.name + "-outline", ow, oh, box(t.outlineRegion, ow, oh, BASE_H), BASE_H, t.outlineRegion, false, true);
        }
        //武器贴图：16px 方块（-relief3d 里武器名即贴图名）
        for(Weapon wep : t.weapons){
            if(wep == null || wep.region == null || !wep.region.found()) continue;
            String pn = atlasName(wep.region);
            if(pn == null || lib.byName.containsKey(pn)) continue;
            put(lib, pn, wep.region.width, wep.region.height, box(wep.region, wep.region.width, wep.region.height, PART_H), PART_H, wep.region, false, true);
        }
    }
}
