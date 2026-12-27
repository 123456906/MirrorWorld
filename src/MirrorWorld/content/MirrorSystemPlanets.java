package MirrorWorld.content;

import arc.graphics.Color;
import arc.math.Mathf;
import arc.util.Log;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Planets;
import mindustry.content.Weathers;
import mindustry.game.Team;
import mindustry.graphics.g3d.*;
import mindustry.maps.Map;
import mindustry.maps.generators.FileMapGenerator;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.type.SectorPreset;
import mindustry.type.Weather;
import mindustry.world.meta.Env;

public class MirrorSystemPlanets {
    public static Planet antichthon;
    /** A 星第一关（96 号初始区块）——“受命于天”，直接读取内置地图与其波次规则 */
    public static SectorPreset mandateOfHeaven;

    /** A 星初始区块编号（96 号扇区） */
    public static final int START_SECTOR = 96;
    /** 初始区块地图尺寸（与内置的 受命于天.msav 300×300 保持一致） */
    public static final int START_SECTOR_SIZE = 300;

    private static boolean loaded;

    public static void load() {
        if(loaded) return;
        loaded = true;

        // 1. 确保 AntichthonBlocks 和生成器的蓝图已加载
        AntichthonBlocks.load();
        MirrorWorld.content.AntichthonGenerator.loadBlueprints();

        // ========== 对地星 (Antichthon) ==========
        antichthon = new Planet("antichthon", Planets.sun, 1f, 3);
        antichthon.generator = new AntichthonGenerator() {
            @Override
            public int getSectorSize(Sector sector) {
                // 96 号初始区块使用内置地图尺寸（300×300），其余区块沿用默认计算
                if (sector != null && sector.id == START_SECTOR) {
                    return START_SECTOR_SIZE;
                }
                return super.getSectorSize(sector);
            }
        };
        // 名称走 bundle（planet.mirror-world-antichthon.name），不再硬编码内部名
        antichthon.visible = true;
        antichthon.accessible = true;
        antichthon.alwaysUnlocked = true;
        antichthon.bloom = false;
        antichthon.defaultEnv = Env.terrestrial;
        // 木星环内缘已外移到 1.56R、外缘 3.64R：拉远星图相机并扩大裁剪半径，保证整圈环带完整入镜
        antichthon.camRadius = 0.68f;
        antichthon.clipRadius = 3.85f;
        // 自转周期 10 分钟：游戏内可以观察到正午 → 黄昏 → 夜晚的环境色与影子变化
        antichthon.rotateTime = 600f;

        // 大气与光照
        // 暖色大气降低饱和（减半），保留暖色光晕但不再把整颗星球染成刺眼的橙色
        Color atmo = Color.valueOf("d89070");
        float atmoLum = atmo.r * 0.2126f + atmo.g * 0.7152f + atmo.b * 0.0722f;
        atmo.r = Mathf.lerp(atmo.r, atmoLum, 0.5f);
        atmo.g = Mathf.lerp(atmo.g, atmoLum, 0.5f);
        atmo.b = Mathf.lerp(atmo.b, atmoLum, 0.5f);
        antichthon.atmosphereColor = atmo.mul(2f / 3f).a(1f);
        antichthon.atmosphereRadIn = 0.02f;
        antichthon.atmosphereRadOut = 0.28f;
        antichthon.allowLaunchToNumbered = true;
        // 行星发射终端使用原版发射界面选择本行星上的目标区块
        antichthon.allowSelfSectorLaunch = true;
        antichthon.startSector = START_SECTOR;
        antichthon.defaultCore = Blocks.coreShard;

        // 坦特罗斯：替换为更正式的生成器（仅使用原版方块）
        Planets.tantros.generator = new TantrosGenerator();

        // 原版太阳：改为灰白色（不刺眼的纯白）并略微放大
        Planets.sun.radius = 5.2f;
        Planets.sun.meshLoader = () -> new SunMesh(
                Planets.sun, 4,
                5, 0.3, 1.7, 1.2, 1,
                1f,
                Color.valueOf("e6e6e6"),
                Color.valueOf("cfcfcf"),
                Color.valueOf("c0c0c0"),
                Color.valueOf("dedede"),
                Color.valueOf("c9c9c9"),
                Color.valueOf("d4d4d4")
        );

        // 行星本体 + 木星式尘埃星环（MultiMesh 一起渲染）；
        // 模组光影着色器在 ClientLoadEvent（主线程、已有 GL 上下文）中由 MrPlanetShaders.install() 统一替换，
        // 这里先沿用原版着色器占位，避免在资源加载线程编译着色器失败
        antichthon.meshLoader = () -> new MultiMesh(
                new HexMesh(antichthon, 6),
                new RingMesh(antichthon)
        );

        // 云层：与原版 Serpulo 一致（双层、alpha 0.75 保证清晰），
        // 颜色改为偏暗的暖灰褐 / 米棕：不再接近纯白，也不会把整颗星球染橙，
        // 同时让极地浅靛蓝冰盖能透出来
        Color c1 = Color.valueOf("a0887a");
        c1.a = 0.75f;
        Color c2 = Color.valueOf("c0aa9c");
        c2.a = 0.75f;

        antichthon.cloudMeshLoader = () -> new MultiMesh(
                new MrCloudMesh(antichthon, 11, 0.15f, 0.13f, 6, c1, 2, 0.45f, 0.9f, 0.38f),
                new MrCloudMesh(antichthon, 1, 0.6f, 0.16f, 6, c2, 2, 0.45f, 1.0f, 0.41f)
        );

        // 规则
        antichthon.ruleSetter = r -> {
            r.waveTeam = Team.crux;
            // 玩家默认队伍：白队（PrecursorTeam）。
            // 第一关地图里的核心/建筑保存为白队，而 FileMapGenerator 生成时会校验
            // defaultTeam 是否有核心，因此生成阶段必须保持白队；
            // 进入第一关世界后由 MirrorWorld.enforceFirstLevelYellowTeam() 把白队建筑/单位强制转为黄队。
            r.defaultTeam = PrecursorTeam.get();
            r.waves = true;
            r.fire = false;
            // 开启光照系统：环境色（正午暖白 → 黄昏橙红 → 夜晚深蓝）由 MrWorldLight 按太阳高度实时驱动，
            // 这里只写一个夜晚兜底色，避免进入世界第一帧出现闪烁
            r.lighting = true;
            r.ambientLight.set(0.075f, 0.095f, 0.19f, 0.80f);
            // 沙暴只加一次：planet.applyRules 在扇区加载流程中会被调用多次（含地图规则重读）
            boolean hasSandstorm = false;
            for(Weather.WeatherEntry entry : r.weather){
                if(entry.weather == Weathers.sandstorm){
                    hasSandstorm = true;
                    break;
                }
            }
            if(!hasSandstorm) r.weather.add(new Weather.WeatherEntry(Weathers.sandstorm));
            r.env = Env.terrestrial;
            r.placeRangeCheck = true;
        };

        // ========== 第一关：受命于天（绑定 A 星 96 号初始区块） ==========
        // SectorPreset 会自动创建 FileMapGenerator，按 maps/ 下的内置地图生成区块；
        // 地图文件 assets/maps/mandate-of-heaven.msav 里的 spawns 就是内置波次。
        mandateOfHeaven = new SectorPreset("mandate-of-heaven", "mandate-of-heaven", antichthon, START_SECTOR);
        mandateOfHeaven.alwaysUnlocked = true;
        mandateOfHeaven.requireUnlock = false;
        mandateOfHeaven.showHidden = true;
        mandateOfHeaven.addStartingItems = true;
        mandateOfHeaven.difficulty = 3f;
        mandateOfHeaven.rules = r -> {
            // 地图文件已经带入 spawns / 地形规则，这里只补齐阵营与镜界环境规则
            // 第一关开局后由 MirrorWorld.enforceFirstLevelYellowTeam() 统一把白队转为黄队
            r.waveTeam = Team.crux;
            r.waves = true;
            r.fire = false;
            r.lighting = true;
            // 环境色由 MrWorldLight 动态驱动，这里仅保留夜晚兜底色
            r.ambientLight.set(0.075f, 0.095f, 0.19f, 0.80f);
            r.env = Env.terrestrial;
            r.placeRangeCheck = true;
        };

        try{
            if(mandateOfHeaven.generator == null || mandateOfHeaven.generator.map == null){
                // 极端情况下 FileMapGenerator 没在文件树中找到地图，直接从模组 jar 读取
                arc.files.Fi fi = Vars.tree.get("maps/mandate-of-heaven.msav");
                if(!fi.exists() && Vars.mods != null){
                    mindustry.mod.Mods.LoadedMod mod = Vars.mods.getMod("mirror-world");
                    if(mod != null) fi = mod.root.child("maps").child("mandate-of-heaven.msav");
                }
                Map map = mindustry.io.MapIO.createMap(fi, true);
                mandateOfHeaven.generator = new FileMapGenerator(map, mandateOfHeaven);
            }
            Log.info("[MirrorWorld] first sector preset ready: sector=" + mandateOfHeaven.sector.id
                    + " map=" + mandateOfHeaven.generator.map.name()
                    + " spawns=" + mandateOfHeaven.generator.map.rules().spawns.size
                    + " desc=" + (mandateOfHeaven.description != null)
                    + " hidden=" + mandateOfHeaven.isHidden()
                    + " unlocked=" + mandateOfHeaven.unlocked());
        }catch(Throwable t){
            Log.err("[MirrorWorld] first sector map bind failed: " + t);
            t.printStackTrace();
        }
    }
}