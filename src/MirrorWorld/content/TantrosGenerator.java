package MirrorWorld.content;

import arc.math.Mathf;
import arc.math.geom.Geometry;
import arc.math.geom.Point2;
import arc.struct.Seq;
import arc.util.Log;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.maps.planet.TantrosPlanetGenerator;
import mindustry.world.Block;
import mindustry.world.Tile;

/**
 * 坦特罗斯生成器。
 *
 * 原版结构 = genTile 阶段的装饰（红藻 10% / 紫灌木 3% / 黄珊瑚 0.2%，由 super 完成）
 * + generate() 的 darkness 边缘墙 pass + placeLaunchLoadout(地图中心) + ores 噪声矿。
 *
 * 注意：原版坦特罗斯的墙 pass 实际无效——redmat / bluemat 的 wall 字段是 air，
 * 所以"block = floor.wall"什么都不放。本类照抄原版墙 pass 的结构（d8 邻域 darkness
 * 检测），但把墙映射为本星球真实存在的 Prop 墙（红藻→红海藻、蓝藻→紫灌木/黄珊瑚），
 * 并加噪声礁石簇让海藻成片生长，形成正常、自然的墙壁。
 *
 * 本子类保留的可玩性处理：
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

            // 2) 正常墙壁生成（结构照抄原版 darkness 边缘墙 pass）
            pass((x, y) -> {
                if(block != Blocks.air) return;
                if(Mathf.dst(x, y, cx, cy) < 11f) return; // 核心平台周围保持开阔

                Block wall = wallFor();
                if(wall == Blocks.air) return;

                // 原版结构：8 邻域 darkness > 0（地图边缘暗域）→ 放墙
                float max = 0;
                for(Point2 p : Geometry.d8){
                    max = Math.max(max, Vars.world.getDarkness(x + p.x, y + p.y));
                }
                if(max > 0){
                    block = wall;
                    return;
                }

                // 噪声礁石簇：海藻 / 珊瑚成片生长，形成天然壁垒
                float n = noise(x, y, 30f, 1f);
                if(n > 0.55f || (n > 0.48f && rand.chance(0.35f))){
                    block = wall;
                }
            });

            // 3) 降落平台保障与净空带（水星球上保证核心落点可玩，兜底清掉墙）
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

            // 4) 必要资源保障：噪声漏掉的就补一簇裸露矿
            ensureBareOres(cx, cy);
        }catch(Throwable e){
            // 生成装饰/平台失败不影响地图可用性
            Log.err("TantrosGenerator generate failed", e);
        }
    }

    /** 按地板类型取本星球的正常墙（Prop）：红藻→红海藻，蓝藻→紫灌木 / 黄珊瑚。 */
    private Block wallFor(){
        if(floor == Blocks.bluemat){
            return rand.chance(0.15f) ? Blocks.yellowCoral : Blocks.purbush;
        }
        if(floor == Blocks.redmat){
            return Blocks.redweed;
        }
        return Blocks.air;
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
