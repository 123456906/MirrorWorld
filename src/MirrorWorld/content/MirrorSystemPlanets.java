package MirrorWorld.content;

import arc.graphics.Color;
import mindustry.content.Blocks;
import mindustry.content.Planets;
import mindustry.content.Weathers;
import mindustry.game.Team;
import mindustry.graphics.g3d.*;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.world.meta.Env;
import mindustry.type.Weather;

public class MirrorSystemPlanets {
    public static Planet antichthon;

    /** A 星初始区块尺寸（96×96） */
    public static final int START_SECTOR_SIZE = 96;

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
                // 初始区块固定为 96×96，其余区块沿用默认计算
                if (sector != null && sector.id == sector.planet.startSector) {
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

        // 大气与光照
        // 大气亮度降低 1/3（RGB × 2/3，保持不透明度不变）
        antichthon.atmosphereColor = Color.valueOf("d89070").mul(2f / 3f).a(1f);
        antichthon.atmosphereRadIn = 0.02f;
        antichthon.atmosphereRadOut = 0.28f;
        antichthon.allowLaunchToNumbered = true;
        antichthon.startSector = 0;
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

        // 行星本体 + 人造星环（赤道环带，MultiMesh 一起渲染）
        antichthon.meshLoader = () -> new MultiMesh(
                new HexMesh(antichthon, 6),
                new RingMesh(antichthon)
        );

        // 云层
        Color baseColor = Color.valueOf("d89070");
        Color c1 = baseColor.cpy().mul(0.9f);
        c1.a = 0.75f;
        Color c2 = Color.white.cpy().lerp(baseColor, 0.55f);
        c2.a = 0.75f;

        antichthon.cloudMeshLoader = () -> new MultiMesh(
                new HexSkyMesh(antichthon, 11, 0.15f, 0.13f, 6, c1, 2, 0.45f, 0.9f, 0.38f),
                new HexSkyMesh(antichthon, 1, 0.6f, 0.16f, 6, c2, 2, 0.45f, 1.0f, 0.41f)
        );

        // 规则
        antichthon.ruleSetter = r -> {
            r.waveTeam = Team.crux;
            // 玩家默认队伍：白队（PrecursorTeam）
            r.defaultTeam = PrecursorTeam.get();
            r.waves = true;
            r.fire = false;
            // 任务 9：镜界锁定为夜晚——开启光照系统并使用极暗环境光
            r.lighting = true;
            r.ambientLight.set(Color.valueOf("0d0d16"));
            r.weather.add(new Weather.WeatherEntry(Weathers.sandstorm));
            r.env = Env.terrestrial;
            r.placeRangeCheck = true;
        };
    }
}