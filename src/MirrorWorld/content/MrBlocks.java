package MirrorWorld.content;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.Angles;
import arc.math.Mathf;
import arc.math.geom.Vec2;
import arc.scene.ui.Button;
import arc.scene.ui.Dialog;
import arc.scene.ui.Image;
import arc.scene.ui.Label;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.layout.Table;
import arc.struct.IntFloatMap;
import arc.struct.IntIntMap;
import arc.struct.ObjectMap;
import arc.struct.Seq;
import arc.util.Log;
import arc.util.Time;
import mindustry.content.UnitTypes;
import mindustry.entities.Damage;
import mindustry.entities.Effect;
import mindustry.entities.Units;
import mindustry.entities.bullet.ArtilleryBulletType;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.entities.bullet.ContinuousLaserBulletType;
import mindustry.entities.bullet.FlakBulletType;
import mindustry.entities.bullet.LaserBulletType;
import mindustry.entities.bullet.LightningBulletType;
import mindustry.entities.bullet.RailBulletType;
import mindustry.entities.bullet.SapBulletType;
import mindustry.entities.pattern.ShootAlternate;
import mindustry.entities.pattern.ShootSpread;
import mindustry.entities.units.AIController;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Icon;
import mindustry.gen.Sounds;
import mindustry.gen.Unit;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.type.Category;
import mindustry.type.ItemStack;
import mindustry.type.LiquidStack;
import mindustry.type.UnitType;
import mindustry.type.Weapon;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.blocks.defense.Door;
import mindustry.world.blocks.defense.ForceProjector;
import mindustry.world.blocks.defense.MendProjector;
import mindustry.world.blocks.defense.OverdriveProjector;
import mindustry.world.blocks.defense.ShieldWall;
import mindustry.world.blocks.defense.Wall;
import mindustry.world.blocks.defense.turrets.ItemTurret;
import mindustry.world.blocks.defense.turrets.PowerTurret;
import mindustry.world.blocks.defense.turrets.Turret;import mindustry.world.blocks.distribution.Conveyor;
import mindustry.world.blocks.distribution.Junction;
import mindustry.world.blocks.distribution.Router;
import mindustry.world.blocks.distribution.Sorter;
import mindustry.world.blocks.distribution.StackConveyor;
import mindustry.world.blocks.environment.Floor;
import mindustry.world.blocks.liquid.Conduit;
import mindustry.world.blocks.liquid.LiquidBridge;
import mindustry.world.blocks.power.Battery;
import mindustry.world.blocks.power.ConsumeGenerator;
import mindustry.world.blocks.power.PowerNode;
import mindustry.world.blocks.power.SolarGenerator;
import mindustry.world.blocks.production.Drill;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.production.SolidPump;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.blocks.storage.StorageBlock;
import mindustry.world.blocks.units.Reconstructor;
import mindustry.world.blocks.units.RepairTurret;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.meta.BuildVisibility;

import static mindustry.type.ItemStack.with;

import static MirrorWorld.content.MrItems.*;
import static mindustry.Vars.content;
import static mindustry.Vars.tilesize;
import static mindustry.Vars.world;

/**
 * 镜潮（Mirror Tide）建筑总表。
 *
 * 全部建筑使用 kebab-case 命名，与 bundle 的 block.mirror-world-* 键一一对应。
 * 内容分为：核心 / 全息投影 / 防御 / 钻头 / 物流 / 液体 / 电力 / 制造 /
 * 存储 / 效果 / 炮塔 / 单位工厂。
 *
 * 本表只定义内容与数值；运行期判定（发射器守卫等）在各自的类里。
 * 加载带幂等保护；Android 安全（load 阶段不触碰 GL）。
 */
public class MrBlocks {

    /* ============================================================
     *  字段
     * ============================================================ */

    /* ===== 核心 ===== */
    public static CoreBlock coreGlint, coreEcho, coreEvoke, coreMirror, coreHalo;

    /* ===== 特殊 ===== */
    /** 全息投影阵列：手动在 9x9 网格投影假炮塔与单位 */
    public static HologramArray hologramArray;
    /** 航母 ark 的可部署核心舱（隐藏，不进建造菜单） */
    public static CoreBlock arkCore;

    /* ===== 地形同化 ===== */
    public static TerrainAssimilator terraformer, assimilator;
    /** 防御地雷 */
    public static ShardMine shardMine;
    /** 召唤炮塔：积累能量后召唤 falcon 护卫 */
    public static SummonTurret summonTurret;

    /* ===== 墙 / 门 ===== */
    public static Wall shardWall, shardWallLarge, facetWall, facetWallLarge, prismWall, prismWallLarge;
    public static ShieldWall mirrorWall, veilWall, veilWallLarge;
    public static Door shardDoor, facetDoor;

    /* ===== 钻头 ===== */
    public static Drill echoDrill, prismDrill, lumenDrill, mirrorBore, abyssBore;

    /* ===== 物流 ===== */
    public static Conveyor mirageConveyor, prismConveyor;
    public static StackConveyor shardStack;
    public static Junction shardJunction;
    public static Router facetRouter;
    public static Sorter facetSorter;

    /* ===== 液体 ===== */
    public static Conduit tideConduit, prismConduit;
    public static LiquidBridge echoBridge, mirrorBridge, tideBridge;
    public static SolidPump echoPump, abyssPump;

    /* ===== 电力 ===== */
    public static PowerNode lumenNode, lumenTower;
    public static Battery shardBattery, prismBattery;
    public static SolarGenerator glowPanel, auroraPanel;
    public static ConsumeGenerator emberVent, emberGenerator, echoReactor, voidReactor;

    /* ===== 制造 ===== */
    public static GenericCrafter shardKiln, facetPress, prismSmelter, crystalCrucible, mirrorFoundry,
            alloyForge, veilWeaver, facetMixer, cryoMixer, pyraMixer, facetSeparator,
            voidRefinery, mirrorMelter, phaseDissolver, mirrorStill;
    /* ===== 废土金属链 ===== */
    public static GenericCrafter rustSmelter, duneForge;
    /** 多配方工厂：点选配方，选中后永久高亮，蓝图存档会保留配方 */
    public static EchoFabricator echoFabricator;

    /* ===== 存储 ===== */
    public static StorageBlock echoContainer, mirrorVault, abyssVault;

    /* ===== 效果 ===== */
    public static OverdriveProjector veilNode;
    public static MendProjector haloProjector;
    public static ForceProjector auroraDome;
    public static ShieldWall mirrorShield;

    /* ===== 制造（终局） ===== */
    public static GenericCrafter abyssFoundry;

    /* ===== 炮塔 ===== */
    public static ItemTurret glintTurret, shardScatter, echoRipple, prismCyclone, mirrorShotgun, prismMortar;
    public static PowerTurret facetLancer, mirageArc, abyssLance, voidPulsar, auroraRail, lumenLeach;
    public static HoloCompatibleTurret haloBeam;
    public static RepairTurret veilSegment, prismRepair;

    /* ===== 单位工厂 ===== */
    public static UnitFactory shardAssembler, skyForge;
    public static Reconstructor facetUpgrader, prismUpgrader, abyssReconstructor;

    /* ===== 全息投影白名单（load 时填充） ===== */
    public static Seq<Block> holoTurrets = new Seq<>();
    public static Seq<UnitType> holoUnits = new Seq<>();
    /** 每个可投影炮塔实际使用的弹药（用于全息炮塔开火） */
    public static ObjectMap<Block, mindustry.entities.bullet.BulletType> holoBullets = new ObjectMap<>();

    /* ===== 调色板 ===== */
    static final Color iceBlue = Color.valueOf("9fd8ff");
    static final Color cyan = Color.valueOf("8fd8e8");
    static final Color violet = Color.valueOf("b39dff");
    static final Color paleGold = Color.valueOf("ffd24a");
    static final Color mirrorWhite = Color.valueOf("e8f4ff");
    static final Color voidPurple = Color.valueOf("6a3a9a");

    private static boolean loaded;

    public static void load() {
        if (loaded) return;
        loaded = true;

        MrItems.load();

        /* ============================================================
         *  核心
         * ============================================================ */

        /* ============================================================
         *  方舟核心（5 代）：微光 3×3 → 回声 4×4 → 唤起 5×5 → 镜面 6×6 → 辉环 7×7
         *  每代在基本容量/血量更强之外附带特殊能力：
         *  回声=纳米修复建筑；唤起=顶部几何炮台；镜面=核心护盾+单位打印；
         *  辉环=全能力强化（继承护盾与单位生产，打印更快、护盾更厚）。
         * ============================================================ */

        coreGlint = new CoreBlock("core-glint"){
            {
                size = 3;
                health = 2600;
                itemCapacity = 3000;
                requirements(Category.effect, with(mirrorShard, 1200, facetPlate, 300));
                unitType = UnitTypes.alpha;
                update = true;
                squareSprite = false;
            }

            // 一代核心无自制贴图：回退原版 3×3 core-shard
            @Override
            public void load(){
                super.load();
                region = Core.atlas.find(name, Core.atlas.find("core-shard"));
                teamRegion = Core.atlas.find(name + "-team", Core.atlas.find("core-shard-team"));
            }
        };

        coreEcho = new MrCores.RepairCoreBlock("core-echo") {{
            size = 4;
            health = 4200;
            itemCapacity = 4000;
            requirements(Category.effect, with(mirrorShard, 2000, facetPlate, 800));
            unitType = UnitTypes.alpha;
            update = true;
            squareSprite = false;
        }};

        coreEvoke = new MrCores.TurretCoreBlock("core-evoke") {{
            size = 5;
            health = 6800;
            itemCapacity = 8000;
            requirements(Category.effect, with(facetPlate, 1400, prismCrystal, 900, mirrorAlloy, 400));
            unitType = UnitTypes.beta;
            squareSprite = false;
        }};

        coreMirror = new CoreMirrorBlock("core-mirror"){
            {
                size = 6;
                health = 9600;
                itemCapacity = 13000;
                requirements(Category.effect, with(prismCrystal, 2200, mirrorAlloy, 1200, resonanceCell, 300));
                unitType = UnitTypes.gamma;
                squareSprite = false;
                // 缝合原版单位工厂：周期打印一个辅助空中单位（货舱蜂），没了自动重新打印
                supportUnit = MrUnits.cargo;
                printTime = 60f * 12f;
                shieldHealth = 5000f;
            }

            // 六代核心无自制贴图：回退原版 6×6 core-bastion
            @Override
            public void load(){
                super.load();
                region = Core.atlas.find(name, Core.atlas.find("core-bastion"));
                teamRegion = Core.atlas.find(name + "-team", Core.atlas.find("core-bastion-team"));
            }
        };

        coreHalo = new CoreMirrorBlock("core-halo"){
            {
                size = 7;
                health = 18000;
                itemCapacity = 18000;
                requirements(Category.effect, with(prismCrystal, 4000, mirrorAlloy, 2400, resonanceCell, 800, abyssCore, 400));
                unitType = UnitTypes.gamma;
                squareSprite = false;
                // 五代：单位生产更快、护盾更厚
                supportUnit = MrUnits.cargo;
                printTime = 60f * 8f;
                shieldHealth = 8000f;
            }

            // 七代核心无自制贴图：回退原版 7×7 core-acropolis
            @Override
            public void load(){
                super.load();
                region = Core.atlas.find(name, Core.atlas.find("core-acropolis"));
                teamRegion = Core.atlas.find(name + "-team", Core.atlas.find("core-acropolis-team"));
            }
        };

        /* ============================================================
         *  全息投影阵列：手动选点投影假炮塔与单位
         * ============================================================ */

        hologramArray = new HologramArray("hologram-array") {{
            size = 3;
            health = 1400;
            requirements(Category.effect, with(prismLens, 250, echoChip, 200, phaseGlass, 150));
            consumePowerDynamic(b -> ((HologramArrayBuild) b).powerUse());
        }};

        /* ============================================================
         *  地形同化
         * ============================================================ */

        terraformer = new TerrainAssimilator("terraformer") {{
            size = 2;
            health = 380;
            convertRadius = 7;
            onlyCrimson = true;
            targetFloor = null; // 红沙
            requirements(Category.effect, with(facetPlate, 200, prismCrystal, 150));
            consumePower(0.6f);
        }};

        assimilator = new TerrainAssimilator("assimilator") {{
            size = 3;
            health = 620;
            convertRadius = 9;
            onlyCrimson = false;
            targetFloor = AntichthonBlocks.mirrorMetalFloor;
            requirements(Category.effect, with(facetPlate, 800, prismCrystal, 600, echoChip, 200));
            consumePower(1.4f);
        }};

        shardMine = new ShardMine("shard-mine") {{
            size = 1;
            health = 60;
            requirements(Category.effect, with(mirrorShard, 100, prismCrystal, 80));
        }};

        /* ============================================================
         *  防御：墙 / 门
         * ============================================================ */

        shardWall = new Wall("shard-wall") {{
            health = 130;
            requirements(Category.defense, with(mirrorShard, 12));
        }};
        shardWallLarge = new Wall("shard-wall-large") {{
            size = 2;
            health = 130 * 4;
            requirements(Category.defense, with(mirrorShard, 48));
        }};
        shardDoor = new Door("shard-door") {{
            health = 130;
            requirements(Category.defense, with(mirrorShard, 12));
        }};

        facetWall = new Wall("facet-wall") {{
            health = 190;
            requirements(Category.defense, with(facetPlate, 12));
        }};
        facetWallLarge = new Wall("facet-wall-large") {{
            size = 2;
            health = 190 * 4;
            requirements(Category.defense, with(facetPlate, 48));
        }};
        facetDoor = new Door("facet-door") {{
            health = 190;
            requirements(Category.defense, with(facetPlate, 12));
        }};

        mirrorWall = new ShieldWall("mirror-wall") {{
            health = 230;
            shieldHealth = 700;
            requirements(Category.defense, with(mirrorAlloy, 12, wasteSteel, 8));
        }};

        prismWall = new Wall("prism-wall") {{
            health = 270;
            requirements(Category.defense, with(prismCrystal, 12));
        }};
        prismWallLarge = new Wall("prism-wall-large") {{
            size = 2;
            health = 270 * 4;
            requirements(Category.defense, with(prismCrystal, 48, dunePlate, 20));
        }};

        veilWall = new ShieldWall("veil-wall") {{
            health = 210;
            shieldHealth = 950;
            requirements(Category.defense, with(veilFiber, 10));
        }};
        veilWallLarge = new ShieldWall("veil-wall-large") {{
            size = 2;
            health = 210 * 4;
            shieldHealth = 950 * 4;
            requirements(Category.defense, with(veilFiber, 40));
        }};

        /* ============================================================
         *  钻头
         * ============================================================ */

        echoDrill = new Drill("echo-drill") {{
            size = 2;
            tier = 2;
            drillTime = 280f;
            health = 120;
            requirements(Category.production, with(mirrorShard, 60, facetPlate, 40));
            consumePower(0.35f);
        }};

        prismDrill = new Drill("prism-drill") {{
            size = 2;
            tier = 2;
            drillTime = 220f;
            health = 150;
            requirements(Category.production, with(mirrorShard, 90, prismCrystal, 60));
            consumePower(0.6f);
        }};

        lumenDrill = new Drill("lumen-drill") {{
            size = 3;
            tier = 3;
            drillTime = 200f;
            health = 200;
            requirements(Category.production, with(prismCrystal, 120, facetPlate, 80, lumenCrystal, 60));
            consumePower(0.9f);
        }};

        mirrorBore = new Drill("mirror-bore") {{
            size = 3;
            tier = 4;
            drillTime = 240f;
            health = 260;
            requirements(Category.production, with(mirrorAlloy, 120, lumenCrystal, 80, echoChip, 40));
            consumePower(1.4f);
        }};

        abyssBore = new Drill("abyss-bore") {{
            size = 4;
            tier = 5;
            drillTime = 300f;
            health = 340;
            requirements(Category.production, with(voidOre, 160, resonantAlloy, 100, prismLens, 60));
            consumePower(2.2f);
        }};

        /* ============================================================
         *  物流
         * ============================================================ */

        mirageConveyor = new Conveyor("mirage-conveyor") {{
            health = 60;
            speed = 0.08f;
            requirements(Category.distribution, with(mirrorShard, 1));
        }};

        prismConveyor = new Conveyor("prism-conveyor") {{
            health = 90;
            speed = 0.15f;
            requirements(Category.distribution, with(prismCrystal, 1, facetPlate, 1));
        }};

        shardStack = new StackConveyor("shard-stack") {{
            health = 90;
            speed = 0.06f;
            requirements(Category.distribution, with(mirrorShard, 4, facetPlate, 2));
        }};

        shardJunction = new Junction("shard-junction") {{
            health = 70;
            requirements(Category.distribution, with(mirrorShard, 4));
        }};

        facetRouter = new Router("facet-router") {{
            health = 90;
            requirements(Category.distribution, with(facetPlate, 6));
        }};

        facetSorter = new Sorter("facet-sorter") {{
            health = 110;
            requirements(Category.distribution, with(echoChip, 8, facetPlate, 4));
        }};

        /* ============================================================
         *  液体
         * ============================================================ */

        tideConduit = new Conduit("tide-conduit") {{
            health = 70;
            requirements(Category.liquid, with(facetPlate, 1));
        }};

        prismConduit = new Conduit("prism-conduit") {{
            health = 110;
            requirements(Category.liquid, with(prismCrystal, 1, facetPlate, 1));
        }};

        echoBridge = new LiquidBridge("echo-bridge") {{
            health = 90;
            range = 5;
            requirements(Category.liquid, with(echoChip, 12, facetPlate, 8));
        }};

        mirrorBridge = new LiquidBridge("mirror-bridge") {{
            health = 120;
            range = 9;
            requirements(Category.liquid, with(mirrorAlloy, 14, echoChip, 8));
        }};

        tideBridge = new LiquidBridge("tide-bridge") {{
            health = 140;
            range = 12;
            requirements(Category.liquid, with(mirrorAlloy, 20, prismLens, 8));
        }};

        echoPump = new SolidPump("echo-pump") {{
            size = 2;
            health = 140;
            result = mirrorFluid;
            pumpAmount = 0.16f;
            requirements(Category.liquid, with(facetPlate, 60, echoChip, 30));
            consumePower(0.5f);
        }};

        abyssPump = new SolidPump("abyss-pump") {{
            size = 3;
            health = 200;
            result = voidEssence;
            pumpAmount = 0.11f;
            requirements(Category.liquid, with(voidOre, 140, resonantAlloy, 70, prismLens, 40));
            consumePower(1.2f);
        }};

        /* ============================================================
         *  电力
         * ============================================================ */

        lumenNode = new PowerNode("lumen-node") {{
            health = 90;
            laserRange = 6;
            maxNodes = 10;
            requirements(Category.power, with(mirrorShard, 8, facetPlate, 6));
            consumePower(0f);
        }};

        lumenTower = new PowerNode("lumen-tower") {{
            size = 2;
            health = 150;
            laserRange = 12;
            maxNodes = 14;
            requirements(Category.power, with(lumenCrystal, 16, facetPlate, 12));
            consumePower(0f);
        }};

        shardBattery = new Battery("shard-battery") {{
            size = 1;
            health = 100;
            consumePowerBuffered(3000f);
            baseExplosiveness = 0.6f;
            requirements(Category.power, with(mirrorShard, 12, facetPlate, 8));
        }};

        prismBattery = new Battery("prism-battery") {{
            size = 2;
            health = 180;
            consumePowerBuffered(12000f);
            baseExplosiveness = 1.2f;
            requirements(Category.power, with(prismCrystal, 24, facetPlate, 16));
        }};

        glowPanel = new SolarGenerator("glow-panel") {{
            size = 2;
            health = 90;
            powerProduction = 0.03f;
            requirements(Category.power, with(lumenCrystal, 16, facetPlate, 10));
        }};

        auroraPanel = new SolarGenerator("aurora-panel") {{
            size = 3;
            health = 140;
            powerProduction = 0.08f;
            requirements(Category.power, with(prismLens, 16, lumenCrystal, 24, facetPlate, 20));
        }};

        emberVent = new ConsumeGenerator("ember-vent") {{
            size = 2;
            health = 160;
            powerProduction = 0.9f;
            itemDuration = 100f;
            generateEffect = MrFx.hexBurst;
            requirements(Category.power, with(facetPlate, 140, mirrorShard, 80));
            consumeItem(mirrorShard);
        }};

        emberGenerator = new ConsumeGenerator("ember-generator") {{
            size = 3;
            health = 220;
            powerProduction = 1.9f;
            itemDuration = 140f;
            generateEffect = MrFx.hexBurst;
            requirements(Category.power, with(mirrorAlloy, 180, prismCrystal, 120, facetPlate, 100, wasteSteel, 60));
            consumeItem(prismCrystal);
        }};

        echoReactor = new ConsumeGenerator("echo-reactor") {{
            size = 3;
            health = 280;
            powerProduction = 9f;
            generateEffect = MrFx.echoPulse;
            requirements(Category.power, with(resonanceCell, 120, resonantAlloy, 90, phaseGlass, 60));
            consumeLiquid(echoPlasma, 0.25f);
        }};

        voidReactor = new ConsumeGenerator("void-reactor") {{
            size = 4;
            health = 420;
            powerProduction = 15f;
            generateEffect = MrFx.voidRift;
            requirements(Category.power, with(voidOre, 260, resonantAlloy, 180, resonanceCell, 90, abyssCore, 30));
            consumeLiquid(voidEssence, 0.3f);
        }};

        /* ============================================================
         *  制造
         * ============================================================ */

        shardKiln = new GenericCrafter("shard-kiln") {{
            size = 2;
            health = 130;
            outputItem = new ItemStack(facetPlate, 1);
            craftTime = 60f;
            craftEffect = MrFx.starFlash;
            updateEffect = MrFx.triPulse;
            hasLiquids = false;
            requirements(Category.crafting, with(mirrorShard, 60, facetPlate, 30));
            consumeItem(mirrorShard, 2);
            consumePower(0.5f);
        }};

        facetPress = new GenericCrafter("facet-press") {{
            size = 2;
            health = 140;
            outputItem = new ItemStack(lumenThread, 1);
            craftTime = 80f;
            craftEffect = MrFx.starFlash;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(mirrorShard, 90, facetPlate, 50));
            consumeItem(facetPlate, 1);
            consumeItem(prismCrystal, 1);
            consumePower(0.8f);
        }};

        prismSmelter = new GenericCrafter("prism-smelter") {{
            size = 2;
            health = 150;
            outputItem = new ItemStack(prismLens, 1);
            craftTime = 90f;
            craftEffect = MrFx.prismSweep;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(prismCrystal, 80, mirrorShard, 60));
            consumeItem(prismCrystal, 2);
            consumePower(1f);
        }};

        /* ===== 废土金属链：锈矿 -> 废土钢 -> 沙丘装甲板 ===== */
        rustSmelter = new GenericCrafter("rust-smelter") {{
            size = 2;
            health = 150;
            outputItem = new ItemStack(wasteSteel, 1);
            craftTime = 90f;
            craftEffect = MrFx.metalImpact;
            updateEffect = MrFx.rustSparks;
            requirements(Category.crafting, with(rustOre, 70, mirrorShard, 50, facetPlate, 40));
            consumeItem(rustOre, 2);
            consumeItem(mirrorShard, 1);
            consumePower(0.9f);
        }};

        duneForge = new GenericCrafter("dune-forge") {{
            size = 3;
            health = 210;
            outputItem = new ItemStack(dunePlate, 1);
            craftTime = 130f;
            craftEffect = MrFx.metalImpact;
            updateEffect = MrFx.rustSparks;
            requirements(Category.crafting, with(wasteSteel, 90, facetPlate, 60, mirrorAlloy, 40));
            consumeItem(wasteSteel, 2);
            consumeItem(rustOre, 1);
            consumePower(1.4f);
        }};

        crystalCrucible = new GenericCrafter("crystal-crucible") {{
            size = 3;
            health = 190;
            outputItem = new ItemStack(phaseGlass, 1);
            craftTime = 110f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(lumenCrystal, 90, facetPlate, 70, mirrorShard, 60));
            consumeItem(lumenCrystal, 2);
            consumePower(1.4f);
        }};

        mirrorFoundry = new GenericCrafter("mirror-foundry") {{
            size = 3;
            health = 200;
            outputItem = new ItemStack(mirrorAlloy, 1);
            craftTime = 120f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(facetPlate, 100, lumenCrystal, 60, mirrorShard, 90));
            consumeItem(facetPlate, 2);
            consumeItem(mirrorShard, 2);
            consumePower(1.6f);
        }};

        pyraMixer = new GenericCrafter("pyra-mixer") {{
            size = 3;
            health = 180;
            outputLiquid = new LiquidStack(echoPlasma, 0.06f);
            craftTime = 90f;
            craftEffect = MrFx.auroraBurst;
            updateEffect = MrFx.triPulse;
            hasLiquids = true;
            liquidCapacity = 16f;
            requirements(Category.crafting, with(prismLens, 80, voidOre, 60, facetPlate, 60));
            consumeItem(prismCrystal, 2);
            consumeItem(voidOre, 1);
            consumePower(1f);
        }};

        cryoMixer = new GenericCrafter("cryo-mixer") {{
            size = 2;
            health = 150;
            outputLiquid = new LiquidStack(cryoPrism, 0.08f);
            craftTime = 60f;
            craftEffect = MrFx.hexBurst;
            updateEffect = MrFx.triPulse;
            hasLiquids = true;
            liquidCapacity = 12f;
            requirements(Category.crafting, with(lumenCrystal, 70, facetPlate, 50, mirrorShard, 40));
            consumeItem(mirrorShard, 2);
            consumePower(0.8f);
        }};

        facetMixer = new GenericCrafter("facet-mixer") {{
            size = 3;
            health = 180;
            outputLiquid = new LiquidStack(mirrorFluid, 0.12f);
            craftTime = 70f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.triPulse;
            hasLiquids = true;
            liquidCapacity = 14f;
            requirements(Category.crafting, with(prismCrystal, 90, lumenCrystal, 70, facetPlate, 60));
            consumeItem(mirrorShard, 2);
            consumePower(0.9f);
        }};

        facetSeparator = new GenericCrafter("facet-separator") {{
            size = 3;
            health = 190;
            outputItem = new ItemStack(voidOre, 2);
            craftTime = 100f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(echoChip, 80, mirrorAlloy, 60, facetPlate, 60));
            consumeItem(abyssOre, 1);
            consumePower(1.5f);
        }};

        alloyForge = new GenericCrafter("alloy-forge") {{
            size = 3;
            health = 230;
            outputItem = new ItemStack(resonantAlloy, 1);
            craftTime = 150f;
            craftEffect = MrFx.hexShockwave;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(facetPlate, 140, prismCrystal, 110, lumenCrystal, 80, phaseGlass, 40));
            consumeItem(mirrorAlloy, 2);
            consumeItem(lumenCrystal, 1);
            consumePower(2f);
        }};

        veilWeaver = new GenericCrafter("veil-weaver") {{
            size = 3;
            health = 220;
            outputItem = new ItemStack(veilFiber, 1);
            craftTime = 160f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(mirrorAlloy, 110, lumenCrystal, 90, phaseGlass, 60, prismLens, 40));
            consumeItem(phaseGlass, 1);
            consumeItem(lumenThread, 2);
            consumePower(2f);
        }};

        voidRefinery = new GenericCrafter("void-refinery") {{
            size = 3;
            health = 210;
            outputItem = new ItemStack(abyssOre, 1);
            craftTime = 130f;
            craftEffect = MrFx.voidRift;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(voidOre, 90, mirrorAlloy, 70, echoChip, 40));
            consumeItem(voidOre, 2);
            consumePower(1.8f);
        }};

        mirrorMelter = new GenericCrafter("mirror-melter") {{
            size = 3;
            health = 200;
            outputLiquid = new LiquidStack(moltenMirror, 0.1f);
            craftTime = 90f;
            craftEffect = MrFx.hexBurst;
            updateEffect = MrFx.triPulse;
            hasLiquids = true;
            liquidCapacity = 14f;
            requirements(Category.crafting, with(mirrorAlloy, 80, facetPlate, 60, lumenCrystal, 40));
            consumeItem(mirrorAlloy, 1);
            consumePower(1.2f);
        }};

        phaseDissolver = new GenericCrafter("phase-dissolver") {{
            size = 2;
            health = 160;
            outputLiquid = new LiquidStack(phaseSolvent, 0.1f);
            craftTime = 80f;
            craftEffect = MrFx.echoPulse;
            updateEffect = MrFx.triPulse;
            hasLiquids = true;
            liquidCapacity = 12f;
            requirements(Category.crafting, with(phaseGlass, 60, echoChip, 40, mirrorShard, 50));
            consumeItem(prismCrystal, 1);
            consumePower(0.9f);
        }};

        mirrorStill = new GenericCrafter("mirror-still") {{
            size = 2;
            health = 160;
            outputLiquid = new LiquidStack(lumenSolution, 0.1f);
            craftTime = 80f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.triPulse;
            hasLiquids = true;
            liquidCapacity = 14f;
            requirements(Category.crafting, with(facetPlate, 70, echoChip, 30, mirrorShard, 50));
            consumeLiquid(mirrorFluid, 0.12f);
            consumePower(0.7f);
        }};

        echoFabricator = new EchoFabricator("echo-fabricator") {{
            size = 3;
            health = 240;
            itemCapacity = 40;
            requirements(Category.crafting, with(echoChip, 120, mirrorAlloy, 90, phaseGlass, 50));
            consumePowerDynamic(b -> ((EchoFabricatorBuild) b).currentPowerUse());
            recipes.add(recipe("echo-chip", ItemStack.with(facetPlate, 2, lumenThread, 2), new ItemStack(echoChip, 1), 100f, iceBlue));
            recipes.add(recipe("waste-steel", ItemStack.with(rustOre, 3, mirrorShard, 1), new ItemStack(wasteSteel, 2), 120f, Color.valueOf("c0783c")));
            recipes.add(recipe("resonance-cell", ItemStack.with(echoChip, 2, prismLens, 1), new ItemStack(resonanceCell, 1), 140f, violet));
            recipes.add(recipe("abyss-core", ItemStack.with(resonantAlloy, 1, veilFiber, 2, echoChip, 1), new ItemStack(abyssCore, 1), 200f, voidPurple));
        }};

        abyssFoundry = new GenericCrafter("abyss-foundry") {{
            size = 4;
            health = 320;
            outputItem = new ItemStack(abyssCore, 2);
            craftTime = 220f;
            craftEffect = MrFx.voidRift;
            updateEffect = MrFx.triPulse;
            requirements(Category.crafting, with(voidOre, 260, veilFiber, 180, abyssCore, 40, resonantAlloy, 120));
            consumeItem(resonantAlloy, 2);
            consumeItem(veilFiber, 2);
            consumeItem(voidOre, 2);
            consumePower(3f);
        }};

        /* ============================================================
         *  存储
         * ============================================================ */

        echoContainer = new StorageBlock("echo-container") {{
            size = 2;
            health = 160;
            itemCapacity = 500;
            coreMerge = false;
            requirements(Category.effect, with(mirrorShard, 80, facetPlate, 50));
        }};

        mirrorVault = new StorageBlock("mirror-vault") {{
            size = 3;
            health = 260;
            itemCapacity = 1500;
            coreMerge = false;
            requirements(Category.effect, with(mirrorAlloy, 130, facetPlate, 90));
        }};

        abyssVault = new StorageBlock("abyss-vault") {{
            size = 4;
            health = 420;
            itemCapacity = 3000;
            coreMerge = false;
            requirements(Category.effect, with(abyssCore, 60, resonantAlloy, 110, mirrorAlloy, 120));
        }};

        /* ============================================================
         *  效果
         * ============================================================ */

        veilNode = new OverdriveProjector("veil-node") {{
            size = 2;
            health = 180;
            range = 100f;
            speedBoost = 1.3f;
            requirements(Category.effect, with(veilFiber, 60, prismLens, 40, facetPlate, 60));
            consumePower(1.5f);
        }};

        haloProjector = new MendProjector("halo-projector") {{
            size = 2;
            health = 180;
            reload = 180f;
            range = 90f;
            healPercent = 8f;
            requirements(Category.effect, with(prismLens, 60, lumenCrystal, 40, facetPlate, 40));
            consumePower(1f);
        }};

        auroraDome = new ForceProjector("aurora-dome") {{
            size = 3;
            health = 260;
            radius = 120f;
            shieldHealth = 1500f;
            requirements(Category.effect, with(phaseGlass, 100, echoChip, 60, veilFiber, 40));
            consumePower(4f);
        }};

        mirrorShield = new ShieldWall("mirror-shield") {{
            size = 2;
            health = 260 * 4;
            shieldHealth = 1200f * 4;
            requirements(Category.defense, with(mirrorAlloy, 40, veilFiber, 30));
        }};

        /* ============================================================
         *  炮塔
         * ============================================================ */

        glintTurret = new ItemTurret("glint-turret") {{
            size = 2;
            health = 280;
            range = 140f;
            reload = 12f;
            inaccuracy = 2f;
            shootSound = Sounds.shoot;
            requirements(Category.turret, with(mirrorShard, 80, facetPlate, 40));
            ammo(mirrorShard, new BasicBulletType(4.2f, 16f) {{
                width = 5f;
                height = 8f;
                lifetime = 34f;
                backColor = iceBlue.cpy().mul(0.7f);
                frontColor = mirrorWhite;
                hitEffect = MrFx.mirrorShards;
                shootEffect = MrFx.triPulse;
                smokeEffect = MrFx.polyTrail;
                ammoMultiplier = 2;
            }});
            consumePower(0.25f);
        }};

        shardScatter = new ItemTurret("shard-scatter") {{
            size = 2;
            health = 320;
            range = 130f;
            reload = 26f;
            shoot = new ShootAlternate(3.2f);
            shootSound = Sounds.shoot;
            requirements(Category.turret, with(prismCrystal, 70, facetPlate, 50));
            ammo(prismCrystal, new FlakBulletType(3.6f, 13f) {{
                width = 6f;
                height = 8f;
                lifetime = 38f;
                splashDamage = 16f;
                splashDamageRadius = 18f;
                backColor = violet.cpy().mul(0.8f);
                frontColor = mirrorWhite;
                hitEffect = MrFx.mirrorShards;
                shootEffect = MrFx.triPulse;
                ammoMultiplier = 2;
            }});
            consumePower(0.35f);
        }};

        facetLancer = new PowerTurret("facet-lancer") {{
            size = 2;
            health = 320;
            shootType = new LaserBulletType() {{
                damage = 52f;
                length = 170f;
                lifetime = 24f;
                width = 8f;
                chargeEffect = MrFx.prismSweep;
                lightColor = iceBlue;
                sideAngle = 15f;
                sideWidth = 1.2f;
                sideLength = 22f;
                colors = new Color[]{iceBlue.cpy().mul(0.4f), iceBlue, mirrorWhite};
                hitEffect = MrFx.crossFlash;
                shootEffect = MrFx.prismSweep;
                smokeEffect = MrFx.prismSweep;
            }};
            recoil = 2f;
            reload = 44f;
            shootSound = Sounds.shootLaser;
            shoot.firstShotDelay = 14f;
            requirements(Category.turret, with(prismCrystal, 90, mirrorAlloy, 40, lumenThread, 30));
            consumePower(1.2f);
        }};

        mirageArc = new PowerTurret("mirage-arc") {{
            size = 2;
            health = 300;
            shootType = new LightningBulletType() {{
                damage = 30f;
                lightningLength = 9;
                lightningLengthRand = 4;
                lightningColor = cyan;
                hitEffect = MrFx.crossFlash;
                shootEffect = MrFx.crossFlash;
            }};
            reload = 42f;
            shootSound = Sounds.shootArc;
            requirements(Category.turret, with(mirrorAlloy, 80, echoChip, 40, prismCrystal, 50));
            consumePower(1f);
        }};

        echoRipple = new ItemTurret("echo-ripple") {{
            size = 3;
            health = 360;
            range = 300f;
            reload = 95f;
            inaccuracy = 5f;
            shootSound = Sounds.shootArtillerySmall;
            requirements(Category.turret, with(echoChip, 60, prismLens, 40, mirrorAlloy, 60));
            ammo(echoChip, new ArtilleryBulletType(2.4f, 40f) {{
                width = 10f;
                height = 14f;
                lifetime = 130f;
                splashDamage = 52f;
                splashDamageRadius = 28f;
                backColor = violet.cpy().mul(0.7f);
                frontColor = mirrorWhite;
                trailEffect = MrFx.polyTrail;
                trailLength = 10;
                trailWidth = 2.4f;
                hitEffect = MrFx.diamondShock;
                despawnEffect = MrFx.diamondShock;
                shootEffect = MrFx.hexBurst;
                smokeEffect = MrFx.hexBurst;
                ammoMultiplier = 3;
            }});
            consumePower(0.4f);
        }};

        prismCyclone = new ItemTurret("prism-cyclone") {{
            size = 3;
            health = 380;
            range = 165f;
            reload = 9f;
            shoot = new ShootAlternate(1.4f);
            shootSound = Sounds.shoot;
            requirements(Category.turret, with(prismLens, 70, phaseGlass, 40, mirrorAlloy, 50));
            ammo(prismCrystal, new FlakBulletType(4.4f, 14f) {{
                width = 6f;
                height = 9f;
                lifetime = 40f;
                splashDamage = 12f;
                splashDamageRadius = 14f;
                backColor = iceBlue.cpy().mul(0.7f);
                frontColor = mirrorWhite;
                hitEffect = MrFx.mirrorShards;
                shootEffect = MrFx.triPulse;
                ammoMultiplier = 3;
            }});
            consumePower(0.6f);
        }};

        abyssLance = new PowerTurret("abyss-lance") {{
            size = 3;
            health = 460;
            shootType = new LaserBulletType() {{
                damage = 150f;
                length = 300f;
                width = 13f;
                lifetime = 28f;
                chargeEffect = MrFx.voidRift;
                lightColor = voidPurple;
                pierce = true;
                pierceCap = 3;
                sideAngle = 20f;
                sideWidth = 2f;
                sideLength = 34f;
                colors = new Color[]{voidPurple.cpy().mul(0.4f), voidPurple, mirrorWhite};
                hitEffect = MrFx.railLines;
                shootEffect = MrFx.railLines;
                smokeEffect = MrFx.railLines;
            }};
            reload = 70f;
            recoil = 4f;
            shootSound = Sounds.shootLaser;
            shoot.firstShotDelay = 26f;
            requirements(Category.turret, with(voidOre, 140, resonantAlloy, 80, phaseGlass, 60, wasteSteel, 40));
            consumePower(2.4f);
        }};

        haloBeam = new HoloCompatibleTurret("halo-beam") {{
            size = 4;
            health = 520;
            shootType = new ContinuousLaserBulletType() {{
                damage = 28f;
                length = 230f;
                width = 1.4f;
                colors = new Color[]{paleGold.cpy().mul(0.3f), paleGold, mirrorWhite};
                hitEffect = MrFx.starFlash;
            }};
            reload = 10f;
            shake = 0.6f;
            requirements(Category.turret, with(prismLens, 120, echoChip, 80, resonantAlloy, 60));
            consumePower(4.5f);
        }};

        veilSegment = new RepairTurret("veil-segment") {{
            size = 2;
            health = 200;
            repairRadius = 72f;
            repairSpeed = 1.1f;
            powerUse = 1f;
            laserColor = iceBlue;
            requirements(Category.effect, with(veilFiber, 40, mirrorAlloy, 40));
        }};

        prismRepair = new RepairTurret("prism-repair") {{
            size = 1;
            health = 130;
            repairRadius = 45f;
            repairSpeed = 0.55f;
            powerUse = 0.5f;
            laserColor = cyan;
            requirements(Category.effect, with(prismCrystal, 40, phaseGlass, 20));
        }};

        lumenLeach = new PowerTurret("lumen-leach") {{
            size = 2;
            health = 300;
            shootType = new SapBulletType() {{
                damage = 26f;
                lifetime = 38f;
                length = 180f;
                knockback = -1.1f;
                width = 0.5f;
                hitColor = cyan;
                color = cyan;
                lightColor = cyan;
                lightRadius = 16f;
                hitEffect = MrFx.crossFlash;
                shootEffect = MrFx.crossFlash;
            }};
            reload = 34f;
            shootSound = Sounds.shootSap;
            requirements(Category.turret, with(lumenCrystal, 90, prismLens, 50, mirrorAlloy, 40));
            consumePower(1.1f);
        }};

        mirrorShotgun = new ItemTurret("mirror-shotgun") {{
            size = 2;
            health = 300;
            range = 110f;
            reload = 42f;
            shoot = new ShootSpread(4, 9f);
            shootSound = Sounds.shoot;
            requirements(Category.turret, with(prismCrystal, 80, facetPlate, 60));
            ammo(mirrorShard, new BasicBulletType(6.5f, 10f) {{
                width = 5f;
                height = 7f;
                lifetime = 20f;
                backColor = mirrorWhite.cpy().mul(0.6f);
                frontColor = mirrorWhite;
                hitEffect = MrFx.mirrorShards;
                shootEffect = MrFx.squareWave;
                ammoMultiplier = 5;
            }});
            consumePower(0.3f);
        }};

        prismMortar = new ItemTurret("prism-mortar") {{
            size = 3;
            health = 400;
            range = 380f;
            minRange = 40f;
            reload = 115f;
            inaccuracy = 4f;
            shootSound = Sounds.shootArtillerySmall;
            requirements(Category.turret, with(prismCrystal, 120, mirrorAlloy, 80, echoChip, 40));
            ammo(prismCrystal, new ArtilleryBulletType(2.2f, 65f) {{
                width = 11f;
                height = 15f;
                lifetime = 160f;
                splashDamage = 46f;
                splashDamageRadius = 34f;
                backColor = iceBlue.cpy().mul(0.6f);
                frontColor = mirrorWhite;
                trailEffect = MrFx.polyTrail;
                trailLength = 12;
                trailWidth = 2.6f;
                hitEffect = MrFx.diamondShock;
                despawnEffect = MrFx.diamondShock;
                shootEffect = MrFx.hexBurst;
                smokeEffect = MrFx.hexBurst;
                ammoMultiplier = 4;
            }});
            consumePower(0.5f);
        }};

        voidPulsar = new PowerTurret("void-pulsar") {{
            size = 3;
            health = 440;
            shootType = new LaserBulletType() {{
                damage = 85f;
                splashDamage = 42f;
                splashDamageRadius = 30f;
                length = 240f;
                width = 15f;
                lifetime = 24f;
                chargeEffect = MrFx.voidRift;
                lightColor = voidPurple;
                sideAngle = 25f;
                sideWidth = 2.5f;
                sideLength = 40f;
                colors = new Color[]{voidPurple.cpy().mul(0.35f), violet, mirrorWhite};
                hitEffect = MrFx.hexShockwave;
                shootEffect = MrFx.voidRift;
                smokeEffect = MrFx.voidRift;
            }};
            reload = 58f;
            recoil = 5f;
            shootSound = Sounds.shootLaser;
            shoot.firstShotDelay = 24f;
            requirements(Category.turret, with(voidOre, 190, resonantAlloy, 110, echoChip, 60, wasteSteel, 60));
            consumePower(2.6f);
        }};

        auroraRail = new PowerTurret("aurora-rail") {{
            size = 4;
            health = 560;
            shootType = new RailBulletType() {{
                damage = 240f;
                length = 340f;
                pierce = true;
                hitEffect = MrFx.railLines;
                pierceEffect = MrFx.railLines;
                endEffect = MrFx.railLines;
                pointEffect = MrFx.railLines;
                trailEffect = MrFx.polyTrail;
                shake = 1.2f;
                lightColor = violet;
                hitShake = 1.6f;
                // 蓄力：航母弹射导轨特效（两条平行亮线前冲）
                chargeEffect = MrFx.catapult;
            }};
            reload = 90f;
            recoil = 6f;
            shootSound = Sounds.shootLaser;
            shoot.firstShotDelay = 34f;
            requirements(Category.turret, with(prismLens, 140, echoChip, 100, abyssCore, 40));
            consumePower(3.4f);
        }};

        summonTurret = new SummonTurret("summon-turret") {{
            size = 3;
            health = 380;
            requirements(Category.turret, with(mirrorShard, 160, facetPlate, 90, prismCrystal, 70));
            shootType = new BasicBulletType(4.6f, 20f) {{
                width = 6f;
                height = 9f;
                lifetime = 30f;
                backColor = paleGold.cpy().mul(0.7f);
                frontColor = mirrorWhite;
                hitEffect = MrFx.mirrorShards;
                shootEffect = MrFx.triPulse;
            }};
            reload = 26f;
            range = 150f;
            shootSound = Sounds.shoot;
            consumePower(1.4f);
            summonType = MrUnits.falcon;
            summonReload = 60f * 11f;
            maxSummoned = 2;
            summonEffect = MrFx.summonRift;
        }};

        /* ============================================================
         *  单位工厂
         * ============================================================ */

        shardAssembler = new UnitFactory("shard-assembler") {{
            size = 3;
            health = 340;
            requirements(Category.units, with(mirrorShard, 90, facetPlate, 110, echoChip, 30));
            consumePower(1.4f);

            plans.add(new UnitPlan(MrUnits.mite, 60f * 4f, with(facetPlate, 30)));
            plans.add(new UnitPlan(MrUnits.rusthound, 60f * 4f, with(rustOre, 40, facetPlate, 30)));
            plans.add(new UnitPlan(MrUnits.crawler, 60f * 5f, with(mirrorShard, 40, prismCrystal, 30)));
            plans.add(new UnitPlan(MrUnits.dagger, 60f * 6f, with(prismCrystal, 50, facetPlate, 30)));
            plans.add(new UnitPlan(MrUnits.duneWalker, 60f * 8f, with(wasteSteel, 80, dunePlate, 40, facetPlate, 60)));
            plans.add(new UnitPlan(MrUnits.mender, 60f * 7f, with(prismCrystal, 60, facetPlate, 40)));
            plans.add(new UnitPlan(MrUnits.nomad, 60f * 6f, with(prismCrystal, 80, mirrorAlloy, 40, dunePlate, 10)));
            plans.add(new UnitPlan(MrUnits.envoy, 60f * 7f, with(prismCrystal, 70, echoChip, 30)));
            plans.add(new UnitPlan(MrUnits.cargo, 60f * 8f, with(facetPlate, 80, echoChip, 40, dunePlate, 20)));
            plans.add(new UnitPlan(MrUnits.nova, 60f * 10f, with(mirrorShard, 140, facetPlate, 80)));
            plans.add(new UnitPlan(MrUnits.falcon, 60f * 10f, with(prismCrystal, 110, mirrorAlloy, 60)));
        }};

        skyForge = new UnitFactory("sky-forge") {{
            size = 3;
            health = 360;
            requirements(Category.units, with(prismCrystal, 140, mirrorAlloy, 90, echoChip, 50));
            consumePower(2f);

            plans.add(new UnitPlan(MrUnits.vulture, 60f * 6f, with(prismCrystal, 70)));
            plans.add(new UnitPlan(MrUnits.cinderfly, 60f * 5f, with(rustOre, 50, prismCrystal, 60)));
            plans.add(new UnitPlan(MrUnits.wyvern, 60f * 10f, with(prismCrystal, 120, mirrorAlloy, 70)));
            plans.add(new UnitPlan(MrUnits.ark, 60f * 24f, with(mirrorAlloy, 260, prismCrystal, 200, echoChip, 80, dunePlate, 60)));
        }};

        facetUpgrader = new Reconstructor("facet-upgrader") {{
            size = 3;
            health = 380;
            constructTime = 60f * 8f;
            requirements(Category.units, with(prismCrystal, 160, prismLens, 80, mirrorAlloy, 60));
            consumePower(1.4f);

            addUpgrade(MrUnits.mite, MrUnits.sabre);
            addUpgrade(MrUnits.dagger, MrUnits.mace);
            addUpgrade(MrUnits.mender, MrUnits.aegis);
        }};

        prismUpgrader = new Reconstructor("prism-upgrader") {{
            size = 4;
            health = 460;
            constructTime = 60f * 11f;
            requirements(Category.units, with(mirrorAlloy, 220, lumenCrystal, 140, prismLens, 80));
            consumePower(2f);

            addUpgrade(MrUnits.vulture, MrUnits.specter);
            addUpgrade(MrUnits.cargo, MrUnits.skylift);
        }};

        abyssReconstructor = new Reconstructor("abyss-reconstructor") {{
            size = 5;
            health = 560;
            constructTime = 60f * 15f;
            requirements(Category.units, with(abyssCore, 100, resonantAlloy, 180, echoChip, 120));
            consumePower(3f);

            addUpgrade(MrUnits.skylift, MrUnits.leviathan);
            addUpgrade(MrUnits.mace, MrUnits.buster);
        }};

        /* ============================================================
         *  航母核心舱（隐藏，由 ark 的核心代理能力部署）
         * ============================================================ */

        arkCore = new CoreBlock("ark-core") {{
            size = 3;
            health = 3200;
            itemCapacity = 2000;
            unitType = UnitTypes.alpha;
            buildVisibility = BuildVisibility.hidden;
            requirements(Category.effect, BuildVisibility.hidden, with(facetPlate, 300, echoChip, 150));
            squareSprite = false;
        }};

        /* ============================================================
         *  全息投影白名单
         * ============================================================ */

        holoTurrets.addAll(
                glintTurret, shardScatter, facetLancer, mirageArc, echoRipple, prismCyclone,
                mirrorShotgun, prismMortar, voidPulsar, abyssLance, auroraRail, lumenLeach, summonTurret);
        holoUnits.addAll(
                MrUnits.mite, MrUnits.crawler, MrUnits.dagger, MrUnits.sabre, MrUnits.mace,
                MrUnits.rusthound, MrUnits.duneWalker, MrUnits.cinderfly,
                MrUnits.vulture, MrUnits.specter, MrUnits.falcon);

        for(Block b : holoTurrets){
            if(b instanceof PowerTurret && ((PowerTurret)b).shootType != null){
                holoBullets.put(b, ((PowerTurret)b).shootType);
            }else if(b instanceof ItemTurret){
                for(mindustry.entities.bullet.BulletType bt : ((ItemTurret)b).ammoTypes.values()){
                    if(bt != null){
                        holoBullets.put(b, bt);
                        break;
                    }
                }
            }
        }
    }

    /* ============================================================
     *  工具
     * ============================================================ */

    private static EchoFabricator.FabricatorRecipe recipe(String id, ItemStack[] input, ItemStack output, float time, Color color){
        EchoFabricator.FabricatorRecipe r = new EchoFabricator.FabricatorRecipe();
        r.id = id;
        r.input = input;
        r.output = output;
        r.craftTime = time;
        r.color = color;
        return r;
    }

    /* ============================================================
     *  多配方工厂
     * ============================================================ */

    /**
     * 多配方工厂：
     *   - 初始无配方，点击配置面板里的配方卡选择；
     *   - 选中配方后建筑上永久显示高亮描边与进度条；
     *   - 配方保存进世界存档（saveConfig），蓝图会带上配方。
     */
    public static class EchoFabricator extends Block {
        public Seq<FabricatorRecipe> recipes = new Seq<>();
        public float powerUse = 1.1f;

        public EchoFabricator(String name){
            super(name);
            solid = true;
            update = true;
            configurable = true;
            saveConfig = true;
            hasItems = true;
            hasPower = true;
            sync = true;

            config(Integer.class, (EchoFabricatorBuild b, Integer i) -> {
                if(i == -1 || (i >= 0 && i < recipes.size)) b.recipeId = i;
            });
        }

        public static class FabricatorRecipe {
            public String id;
            public ItemStack[] input;
            public ItemStack output;
            public float craftTime;
            public Color color = Color.white;
        }

        public class EchoFabricatorBuild extends Building {
            public int recipeId = -1;
            public float progress;
            public float warmup;

            public float currentPowerUse(){
                return recipeId >= 0 ? powerUse : 0f;
            }

            @Override
            public void updateTile(){
                if(recipeId < 0){
                    progress = 0f;
                    warmup = Mathf.approachDelta(warmup, 0f, 0.08f);
                    return;
                }

                FabricatorRecipe r = recipes.get(recipeId);
                if(r == null){
                    recipeId = -1;
                    return;
                }

                boolean canOutput = items.get(r.output.item) + r.output.amount <= itemCapacity;
                boolean hasInput = true;
                for(ItemStack s : r.input){
                    if(items.get(s.item) < s.amount){ hasInput = false; break; }
                }

                if(hasInput && canOutput && efficiency > 0f){
                    warmup = Mathf.approachDelta(warmup, 1f, 0.1f);
                    progress += edelta() / r.craftTime;

                    if(progress >= 1f){
                        progress %= 1f;
                        for(ItemStack s : r.input) items.remove(s);
                        items.add(r.output.item, r.output.amount);
                        MrFx.starFlash.at(x, y, recipes.indexOf(r) * 40f, r.color);
                    }
                }else{
                    warmup = Mathf.approachDelta(warmup, 0f, 0.08f);
                }
            }

            @Override
            public void buildConfiguration(Table table){
                table.add(Core.bundle.get("mirror-world.fabricator.title")).padBottom(6f).row();

                for(int i = 0; i < recipes.size; i++){
                    final int idx = i;
                    FabricatorRecipe r = recipes.get(i);

                    Table card = new Table();
                    card.background(recipeId == i ? Styles2.cardSelected : Styles2.card);
                    card.margin(6f);

                    if(r.output.item.uiIcon != null) card.add(new Image(r.output.item.uiIcon)).size(30f).padRight(8f);
                    card.add(r.output.item.localizedName + " x" + r.output.amount).left().growX();
                    card.labelWrap(Core.bundle.get("mirror-world.fabricator.time") + ": " + (int)(r.craftTime / 60f) + "s").right().width(70f);

                    Button btn = new Button(Styles2.cardBtn);
                    btn.add(card).grow();
                    btn.clicked(() -> configure(idx));
                    table.add(btn).growX().height(44f).padBottom(4f).row();
                }

                table.button(Icon.cancel, Styles2.clearBtn, () -> configure(-1))
                        .size(44f).padTop(2f).row();
            }

            @Override
            public void draw(){
                super.draw();

                if(recipeId >= 0){
                    FabricatorRecipe r = recipes.get(recipeId);
                    float z = Draw.z();
                    Draw.z(Layer.blockAdditive);

                    float base = block.size * tilesize - 6f;
                    float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 30f, 1f);

                    // 选中配方：永久高亮描边（暗层晕 + 亮层细线）
                    Draw.color(r.color, 0.10f + 0.06f * pulse);
                    Lines.stroke(5f);
                    Lines.square(x, y, base * 0.98f, 45f);
                    Draw.color(Color.white, 0.45f + 0.25f * pulse);
                    Lines.stroke(1.1f);
                    Lines.square(x, y, base * 0.92f, 45f);

                    // 进度条
                    MrFx.bar(x, y - block.size * tilesize / 2f - 8f, block.size * tilesize * 0.7f,
                            Mathf.clamp(progress), r.color);

                    Draw.reset();
                    Draw.z(z);
                }

                if(warmup > 0.01f){
                    float z = Draw.z();
                    Draw.z(Layer.blockAdditive - 0.1f);
                    Draw.color(iceBlue, warmup * 0.14f);
                    Fill.rect(x, y, block.size * tilesize, block.size * tilesize);
                    Draw.reset();
                    Draw.z(z);
                }
            }

            @Override
            public void write(arc.util.io.Writes writer){
                super.write(writer);
                writer.b(recipeId + 1);
            }

            @Override
            public void read(arc.util.io.Reads reader, byte revision){
                super.read(reader, revision);
                recipeId = reader.b() - 1;
                if(recipeId < -1 || recipeId >= recipes.size) recipeId = -1;
            }
        }
    }

    /* ============================================================
     *  全息投影阵列
     * ============================================================ */

    /**
     * 全息投影阵列：
     *   - 玩家在配置面板的 9x9 网格中手动选点；
     *   - 空点 -> 选择炮塔或单位进行投影；已投影的点 -> 点击移除；
     *   - 投影炮塔：绘制半透明 fullIcon + 力墙投影式六边形微光，使用真实弹药发射；
     *     没有血量、不占用方块、可覆盖在任何建筑上，弹药无限；
     *   - 投影单位：真实单位实体，由 HoloAI 锚定在阵附近固定范围内活动；
     *   - 电力消耗 = 基础 + 每个炮塔投影 / 每个单位投影各自计费。
     */
    public static class HologramArray extends Block {
        /** 投影半径（格）。9x9 -> 4 */
        public int projectionRadius = 4;
        public float basePower = 0.6f;
        public float turretPower = 0.45f;
        public float unitPower = 0.7f;
        public Color holoColor = Color.valueOf("9fd8ff");

        public HologramArray(String name){
            super(name);
            solid = true;
            update = true;
            configurable = true;
            saveConfig = true;
            sync = true;
            hasPower = true;

            config(Integer.class, (HologramArrayBuild b, Integer cell) -> b.removeAt(cell));
            config(Long.class, (HologramArrayBuild b, Long packed) -> b.addProjection(packed));
        }

        public class HologramArrayBuild extends Building {
            /** cellIndex -> contentId */
            public IntIntMap cells = new IntIntMap();
            public ObjectMap<Integer, Unit> holoUnitMap = new ObjectMap<>();
            public IntFloatMap cooldowns = new IntFloatMap();
            public float time;

            public int gridSpan(){
                return 2 * projectionRadius + 1;
            }

            public int cellAt(int dx, int dy){
                return (dy + projectionRadius) * gridSpan() + (dx + projectionRadius);
            }

            public int dxOf(int cell){
                return cell % gridSpan() - projectionRadius;
            }

            public int dyOf(int cell){
                return cell / gridSpan() - projectionRadius;
            }

            public float cellX(int cell){
                return x + dxOf(cell) * tilesize;
            }

            public float cellY(int cell){
                return y + dyOf(cell) * tilesize;
            }

            public boolean inRange(int cell){
                int dx = dxOf(cell), dy = dyOf(cell);
                return dx >= -projectionRadius && dx <= projectionRadius
                        && dy >= -projectionRadius && dy <= projectionRadius;
            }

            public float powerUse(){
                int turrets = 0, units = 0;
                for(IntIntMap.Entry e : cells.entries()){
                    mindustry.ctype.Content c = contentByID(e.value);
                    if(c instanceof Block) turrets++;
                    else if(c instanceof UnitType) units++;
                }
                return basePower + turrets * turretPower + units * unitPower;
            }

            /** 打包 cell + contentId 到 long。 */
            public long pack(int cell, int id){
                return ((long)cell << 16) | (id & 0xffffL);
            }

            public void addProjection(long packed){
                int cell = (int)(packed >> 16);
                int id = (int)(packed & 0xffffL);

                if(!inRange(cell) || cells.containsKey(cell)) return;

                mindustry.ctype.Content c = contentByID(id);
                if(c instanceof Block && holoTurrets.contains((Block)c)){
                    cells.put(cell, id);
                    MrFx.holoPlace.at(cellX(cell), cellY(cell), 0f, holoColor);
                }else if(c instanceof UnitType && holoUnits.contains((UnitType)c)){
                    UnitType type = (UnitType)c;
                    Unit u = type.create(team);
                    if(u == null) return;
                    float cx = cellX(cell), cy = cellY(cell);
                    u.set(cx, cy);
                    u.rotation = 90f;
                    u.controller(new HoloAI(cx, cy, (projectionRadius + 1.2f) * tilesize));
                    u.add();
                    cells.put(cell, id);
                    holoUnitMap.put(cell, u);
                    MrFx.holoPlace.at(cx, cy, 0f, holoColor);
                }
            }

            public void removeAt(int cell){
                if(!cells.containsKey(cell)) return;
                Unit u = holoUnitMap.get(cell);
                if(u != null && !u.dead) u.remove();
                holoUnitMap.remove(cell);
                cooldowns.remove(cell, 0f);
                cells.remove(cell);
                MrFx.holoRemove.at(cellX(cell), cellY(cell), 0f, holoColor);
            }

            public mindustry.ctype.Content contentByID(int id){
                mindustry.ctype.Content c = content.getByID(mindustry.ctype.ContentType.block, id);
                if(c != null) return c;
                return content.getByID(mindustry.ctype.ContentType.unit, id);
            }

            @Override
            public void updateTile(){
                time += Time.delta;

                // 清理死亡/消失的投影单位
                int[] deadKeys = new int[cells.size];
                int deadCount = 0;
                for(IntIntMap.Entry e : cells.entries()){
                    mindustry.ctype.Content c = contentByID(e.value);
                    if(c instanceof UnitType){
                        Unit u = holoUnitMap.get(e.key);
                        if(u == null || u.dead || u.team != team){
                            deadKeys[deadCount++] = e.key;
                        }
                    }
                }
                for(int i = 0; i < deadCount; i++){
                    holoUnitMap.remove(deadKeys[i]);
                    cells.remove(deadKeys[i]);
                }

                // 投影炮塔开火（无限弹药，真实子弹）
                for(IntIntMap.Entry e : cells.entries()){
                    mindustry.ctype.Content c = contentByID(e.value);
                    if(!(c instanceof Turret)) continue;

                    Turret t = (Turret)c;
                    mindustry.entities.bullet.BulletType bt = holoBullets.get((Block)c);
                    float cd = cooldowns.get(e.key, 0f);
                    cd -= Time.delta * efficiency;
                    if(cd > 0f){
                        cooldowns.put(e.key, cd);
                        continue;
                    }

                    float tx = cellX(e.key), ty = cellY(e.key);
                    Unit target = Units.closestEnemy(team, tx, ty, t.range,
                            u -> u.isValid() && !u.dead && u.type != null
                                    && (u.type.flying ? t.targetAir : t.targetGround));
                    float angle;
                    if(target != null){
                        angle = Mathf.angle(target.x - tx, target.y - ty);
                    }else{
                        Building tb = Units.findEnemyTile(team, tx, ty, t.range, b -> true);
                        if(tb == null){
                            cooldowns.put(e.key, 0f);
                            continue;
                        }
                        angle = Mathf.angle(tb.x - tx, tb.y - ty);
                    }

                    if(bt != null){
                        bt.create(this, team, tx, ty, angle, 1f, 1f);
                        if(t.shootEffect != null) t.shootEffect.at(tx, ty, angle, holoColor);
                        else MrFx.triPulse.at(tx, ty, angle, holoColor);
                    }
                    cooldowns.put(e.key, t.reload);
                }
            }

            @Override
            public void buildConfiguration(Table table){
                table.add(Core.bundle.get("mirror-world.holo.title")).padBottom(6f).row();

                int span = gridSpan();
                Table grid = new Table();
                for(int row = span - 1; row >= 0; row--){
                    for(int col = 0; col < span; col++){
                        int cell = row * span + col;
                        mindustry.ctype.Content c = cells.containsKey(cell) ? contentByID(cells.get(cell)) : null;

                        Button btn = new Button(Styles2.cellBtn);
                        btn.margin(0f);
                        if(c instanceof mindustry.ctype.UnlockableContent){
                            Image img = new Image(((mindustry.ctype.UnlockableContent)c).uiIcon);
                            img.setColor(holoColor);
                            btn.add(img).size(22f);
                        }else{
                            btn.add("+").color(holoColor.cpy().a(0.35f));
                        }
                        btn.clicked(() -> onCellClicked(cell, c));
                        grid.add(btn).size(28f).pad(1f);
                    }
                    grid.row();
                }
                table.add(grid).row();

                table.add(Core.bundle.get("mirror-world.holo.hint"))
                        .color(Color.lightGray).width(220f).wrap().padTop(6f).row();

                table.button(Icon.cancel, Styles2.clearBtn, () -> {
                    int[] keys = new int[cells.size];
                    int n = 0;
                    for(IntIntMap.Entry e : cells.entries()) keys[n++] = e.key;
                    for(int i = 0; i < n; i++) removeAt(keys[i]);
                }).size(44f).padTop(6f).row();
            }

            /** 点击网格单元：已有投影 -> 移除；空点 -> 打开选择对话框。 */
            public void onCellClicked(int cell, mindustry.ctype.Content existing){
                if(existing != null){
                    removeAt(cell);
                    return;
                }
                showPickDialog(cell);
            }

            public void showPickDialog(int cell){
                Dialog dialog = new Dialog(Core.bundle.get("mirror-world.holo.pick"), Styles2.dialog);
                dialog.cont.margin(12f);

                Label t1 = new Label(Core.bundle.get("mirror-world.holo.turrets"));
                t1.setColor(holoColor);
                dialog.cont.add(t1).padBottom(4f).row();

                Table tur = new Table();
                for(Block b : holoTurrets){
                    Button btn = new Button(Styles2.cellBtn);
                    if(b.uiIcon != null) btn.add(new Image(b.uiIcon)).size(26f);
                    btn.clicked(() -> {
                        dialog.hide();
                        configure(pack(cell, b.id));
                    });
                    tur.add(btn).size(34f).pad(2f);
                }
                dialog.cont.add(new ScrollPane(tur)).maxHeight(80f).row();

                Label t2 = new Label(Core.bundle.get("mirror-world.holo.units"));
                t2.setColor(holoColor);
                dialog.cont.add(t2).padTop(8f).padBottom(4f).row();

                Table uni = new Table();
                for(UnitType u : holoUnits){
                    Button btn = new Button(Styles2.cellBtn);
                    if(u.uiIcon != null) btn.add(new Image(u.uiIcon)).size(26f);
                    btn.clicked(() -> {
                        dialog.hide();
                        configure(pack(cell, u.id));
                    });
                    uni.add(btn).size(34f).pad(2f);
                }
                dialog.cont.add(new ScrollPane(uni)).maxHeight(80f).row();

                dialog.cont.button(Core.bundle.get("mirror-world.holo.cancel"), Styles2.clearBtn2, dialog::hide)
                        .size(160f, 40f).padTop(8f).row();

                dialog.show();
            }

            @Override
            public void draw(){
                super.draw();

                float z = Draw.z();
                float pulse = 0.5f + 0.5f * Mathf.absin(time, 22f, 1f);

                for(IntIntMap.Entry e : cells.entries()){
                    mindustry.ctype.Content c = contentByID(e.value);
                    float cx = cellX(e.key), cy = cellY(e.key);

                    if(c instanceof Block && holoTurrets.contains((Block)c)){
                        Block b = (Block)c;
                        // 半透明全息炮塔
                        Draw.z(Layer.blockAdditive);
                        Draw.color(Color.white, 0.42f + 0.10f * pulse);
                        if(b.fullIcon != null && b.fullIcon.found()){
                            Draw.rect(b.fullIcon, cx, cy,
                                    b.fullIcon.width * 0.86f, b.fullIcon.height * 0.86f, 0f);
                        }
                        // 力墙投影式微光：六边形双层旋转描边 + 极淡填充
                        float r = b.size * tilesize * 0.62f;
                        Draw.color(holoColor, 0.10f + 0.05f * pulse);
                        Fill.poly(cx, cy, 6, r, time * 0.8f);
                        Draw.color(holoColor, 0.30f + 0.12f * pulse);
                        Lines.stroke(1.3f);
                        Lines.poly(cx, cy, 6, r, time * 0.8f);
                        Draw.color(holoColor, 0.16f + 0.08f * pulse);
                        Lines.stroke(0.9f);
                        Lines.poly(cx, cy, 6, r * 0.72f, -time * 1.1f);
                    }else if(c instanceof UnitType){
                        Unit u = holoUnitMap.get(e.key);
                        if(u == null || u.dead) continue;
                        // 单位脚下的全息光环
                        Draw.z(Layer.effect);
                        float r = u.hitSize * 0.8f;
                        Draw.color(holoColor, 0.22f + 0.10f * pulse);
                        Fill.poly(u.x, u.y, 6, r, time * 0.9f);
                        Draw.color(holoColor, 0.45f + 0.15f * pulse);
                        Lines.stroke(1.1f);
                        Lines.poly(u.x, u.y, 6, r, time * 0.9f);
                        Draw.color(Color.white, 0.2f + 0.1f * pulse);
                        Lines.stroke(0.7f);
                        Lines.poly(u.x, u.y, 6, r * 0.7f, -time * 1.3f);
                    }
                }

                Draw.reset();
                Draw.z(z);
            }

            @Override
            public void drawSelect(){
                super.drawSelect();
                Drawf.dashCircle(x, y, (projectionRadius + 0.5f) * tilesize, holoColor);
            }

            @Override
            public void onDestroyed(){
                super.onDestroyed();
                int[] keys = new int[cells.size];
                int n = 0;
                for(IntIntMap.Entry e : cells.entries()) keys[n++] = e.key;
                for(int i = 0; i < n; i++){
                    Unit u = holoUnitMap.get(keys[i]);
                    if(u != null && !u.dead) u.remove();
                }
                cells.clear();
                holoUnitMap.clear();
            }

            @Override
            public void write(arc.util.io.Writes writer){
                super.write(writer);
                writer.b(cells.size);
                for(IntIntMap.Entry e : cells.entries()){
                    writer.i(e.key);
                    writer.i(e.value);
                }
            }

            @Override
            public void read(arc.util.io.Reads reader, byte revision){
                super.read(reader, revision);
                cells.clear();
                holoUnitMap.clear();
                int n = reader.b();
                for(int i = 0; i < n; i++){
                    int k = reader.i();
                    int v = reader.i();
                    cells.put(k, v);
                }
                // 实体在读取后延迟恢复（WorldLoadEvent 之后的 content ready 阶段由 updateTile 校验）
                Time.runTask(10f, () -> {
                    try{
                        for(IntIntMap.Entry e : cells.entries()){
                            mindustry.ctype.Content c = contentByID(e.value);
                            if(c instanceof UnitType && !holoUnitMap.containsKey(e.key)){
                                UnitType type = (UnitType)c;
                                Unit u = type.create(team);
                                if(u != null){
                                    float cx = cellX(e.key), cy = cellY(e.key);
                                    u.set(cx, cy);
                                    u.rotation = 90f;
                                    u.controller(new HoloAI(cx, cy, (projectionRadius + 1.2f) * tilesize));
                                    u.add();
                                    holoUnitMap.put(e.key, u);
                                }
                            }
                        }
                    }catch(Throwable t){
                        Log.err("[MirrorWorld] hologram restore failed", t);
                    }
                });
            }
        }
    }

    /* ============================================================
     *  全息单位 AI：锚定 + 束缚，先打单位后打建筑
     * ============================================================ */

    public static class HoloAI extends AIController {
        public float anchorX, anchorY, leash;
        private final Vec2 anchorVec = new Vec2();

        public HoloAI(){
        }

        public HoloAI(float ax, float ay, float leash){
            this.anchorX = ax;
            this.anchorY = ay;
            this.leash = leash;
            anchorVec.set(ax, ay);
        }

        @Override
        public void updateUnit(){
            if(unit == null || unit.dead || unit.type == null) return;

            anchorVec.set(anchorX, anchorY);
            float dist = Mathf.dst(unit.x, unit.y, anchorX, anchorY);

            // 束缚：超出活动范围立刻回撤
            if(dist > leash){
                unit.isShooting = false;
                moveTo(anchorVec, 4f, 60f);
                return;
            }

            // 复用原版瞄准 / 开火 / isShooting 逻辑
            updateTargeting();
            updateWeapons();

            if(target != null){
                // 跟随目标作战，保持在武器射程内
                moveTo(target, unit.range() * 0.55f, 60f);
            }else{
                // 锚点附近徘徊
                moveTo(anchorVec, leash * 0.4f, 80f);
            }
        }
    }

    /* ============================================================
     *  召唤炮塔
     * ============================================================ */

    /** 普通炮塔 + 周期性召唤护卫单位（falcon）。 */
    public static class SummonTurret extends PowerTurret {
        public UnitType summonType;
        public float summonReload = 60f * 12f;
        public int maxSummoned = 2;
        public Effect summonEffect = MrFx.summonRift;

        public SummonTurret(String name){
            super(name);
        }

        public class SummonTurretBuild extends PowerTurretBuild {
            public Seq<Unit> summoned = new Seq<>();
            public float counter;

            @Override
            public void updateTile(){
                super.updateTile();

                summoned.removeAll(u -> u == null || u.dead || u.team != team);

                if(summonType != null && summoned.size < maxSummoned){
                    counter += delta();
                    if(counter >= summonReload){
                        counter = 0f;
                        Unit u = summonType.create(team);
                        if(u != null){
                            u.set(x, y + block.size * tilesize / 2f);
                            u.rotation = 90f;
                            u.add();
                            summoned.add(u);
                            summonEffect.at(x, y, 90f);
                            MrFx.unitPrint.at(x, y, 0f, summonType);
                        }
                    }
                }
            }
        }
    }

    /* ============================================================
     *  地形同化器
     * ============================================================ */

    /**
     * 周期性把范围内地块转换为目标地板：
     *   - onlyCrimson = true（terraformer）：只处理绯红菌地板/墙 -> 红沙/清除；
     *   - onlyCrimson = false（assimilator）：把所有可通行地表 -> 镜面金属地板。
     * 不覆盖矿石层。
     */
    public static class TerrainAssimilator extends Block {
        public float convertRadius = 7;
        public boolean onlyCrimson = true;
        public Floor targetFloor = null;
        public float convertInterval = 30f;
        public int tilesPerCycle = 6;

        public TerrainAssimilator(String name){
            super(name);
            update = true;
            solid = true;
            hasPower = true;
            hasItems = true;
        }

        public class TerrainAssimilatorBuild extends Building {
            public int timerConvert = timers++;

            @Override
            public void updateTile(){
                if(efficiency <= 0f) return;
                if(!timer(timerConvert, convertInterval)) return;

                int cx = tile.x, cy = tile.y;
                int r = (int)convertRadius;
                int converted = 0;

                for(int dy = r; dy >= -r && converted < tilesPerCycle; dy--){
                    for(int dx = -r; dx <= r && converted < tilesPerCycle; dx++){
                        if(dx * dx + dy * dy > r * r) continue;
                        Tile t = world.tile(cx + dx, cy + dy);
                        if(t == null) continue;
                        if(convert(t)) converted++;
                    }
                }

                if(converted > 0){
                    MrFx.terraform.at(x + Mathf.range(20f), y + Mathf.range(20f), Time.time * 10f % 360f);
                    consume();
                }
            }

            private boolean convert(Tile t){
                Floor fb = t.floor();
                Block blockB = t.block();

                // 有矿石层的地块不处理，保留资源
                if(t.overlay() != null && t.overlay() != mindustry.content.Blocks.air) return false;

                boolean isCrimsonFloor = fb == AntichthonBlocks.crimsonCarpet || fb == AntichthonBlocks.whiteStalkCarpet;
                boolean isCrimsonWall = AntichthonBlocks.crimsonWalls.contains(blockB);

                // 墙：只清理绯红菌墙
                if(isCrimsonWall){
                    t.setNet(mindustry.content.Blocks.air);
                    return true;
                }

                if(!isCrimsonFloor) return false;
                if(fb.isLiquid || fb.liquidDrop != null) return false;

                Floor dest = targetFloor;
                if(dest == null) dest = AntichthonBlocks.redSand;

                if(fb == dest) return false;

                t.setFloorNet(dest);
                return true;
            }
        }
    }

    /* ============================================================
     *  地雷
     * ============================================================ */

    /** 镜潮地雷：敌人靠近即引爆，几何风格闪光。 */
    public static class ShardMine extends Block {
        public float triggerRadius = 26f;
        public float explosionRadius = 42f;
        public float explosionDamage = 42f;

        public ShardMine(String name){
            super(name);
            update = true;
            solid = false;
            targetable = false;
        }

        public class ShardMineBuild extends Building {
            @Override
            public void updateTile(){
                Unit e = Units.closestEnemy(team, x, y, triggerRadius,
                        u -> u.isValid() && !u.dead && !u.type.flying);
                if(e != null){
                    Damage.damage(team, x, y, explosionRadius, explosionDamage);
                    MrFx.diamondShock.at(x, y);
                    MrFx.mirrorShards.at(x, y);
                    Drawf.light(x, y, explosionRadius * 1.5f, MrFx.darkAmber, 0.8f);
                    kill();
                }
            }

            @Override
            public void draw(){
                super.draw();
                float z = Draw.z();
                Draw.z(Layer.blockAdditive);
                float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 20f, 1f);
                Draw.color(iceBlue, 0.35f + 0.3f * pulse);
                Lines.stroke(1.1f);
                Lines.poly(x, y, 4, 5.5f, Time.time * 1.4f);
                Draw.reset();
                Draw.z(z);
            }
        }
    }

    /* ============================================================
     *  连续光束炮塔（halo-beam）
     * ============================================================ */

    /** ContinuousTurret 的薄封装，便于以后扩展治疗/减速等行为。 */
    public static class HoloCompatibleTurret extends mindustry.world.blocks.defense.turrets.ContinuousTurret {
        public HoloCompatibleTurret(String name){
            super(name);
        }
    }

    /* ============================================================
     *  轻量样式（配置面板用，避免改动全局 UI）
     * ============================================================ */

    public static class Styles2 {
        public static arc.scene.style.Drawable card, cardSelected;
        public static arc.scene.ui.Dialog.DialogStyle dialog;
        public static arc.scene.ui.TextButton.TextButtonStyle cardBtn, clearBtn2, cellBtn;
        public static arc.scene.ui.ImageButton.ImageButtonStyle clearBtn;

        static {
            card = mindustry.ui.Styles.black6;
            cardSelected = mindustry.ui.Styles.black3;
            dialog = mindustry.ui.Styles.defaultDialog;
            clearBtn = new arc.scene.ui.ImageButton.ImageButtonStyle(){{
                imageUp = mindustry.ui.Styles.black6;
                imageOver = mindustry.ui.Styles.black3;
                imageDown = mindustry.ui.Styles.flatDown;
            }};
            cardBtn = new arc.scene.ui.TextButton.TextButtonStyle(){{
                font = mindustry.ui.Fonts.def;
                up = mindustry.ui.Styles.black6;
                over = mindustry.ui.Styles.black3;
                down = mindustry.ui.Styles.flatDown;
                checked = mindustry.ui.Styles.flatDown;
            }};
            clearBtn2 = mindustry.ui.Styles.defaultt;
            cellBtn = new arc.scene.ui.TextButton.TextButtonStyle(){{
                font = mindustry.ui.Fonts.def;
                up = mindustry.ui.Styles.black5;
                over = mindustry.ui.Styles.black3;
                down = mindustry.ui.Styles.flatDown;
            }};
        }
    }
}
