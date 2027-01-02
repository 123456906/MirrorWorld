package MirrorWorld.content;

import arc.Events;
import arc.graphics.Color;
import mindustry.graphics.MultiPacker;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.geom.Vec3;
import arc.struct.ObjectSet;
import arc.util.Timer;
import arc.util.noise.Simplex;
import mindustry.content.Items;
import mindustry.content.StatusEffects;
import mindustry.game.EventType.Trigger;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.graphics.CacheLayer;
import mindustry.graphics.Layer;
import mindustry.type.Liquid;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.blocks.environment.Floor;
import mindustry.world.blocks.environment.OreBlock;
import mindustry.world.blocks.environment.Prop;
import mindustry.world.blocks.environment.ShallowLiquid;
import mindustry.world.blocks.environment.StaticWall;
import mindustry.world.blocks.environment.TreeBlock;
import mindustry.type.Item;
import mindustry.type.StatusEffect;

import static MirrorWorld.content.MrItems.*;
import static mindustry.Vars.world;

/**
 * 反地球（Antichthon）全部地形内容，单文件版。
 *
 * 包含：
 *   1. 原有地形与液氮（未改动）
 *   2. 绯红菌：绯红菌地毯，踩在上面的建筑每 2 秒掉 10 血
 *   3. 第二种墙壁生成：峰脊墙脉 + 团块菌室（与原有的黑暗度判定并存）
 *   4. 蘑菇簇 / 石头 / 巨型蘑菇（TreeBlock）
 *
 * 在 PlanetGenerator.genTile 里的接法（原有的黑暗度判定保持不动，只补 else if）：
 *
 *   public void genTile(Vec3 position, TileGen tile){
 *       tile.floor = getBlock(position, false);
 *       tile.block = tile.floor.asFloor().wall;
 *
 *       // 你原有的黑暗度判定
 *       if(darkness > threshold){
 *           tile.block = AntichthonBlocks.crimsonCarpetWall;
 *       }
 *       // 新增：第二种墙壁生成
 *       else if(AntichthonBlocks.veinWall(position, seed + 41, 9f, 0.86f)){
 *           tile.block = AntichthonBlocks.crimsonVeinWall;
 *       }
 *       else if(AntichthonBlocks.blobWall(position, seed + 77, 6f, 0.74f)){
 *           tile.block = AntichthonBlocks.crimsonBloomWall;
 *       }
 *       else{
 *           tile.block = Blocks.air;
 *       }
 *
 *       // 空地上撒装饰
 *       if(tile.block == Blocks.air){
 *           if(scatter(position, seed + 913, 26f, 0.90f)) tile.block = crimsonMushroomCluster;
 *           else if(scatter(position, seed + 517, 34f, 0.88f)) tile.block = crimsonRock;
 *           else if(scatter(position, seed + 631, 60f, 0.955f)) tile.block = giantMushroom;
 *       }
 *   }
 *
 * 想让菌脉压过暗墙，就把 else if 改成 if。
 */
public class AntichthonBlocks {
    public static Liquid liquidCO2;

    public static Floor co2Shallow, co2Deep;

    /* ================= 自然矿物地板（OreBlock：可被钻头开采） ================= */
    public static OreBlock oreBauxite, oreNickel, oreTungsten, oreLimonite, oreMolybdenum, oreUranium;

    /* ================= 镜潮流体湖（液体地板，泵可取液） ================= */
    public static Floor mirrorShallow, mirrorDeep;
    public static Floor lumenShallow, lumenDeep;
    public static Floor voidShallow, voidDeep;
    public static Floor moltenShallow, moltenDeep;
    public static Floor phaseShallow, phaseDeep;
    public static Floor cryoShallow, cryoDeep;

    public static Floor redSand, darkRedSand, rustyGravel, redRock, hematiteRock;
    /** 冰盖外缘的霜覆红沙：红沙与干冰的过渡色，避免暖橙与冷蓝硬切 */
    public static Floor frostedSand;
    public static Floor dryIce, deepDryIce, paleMoss, deepPaleMoss, olivineSand, lichen;
    /** 极地低地的靛蓝干冰 / 深靛干冰：给两极补充冷色层次 */
    public static Floor indigoIce, deepIndigoIce;
    /** 镜面金属地板：只在极地低地生成，会反射其上的单位外观 */
    public static Floor mirrorMetalFloor;

    /* ================= 绯红菌 ================= */
    public static CrimsonFloor crimsonCarpet;
    public static StaticWall crimsonCarpetWall;
    /** 第二种墙壁生成用的墙：绯红脉墙、绯红菌簇墙 */
    public static StaticWall crimsonVeinWall, crimsonBloomWall;

    /* ================= 装饰 ================= */
    public static Prop crimsonMushroomCluster, crimsonRock, paleRock, giantMushroomStump;
    /** 巨型蘑菇：沿用原版松树的 TreeBlock 类型 */
    public static TreeBlock giantMushroom;

    /* ================= 地形伤害参数（运行时可改） ================= */
    public static float crimsonDamage = 10f;
    public static float crimsonWallDamage = 10f;
    public static float crimsonDamageInterval = 2f;

    /** 算作“会伤人的墙面”的方块；默认只认绯红菌系，避免全图贴石头都掉血 */
    public static final ObjectSet<Block> crimsonWalls = new ObjectSet<>();

    /** 带伤害属性的地板 */
    public static class CrimsonFloor extends Floor {
        public float buildDamage = 10f;
        public CrimsonFloor(String name){
            super(name);
        }
    }

    /** 镜面地板：用于“踩上去才能使用的镜面按钮”判定与反射绘制。 */
    public static class MirrorFloor extends Floor {
        public MirrorFloor(String name){
            super(name);
        }
    }

    private static boolean damageTaskReady = false;
    private static boolean loaded;

    public static void load() {
        if(loaded) return;
        loaded = true;

        // 地形里的液体地板要引用 MrItems 的流体，先确保物品/流体已创建（幂等）
        MrItems.load();

        liquidCO2 = new Liquid("liquid-co2", Color.valueOf("6773D6")) {{
            heatCapacity = 0.6f;
            temperature = 0.1f;
            effect = StatusEffects.freezing;
            alwaysUnlocked = true;
            boilPoint = 0.85f;
        }};

        co2Shallow = new ShallowLiquid("co2-shallow") {{
            speedMultiplier = 0.8f;
            statusDuration = 50f;
            albedo = 0.9f;
            supportsOverlay = true;
            cacheLayer = CacheLayer.water;
            liquidDrop = liquidCO2;
            variants = 0;
            // 星球视图：浅海亮靛蓝（mapColor 会被 a=1-albedo 覆盖 alpha，这里只取 rgb）
            mapColor.set(Color.valueOf("7d8ee8"));
        }};

        co2Deep = new Floor("co2-deep") {{
            speedMultiplier = 0.18f;
            variants = 0;
            status = StatusEffects.freezing;
            statusDuration = 140f;
            drownTime = 200f;
            liquidDrop = liquidCO2;
            liquidMultiplier = 1.5f;
            isLiquid = true;
            cacheLayer = CacheLayer.water;
            albedo = 0.9f;
            supportsOverlay = true;
            // 星球视图：深海深靛蓝，与亮色陆地形成赛普罗式海陆对比
            mapColor.set(Color.valueOf("39418f"));
        }};

        /* ================= 自然矿物地板 ================= */
        oreBauxite = ore("ore-bauxite", bauxite, 0.80f, 24f);
        oreLimonite = ore("ore-limonite", limoniteOre, 0.84f, 26f);
        oreNickel = ore("ore-nickel", nickelOre, 0.82f, 26f);
        oreTungsten = ore("ore-tungsten", tungstenOre, 0.84f, 28f);
        oreMolybdenum = ore("ore-molybdenum", molybdenumOre, 0.86f, 30f);
        oreUranium = ore("ore-uranium", uraniumOre, 0.88f, 32f);

        /* ================= 镜潮流体湖 ================= */
        mirrorDeep = deepLiquid("mirror-fluid-deep", mirrorFluid, StatusEffects.wet, CacheLayer.water, "5a8ac880");
        mirrorShallow = shallowLiquid("mirror-fluid-shallow", mirrorFluid, CacheLayer.water, "9fd8ff80");

        lumenDeep = deepLiquid("lumen-solution-deep", lumenSolution, StatusEffects.wet, CacheLayer.water, "7a9a4a80");
        lumenShallow = shallowLiquid("lumen-solution-shallow", lumenSolution, CacheLayer.water, "d8ff9f80");

        voidDeep = deepLiquid("void-essence-deep", voidEssence, StatusEffects.wet, CacheLayer.water, "4a2a6a80");
        voidShallow = shallowLiquid("void-essence-shallow", voidEssence, CacheLayer.water, "6a3a9a80");

        moltenDeep = deepLiquid("molten-mirror-deep", moltenMirror, StatusEffects.melting, CacheLayer.slag, "c86a2a80");
        moltenShallow = shallowLiquid("molten-mirror-shallow", moltenMirror, CacheLayer.slag, "ffb06680");

        phaseDeep = deepLiquid("phase-solvent-deep", phaseSolvent, StatusEffects.wet, CacheLayer.water, "4a5a9a80");
        phaseShallow = shallowLiquid("phase-solvent-shallow", phaseSolvent, CacheLayer.water, "8fa8ff80");

        cryoDeep = deepLiquid("cryo-prism-deep", cryoPrism, StatusEffects.freezing, CacheLayer.cryofluid, "6a9aa880");
        cryoShallow = shallowLiquid("cryo-prism-shallow", cryoPrism, CacheLayer.cryofluid, "b8f4ff80");

        redSand = floor("red-sand", "b05a3a", "8a4530", 3);
        // 红沙可直接被钻头开采出沙子（原版沙子，硬度 0）
        redSand.itemDrop = Items.sand;
        darkRedSand = floor("dark-red-sand", "8a3a25", "5a2518", 3);
        rustyGravel = floor("rusty-gravel", "9a5a3a", "6a3a25", 3);
        redRock = floor("red-rock", "6a3025", "4a2018", 2);
        hematiteRock = floor("hematite-rock", "4a1a15", "2a0e08", 2);
        frostedSand = floor("frosted-sand", "b68d84", "b28a82", 3, new Color(0.73f, 0.58f, 0.54f, 1f));
        // 干冰两层在星球视图必须拉开：dryIce 带明显青蓝灰，deepDryIce 接近纯白
        dryIce = floor("dry-ice", "d8e4f0", "a8b8c8", 3, new Color(0.72f, 0.78f, 0.86f, 1f));
        deepDryIce = floor("deep-dry-ice", "eef4fc", "c8d8e8", 2, new Color(0.97f, 0.98f, 1.00f, 1f));
        // 极地靛蓝干冰：干冰本身偏白，只带一点很淡的靛蓝；星球地图色单独指定，避免被 createIcons 覆盖
        indigoIce = floor("indigo-ice", "bcc2d6", "a1a9be", 3, new Color(0.62f, 0.68f, 0.92f, 1f));
        deepIndigoIce = floor("deep-indigo-ice", "aab1cc", "929bb5", 2, new Color(0.48f, 0.54f, 0.82f, 1f));
        // 冰盖/霜覆地表反照率（albedo）：星球着色器据此生成冰面镜面高光
        frostedSand.albedo = 0.12f;
        dryIce.albedo = 0.30f;
        deepDryIce.albedo = 0.36f;
        indigoIce.albedo = 0.34f;
        deepIndigoIce.albedo = 0.40f;
        // 苔原两层拉开：paleMoss 亮灰蓝，deepPaleMoss 深靛蓝
        paleMoss = floor("pale-moss", "7a8ac8", "5a6a98", 3, new Color(0.55f, 0.58f, 0.78f, 1f));
        deepPaleMoss = floor("deep-pale-moss", "5a6a98", "3a4a78", 2, new Color(0.36f, 0.39f, 0.60f, 1f));
        olivineSand = floor("olivine-sand", "5a6a4a", "3a4a2a", 2, new Color(0.42f, 0.55f, 0.44f, 1f));
        // 红沙系在星球视图拉开明度：红沙亮、暗红沙深、锈砾石偏灰紫
        redSand.mapColor.set(Color.valueOf("c26b45"));
        darkRedSand.mapColor.set(Color.valueOf("7e3a22"));
        rustyGravel.mapColor.set(Color.valueOf("6e5a58"));
        redRock.mapColor.set(Color.valueOf("8f4634"));
        hematiteRock.mapColor.set(Color.valueOf("4a2320"));

        lichen = new Floor("lichen") {{
            mapColor.set(Color.valueOf("a8b8b8"));
            variants = 2;
            albedo = 0.6f;
        }};
        StaticWall lichenWall = new StaticWall("lichen-wall") {{
            mapColor.set(Color.valueOf("889898"));
        }};
        lichen.wall = lichenWall;

        /* ================= 镜面金属地板（任务 9） ================= */
        mirrorMetalFloor = new MirrorFloor("mirror-metal-floor");
        mirrorMetalFloor.mapColor.set(Color.valueOf("b8c8d8"));
        mirrorMetalFloor.variants = 2;
        mirrorMetalFloor.albedo = 0.4f;
        mirrorMetalFloor.supportsOverlay = true;
        mirrorMetalFloor.speedMultiplier = 1.05f;
        StaticWall mirrorMetalWall = new StaticWall("mirror-metal-wall");
        mirrorMetalWall.mapColor.set(Color.valueOf("8898a8"));
        mirrorMetalFloor.wall = mirrorMetalWall;

        /* ================= 绯红菌 ================= */
        crimsonCarpet = new CrimsonFloor("crimson-carpet") {{
            buildDamage = crimsonDamage;
            mapColor.set(Color.valueOf("8e1f2e"));
            variants = 2;
            supportsOverlay = true;
            speedMultiplier = 0.88f;
            status = StatusEffects.corroded;
            statusDuration = 60f;
        }};
        crimsonCarpetWall = wallFor("crimson-carpet", "5a1018", 2);
        crimsonCarpet.wall = crimsonCarpetWall;

        /* ================= 第二种墙壁生成用的墙 ================= */
        crimsonVeinWall = new StaticWall("crimson-vein-wall") {{
            mapColor.set(Color.valueOf("4a0c14"));
            variants = 1;
        }};
        crimsonWalls.add(crimsonVeinWall);

        crimsonBloomWall = new StaticWall("crimson-bloom-wall") {{
            mapColor.set(Color.valueOf("6b1420"));
            variants = 1;
        }};
        crimsonWalls.add(crimsonBloomWall);

        /* ================= 装饰 ================= */
        crimsonMushroomCluster = new Prop("crimson-mushroom-cluster") {{
            variants = 3;
        }};
        crimsonRock = new Prop("crimson-rock") {{
            variants = 3;
        }};
        paleRock = new Prop("pale-rock") {{
            variants = 2;
        }};
        giantMushroomStump = new Prop("giant-mushroom-stump") {{
            variants = 2;
        }};

        giantMushroom = new TreeBlock("giant-crimson-mushroom");

        setupCrimsonDamage();

        // 注册镜面反射绘制（世界坐标系，绘制在地板之上、单位之下）
        Events.run(Trigger.draw, AntichthonBlocks::drawReflections);
    }

    /* ================= 镜面反射绘制（任务 9） ================= */

    /** 遍历站在镜面地板上的单位，在其下方绘制一份低透明、纵向压缩的“倒影”。 */
    public static void drawReflections(){
        if(world == null) return;

        float z = Draw.z();
        Draw.z(Layer.block - 1f);

        for(Unit u : Groups.unit){
            if(u == null || !u.isValid()) continue;
            Tile t = world.tileWorld(u.x, u.y);
            if(t == null || !(t.floor() instanceof MirrorFloor)) continue;

            TextureRegion icon = u.type.fullIcon;
            if(icon == null || !icon.found()) continue;

            Draw.color(u.team.color, 0.22f);
            // 画在单位正下方，尺寸略压缩，近似镜面倒影
            Draw.rect(icon, u.x, u.y - u.hitSize * 0.75f,
                    icon.width * 0.5f, icon.height * 0.38f, u.rotation - 90f);
        }

        Draw.reset();
        Draw.z(z);
    }

    /* ================= 第二种墙壁生成（与黑暗度并存） ================= */

    /**
     * 峰脊墙：把 Simplex 折叠成 1 - |2n-1| 取脊线，长成细长蜿蜒的菌索墙脉。
     * threshold 越大墙越少，建议 0.82~0.92。
     * 纯函数：同一 position + seed 永远同一结果，区块重生成不变形。
     */
    public static boolean veinWall(Vec3 p, int seed, float scale, float threshold){
        float n = Simplex.noise3d(seed, 4, 0.55f, 1f / 3f, p.x * scale, p.y * scale, p.z * scale);
        float ridge = 1f - Math.abs(n * 2f - 1f);
        return ridge > threshold;
    }

    /** 团块墙：分形噪声阈值，得到成片的封闭菌室。建议 0.70~0.80 */
    public static boolean blobWall(Vec3 p, int seed, float scale, float threshold){
        return Simplex.noise3d(seed, 5, 0.5f, 1f / 2f, p.x * scale, p.y * scale, p.z * scale) > threshold;
    }

    /** 一步到位：返回这一格该盖哪种新墙，null 表示不盖 */
    public static Block pickWall(Vec3 p, int seed){
        if(veinWall(p, seed + 41, 9f, 0.86f)) return crimsonVeinWall;
        if(blobWall(p, seed + 77, 6f, 0.74f)) return crimsonBloomWall;
        return null;
    }

    /** 装饰散布判定：独立 seed 通道，不和墙体图案打架 */
    public static boolean scatter(Vec3 p, int seed, float scale, float threshold){
        return Simplex.noise3d(seed, 3, 0.6f, 1f / 4f, p.x * scale, p.y * scale, p.z * scale) > threshold;
    }

    /* ================= 地形伤害结算 ================= */

    /**
     * 每 crimsonDamageInterval 秒结算一次：
     *   1) 建筑脚下是 CrimsonFloor → 掉 crimsonDamage
     *   2) 建筑四邻有绯红菌墙   → 掉 crimsonWallDamage
     * 两者不叠加（取较大一档），避免贴墙站在地毯上瞬间暴死。
     */
    public static void setupCrimsonDamage(){
        if(damageTaskReady) return;
        damageTaskReady = true;
        Timer.schedule(AntichthonBlocks::tickCrimsonDamage, crimsonDamageInterval, crimsonDamageInterval);
    }

    private static void tickCrimsonDamage(){
        if(world == null) return;
        Groups.build.each(b -> {
            if(b == null || !b.isValid()) return;

            float dmg = 0f;

            Block floorBlock = b.tile.floor();
            if(floorBlock instanceof CrimsonFloor){
                dmg = ((CrimsonFloor) floorBlock).buildDamage;
            }
            if(dmg <= 0f && touchesCrimsonWall(b.tile)){
                dmg = crimsonWallDamage;
            }

            if(dmg > 0f){
                b.damage(dmg);
            }
        });
    }

    private static boolean touchesCrimsonWall(Tile t){
        for(int i = 0; i < 4; i++){
            int dx = i == 0 ? 1 : (i == 1 ? -1 : 0);
            int dy = i == 2 ? 1 : (i == 3 ? -1 : 0);
            Tile o = world.tile(t.x + dx, t.y + dy);
            if(o == null) continue;
            Block bl = o.block();
            if(bl != null && crimsonWalls.contains(bl)) return true;
        }
        return false;
    }

    /* ================= 工具 ================= */

    private static Floor floor(String name, String color, String wallColor, int variants){
        return floor(name, color, wallColor, variants, null);
    }

    private static Floor floor(String name, String color, String wallColor, int variants, Color planetColor){
        Floor floor = planetColor == null ? new Floor(name) : new MapColorFloor(name, planetColor);
        floor.mapColor.set(Color.valueOf(color));
        floor.variants = variants;
        floor.supportsOverlay = true;

        StaticWall wall = new StaticWall(name + "-wall");
        wall.mapColor.set(Color.valueOf(wallColor));
        wall.variants = variants;
        floor.wall = wall;
        return floor;
    }

    /** 地图色独立于贴图中心像素的地板：createIcons 之后重新写回星球视图用的颜色。 */
    private static class MapColorFloor extends Floor {
        private final Color planetColor;

        MapColorFloor(String name, Color planetColor){
            super(name);
            this.planetColor = planetColor;
        }

        @Override
        public void createIcons(MultiPacker packer){
            super.createIcons(packer);
            mapColor.set(planetColor);
        }
    }

    private static StaticWall wallFor(String name, String color, int variants){
        StaticWall wall = new StaticWall(name + "-wall");
        wall.mapColor.set(Color.valueOf(color));
        wall.variants = variants;
        crimsonWalls.add(wall);
        return wall;
    }

    /** 自然矿物地板：只由本星球的生成器放置，不参与其它星球的 oreDefault 生成。 */
    private static OreBlock ore(String name, Item item, float threshold, float scale){
        OreBlock ore = new OreBlock(name, item);
        ore.oreDefault = false;
        ore.oreThreshold = threshold;
        ore.oreScale = scale;
        return ore;
    }

    /** 深液湖：会淹死单位，泵可以抽取 liquidDrop。 */
    private static Floor deepLiquid(String name, Liquid liquid, StatusEffect status, CacheLayer layer, String color){
        Floor floor = new Floor(name);
        floor.speedMultiplier = 0.18f;
        floor.variants = 0;
        floor.status = status;
        floor.statusDuration = 140f;
        floor.drownTime = 200f;
        floor.liquidDrop = liquid;
        floor.liquidMultiplier = 1.5f;
        floor.isLiquid = true;
        floor.cacheLayer = layer;
        floor.albedo = 0.9f;
        floor.supportsOverlay = true;
        floor.mapColor.set(Color.valueOf(color));
        return floor;
    }

    /** 浅液湖：可以涉水通过，同样带 liquidDrop，泵能抽。 */
    private static ShallowLiquid shallowLiquid(String name, Liquid liquid, CacheLayer layer, String color){
        ShallowLiquid floor = new ShallowLiquid(name);
        floor.speedMultiplier = 0.8f;
        floor.variants = 0;
        floor.statusDuration = 50f;
        floor.liquidDrop = liquid;
        floor.isLiquid = true;
        floor.shallow = true;
        floor.cacheLayer = layer;
        floor.albedo = 0.9f;
        floor.supportsOverlay = true;
        floor.mapColor.set(Color.valueOf(color));
        return floor;
    }
}