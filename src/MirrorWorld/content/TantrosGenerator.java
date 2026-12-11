package MirrorWorld.content;

import arc.math.Mathf;
import arc.math.geom.Geometry;
import arc.math.geom.Point2;
import arc.struct.Seq;
import arc.util.Log;
import mindustry.content.Blocks;
import mindustry.maps.planet.TantrosPlanetGenerator;
import mindustry.world.Block;
import mindustry.world.Tile;

/**
 * 坦特罗斯“更完美”生成器（仅原版方块）：
 *   - 原版矿脉（铜 / 铅 / 钛），噪声驱动；
 *   - 中央降落平台保障：核心半径内强制红藻陆地并净空，避免核心落在
 *     深水或墙体内部；
 *   - 岸线美化：红草贴岸、黄珊瑚点缀、紫灌木散布；
 *   - 边界封闭，防止单位卡出地图。
 */
public class TantrosGenerator extends TantrosPlanetGenerator {

    @Override
    protected void generate(){
        super.generate();

        try{
            int cx = width / 2, cy = height / 2;

            // 1) 原版矿脉
            ores(Seq.with(Blocks.oreCopper, Blocks.oreLead, Blocks.oreTitanium));

            // 2) 降落平台保障与净空带
            pass((x, y) -> {
                float d = Mathf.dst(x, y, cx, cy);
                if(d > 10f) return;
                if(block instanceof mindustry.world.blocks.storage.CoreBlock) return;
                if(d < 6.5f){
                    floor = Blocks.redmat;
                    block = Blocks.air;
                    ore = Blocks.air;
                }else{
                    block = Blocks.air;
                }
            });

            // 3) 岸线美化
            pass((x, y) -> {
                if(block instanceof mindustry.world.blocks.storage.CoreBlock) return;

                if(floor == Blocks.redmat){
                    boolean coast = false;
                    for(Point2 p : Geometry.d4){
                        Tile nt = tiles.get(x + p.x, y + p.y);
                        if(nt != null && nt.floor() == Blocks.bluemat) coast = true;
                    }
                    if(coast && noise(x, y, 23f, 1f) > 0.35f){
                        block = Blocks.redweed;
                    }
                }else if(floor == Blocks.bluemat){
                    boolean coast = false;
                    for(Point2 p : Geometry.d4){
                        Tile nt = tiles.get(x + p.x, y + p.y);
                        if(nt != null && (nt.floor() == Blocks.redmat || nt.floor() == Blocks.darksand)) coast = true;
                    }
                    if(coast && noise(x + 999f, y, 26f, 1f) > 0.55f){
                        block = Blocks.yellowCoral;
                    }else if(!coast && noise(x, y - 999f, 34f, 1f) > 0.8f){
                        block = Blocks.purbush;
                    }
                }
            });

            // 4) 封闭地图边界，避免单位从边缘卡出
            for(int x = 0; x < width; x++){
                seal(tiles.getn(x, 0));
                seal(tiles.getn(x, height - 1));
            }
            for(int y = 0; y < height; y++){
                seal(tiles.getn(0, y));
                seal(tiles.getn(width - 1, y));
            }
        }catch(Throwable e){
            // 生成装饰/平台失败不影响地图可用性
            Log.err("TantrosGenerator decoration pass failed", e);
        }
    }

    private void seal(Tile tile){
        if(tile == null || tile.floor() == null || tile.floor().isLiquid) return;
        if(tile.block() != Blocks.air) return;
        if(tile.block() instanceof mindustry.world.blocks.storage.CoreBlock) return;

        Block wall = tile.floor().asFloor().wall;
        tile.setBlock(wall != null && wall != Blocks.air ? wall : Blocks.stoneWall);
    }
}
