package MirrorWorld.content;

import MirrorWorld.MrPostFx;
import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.Angles;
import arc.math.Mathf;
import arc.math.geom.Vec2;
import arc.scene.event.Touchable;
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
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Fx;
import mindustry.content.StatusEffects;
import mindustry.content.UnitTypes;
import mindustry.entities.Damage;
import mindustry.entities.Effect;
import mindustry.entities.Units;
import mindustry.entities.bullet.ArtilleryBulletType;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.entities.bullet.BulletType;
import mindustry.entities.bullet.ContinuousLaserBulletType;
import mindustry.entities.bullet.FlakBulletType;
import mindustry.entities.bullet.LaserBulletType;
import mindustry.entities.bullet.LightningBulletType;
import mindustry.entities.bullet.RailBulletType;
import mindustry.entities.bullet.SapBulletType;
import mindustry.entities.part.RegionPart;
import mindustry.entities.pattern.ShootAlternate;
import mindustry.entities.pattern.ShootSpread;
import mindustry.entities.units.AIController;
import mindustry.game.EventType.Trigger;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Bullet;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Healthc;
import mindustry.gen.Hitboxc;
import mindustry.gen.Icon;
import mindustry.gen.Player;
import mindustry.gen.Shieldc;
import mindustry.gen.Sounds;
import mindustry.gen.Tex;
import mindustry.gen.Unit;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.type.Category;
import mindustry.type.ItemStack;
import mindustry.type.LiquidStack;
import mindustry.type.Sector;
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
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import mindustry.world.blocks.storage.StorageBlock;
import mindustry.world.blocks.units.Reconstructor;
import mindustry.world.blocks.units.RepairTurret;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.draw.DrawTurret;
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
    /** 白队转换器：检测到黄队玩家进入范围后释放冲击波，把全图黄队转为白队并自毁 */
    public static TeamConverter teamConverter;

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
                requirements(Category.effect, with(bauxite, 1200, aluminumPlate, 300));
                // 微光核心的伴生核心单位：玩家手绘「初芯」
                unitType = MrUnits.coreInitiate;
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
            requirements(Category.effect, with(bauxite, 2000, aluminumPlate, 800));
            unitType = UnitTypes.alpha;
            update = true;
            squareSprite = false;
        }};

        coreEvoke = new MrCores.TurretCoreBlock("core-evoke") {{
            size = 5;
            health = 6800;
            itemCapacity = 8000;
            requirements(Category.effect, with(aluminumPlate, 1400, nickelOre, 900, nickelAlloy, 400));
            unitType = UnitTypes.beta;
            squareSprite = false;
        }};

        coreMirror = new CoreMirrorBlock("core-mirror"){
            {
                size = 6;
                health = 9600;
                itemCapacity = 13000;
                requirements(Category.effect, with(nickelOre, 2200, nickelAlloy, 1200, lithiumBattery, 300));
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
                requirements(Category.effect, with(nickelOre, 4000, nickelAlloy, 2400, lithiumBattery, 800, plutonium, 400));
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
            requirements(Category.effect, with(opticalLens, 250, circuitBoard, 200, borosilicateGlass, 150));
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
            requirements(Category.effect, with(aluminumPlate, 200, nickelOre, 150));
            consumePower(0.6f);
        }};

        assimilator = new TerrainAssimilator("assimilator") {{
            size = 3;
            health = 620;
            convertRadius = 9;
            onlyCrimson = false;
            targetFloor = AntichthonBlocks.mirrorMetalFloor;
            requirements(Category.effect, with(aluminumPlate, 800, nickelOre, 600, circuitBoard, 200));
            consumePower(1.4f);
        }};

        /* ============================================================
         *  传国玉玺
         * ============================================================ */

        teamConverter = new TeamConverter("team-converter") {{
            size = 3;
            health = 1600;
            requirements(Category.effect, BuildVisibility.shown, with(carbonSteel, 300, circuitBoard, 200, nickelAlloy, 150));
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
        }};

        shardMine = new ShardMine("shard-mine") {{
            size = 1;
            health = 60;
            requirements(Category.effect, with(bauxite, 100, nickelOre, 80));
        }};

        /* ============================================================
         *  防御：墙 / 门
         * ============================================================ */

        shardWall = new Wall("shard-wall") {{
            health = 130;
            requirements(Category.defense, with(bauxite, 12));
        }};
        shardWallLarge = new Wall("shard-wall-large") {{
            size = 2;
            health = 130 * 4;
            requirements(Category.defense, with(bauxite, 48));
        }};
        shardDoor = new Door("shard-door") {{
            health = 130;
            requirements(Category.defense, with(bauxite, 12));
        }};

        facetWall = new Wall("facet-wall") {{
            health = 190;
            requirements(Category.defense, with(aluminumPlate, 12));
        }};
        facetWallLarge = new Wall("facet-wall-large") {{
            size = 2;
            health = 190 * 4;
            requirements(Category.defense, with(aluminumPlate, 48));
        }};
        facetDoor = new Door("facet-door") {{
            health = 190;
            requirements(Category.defense, with(aluminumPlate, 12));
        }};

        mirrorWall = new ShieldWall("mirror-wall") {{
            health = 230;
            shieldHealth = 700;
            requirements(Category.defense, with(nickelAlloy, 12, carbonSteel, 8));
        }};

        prismWall = new Wall("prism-wall") {{
            health = 270;
            requirements(Category.defense, with(nickelOre, 12));
        }};
        prismWallLarge = new Wall("prism-wall-large") {{
            size = 2;
            health = 270 * 4;
            requirements(Category.defense, with(nickelOre, 48, armorPlate, 20));
        }};

        veilWall = new ShieldWall("veil-wall") {{
            health = 210;
            shieldHealth = 950;
            requirements(Category.defense, with(carbonFiber, 10));
        }};
        veilWallLarge = new ShieldWall("veil-wall-large") {{
            size = 2;
            health = 210 * 4;
            shieldHealth = 950 * 4;
            requirements(Category.defense, with(carbonFiber, 40));
        }};

        /* ============================================================
         *  钻头
         * ============================================================ */

        echoDrill = new Drill("echo-drill") {{
            size = 2;
            tier = 2;
            drillTime = 280f;
            health = 120;
            requirements(Category.production, with(bauxite, 60, aluminumPlate, 40));
            consumePower(0.35f);
        }};

        prismDrill = new Drill("prism-drill") {{
            size = 2;
            tier = 2;
            drillTime = 220f;
            health = 150;
            requirements(Category.production, with(bauxite, 90, nickelOre, 60));
            consumePower(0.6f);
        }};

        lumenDrill = new Drill("lumen-drill") {{
            size = 3;
            tier = 3;
            drillTime = 200f;
            health = 200;
            requirements(Category.production, with(nickelOre, 120, aluminumPlate, 80, tungstenOre, 60));
            consumePower(0.9f);
        }};

        mirrorBore = new Drill("mirror-bore") {{
            size = 3;
            tier = 4;
            drillTime = 240f;
            health = 260;
            requirements(Category.production, with(nickelAlloy, 120, tungstenOre, 80, circuitBoard, 40));
            consumePower(1.4f);
        }};

        abyssBore = new Drill("abyss-bore") {{
            size = 4;
            tier = 5;
            drillTime = 300f;
            health = 340;
            requirements(Category.production, with(molybdenumOre, 160, tungstenAlloy, 100, opticalLens, 60));
            consumePower(2.2f);
        }};

        /* ============================================================
         *  物流
         * ============================================================ */

        mirageConveyor = new Conveyor("mirage-conveyor") {{
            health = 60;
            speed = 0.08f;
            requirements(Category.distribution, with(bauxite, 1));
        }};

        prismConveyor = new Conveyor("prism-conveyor") {{
            health = 90;
            speed = 0.15f;
            requirements(Category.distribution, with(nickelOre, 1, aluminumPlate, 1));
        }};

        shardStack = new StackConveyor("shard-stack") {{
            health = 90;
            speed = 0.06f;
            requirements(Category.distribution, with(bauxite, 4, aluminumPlate, 2));
        }};

        shardJunction = new Junction("shard-junction") {{
            health = 70;
            requirements(Category.distribution, with(bauxite, 4));
        }};

        facetRouter = new Router("facet-router") {{
            health = 90;
            requirements(Category.distribution, with(aluminumPlate, 6));
        }};

        facetSorter = new Sorter("facet-sorter") {{
            health = 110;
            requirements(Category.distribution, with(circuitBoard, 8, aluminumPlate, 4));
        }};

        /* ============================================================
         *  液体
         * ============================================================ */

        tideConduit = new Conduit("tide-conduit") {{
            health = 70;
            requirements(Category.liquid, with(aluminumPlate, 1));
        }};

        prismConduit = new Conduit("prism-conduit") {{
            health = 110;
            requirements(Category.liquid, with(nickelOre, 1, aluminumPlate, 1));
        }};

        echoBridge = new LiquidBridge("echo-bridge") {{
            health = 90;
            range = 5;
            requirements(Category.liquid, with(circuitBoard, 12, aluminumPlate, 8));
        }};

        mirrorBridge = new LiquidBridge("mirror-bridge") {{
            health = 120;
            range = 9;
            requirements(Category.liquid, with(nickelAlloy, 14, circuitBoard, 8));
        }};

        tideBridge = new LiquidBridge("tide-bridge") {{
            health = 140;
            range = 12;
            requirements(Category.liquid, with(nickelAlloy, 20, opticalLens, 8));
        }};

        echoPump = new SolidPump("echo-pump") {{
            size = 2;
            health = 140;
            result = mirrorFluid;
            pumpAmount = 0.16f;
            requirements(Category.liquid, with(aluminumPlate, 60, circuitBoard, 30));
            consumePower(0.5f);
        }};

        abyssPump = new SolidPump("abyss-pump") {{
            size = 3;
            health = 200;
            result = voidEssence;
            pumpAmount = 0.11f;
            requirements(Category.liquid, with(molybdenumOre, 140, tungstenAlloy, 70, opticalLens, 40));
            consumePower(1.2f);
        }};

        /* ============================================================
         *  电力
         * ============================================================ */

        lumenNode = new PowerNode("lumen-node") {{
            health = 90;
            laserRange = 6;
            maxNodes = 10;
            requirements(Category.power, with(bauxite, 8, aluminumPlate, 6));
            consumePower(0f);
        }};

        lumenTower = new PowerNode("lumen-tower") {{
            size = 2;
            health = 150;
            laserRange = 12;
            maxNodes = 14;
            requirements(Category.power, with(tungstenOre, 16, aluminumPlate, 12));
            consumePower(0f);
        }};

        shardBattery = new Battery("shard-battery") {{
            size = 1;
            health = 100;
            consumePowerBuffered(3000f);
            baseExplosiveness = 0.6f;
            requirements(Category.power, with(bauxite, 12, aluminumPlate, 8));
        }};

        prismBattery = new Battery("prism-battery") {{
            size = 2;
            health = 180;
            consumePowerBuffered(12000f);
            baseExplosiveness = 1.2f;
            requirements(Category.power, with(nickelOre, 24, aluminumPlate, 16));
        }};

        glowPanel = new SolarGenerator("glow-panel") {{
            size = 2;
            health = 90;
            powerProduction = 0.03f;
            requirements(Category.power, with(tungstenOre, 16, aluminumPlate, 10));
        }};

        auroraPanel = new SolarGenerator("aurora-panel") {{
            size = 3;
            health = 140;
            powerProduction = 0.08f;
            requirements(Category.power, with(opticalLens, 16, tungstenOre, 24, aluminumPlate, 20));
        }};

        emberVent = new ConsumeGenerator("ember-vent") {{
            size = 2;
            health = 160;
            powerProduction = 0.9f;
            itemDuration = 100f;
            generateEffect = MrFx.hexBurst;
            requirements(Category.power, with(aluminumPlate, 140, bauxite, 80));
            consumeItem(bauxite);
        }};

        emberGenerator = new ConsumeGenerator("ember-generator") {{
            size = 3;
            health = 220;
            powerProduction = 1.9f;
            itemDuration = 140f;
            generateEffect = MrFx.hexBurst;
            requirements(Category.power, with(nickelAlloy, 180, nickelOre, 120, aluminumPlate, 100, carbonSteel, 60));
            consumeItem(nickelOre);
        }};

        echoReactor = new ConsumeGenerator("echo-reactor") {{
            size = 3;
            health = 280;
            powerProduction = 9f;
            generateEffect = MrFx.echoPulse;
            requirements(Category.power, with(lithiumBattery, 120, tungstenAlloy, 90, borosilicateGlass, 60));
            consumeLiquid(echoPlasma, 0.25f);
        }};

        voidReactor = new ConsumeGenerator("void-reactor") {{
            size = 4;
            health = 420;
            powerProduction = 15f;
            generateEffect = MrFx.voidRift;
            requirements(Category.power, with(molybdenumOre, 260, tungstenAlloy, 180, lithiumBattery, 90, plutonium, 30));
            consumeLiquid(voidEssence, 0.3f);
        }};

        /* ============================================================
         *  制造
         * ============================================================ */

        shardKiln = new GenericCrafter("shard-kiln") {{
            size = 2;
            health = 130;
            outputItem = new ItemStack(aluminumPlate, 1);
            craftTime = 60f;
            craftEffect = MrFx.starFlash;
            updateEffect = MrFx.updateMotes;
            hasLiquids = false;
            requirements(Category.crafting, with(bauxite, 60, aluminumPlate, 30));
            consumeItem(bauxite, 2);
            consumePower(0.5f);
        }};

        facetPress = new GenericCrafter("facet-press") {{
            size = 2;
            health = 140;
            outputItem = new ItemStack(opticFiber, 1);
            craftTime = 80f;
            craftEffect = MrFx.starFlash;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(bauxite, 90, aluminumPlate, 50));
            consumeItem(aluminumPlate, 1);
            consumeItem(nickelOre, 1);
            consumePower(0.8f);
        }};

        prismSmelter = new GenericCrafter("prism-smelter") {{
            size = 2;
            health = 150;
            outputItem = new ItemStack(opticalLens, 1);
            craftTime = 90f;
            craftEffect = MrFx.prismSweep;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(nickelOre, 80, bauxite, 60));
            consumeItem(nickelOre, 2);
            consumePower(1f);
        }};

        /* ===== 废土金属链：锈矿 -> 废土钢 -> 沙丘装甲板 ===== */
        rustSmelter = new GenericCrafter("rust-smelter") {{
            size = 2;
            health = 150;
            outputItem = new ItemStack(carbonSteel, 1);
            craftTime = 90f;
            craftEffect = MrFx.metalImpact;
            updateEffect = MrFx.updateDust;
            requirements(Category.crafting, with(limoniteOre, 70, bauxite, 50, aluminumPlate, 40));
            consumeItem(limoniteOre, 2);
            consumeItem(bauxite, 1);
            consumePower(0.9f);
        }};

        duneForge = new GenericCrafter("dune-forge") {{
            size = 3;
            health = 210;
            outputItem = new ItemStack(armorPlate, 1);
            craftTime = 130f;
            craftEffect = MrFx.metalImpact;
            updateEffect = MrFx.updateDust;
            requirements(Category.crafting, with(carbonSteel, 90, aluminumPlate, 60, nickelAlloy, 40));
            consumeItem(carbonSteel, 2);
            consumeItem(limoniteOre, 1);
            consumePower(1.4f);
        }};

        crystalCrucible = new GenericCrafter("crystal-crucible") {{
            size = 3;
            health = 190;
            outputItem = new ItemStack(borosilicateGlass, 1);
            craftTime = 110f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(tungstenOre, 90, aluminumPlate, 70, bauxite, 60));
            consumeItem(tungstenOre, 2);
            consumePower(1.4f);
        }};

        mirrorFoundry = new GenericCrafter("mirror-foundry") {{
            size = 3;
            health = 200;
            outputItem = new ItemStack(nickelAlloy, 1);
            craftTime = 120f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(aluminumPlate, 100, tungstenOre, 60, bauxite, 90));
            consumeItem(aluminumPlate, 2);
            consumeItem(bauxite, 2);
            consumePower(1.6f);
        }};

        pyraMixer = new GenericCrafter("pyra-mixer") {{
            size = 3;
            health = 180;
            outputLiquid = new LiquidStack(echoPlasma, 0.06f);
            craftTime = 90f;
            craftEffect = MrFx.auroraBurst;
            updateEffect = MrFx.updateSteam;
            hasLiquids = true;
            liquidCapacity = 16f;
            requirements(Category.crafting, with(opticalLens, 80, molybdenumOre, 60, aluminumPlate, 60));
            consumeItem(nickelOre, 2);
            consumeItem(molybdenumOre, 1);
            consumePower(1f);
        }};

        cryoMixer = new GenericCrafter("cryo-mixer") {{
            size = 2;
            health = 150;
            outputLiquid = new LiquidStack(cryoPrism, 0.08f);
            craftTime = 60f;
            craftEffect = MrFx.hexBurst;
            updateEffect = MrFx.updateSteam;
            hasLiquids = true;
            liquidCapacity = 12f;
            requirements(Category.crafting, with(tungstenOre, 70, aluminumPlate, 50, bauxite, 40));
            consumeItem(bauxite, 2);
            consumePower(0.8f);
        }};

        facetMixer = new GenericCrafter("facet-mixer") {{
            size = 3;
            health = 180;
            outputLiquid = new LiquidStack(mirrorFluid, 0.12f);
            craftTime = 70f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.updateMotes;
            hasLiquids = true;
            liquidCapacity = 14f;
            requirements(Category.crafting, with(nickelOre, 90, tungstenOre, 70, aluminumPlate, 60));
            consumeItem(bauxite, 2);
            consumePower(0.9f);
        }};

        facetSeparator = new GenericCrafter("facet-separator") {{
            size = 3;
            health = 190;
            outputItem = new ItemStack(molybdenumOre, 2);
            craftTime = 100f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(circuitBoard, 80, nickelAlloy, 60, aluminumPlate, 60));
            consumeItem(uraniumOre, 1);
            consumePower(1.5f);
        }};

        alloyForge = new GenericCrafter("alloy-forge") {{
            size = 3;
            health = 230;
            outputItem = new ItemStack(tungstenAlloy, 1);
            craftTime = 150f;
            craftEffect = MrFx.hexShockwave;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(aluminumPlate, 140, nickelOre, 110, tungstenOre, 80, borosilicateGlass, 40));
            consumeItem(nickelAlloy, 2);
            consumeItem(tungstenOre, 1);
            consumePower(2f);
        }};

        veilWeaver = new GenericCrafter("veil-weaver") {{
            size = 3;
            health = 220;
            outputItem = new ItemStack(carbonFiber, 1);
            craftTime = 160f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(nickelAlloy, 110, tungstenOre, 90, borosilicateGlass, 60, opticalLens, 40));
            consumeItem(borosilicateGlass, 1);
            consumeItem(opticFiber, 2);
            consumePower(2f);
        }};

        voidRefinery = new GenericCrafter("void-refinery") {{
            size = 3;
            health = 210;
            outputItem = new ItemStack(uraniumOre, 1);
            craftTime = 130f;
            craftEffect = MrFx.voidRift;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(molybdenumOre, 90, nickelAlloy, 70, circuitBoard, 40));
            consumeItem(molybdenumOre, 2);
            consumePower(1.8f);
        }};

        mirrorMelter = new GenericCrafter("mirror-melter") {{
            size = 3;
            health = 200;
            outputLiquid = new LiquidStack(moltenMirror, 0.1f);
            craftTime = 90f;
            craftEffect = MrFx.hexBurst;
            updateEffect = MrFx.updateSteam;
            hasLiquids = true;
            liquidCapacity = 14f;
            requirements(Category.crafting, with(nickelAlloy, 80, aluminumPlate, 60, tungstenOre, 40));
            consumeItem(nickelAlloy, 1);
            consumePower(1.2f);
        }};

        phaseDissolver = new GenericCrafter("phase-dissolver") {{
            size = 2;
            health = 160;
            outputLiquid = new LiquidStack(phaseSolvent, 0.1f);
            craftTime = 80f;
            craftEffect = MrFx.echoPulse;
            updateEffect = MrFx.updateSteam;
            hasLiquids = true;
            liquidCapacity = 12f;
            requirements(Category.crafting, with(borosilicateGlass, 60, circuitBoard, 40, bauxite, 50));
            consumeItem(nickelOre, 1);
            consumePower(0.9f);
        }};

        mirrorStill = new GenericCrafter("mirror-still") {{
            size = 2;
            health = 160;
            outputLiquid = new LiquidStack(lumenSolution, 0.1f);
            craftTime = 80f;
            craftEffect = MrFx.mirrorShards;
            updateEffect = MrFx.updateSteam;
            hasLiquids = true;
            liquidCapacity = 14f;
            requirements(Category.crafting, with(aluminumPlate, 70, circuitBoard, 30, bauxite, 50));
            consumeLiquid(mirrorFluid, 0.12f);
            consumePower(0.7f);
        }};

        echoFabricator = new EchoFabricator("echo-fabricator") {{
            size = 3;
            health = 240;
            itemCapacity = 40;
            requirements(Category.crafting, with(circuitBoard, 120, nickelAlloy, 90, borosilicateGlass, 50));
            consumePowerDynamic(b -> ((EchoFabricatorBuild) b).currentPowerUse());
            recipes.add(recipe("circuit-board", ItemStack.with(aluminumPlate, 2, opticFiber, 2), new ItemStack(circuitBoard, 1), 100f, iceBlue));
            recipes.add(recipe("carbon-steel", ItemStack.with(limoniteOre, 3, bauxite, 1), new ItemStack(carbonSteel, 2), 120f, Color.valueOf("c0783c")));
            recipes.add(recipe("lithium-battery", ItemStack.with(circuitBoard, 2, opticalLens, 1), new ItemStack(lithiumBattery, 1), 140f, violet));
            recipes.add(recipe("plutonium", ItemStack.with(tungstenAlloy, 1, carbonFiber, 2, circuitBoard, 1), new ItemStack(plutonium, 1), 200f, voidPurple));
        }};

        abyssFoundry = new GenericCrafter("abyss-foundry") {{
            size = 4;
            health = 320;
            outputItem = new ItemStack(plutonium, 2);
            craftTime = 220f;
            craftEffect = MrFx.voidRift;
            updateEffect = MrFx.updateMotes;
            requirements(Category.crafting, with(molybdenumOre, 260, carbonFiber, 180, plutonium, 40, tungstenAlloy, 120));
            consumeItem(tungstenAlloy, 2);
            consumeItem(carbonFiber, 2);
            consumeItem(molybdenumOre, 2);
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
            requirements(Category.effect, with(bauxite, 80, aluminumPlate, 50));
        }};

        mirrorVault = new StorageBlock("mirror-vault") {{
            size = 3;
            health = 260;
            itemCapacity = 1500;
            coreMerge = false;
            requirements(Category.effect, with(nickelAlloy, 130, aluminumPlate, 90));
        }};

        abyssVault = new StorageBlock("abyss-vault") {{
            size = 4;
            health = 420;
            itemCapacity = 3000;
            coreMerge = false;
            requirements(Category.effect, with(plutonium, 60, tungstenAlloy, 110, nickelAlloy, 120));
        }};

        /* ============================================================
         *  效果
         * ============================================================ */

        veilNode = new OverdriveProjector("veil-node") {{
            size = 2;
            health = 180;
            range = 100f;
            speedBoost = 1.3f;
            requirements(Category.effect, with(carbonFiber, 60, opticalLens, 40, aluminumPlate, 60));
            consumePower(1.5f);
        }};

        haloProjector = new MendProjector("halo-projector") {{
            size = 2;
            health = 180;
            reload = 180f;
            range = 90f;
            healPercent = 8f;
            requirements(Category.effect, with(opticalLens, 60, tungstenOre, 40, aluminumPlate, 40));
            consumePower(1f);
        }};

        auroraDome = new ForceProjector("aurora-dome") {{
            size = 3;
            health = 260;
            radius = 120f;
            shieldHealth = 1500f;
            requirements(Category.effect, with(borosilicateGlass, 100, circuitBoard, 60, carbonFiber, 40));
            consumePower(4f);
        }};

        mirrorShield = new ShieldWall("mirror-shield") {{
            size = 2;
            health = 260 * 4;
            shieldHealth = 1200f * 4;
            requirements(Category.defense, with(nickelAlloy, 40, carbonFiber, 30));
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
            requirements(Category.turret, with(bauxite, 80, aluminumPlate, 40));
            ammo(bauxite, new BasicBulletType(4.2f, 16f) {{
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
            requirements(Category.turret, with(nickelOre, 70, aluminumPlate, 50));
            ammo(nickelOre, new FlakBulletType(3.6f, 13f) {{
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
            requirements(Category.turret, with(nickelOre, 90, nickelAlloy, 40, opticFiber, 30));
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
            requirements(Category.turret, with(nickelAlloy, 80, circuitBoard, 40, nickelOre, 50));
            consumePower(1f);
        }};

        echoRipple = new ItemTurret("echo-ripple") {{
            size = 3;
            health = 360;
            range = 300f;
            reload = 95f;
            inaccuracy = 5f;
            shootSound = Sounds.shootArtillerySmall;
            requirements(Category.turret, with(circuitBoard, 60, opticalLens, 40, nickelAlloy, 60));
            ammo(circuitBoard, new ArtilleryBulletType(2.4f, 40f) {{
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
            requirements(Category.turret, with(opticalLens, 70, borosilicateGlass, 40, nickelAlloy, 50));
            ammo(nickelOre, new FlakBulletType(4.4f, 14f) {{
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
            requirements(Category.turret, with(molybdenumOre, 140, tungstenAlloy, 80, borosilicateGlass, 60, carbonSteel, 40));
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
            requirements(Category.turret, with(opticalLens, 120, circuitBoard, 80, tungstenAlloy, 60));
            consumePower(4.5f);
        }};

        veilSegment = new RepairTurret("veil-segment") {{
            size = 2;
            health = 200;
            repairRadius = 72f;
            repairSpeed = 1.1f;
            powerUse = 1f;
            laserColor = iceBlue;
            requirements(Category.effect, with(carbonFiber, 40, nickelAlloy, 40));
        }};

        prismRepair = new RepairTurret("prism-repair") {{
            size = 1;
            health = 130;
            repairRadius = 45f;
            repairSpeed = 0.55f;
            powerUse = 0.5f;
            laserColor = cyan;
            requirements(Category.effect, with(nickelOre, 40, borosilicateGlass, 20));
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
            requirements(Category.turret, with(tungstenOre, 90, opticalLens, 50, nickelAlloy, 40));
            consumePower(1.1f);
        }};

        mirrorShotgun = new ItemTurret("mirror-shotgun") {{
            size = 2;
            health = 300;
            range = 110f;
            reload = 42f;
            shoot = new ShootSpread(4, 9f);
            shootSound = Sounds.shoot;
            requirements(Category.turret, with(nickelOre, 80, aluminumPlate, 60));
            ammo(bauxite, new BasicBulletType(6.5f, 10f) {{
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
            requirements(Category.turret, with(nickelOre, 120, nickelAlloy, 80, circuitBoard, 40));
            ammo(nickelOre, new ArtilleryBulletType(2.2f, 65f) {{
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
            requirements(Category.turret, with(molybdenumOre, 190, tungstenAlloy, 110, circuitBoard, 60, carbonSteel, 60));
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
            requirements(Category.turret, with(opticalLens, 140, circuitBoard, 100, plutonium, 40));
            consumePower(3.4f);
        }};

        summonTurret = new SummonTurret("summon-turret") {{
            size = 3;
            health = 380;
            requirements(Category.turret, with(bauxite, 160, aluminumPlate, 90, nickelOre, 70));
            // 子弹链（含碎片子弹与闪电子弹）来自 tape.json
            shootType = new SummonTurret.SummonBulletType(7f, 100f) {{
                width = 20f;
                height = 50f;
                collidesAir = true;
                lifetime = 120f;
                ammoMultiplier = 1f;
                trailColor = Color.valueOf("d0d0d0");
                trailWidth = 2.2f;
                trailLength = 10;
                trailEffect = MrFx.shardTrail;
                hitEffect = MrFx.impactSpark;
                despawnEffect = MrFx.impactSpark;
                fragBullets = 1;
                fragBullet = new SummonTurret.SummonBulletType(5f, 50f) {{
                    homingPower = 0.5f;
                    lifetime = 50f;
                    frontColor = Color.valueOf("ffffff");
                    hitSound = Sounds.none;
                    width = 18f;
                    height = 40f;
                    backColor = Color.valueOf("c0c0c0");
                    trailColor = Color.valueOf("d0d0d0");
                    lightColor = Color.valueOf("ffffff");
                    lightOpacity = 0.7f;
                    lightRadius = 40f;
                    trailWidth = 1.6f;
                    trailLength = 12;
                    trailEffect = MrFx.shardTrail;
                    hitEffect = MrFx.impactSpark;
                    fragBullets = 1;
                    fragBullet = new SummonTurret.SummonBulletType(3f, 40f) {{
                        homingPower = 0.5f;
                        lifetime = 40f;
                        frontColor = Color.valueOf("ffffff");
                        hitSound = Sounds.none;
                        width = 10f;
                        height = 30f;
                        backColor = Color.valueOf("c0c0c0");
                        trailColor = Color.valueOf("d0d0d0");
                        lightColor = Color.valueOf("ffffff");
                        lightOpacity = 0.7f;
                        lightRadius = 40f;
                        trailWidth = 1.3f;
                        trailLength = 8;
                        trailEffect = MrFx.shardTrail;
                        hitEffect = MrFx.impactSpark;
                        fragBullets = 5;
                        fragBullet = new SummonTurret.SummonBulletType(1f, 30f) {{
                            homingPower = 0.5f;
                            lifetime = 30f;
                            frontColor = Color.valueOf("ffffff");
                            hitSound = Sounds.none;
                            width = 5f;
                            height = 10f;
                            backColor = Color.valueOf("c0c0c0");
                            trailColor = Color.valueOf("d0d0d0");
                            lightColor = Color.valueOf("ffffff");
                            lightOpacity = 0.7f;
                            lightRadius = 40f;
                            trailWidth = 1f;
                            trailLength = 5;
                            trailEffect = MrFx.shardTrail;
                        }};
                    }};
                }};
                lightningType = new BulletType() {{
                    lifetime = 90f;
                    speed = 0.001f;
                    damage = 16.6f;
                    hitEffect = Fx.hitLancer;
                    despawnEffect = Fx.none;
                    status = StatusEffects.shocked;
                    hittable = true;
                    lightColor = Color.valueOf("FF7F00");
                    collidesAir = true;
                    buildingDamageMultiplier = 0.5f;
                    shieldDamageMultiplier = 0.75f;
                }};
                shootEffect = MrFx.triPulse;
            }};
            // 炮塔绘制器与装饰部件来自 tape.json
            drawer = new DrawTurret() {{
                parts.add(new RegionPart("-1") {{
                    mirror = false;
                    x = 0f;
                    y = 0f;
                    layer = 51f;
                    moveX = -0.5f;
                    moveY = -0.5f;
                }});
                parts.add(new RegionPart("-2") {{
                    mirror = false;
                    x = 0f;
                    y = 0f;
                    layer = 51f;
                    moveX = 0.5f;
                    moveY = -0.5f;
                }});
            }};
            reload = 26f;
            range = 150f;
            shootSound = Sounds.shoot;
            consumePower(1.4f);
            summonType = MrUnits.falcon;
            summonDamage = 800f;
            maxSummoned = 2;
            summonEffect = MrFx.summonRift;
        }};

        /* ============================================================
         *  单位工厂
         * ============================================================ */

        shardAssembler = new UnitFactory("shard-assembler") {{
            size = 3;
            health = 340;
            requirements(Category.units, with(bauxite, 90, aluminumPlate, 110, circuitBoard, 30));
            consumePower(1.4f);

            plans.add(new UnitPlan(MrUnits.mite, 60f * 4f, with(aluminumPlate, 30)));
            plans.add(new UnitPlan(MrUnits.rusthound, 60f * 4f, with(limoniteOre, 40, aluminumPlate, 30)));
            plans.add(new UnitPlan(MrUnits.crawler, 60f * 5f, with(bauxite, 40, nickelOre, 30)));
            plans.add(new UnitPlan(MrUnits.dagger, 60f * 6f, with(nickelOre, 50, aluminumPlate, 30)));
            plans.add(new UnitPlan(MrUnits.duneWalker, 60f * 8f, with(carbonSteel, 80, armorPlate, 40, aluminumPlate, 60)));
            plans.add(new UnitPlan(MrUnits.mender, 60f * 7f, with(nickelOre, 60, aluminumPlate, 40)));
            plans.add(new UnitPlan(MrUnits.nomad, 60f * 6f, with(nickelOre, 80, nickelAlloy, 40, armorPlate, 10)));
            plans.add(new UnitPlan(MrUnits.envoy, 60f * 7f, with(nickelOre, 70, circuitBoard, 30)));
            plans.add(new UnitPlan(MrUnits.cargo, 60f * 8f, with(aluminumPlate, 80, circuitBoard, 40, armorPlate, 20)));
            plans.add(new UnitPlan(MrUnits.nova, 60f * 10f, with(bauxite, 140, aluminumPlate, 80)));
            plans.add(new UnitPlan(MrUnits.falcon, 60f * 10f, with(nickelOre, 110, nickelAlloy, 60)));
        }};

        skyForge = new UnitFactory("sky-forge") {{
            size = 3;
            health = 360;
            requirements(Category.units, with(nickelOre, 140, nickelAlloy, 90, circuitBoard, 50));
            consumePower(2f);

            plans.add(new UnitPlan(MrUnits.vulture, 60f * 6f, with(nickelOre, 70)));
            plans.add(new UnitPlan(MrUnits.cinderfly, 60f * 5f, with(limoniteOre, 50, nickelOre, 60)));
            plans.add(new UnitPlan(MrUnits.wyvern, 60f * 10f, with(nickelOre, 120, nickelAlloy, 70)));
            plans.add(new UnitPlan(MrUnits.ark, 60f * 24f, with(nickelAlloy, 260, nickelOre, 200, circuitBoard, 80, armorPlate, 60)));
        }};

        facetUpgrader = new Reconstructor("facet-upgrader") {{
            size = 3;
            health = 380;
            constructTime = 60f * 8f;
            requirements(Category.units, with(nickelOre, 160, opticalLens, 80, nickelAlloy, 60));
            consumePower(1.4f);

            addUpgrade(MrUnits.mite, MrUnits.sabre);
            addUpgrade(MrUnits.dagger, MrUnits.mace);
            addUpgrade(MrUnits.mender, MrUnits.aegis);
        }};

        prismUpgrader = new Reconstructor("prism-upgrader") {{
            size = 4;
            health = 460;
            constructTime = 60f * 11f;
            requirements(Category.units, with(nickelAlloy, 220, tungstenOre, 140, opticalLens, 80));
            consumePower(2f);

            addUpgrade(MrUnits.vulture, MrUnits.specter);
            addUpgrade(MrUnits.cargo, MrUnits.skylift);
        }};

        abyssReconstructor = new Reconstructor("abyss-reconstructor") {{
            size = 5;
            health = 560;
            constructTime = 60f * 15f;
            requirements(Category.units, with(plutonium, 100, tungstenAlloy, 180, circuitBoard, 120));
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
            requirements(Category.effect, BuildVisibility.hidden, with(aluminumPlate, 300, circuitBoard, 150));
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
                float sec = time / Time.toSeconds;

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
                        Fill.poly(cx, cy, 6, r, sec * 12f);
                        Draw.color(holoColor, 0.30f + 0.12f * pulse);
                        Lines.stroke(1.3f);
                        Lines.poly(cx, cy, 6, r, sec * 12f);
                        Draw.color(holoColor, 0.16f + 0.08f * pulse);
                        Lines.stroke(0.9f);
                        Lines.poly(cx, cy, 6, r * 0.72f, -sec * 16f);
                    }else if(c instanceof UnitType){
                        Unit u = holoUnitMap.get(e.key);
                        if(u == null || u.dead) continue;
                        // 单位脚下的全息光环
                        Draw.z(Layer.effect);
                        float r = u.hitSize * 0.8f;
                        Draw.color(holoColor, 0.22f + 0.10f * pulse);
                        Fill.poly(u.x, u.y, 6, r, sec * 14f);
                        Draw.color(holoColor, 0.45f + 0.15f * pulse);
                        Lines.stroke(1.1f);
                        Lines.poly(u.x, u.y, 6, r, sec * 14f);
                        Draw.color(Color.white, 0.2f + 0.1f * pulse);
                        Lines.stroke(0.7f);
                        Lines.poly(u.x, u.y, 6, r * 0.7f, -sec * 18f);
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

    /** 普通炮塔 + 对敌人累计造成足够伤害后召唤护卫单位（falcon）。 */
    public static class SummonTurret extends PowerTurret {
        public UnitType summonType;
        /** 每召唤一个单位需要的累计伤害 */
        public float summonDamage = 800f;
        public int maxSummoned = 2;
        public Effect summonEffect = MrFx.summonRift;

        public SummonTurret(String name){
            super(name);
        }

        /** 记录实际伤害的子弹：命中敌人（单位或建筑）后计入发射炮塔的伤害储存。 */
        public static class SummonBulletType extends BasicBulletType {
            public SummonBulletType(float speed, float damage){
                super(speed, damage);
            }

            @Override
            public void hitEntity(Bullet b, Hitboxc entity, float health){
                float beforeHp = entity instanceof Healthc h ? Math.max(0f, h.health()) : health;
                float beforeShield = entity instanceof Shieldc s ? Math.max(0f, s.shield()) : 0f;
                super.hitEntity(b, entity, health);
                float afterHp = entity instanceof Healthc h ? Math.max(0f, h.health()) : 0f;
                float afterShield = entity instanceof Shieldc s ? Math.max(0f, s.shield()) : 0f;
                float dealt = (beforeHp + beforeShield) - (afterHp + afterShield);
                if(dealt > 0f && b.owner instanceof SummonTurretBuild build){
                    build.addDealtDamage(dealt);
                }
            }

            @Override
            public void hitTile(Bullet b, Building build, float x, float y, float initialHealth, boolean direct){
                float before = Math.max(0f, build.health());
                super.hitTile(b, build, x, y, initialHealth, direct);
                float after = Math.max(0f, build.health());
                float dealt = before - after;
                if(dealt > 0f && b.owner instanceof SummonTurretBuild shooter){
                    shooter.addDealtDamage(dealt);
                }
            }
        }

        public class SummonTurretBuild extends PowerTurretBuild {
            public Seq<Unit> summoned = new Seq<>();
            public float damageStored;

            /** 子弹命中敌人后累计伤害。 */
            public void addDealtDamage(float amount){
                if(amount <= 0f || Vars.net.client()) return;
                damageStored = Math.min(damageStored + amount, summonDamage);
            }

            @Override
            public void updateTile(){
                super.updateTile();

                summoned.removeAll(u -> u == null || u.dead || u.team != team);

                if(!Vars.net.client() && summonType != null && summoned.size < maxSummoned && damageStored >= summonDamage){
                    damageStored -= summonDamage;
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

    /* ============================================================
     *  地形同化器
     * ============================================================ */

    /**
     * 周期性把范围内地块转换为目标地板：
     *   - onlyCrimson = true（terraformer）：只处理绯红菌地板/墙 -> 红沙/清除；
     *   - onlyCrimson = false（assimilator）：把所有可通行地表 -> 镜面金属地板。
     * 有矿石层的地块也可以转换地板（保留原有矿石层）。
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
                    MrFx.terraform.at(x + Mathf.range(20f), y + Mathf.range(20f), (Time.time / Time.toSeconds * 30f) % 360f);
                    consume();
                }
            }

            private boolean convert(Tile t){
                Floor fb = t.floor();
                Block blockB = t.block();

                // 矿石层不阻挡地形转换（转换地板时会保留原有矿石层）
                boolean isCrimsonFloor = fb == AntichthonBlocks.crimsonCarpet;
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
     *  传国玉玺
     * ============================================================ */

    /**
     * 检测到黄队玩家进入范围并持续停留 3 秒后发出冲击波：
     *   - 充能期间镜头不断放大、抖动并变白；
     *   - 瞬间把全图所有黄队建筑和单位转为白队；
     *   - 把玩家默认队伍改为白队；
     *   - 同步注册白队核心、清除游戏结束标记并立即保存区块，避免延迟导致区块丢失；
     *   - 随后自毁，镜头在 0.5 秒内恢复。
     * 玩家的核心机未靠近时只播放待机特效。
     */
    public static class TeamConverter extends Block {
        /** 转换范围（原 26 格，减半为 13 格） */
        public float triggerRange = 13f * tilesize;
        public float coreRange = 22f * tilesize;
        /** 需要在范围内持续停留的时间（Mindustry 60 时间单位 = 1 秒） */
        public float chargeTime = 3f * Time.toSeconds;

        public TeamConverter(String name){
            super(name);
            size = 3;
            health = 1600;
            update = true;
            solid = true;
            configurable = false;
            hasPower = false;
        }

        public class TeamConverterBuild extends Building {
            public boolean fired;
            public boolean charging;
            public float charge;

            @Override
            public void updateTile(){
                if(fired) return;
                if(Vars.net.client()) return;

                boolean inRange = false;
                for(Player p : Groups.player){
                    if(p == null || p.team() != Team.sharded) continue;
                    Unit u = p.unit();
                    if(u != null && u.isValid() && Mathf.within(x, y, u.x, u.y, triggerRange)){
                        inRange = true;
                        break;
                    }
                }

                boolean localInRange = localPlayerInRange();

                if(inRange){
                    if(!charging){
                        charging = true;
                        charge = 0f;
                    }
                    charge += Time.delta;
                    float progress = Mathf.clamp(charge / chargeTime, 0f, 1f);
                    if(localInRange){
                        SealChargeFx.charging(progress);
                    }else if(SealChargeFx.isCharging()){
                        SealChargeFx.finishCharge();
                    }
                    if(charge >= chargeTime){
                        SealChargeFx.finishCharge();
                        fire();
                    }
                }else if(charging){
                    charging = false;
                    charge = 0f;
                    SealChargeFx.finishCharge();
                }
            }

            /** 本机玩家是否为在范围内的黄队玩家（用于播放镜头特效）。 */
            private boolean localPlayerInRange(){
                Player local = Vars.player;
                if(local == null || local.team() != Team.sharded) return false;
                Unit u = local.unit();
                return u != null && u.isValid() && Mathf.within(x, y, u.x, u.y, triggerRange);
            }

            @Override
            public void onDestroyed(){
                if(charging){
                    charging = false;
                    charge = 0f;
                    SealChargeFx.finishCharge();
                }
            }

            /** 玩家的核心机是否在范围内（决定待机/充能特效）。 */
            public boolean nearCore(){
                Team t = Vars.player != null ? Vars.player.team() : Vars.state.rules.defaultTeam;
                if(t == null) return false;
                for(CoreBuild core : Vars.state.teams.cores(t)){
                    if(core != null && core.isValid() && Mathf.within(x, y, core.x, core.y, coreRange)){
                        return true;
                    }
                }
                return false;
            }

            private void fire(){
                if(fired) return;
                fired = true;

                Team yellow = Team.sharded;
                Team white = PrecursorTeam.get();

                // 冲击波
                try{
                    Fx.pointShockwave.at(x, y);
                    Fx.bigShockwave.at(x, y);
                    MrFx.sealBurst.at(x, y);
                    MrPostFx.pulse(0.95f);
                    Sounds.explosion.at(x, y);
                }catch(Throwable ignored){}

                try{
                    // 1. 解除黄队旧核心登记（changeTeam 只会登记到新队，不会清理旧队列表）
                    Seq<CoreBuild> oldCores = new Seq<>(Vars.state.teams.cores(yellow));
                    for(CoreBuild c : oldCores){
                        if(c != null) Vars.state.teams.unregisterCore(c);
                    }

                    // 2. 地图内所有黄队建筑改为白队
                    Seq<Building> converts = new Seq<>();
                    for(Building b : Groups.build){
                        if(b != null && b.team == yellow) converts.add(b);
                    }
                    for(Building b : converts){
                        Call.setTeam(b, white);
                    }

                    // 3. 地图内所有黄队单位改为白队（含玩家当前单位）
                    for(Unit u : Groups.unit){
                        if(u == null || u.team != yellow) continue;
                        if(u.controller() instanceof Player pl) pl.team(white);
                        else u.team(white);
                    }
                    for(Player pl : Groups.player){
                        if(pl != null && pl.team() == yellow) pl.team(white);
                    }

                    // 4. 玩家默认队伍改为白队
                    Vars.state.rules.defaultTeam = white;

                    // 5. 同步登记白队核心并清除游戏结束标记，防止切换期间被判定为丢区块
                    for(Building b : Groups.build){
                        if(b instanceof CoreBuild core && core.team == white){
                            Vars.state.teams.registerCore(core);
                        }
                    }
                    Vars.state.teams.updateActive(white);
                    Vars.state.teams.updateTeamStats();
                    Vars.state.gameOver = false;
                    Call.setRules(Vars.state.rules);

                    // 6. 立即刷新并落盘区块信息与当前存档，避免延迟导致区块丢失
                    if(Vars.state.rules.sector != null){
                        Sector sec = Vars.state.rules.sector;
                        sec.info.hasCore = true;
                        Seq<CoreBuild> whiteCores = Vars.state.teams.cores(white);
                        if(whiteCores.size > 0){
                            sec.info.bestCoreType = whiteCores.max(e -> e.block.size).block;
                        }
                        if(Vars.state.isCampaign()){
                            try{
                                sec.info.prepare(sec);
                                // 白队核心已同步登记，确保 hasCore 立即为真，避免延迟/离开时区块被判定丢失
                                if(Vars.state.teams.cores(white).size > 0){
                                    sec.info.hasCore = true;
                                }
                                sec.saveInfo();
                            }catch(Throwable ignored){}
                        }
                    }
                    try{
                        if(Vars.control != null && Vars.control.saves.getCurrent() != null){
                            Vars.control.saves.getCurrent().save();
                        }
                    }catch(Throwable ignored){}
                }catch(Throwable t){
                    Log.err("[MirrorWorld] team conversion failed", t);
                }

                // 自毁
                kill();
            }

            @Override
            public void draw(){
                float z = Draw.z();
                Draw.z(Layer.block);
                float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 20f, 1f);
                float sec = Time.time / Time.toSeconds;
                boolean active = nearCore();

                if(active){
                    // 激活状态（核心机靠近）：暖金色，保留原有样式
                    Draw.color(Color.valueOf("0e1219"));
                    Fill.poly(x, y, 8, 12.5f, 22.5f);
                    Draw.color(paleGold, 0.85f);
                    Lines.stroke(1.5f);
                    Lines.poly(x, y, 8, 12.5f, 22.5f);

                    float r = 6.5f + pulse * 1.2f;
                    Draw.color(paleGold, 0.55f + 0.35f * pulse);
                    Fill.poly(x, y, 4, r, 45f + sec * 16f);
                    Draw.color(mirrorWhite, 0.9f);
                    Lines.stroke(1.1f);
                    Lines.poly(x, y, 4, r + 2.5f, 45f - sec * 11f);

                    float ringR = 16f + Mathf.sin(sec * 2.4f) * 1.5f;
                    Draw.color(paleGold, 0.7f);
                    Lines.stroke(1.8f);
                    Lines.poly(x, y, 6, ringR, sec * 24f);
                }else{
                    // 待机特效：白色
                    // 1) 两个菱形向相反方向旋转
                    Draw.color(Color.white, 0.55f + 0.25f * pulse);
                    Lines.stroke(1.4f);
                    float spin = sec * 18f;
                    Lines.poly(x, y, 4, 9.5f, spin);
                    Lines.poly(x, y, 4, 6.5f, -spin * 1.4f);

                    // 2) 建筑贴图外侧的四个直角，围绕建筑持续旋转（10 秒一圈）
                    float rot = sec * 36f; // 360° / 10s
                    float radius = 20f;
                    float arm = 4.2f;
                    Draw.color(Color.white, 0.75f + 0.2f * pulse);
                    Lines.stroke(1.6f);
                    for(int i = 0; i < 4; i++){
                        float a = rot + 45f + i * 90f;
                        float cx = x + Mathf.cosDeg(a) * radius;
                        float cy = y + Mathf.sinDeg(a) * radius;
                        // 两条互相垂直的短边，构成直角
                        float b1 = a + 135f;
                        float b2 = a - 135f;
                        float lx = Mathf.cosDeg(b1) * arm, ly = Mathf.sinDeg(b1) * arm;
                        float rx = Mathf.cosDeg(b2) * arm, ry = Mathf.sinDeg(b2) * arm;
                        Lines.line(cx + lx, cy + ly, cx, cy);
                        Lines.line(cx, cy, cx + rx, cy + ry);
                    }
                }

                Draw.reset();
                Draw.z(z);
            }

            @Override
            public void drawLight(){
                boolean active = nearCore();
                Drawf.light(x, y, 72f, active ? paleGold : Color.white, active ? 0.55f : 0.22f);
            }
        }
    }

    /**
     * 传国玉玺充能镜头特效（客户端）：
     *   - 3 秒充能期间镜头持续放大、抖动、屏幕渐白；
     *   - 转换完成后 0.5 秒内把镜头缩放、震屏与白屏全部恢复到原样。
     */
    public static class SealChargeFx {
        private static final int IDLE = 0, CHARGING = 1, RESTORING = 2;
        /** 0.5 秒对应的 Mindustry 时间单位（60 单位 = 1 秒） */
        private static final float RESTORE_TIME = 0.5f * Time.toSeconds;

        private static boolean installed;
        private static int state = IDLE;
        private static float baseScale = 1f;
        private static float progress = 0f;
        private static float whiteAlpha = 0f;
        private static float restoreFromScale = 1f;
        private static float restoreFromAlpha = 0f;
        private static float restoreStart = 0f;
        private static Image overlay;

        private static void ensureInstalled(){
            if(installed) return;
            installed = true;
            Events.run(Trigger.uiDrawBegin, SealChargeFx::update);
        }

        public static boolean isCharging(){
            return state == CHARGING;
        }

        /** 充能中：progress 为 0~1。 */
        public static void charging(float p){
            ensureInstalled();
            if(state == IDLE && Vars.renderer != null){
                baseScale = Vars.renderer.getScale();
            }
            state = CHARGING;
            progress = Mathf.clamp(p, 0f, 1f);
            MrPostFx.setCharge(progress);
        }

        /** 结束充能（转换完成或离开范围），开始 0.5 秒恢复。 */
        public static void finishCharge(){
            MrPostFx.setCharge(0f);
            if(state != CHARGING) return;
            state = RESTORING;
            restoreFromScale = Vars.renderer != null ? Vars.renderer.camerascale : baseScale;
            restoreFromAlpha = whiteAlpha;
            restoreStart = Time.time;
            if(Vars.renderer != null){
                Vars.renderer.shakeTime = 0f;
                Vars.renderer.shakeIntensity = 0f;
            }
        }

        private static void update(){
            if(state == IDLE) return;
            try{
                if(Vars.renderer == null || !Vars.state.isPlaying()){
                    reset();
                    return;
                }
                if(state == CHARGING){
                    float zoom = baseScale * (1f + 0.85f * progress);
                    applyZoom(zoom);
                    Vars.renderer.shake(1.2f + 2.3f * progress, 0.1f);
                    // 白屏只做轻量底光，主要压迫感交给 MrPostFx 的涟漪与色散
                    whiteAlpha = 0.42f * progress;
                    MrPostFx.setCharge(progress);
                }else if(state == RESTORING){
                    float elapsed = Time.time - restoreStart;
                    float t = Mathf.clamp(elapsed / RESTORE_TIME, 0f, 1f);
                    applyZoom(Mathf.lerp(restoreFromScale, baseScale, t));
                    whiteAlpha = Mathf.lerp(restoreFromAlpha, 0f, t);
                    if(t >= 1f){
                        Vars.renderer.shakeTime = 0f;
                        Vars.renderer.shakeIntensity = 0f;
                        state = IDLE;
                        whiteAlpha = 0f;
                        updateOverlay();
                        removeOverlay();
                        return;
                    }
                }
                updateOverlay();
            }catch(Throwable t){
                reset();
            }
        }

        private static void applyZoom(float scale){
            float s = scale;
            try{
                s = Mathf.clamp(scale, Vars.renderer.minScale(), Vars.renderer.maxScale());
            }catch(Throwable ignored){}
            Vars.renderer.targetscale = s;
            Vars.renderer.camerascale = s;
        }

        private static void updateOverlay(){
            if(Vars.ui == null || Vars.ui.hudGroup == null) return;
            if(overlay == null){
                overlay = new Image(Tex.whiteui);
                overlay.touchable = Touchable.disabled;
            }
            if(overlay.parent == null){
                Vars.ui.hudGroup.addChild(overlay);
            }
            float w = Vars.ui.hudGroup.getWidth(), h = Vars.ui.hudGroup.getHeight();
            if(w <= 0f || h <= 0f){
                w = Core.graphics.getWidth();
                h = Core.graphics.getHeight();
            }
            overlay.setBounds(0f, 0f, w, h);
            overlay.setColor(1f, 1f, 1f, Mathf.clamp(whiteAlpha, 0f, 1f));
            overlay.visible = whiteAlpha > 0.001f;
        }

        private static void removeOverlay(){
            if(overlay != null){
                overlay.remove();
            }
        }

        public static void reset(){
            state = IDLE;
            progress = 0f;
            whiteAlpha = 0f;
            MrPostFx.setCharge(0f);
            if(Vars.renderer != null){
                Vars.renderer.shakeTime = 0f;
                Vars.renderer.shakeIntensity = 0f;
            }
            removeOverlay();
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
                Lines.poly(x, y, 4, 5.5f, Time.time / Time.toSeconds * 18f);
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
