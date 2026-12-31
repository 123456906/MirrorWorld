package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.geom.Rect;
import arc.util.Log;
import arc.util.Tmp;
import mindustry.Vars;
import mindustry.gen.Groups;
import mindustry.graphics.Layer;
import mindustry.world.Tile;

import static mindustry.Vars.*;

/**
 * 伪3D挤出效果（用户规格）：
 *  - 建筑：贴图最边缘一格像素向下拉 32 格像素
 *  - 墙壁：最边缘一格像素向下拉 50 格像素
 *  - 单位：本体厚 10 格像素，描边厚 5 格像素（与墙壁同法）
 *
 * 实现方式：把贴图底部一行（边缘行）像素单独取样，向下拉伸出"侧面"，
 * 乘上暗色即得到正交伪3D的侧立面。Mindustry 精灵为 2x 素材，
 * 1 格像素 = 0.5 世界单位（region.height*2 = 精灵像素高）。
 */
public final class MrFake3D {

    public static final String SETTING_3D = "mirrorworld-fake3d";

    /** Mindustry 精灵是 2x 分辨率：1 精灵像素 = 0.5 世界单位 */
    private static final float PX = 0.5f;
    /** 建筑挤出深度：32 格像素 */
    private static final float BUILDING_DEPTH = 32f * PX;
    /** 墙壁挤出深度：50 格像素 */
    private static final float WALL_DEPTH = 50f * PX;
    /** 单位本体厚度：10 格像素 */
    private static final float UNIT_DEPTH = 10f * PX;
    /** 单位描边厚度：5 格像素 */
    private static final float OUTLINE_DEPTH = 5f * PX;

    /** 侧立面暗色（乘在原贴图颜色上） */
    private static final float SIDE_R = 0.55f, SIDE_G = 0.50f, SIDE_B = 0.62f;

    private static final Rect cull = new Rect();
    private static boolean enabled, hooks;

    private MrFake3D(){
    }

    public static boolean enabled(){
        return enabled;
    }

    public static void setEnabled(boolean v){
        enabled = v;
        Core.settings.put(SETTING_3D, v);
    }

    public static void init(){
        if(hooks || Vars.headless) return;
        hooks = true;
        enabled = Core.settings.getBool(SETTING_3D, false);
        Eventsignup();
        Log.info("[MirrorWorld] fake3d ready, enabled=" + enabled);
    }

    private static void Eventsignup(){
        // 建筑 + 墙壁挤出：位于地板之上、方块之下
        Draw.draw(Layer.blockUnder, MrFake3D::drawTileSkirts);

        // 单位挤出：在地面单位层/飞行层下方一点点
        Draw.draw(Layer.groundUnit - 0.5f, () -> drawUnitSkirts(false));
        Draw.draw(Layer.flyingUnit - 0.5f, () -> drawUnitSkirts(true));
    }

    /** 建筑与墙壁的底部边缘拉伸。 */
    private static void drawTileSkirts(){
        if(!enabled || Core.camera == null) return;

        Core.camera.bounds(Tmp.r1);
        cull.set(Tmp.r1);

        int minx = Math.max(0, (int)(cull.x / tilesize) - 1);
        int miny = Math.max(0, (int)(cull.y / tilesize) - 1);
        int maxx = Math.min(world.width() - 1, (int)((cull.x + cull.width) / tilesize) + 1);
        int maxy = Math.min(world.height() - 1, (int)((cull.y + cull.height) / tilesize) + 1);

        Draw.color(SIDE_R, SIDE_G, SIDE_B, 1f);
        for(int x = minx; x <= maxx; x++){
            for(int y = miny; y <= maxy; y++){
                Tile tile = world.tile(x, y);
                if(tile == null || tile.block() == null || tile.block().isAir()) continue;

                if(tile.build != null && tile.build.tile == tile){
                    // 建筑：中心瓦片画一次，深度 32px
                    skirt(tile.block().region, tile.worldx() + tile.block().offset,
                        tile.worldy() + tile.block().offset, BUILDING_DEPTH);
                }else if(tile.build == null && tile.block().solid){
                    // 墙壁：逐瓦片，深度 50px
                    skirt(tile.block().region, tile.worldx(), tile.worldy(), WALL_DEPTH);
                }
            }
        }
        Draw.color();
    }

    /** 单位的本体与描边挤出。 */
    private static void drawUnitSkirts(boolean flying){
        if(!enabled || Core.camera == null) return;

        Core.camera.bounds(Tmp.r1);
        cull.set(Tmp.r1).grow(64f);

        Draw.color(SIDE_R, SIDE_G, SIDE_B, 1f);
        for(var unit : Groups.unit){
            if(unit.isFlying() != flying) continue;
            if(!cull.contains(unit.x, unit.y)) continue;

            var type = unit.type;
            if(type == null) continue;

            // 描边挤出（更浅、先画）
            if(type.outlineRegion != null && type.outlineRegion.found()){
                skirt(type.outlineRegion, unit.x, unit.y, OUTLINE_DEPTH);
            }
            // 本体挤出
            if(type.region != null){
                skirt(type.region, unit.x, unit.y, UNIT_DEPTH);
            }
        }
        Draw.color();
    }

    /**
     * 把 region 的最底部一行精灵像素取样，从贴图底边向下拉伸 depth 世界单位。
     * region 高度是世界单位；精灵像素高 = region.height * 2（2x 素材）。
     */
    private static void skirt(TextureRegion region, float x, float y, float depth){
        if(region == null || depth <= 0f) return;

        float h = region.height;
        if(h <= 0f) return;

        // 底部一行像素的 v 区间：[v, v + (v2-v)/spritePx]
        float rowV = (region.v2 - region.v) / (h * 2f);
        Tmp.tr1.set(region);
        Tmp.tr1.v2 = Tmp.tr1.v + rowV;

        // 从贴图底边向下延伸 depth
        Draw.rect(Tmp.tr1, x, y - h / 2f - depth / 2f, region.width, depth);
    }
}
