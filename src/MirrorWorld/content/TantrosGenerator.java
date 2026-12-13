package MirrorWorld.content;

import arc.math.Mathf;
import arc.struct.Seq;
import arc.util.Log;
import mindustry.content.Blocks;
import mindustry.maps.planet.TantrosPlanetGenerator;
import mindustry.world.Block;
import mindustry.world.Tile;

/**
 * 坦特罗斯生成器（墙壁生成逐行照抄原版 TantrosPlanetGenerator）。
 *
 * 原版结构 = genTile 阶段的装饰（红藻 10% / 紫灌木 3% / 黄珊瑚 0.2%，由 super 完成）
 * + generate() 的边缘 darkness 墙 pass（redmat / bluemat 的 wall 为 air，实际无墙）
 * + placeLaunchLoadout(地图中心)。
 * 即：原版坦特罗斯没有任何墙壁，本类不再额外封边或造墙。
 *
 * 本子类只保留可玩性必需的处理：
 *   - 原版 ores 噪声矿（铜 / 铅 / 钛 / 煤）；
 *   - 核心平台保障：中心半径内强制红藻陆地并净空（水星球必要处理）；
 *   - 必要资源保障：噪声漏掉的矿补放裸露矿簇，每个区块资源齐备。
 */
public class TantrosGenerator extends TantrosPlanetGenerator {

    @Override
    protected void generate(){
        // 原版：装饰在 genTile（rand.chance），darkness 边缘墙 pass，placeLaunchLoadout(中心)
        super.generate();

        try{
            int cx = width / 2, cy = height / 2;

            // 1) 原版 ores 噪声矿（必要资源：铜 / 铅 / 钛 / 煤）
            ores(Seq.with(Blocks.oreCopper, Blocks.oreLead, Blocks.oreTitanium, Blocks.oreCoal));

            // 2) 降落平台保障与净空带（水星球上保证核心落点可玩）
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

            // 3) 必要资源保障：噪声漏掉的就补一簇裸露矿
            ensureBareOres(cx, cy);
        }catch(Throwable e){
            // 生成装饰/平台失败不影响地图可用性
            Log.err("TantrosGenerator generate failed", e);
        }
    }

    /** 保证每种必要矿物都在本区块裸露出现：数量不足时在开阔地板上补放。 */
    private void ensureBareOres(int cx, int cy){
        Block[] need = {Blocks.oreCopper, Blocks.oreLead, Blocks.oreTitanium, Blocks.oreCoal};
        for(Block type : need){
            int count = 0;
            for(Tile tile : tiles){
                if(tile.overlay() == type && tile.block() == Blocks.air) count++;
            }
            if(count >= 8) continue;

            int want = Math.min(12, 12 - count);
            int placed = 0, attempts = 0;
            while(placed < want && attempts < 800){
                attempts++;
                int x = 4 + rand.nextInt(Math.max(1, width - 8));
                int y = 4 + rand.nextInt(Math.max(1, height - 8));
                Tile t = tiles.getn(x, y);
                if(t == null || t.build != null || t.block() != Blocks.air) continue;
                if(t.overlay() != Blocks.air) continue;
                if(!t.floor().hasSurface() || t.floor().isLiquid) continue;
                if(Mathf.within(x, y, cx, cy, 9f)) continue;
                t.setOverlay(type);
                placed++;
            }
        }
    }
}
