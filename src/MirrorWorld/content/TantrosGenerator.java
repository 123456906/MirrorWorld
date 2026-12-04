package MirrorWorld.content;

import arc.math.Mathf;
import arc.struct.Seq;
import mindustry.content.Blocks;
import mindustry.maps.planet.TantrosPlanetGenerator;
import mindustry.world.Block;
import mindustry.world.Tile;

/**
 * 坦特罗斯正式化生成器。
 * 只使用原版方块：保留原版的地表/植被分布，补充原版矿石并封闭地图边界。
 */
public class TantrosGenerator extends TantrosPlanetGenerator {

    @Override
    protected void generate(){
        super.generate();

        // 原版矿石：铜 / 铅 / 钛，只铺在有地表的地板上
        ores(Seq.with(Blocks.oreCopper, Blocks.oreLead, Blocks.oreTitanium));

        // 核心降落区保持干净，不在发射台附近铺矿
        pass((x, y) -> {
            if(Mathf.within(x, y, width / 2f, height / 2f, 10f)){
                ore = Blocks.air;
            }
        });

        // 封闭地图边界，避免单位从边缘卡出
        for(int x = 0; x < width; x++){
            seal(tiles.getn(x, 0));
            seal(tiles.getn(x, height - 1));
        }
        for(int y = 0; y < height; y++){
            seal(tiles.getn(0, y));
            seal(tiles.getn(width - 1, y));
        }
    }

    private void seal(Tile tile){
        if(tile == null || tile.floor() == null || tile.floor().isLiquid) return;
        if(tile.block() != Blocks.air) return;

        Block wall = tile.floor().asFloor().wall;
        tile.setBlock(wall != null && wall != Blocks.air ? wall : Blocks.stoneWall);
    }
}
