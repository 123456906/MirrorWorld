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
 *   单位身体 12px（1.5 格）+ 黑色描边底座 7px（0.875 格）。
 * 树木 / 岩石 / 水晶等环境装饰保留 Relief3D 原模型。
 */
final class Flats{
    /** 固定高度，单位 = 游戏格（顶点 z 通道直接是格）：墙 50px=6.25、建筑 32px=4、
     *  部件 16px=2、单位身体 12px=1.5、描边底座 7px=0.875。 */
    static final float WALL_H = 6.25f, BUILD_H = 4f, PART_H = 2f, UNIT_H = 1.5f, BASE_H = 0.875f;

    private Flats(){}

    /** 这是不是 Flats 生成的方块体（顶点高度已是格，绘制时不再乘高度倍率）。 */
    static boolean flat(Relief r){ return r != null && r.plainModel; }

    /** Scene 构造时调用一次（atlas 与 lib 均已就绪）。 */
    static void generate(Reliefs lib){
        for(Block b : content.blocks()){
            if(b == null) continue;
            try{
                if(b instanceof StaticWall || b instanceof Cliff) wall(lib, b);
                else if(b.synthetic() || b instanceof Prop) building(lib, b);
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

    /**
     * 造一个盒子模型。顶面贴 region（宽高 = 贴图原尺寸），四侧壁用 region
     * 四边最后一排像素竖向拉伸（u 沿边方向、v 用边缘处的定值）。
     * @param w,h 顶面尺寸（像素）  height 盒高（像素）  ao 顶点环境光遮蔽(0..255)
     */
    private static Pack box(TextureRegion r, int w, int h, float height){
        int points = 20; //顶面4 + 四侧各4
        byte[] flat = new byte[points * 15];
        short[] ids = new short[30]; //5 面 × 2 三角
        FloatSeq vx = new FloatSeq(points * 8); //x,y,z,u,v,nx,ny,nz（打包前中间态）
        //a_pic 是模型局部像素坐标（shader 除以 u_size 后映射到 region），顶面全贴图、
        //四侧贴四边最后一排/列像素：u 或 v 固定在边缘半像素处
        top(vx, 0, 0, w, h, height);
        side(vx, 0, 0, w, 0, height, 0, w, h - 0.5f, false, false); //南壁：局部 v 取 h-0.5（贴图 y=0 是 v 高端）
        side(vx, w, 0, w, h, height, 0, h, w - 0.5f, true, false);  //东壁：局部 u 取 w-0.5
        side(vx, w, h, 0, h, height, 0, w, 0.5f, false, false);     //北壁：局部 v 取 0.5
        side(vx, 0, h, 0, 0, height, 0, h, 0.5f, true, false);      //西壁：局部 u 取 0.5
        //写扁平布局：6 通道各为 little-endian short 终值（plain 分支直读，无 zigzag/delta）
        int o = 0;
        for(int i = 0; i < points; i++){
            float x = vx.items[i * 8], y = vx.items[i * 8 + 1], z = vx.items[i * 8 + 2], u = vx.items[i * 8 + 3], v = vx.items[i * 8 + 4];
            int[] cur = {(int)Math.round(x * 16), (int)Math.round(y * 16), (int)Math.round(z * 256), 255, (int)Math.round(u * 16), (int)Math.round(v * 16)};
            for(int c = 0; c < 6; c++){
                int e = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, cur[c]));
                flat[o++] = (byte)e; flat[o++] = (byte)(e >> 8);
            }
            float nx = vx.items[i * 8 + 5], ny = vx.items[i * 8 + 6], nz = vx.items[i * 8 + 7];
            flat[o++] = (byte)Math.round(nx * 127); flat[o++] = (byte)Math.round(ny * 127); flat[o++] = (byte)Math.round(nz * 127);
        }
        //顶点号：unfold 读 k=0 视为"新顶点"（id = next++）。全 0 即顺序顶点 0..n
        java.util.Arrays.fill(ids, (short)0);
        return Pack.from(flat, ids);
    }

    /** 顶面 4 顶点（南西、南东、北东、北西），局部 UV = 顶点 xy。 */
    private static void top(FloatSeq vx, int x0, int y0, int x1, int y1, float h){
        vx.addAll(x0, y0, h, x0, y0, 0f, 0f, 1f);
        vx.addAll(x1, y0, h, x1, y0, 0f, 0f, 1f);
        vx.addAll(x1, y1, h, x1, y1, 0f, 0f, 1f);
        vx.addAll(x0, y1, h, x0, y1, 0f, 0f, 1f);
    }

    /** 一个侧面 4 顶点（底两端 + 顶两端）。a_pic 的 u 沿边方向走 0..len，
     *  v 固定在边缘半像素处（贴原贴图四边的最后一排/列像素）。vertical: 边沿 y 轴。 */
    private static void side(FloatSeq vx, int ax, int ay, int bx, int by, float h, float u0, float u1, float fix, boolean vertical, boolean unused){
        //法线 = 边的垂直方向（朝外）
        float ex = bx - ax, ey = by - ay;
        float nx, ny;
        if(Math.abs(ex) > Math.abs(ey)){ nx = 0f; ny = ex > 0 ? 1f : -1f; }
        else{ nx = ey > 0 ? 1f : -1f; ny = 0f; }
        float vLow = vertical ? ax + 0.5f : ay + 0.5f, vHigh = vLow; //横向：固定局部 x；纵向：固定局部 y
        vx.addAll(ax, ay, 0f, u0, vLow, nx, ny, 0f);
        vx.addAll(bx, by, 0f, u1, vLow, nx, ny, 0f);
        vx.addAll(bx, by, h, u1, vHigh, nx, ny, 0f);
        vx.addAll(ax, ay, h, u0, vHigh, nx, ny, 0f);
    }

    // --------------------------------------------------------------- 注册

    private static void put(Reliefs lib, String name, int w, int h, Pack p, float topH, TextureRegion reg, boolean whole){
        byte[] grid = new byte[((w + 3) / 4) * ((h + 3) / 4)];
        Arrays.fill(grid, (byte)Math.min(255, (int)(topH / 0.05f)));
        Relief r = new Relief(name, w, h, (w + 3) / 4, (h + 3) / 4, grid, p);
        r.peak = topH; r.top = topH; r.dense = 1; r.whole = whole; r.plainModel = true; //whole: 整体缩放贴地，不随高度滑条抬升
        r.region = reg != null && reg.found() ? reg : Core.atlas.white();
        lib.byName.put(name, r);
    }

    private static void put(Reliefs lib, String name, int w, int h, Pack p, float topH, TextureRegion reg){
        put(lib, name, w, h, p, topH, reg, true);
    }

    // --------------------------------------------------------------- 墙

    private static void wall(Reliefs lib, Block b){
        TextureRegion reg = wallRegion(b);
        if(reg == null || !reg.found()) return;
        int w = Math.max(reg.width, 1), h = Math.max(reg.height, 1);
        put(lib, b.name, w, h, box(reg, w, h, WALL_H), WALL_H, reg);
    }

    private static TextureRegion wallRegion(Block b){
        if(b instanceof StaticWall s) return s.variants > 0 && s.variantRegions.length > 0 ? s.variantRegions[0] : s.region;
        return b.region;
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
        put(lib, t.name, w, h, box(t.region, w, h, UNIT_H), UNIT_H, t.region);
        //黑描边底座：贴单位轮廓贴图，7px 高
        if(t.outlineRegion != null && t.outlineRegion.found()){
            int ow = Math.max(t.outlineRegion.width, 1), oh = Math.max(t.outlineRegion.height, 1);
            put(lib, t.name + "-outline", ow, oh, box(t.outlineRegion, ow, oh, BASE_H), BASE_H, t.outlineRegion, false);
        }
        //武器贴图：16px 方块（-relief3d 里武器名即贴图名）
        for(Weapon wep : t.weapons){
            if(wep == null || wep.region == null || !wep.region.found()) continue;
            String pn = atlasName(wep.region);
            if(pn == null || lib.byName.containsKey(pn)) continue;
            put(lib, pn, wep.region.width, wep.region.height, box(wep.region, wep.region.width, wep.region.height, PART_H), PART_H, wep.region, false);
        }
    }
}
