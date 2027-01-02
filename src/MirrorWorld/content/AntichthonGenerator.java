package MirrorWorld.content;

import arc.graphics.Color;
import arc.math.Angles;
import arc.math.Interp;
import arc.math.Mathf;
import arc.math.Rand;
import arc.math.geom.Vec2;
import arc.math.geom.Vec3;
import arc.struct.FloatSeq;
import arc.struct.IntSet;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import arc.util.Log;
import arc.util.Nullable;
import arc.util.Time;
import arc.util.Tmp;
import arc.util.noise.Ridged;
import arc.util.noise.Simplex;
import mindustry.ai.Astar;
import mindustry.content.Blocks;
import mindustry.game.Waves;
import mindustry.game.Schematic;
import mindustry.game.Schematic.Stile;
import mindustry.game.Schematics;
import mindustry.game.Team;
import mindustry.maps.generators.PlanetGenerator;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.TileGen;
import mindustry.world.Tiles;
import mindustry.world.blocks.environment.Floor;

import static mindustry.Vars.*;

public class AntichthonGenerator extends PlanetGenerator {
    public static final int SEED = 8888;
    public static final float scl = 5.0f;
    public static final float heightYOffset = 42.7f;
    public static final float heightScl = 1.01f;
    public static final float waterOffset = 0.04f;

    public static final float TILT_ANGLE = 14f * 3.1415926535f / 180f;
    public static final float TILT_COS = Mathf.cos(TILT_ANGLE);
    public static final float TILT_SIN = Mathf.sin(TILT_ANGLE);

    public static final Vec3 basePos = new Vec3(0.9341721f, 0.0f, 0.3568221f);
    public static final float baseFreq = 0.07f;
    public static final float baseFreq2 = 0.09f;
    public static final float baseRange = 1.05f;
    public static final float baseThreshold = 0.30f;
    public static final float ringGapRatio = 0.12f;
    public static final float subGapRatio = 0.08f;

    /* ================= 外观调参区（想改观感只动这里） ================= */

    /** 绯红菌生物群系：覆盖率与边缘过渡 */
    public static final float crimsonScale = 1.9f;
    public static final float crimsonThreshold = 0.52f;

    /* ===== 高度分层参数：用于地板 / 墙面种类与极地冰层 ===== */
    /** 极地范围（|纬度| 超过该值进入冰盖）：足够宽，太空视角才能读出极地层次 */
    public static final float polarLatLine = 0.52f;
    /** 极地低洼深靛干冰上限 */
    public static final float polarDeepIndigoLine = 0.22f;
    /** 极地靛蓝干冰上限 */
    public static final float polarIndigoLine = 0.34f;
    /** 极地深层干冰（亮白高地）下限 */
    public static final float polarPeakLine = 0.48f;

    public static final Floor[][] marsArr = {
            {AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.rustyGravel, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.darkRedSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.darkRedSand, AntichthonBlocks.darkRedSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redSand, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.darkRedSand, AntichthonBlocks.darkRedSand, AntichthonBlocks.darkRedSand, AntichthonBlocks.darkRedSand, AntichthonBlocks.redSand, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.darkRedSand, AntichthonBlocks.darkRedSand, AntichthonBlocks.darkRedSand, AntichthonBlocks.darkRedSand, AntichthonBlocks.rustyGravel, AntichthonBlocks.rustyGravel, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.paleMoss, AntichthonBlocks.paleMoss, AntichthonBlocks.paleMoss, AntichthonBlocks.paleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.paleMoss, AntichthonBlocks.paleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.paleMoss, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.deepPaleMoss, AntichthonBlocks.paleMoss, AntichthonBlocks.paleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.dryIce, AntichthonBlocks.dryIce, AntichthonBlocks.paleMoss, AntichthonBlocks.paleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.dryIce, AntichthonBlocks.dryIce, AntichthonBlocks.dryIce, AntichthonBlocks.dryIce, AntichthonBlocks.paleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.redRock, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.deepDryIce, AntichthonBlocks.deepDryIce, AntichthonBlocks.dryIce, AntichthonBlocks.dryIce, AntichthonBlocks.dryIce, AntichthonBlocks.paleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.redRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock},
            {AntichthonBlocks.deepDryIce, AntichthonBlocks.deepDryIce, AntichthonBlocks.deepDryIce, AntichthonBlocks.deepDryIce, AntichthonBlocks.dryIce, AntichthonBlocks.dryIce, AntichthonBlocks.paleMoss, AntichthonBlocks.deepPaleMoss, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock, AntichthonBlocks.hematiteRock}
    };

    public static Schematic bp1, bp2, bp3;

    public static void loadBlueprints() {
        try {
            bp1 = Schematics.readBase64("bXNjaAF4nCWLzQrCMBCEv6ax9e/oa3jzFepB9KTgQTzEukggTUsbFBHf3S0u7M63MwwlU8u8bmOSmA6uw3y+FMHdJAyYyxUbXSNkGxZ3Gered8m3EXJWzWt9PFXVXstPebe9VhIzdXd+K/HBUnFIIuHsQgBKXQxkevKRDAV/HsfqlxsmmjOKhR8wBx8D");
            bp2 = Schematics.readBase64("bXNjaAF4nCWMwQrCMBBEZ2NabfXob3j0E+pB9KTgQTzEupRAmpQmKCL+uxu7MDs7w/KwQKVRt8En9uloBqjPF6Uzd3YR6nqD9qZn0BbLB8d2tEOywQMzrPrXJiZmdzHOYS3pdG6ag6Ce/A6jABIqafd2x74DUItA+E8x3fO8lIiUEDWIxJBN55pQSlYQK6Z3ST/A/h8g");
            bp3 = Schematics.readBase64("bXNjaAF4nCVMywrCMBCcJq19ehD8DU9+glRQ9KTgQTzEukghTUoSFBH/3aRZWGZnZmdQYZ6i6rRypNxRjGDfH2ZS3ElasOsNqRIDIVmjfpDtTD+6XisgxXJ4r07ntj348Is+2viIQ+NV64jkRUg5sZ3RamO0tSg92/dbUk8AC7/IgQQM07B4MF89iVlkRQAePR5YcHi4sxifxXiOKsg56ggNeOLfeXgpQlmAEvgD5+kkXg==");
        } catch (Exception e) {
            Log.err("Failed to load blueprints: " + e);
        }
    }

    public AntichthonGenerator() {
    }

    @Override
    public float getHeight(Vec3 pos) {
        // 大陆基底 + 山脊隆起：让星球球面有真实的山脉起伏（赛普罗式）。
        // 防尖刺三件套：山脊经平滑重映射（消 ridged 噪声零交叉处的 V 形尖谷）、
        // 幅度压低、八度降到 2（divisions=6 细分下 3 个八度会混叠成针尖）。
        float h = rawHeight(pos);
        float relief = 0f;
        try{
            float ridge = Ridged.noise3d(SEED + 2024, pos.x * scl, pos.y * scl + 300f, pos.z * scl, 2, 1.6f);
            ridge = Mathf.clamp(ridge, 0f, 1f);
            ridge = ridge * ridge * (3f - 2f * ridge); //smoothstep：尖谷变圆滑，山体仍隆起
            float bumps = Simplex.noise3d(SEED + 2026, 2, 0.5f, 1f / 5f,
                    pos.x * scl, pos.y * scl + 800f, pos.z * scl) * 0.5f + 0.5f;
            relief = ridge * ridge * 0.16f + bumps * 0.03f;
        }catch(Exception e){
            relief = 0f;
        }
        float water = 2.0f / marsArr[0].length;
        float total = Math.min(h + relief, 1f); //归一化回 0..1，防止超出后分层映射溢出
        // 海面/液面保持平：低于水线的部分压回水线
        return Math.max(total, water);
    }

    @Override
    public boolean isEmissive(){
        return true;
    }

    /**
     * 夜面自发光（赛普罗城市灯光配方）：
     *   1. 敌方（crux）区块有基地 → 暗红激光阵，越难越亮；
     *   2. 玩家占领区块 → 镜界青白光，随光 Coverage 面积增强；
     *   3. 镜潮流体湖 / 熔融镜湖 → 天然发光（模组特色）。
     * 夜面这些灯光通过 bloom 形成真正的"星球上有文明"的感觉。
     */
    @Override
    public void getEmissiveColor(Vec3 position, Color out){
        float dst = 999f, captureDst = 999f, lightScl = 0f;

        // self 行星可能尚未完成 content 注册（网格在 load 期间构建），空值兜底
        if(MirrorSystemPlanets.antichthon == null) return;

        Object[] sectors = MirrorSystemPlanets.antichthon.sectors.items;
        int size = MirrorSystemPlanets.antichthon.sectors.size;

        for(int i = 0; i < size; i ++){
            var sector = (mindustry.type.Sector)sectors[i];

            if(sector.hasEnemyBase() && !sector.isCaptured()){
                dst = Math.min(dst, position.dst(sector.tile.v) - (sector.preset != null ? sector.preset.difficulty/10f * 0.03f - 0.03f : 0f));
            }else if(sector.hasBase()){
                float cdst = position.dst(sector.tile.v);
                if(cdst < captureDst){
                    captureDst = cdst;
                    lightScl = sector.info.lightCoverage;
                }
            }
        }

        lightScl = Math.min(lightScl / 50000f, 1.3f);
        if(lightScl < 1f) lightScl = Interp.pow5Out.apply(lightScl);

        double metalDstScl = 0.25;
        float freq = 0.05f, freq2 = 0.07f;

        // 敌占区：crux 暗红网格灯光（与赛普罗同款公式）
        if(position.dst(basePos) < 0.3f ?
            dst*metalDstScl + Simplex.noise3d(seed + 1, 3, 0.4, 5.5f, position.x, position.y + 200f, position.z)*0.08f + ((basePos.dst(position) + 0.00f) % freq < freq/2f ? 1f : 0f) * 0.07f < 0.08f :
            dst*metalDstScl + Simplex.noise3d(seed, 3, 0.4, 9f, position.x, position.y + 370f, position.z)*0.06f < 0.045){
            out.set(mindustry.game.Team.crux.color)
                .mul(0.8f + Simplex.noise3d(seed, 1, 1, 9f, position.x, position.y + 99f, position.z) * 0.4f)
                .lerp(mindustry.game.Team.sharded.color, 0.2f*Simplex.noise3d(seed, 1, 1, 9f, position.x, position.y + 999f, position.z));
        }else if(captureDst*metalDstScl + Simplex.noise3d(seed, 3, 0.4, 9f, position.x, position.y + 600f, position.z)*0.07f < 0.05 * lightScl){
            // 玩家占领区：镜界青白灯光
            out.set(Color.valueOf("9fd8ff"))
                .mul(0.7f + Simplex.noise3d(seed, 1, 1, 9f, position.x, position.y + 99f, position.z) * 0.4f)
                .lerp(mindustry.game.Team.crux.color, 0.3f*Simplex.noise3d(seed, 1, 1, 9f, position.x, position.y + 999f, position.z));
        }

        // ===== 发光湖（模组特色）：镜潮流体湖在夜面自发光 =====
        Block surf = null;
        try{ surf = getBlock(position, true); }catch(Exception e){ surf = null; }
        if(surf == AntichthonBlocks.mirrorDeep || surf == AntichthonBlocks.mirrorShallow){
            out.set(Color.valueOf("9fd8ff")).mul(1.2f);
        }else if(surf == AntichthonBlocks.lumenDeep || surf == AntichthonBlocks.lumenShallow){
            out.set(Color.valueOf("d8ff9f")).mul(1.1f);
        }else if(surf == AntichthonBlocks.voidDeep || surf == AntichthonBlocks.voidShallow){
            out.set(Color.valueOf("a86aff")).mul(1.0f);
        }else if(surf == AntichthonBlocks.phaseDeep || surf == AntichthonBlocks.phaseShallow){
            out.set(Color.valueOf("8fa8ff")).mul(1.0f);
        }else if(surf == AntichthonBlocks.moltenDeep || surf == AntichthonBlocks.moltenShallow){
            // 熔融镜湖昼液也发光（岩浆式）
            out.set(Color.valueOf("ffb066")).mul(1.4f);
        }
    }

    /** 区块占领/丢失后重刷星球网格：夜面灯光立即变化（赛普罗同款）。 */
    @Override
    public void onSectorCaptured(mindustry.type.Sector sector){
        sector.planet.reloadMeshAsync();
    }

    @Override
    public void onSectorLost(mindustry.type.Sector sector){
        sector.planet.reloadMeshAsync();
    }

    @Override
    public void beforeSaveWrite(mindustry.type.Sector sector){
        sector.planet.reloadMeshAsync();
    }

    @Override
    public void getColor(Vec3 pos, Color out) {
        try {
            Block block = getBlock(pos, true);
            if (block != null) {
                // 赛普罗式干净配色：直接 mapColor + albedo，不做整体去饱和/压暗。
                // a 通道 = 1 - albedo，着色器据此计算粗糙度与镜面高光
                out.set(block.mapColor).a(1f - block.albedo);
                float a = out.a;
                out.a = Float.isNaN(a) ? 1.0f : Mathf.clamp(a, 0f, 1f);
            } else {
                out.set(Color.valueOf("888888"));
                out.a = 1f;
            }
        } catch (Exception e) {
            out.set(Color.valueOf("888888"));
            out.a = 1f;
        }
    }

    @Override
    public void genTile(Vec3 pos, TileGen tile) {
        try{
            Block floor = getBlock(pos, false);
            if (floor == Blocks.darkPanel6) floor = Blocks.darkPanel3;

            // getBlock 理论上只返回地板，但防御性处理，避免 asFloor() 为空导致整张图生成崩溃
            Floor f = floor == null ? null : floor.asFloor();
            if (f == null) f = Blocks.stone.asFloor();

            tile.floor = f;

            float elev = elevation(pos);

            /* ===== 墙壁生成：逐行照抄原版 SerpuloPlanetGenerator.genTile =====
               1. tile.block = 高度对应的墙面 —— 全铺地板墙；
               2. Ridged.noise3d(seed + 1, ..., 2, 22) > 0.31 挖空成开阔地。
               液体地板 wall 为 air，自然无墙；seed 为原版逐区块随机种子。
               高度越高，挖空阈值越高 —— 高地更容易保留成山体墙，低地更开阔。 */
            Block wall = heightWall(f, elev);
            tile.block = wall != null ? wall : f.wall;

            float wallBias = Mathf.clamp((elev - 0.30f) * 0.60f, -0.09f, 0.18f);
            if (Ridged.noise3d(seed + 1, pos.x, pos.y, pos.z, 2, 22) > 0.31f + wallBias) {
                tile.block = Blocks.air;
            }
        }catch(Throwable e){
            tile.floor = Blocks.stone.asFloor();
            tile.block = Blocks.air;
        }
    }

    public Block getBlock(Vec3 pos, boolean visualOnly) {
        try {
            float height = rawHeight(pos);
            float elev = elevation(pos);
            float px = pos.x * scl;
            float py = pos.y * scl;
            float pz = pos.z * scl;

            float latNoise1 = Simplex.noise3d(SEED + 333, 3, 0.5f, 4.0f, pos.x, pos.y, pos.z);
            float latNoise2 = Simplex.noise3d(SEED + 444, 2, 0.5f, 12.0f, pos.x, pos.y, pos.z);

            float yRot = pos.y * TILT_COS + pos.z * TILT_SIN;
            float absLat = Math.abs(yRot + latNoise1 * 0.08f + latNoise2 * 0.03f);

            // 极地：不再只有白色，按高度分出深靛 / 靛蓝 / 干冰 / 深层干冰四层
            if (absLat > polarLatLine) {
                return polarFloor(elev, px, py, pz);
            }

            float rad = scl;
            float temp = Mathf.clamp(Math.abs(yRot * 2f) / rad);
            float tnoise = Simplex.noise3d(SEED, 7, 0.56f, 1f / 3f, px, py + 999f - 0.1f, pz);
            temp = temp + (tnoise - temp) * 0.5f;

            // 高度分层：用综合高度 + 小尺度噪声扰动边界，避免等高层色带过于生硬
            float bandNoise = Simplex.noise3d(SEED + 3030, 3, 0.5f, 1f / 1.7f, px, py + 2100f, pz) * 0.035f;
            float bandH = Mathf.clamp(elev + bandNoise, 0f, 1f) * 1.2f;

            int ti = Mathf.clamp((int) (temp * marsArr.length), 0, marsArr.length - 1);
            int hi = Mathf.clamp((int) (bandH * marsArr[0].length), 0, marsArr[0].length - 1);
            Block res = marsArr[ti][hi];

            if (res == null) return Blocks.stone;

            if (absLat < 0.45f) {
                if (res == AntichthonBlocks.dryIce || res == AntichthonBlocks.deepDryIce) res = AntichthonBlocks.redSand;
                if (res == AntichthonBlocks.paleMoss || res == AntichthonBlocks.deepPaleMoss) res = AntichthonBlocks.rustyGravel;
            } else if (res == AntichthonBlocks.dryIce || res == AntichthonBlocks.deepDryIce) {
                // 极地过渡带（0.45 至冰盖线）：低地冰层同样染上靛蓝，与两极连成层次
                res = polarBlend(res, elev, px, py, pz);
            }

            // ===== 霜覆过渡带：冰盖外缘用霜覆红沙衔接暖色地表与冷色冰盖，避免橙蓝硬切 =====
            if (absLat > polarLatLine - 0.11f && res.asFloor() != null && !res.asFloor().isLiquid
                    && res != AntichthonBlocks.indigoIce && res != AntichthonBlocks.deepIndigoIce) {
                float frostNoise = Simplex.noise3d(SEED + 4040, 3, 0.55f, 1f / 1.5f, px, py + 1800f, pz) * 0.04f;
                if (absLat + frostNoise > polarLatLine - 0.09f) res = AntichthonBlocks.frostedSand;
            }

            if (absLat < 0.28f) {
                float lakeNoise = Simplex.noise3d(SEED + 111, 4, 0.5f, 5.0f, pos.x, pos.y, pos.z);

                if (lakeNoise > 0.4f) {
                    float waterLevel = 0.38f - (absLat / 0.28f) * 0.08f;

                    if (height < waterLevel) {
                        // 浅滩范围加宽：原来是 -0.05，改 -0.09，湖岸有更长的过渡带，不容易一坨深水
                        if (height < waterLevel - 0.09f) {
                            res = AntichthonBlocks.co2Deep;
                        } else {
                            res = AntichthonBlocks.co2Shallow;
                        }
                    }
                }
            }

            float baseDist = pos.dst(basePos);
            if (baseDist < baseRange) {
                float baseNoise = Simplex.noise3d(SEED, 3, 0.4f, 5.5f, pos.x, pos.y + 200f, pos.z) * 0.015f;
                int mod1 = (baseDist % baseFreq < baseFreq / 2f) ? 1 : 0;

                float ringNoise = Simplex.noise3d(SEED + 777, 2, 0.5f, 9.0f, pos.x, pos.y + 400f, pos.z) * 0.006f;
                float ringPhase = (baseDist + ringNoise) % baseFreq;
                if (ringPhase < baseFreq * ringGapRatio) {
                    return res;
                }

                float subGapNoise = Simplex.noise3d(SEED + 888, 2, 0.5f, 12.0f, pos.x, pos.y + 600f, pos.z) * 0.005f;
                float subPhase = (baseDist + subGapNoise) % baseFreq2;
                if (subPhase < baseFreq2 * subGapRatio) {
                    return res;
                }

                if (baseDist * 0.85f + baseNoise + mod1 * 0.07f < baseThreshold) {
                    float mod2 = (baseDist + 0.01f) % baseFreq2;
                    if (mod2 < baseFreq2 * 0.65f) return Blocks.metalFloor;
                    else return Blocks.darkPanel6;
                }
            }

            // ===== 绯红菌生物群系（新增） =====
            // 独立噪声场，边界再叠一层高频噪声做“蔓延”过渡，避免色块硬切
            if (res != AntichthonBlocks.co2Deep && res != AntichthonBlocks.co2Shallow) {
                float crimsonField = Simplex.noise3d(SEED + 9101, 4, 0.55f, 1f / crimsonScale, px, py + 1300f, pz);
                float crimsonEdge = Simplex.noise3d(SEED + 9102, 3, 0.6f, 1f / 0.45f, px, py + 1700f, pz) * 0.055f;

                if (crimsonField > crimsonThreshold + crimsonEdge && absLat > 0.16f) {
                    res = AntichthonBlocks.crimsonCarpet;
                }
            }

            // ===== 镜潮流体湖：低洼处自然形成，湖底 Floor 的 liquidDrop 决定泵抽出的液体 =====
            float tideLake = Simplex.noise3d(SEED + 7101, 3, 0.52f, 1f / 7f, px, py + 3100f, pz);
            if (tideLake > 0.64f && height < 0.32f && absLat > 0.17f && absLat < 0.60f
                    && pos.dst(basePos) > baseRange
                    && res != AntichthonBlocks.co2Deep && res != AntichthonBlocks.co2Shallow) {
                float type = Simplex.noise3d(SEED + 7102, 2, 0.5f, 1f / 3f, px, py + 3600f, pz);
                boolean deep = height < 0.25f;

                if (type < 0.32f) {
                    res = deep ? AntichthonBlocks.mirrorDeep : AntichthonBlocks.mirrorShallow;
                } else if (type < 0.40f) {
                    res = deep ? AntichthonBlocks.lumenDeep : AntichthonBlocks.lumenShallow;
                } else if (type < 0.47f) {
                    res = deep ? AntichthonBlocks.phaseDeep : AntichthonBlocks.phaseShallow;
                } else if (type < 0.54f) {
                    res = deep ? AntichthonBlocks.voidDeep : AntichthonBlocks.voidShallow;
                } else if (type < 0.66f) {
                    res = deep ? AntichthonBlocks.cryoDeep : AntichthonBlocks.cryoShallow;
                } else {
                    res = deep ? AntichthonBlocks.moltenDeep : AntichthonBlocks.moltenShallow;
                }
            }

            // ===== 镜面金属地板：只在极地边缘低地生成（任务 9） =====
            if (!visualOnly && absLat > 0.42f && absLat < polarLatLine && elev < 0.30f
                    && res.asFloor() != null && !res.asFloor().isLiquid) {
                float mirrorNoise = Simplex.noise3d(SEED + 8200, 3, 0.5f, 1f / 5f, px, py + 4200f, pz);
                if (mirrorNoise > 0.55f) {
                    res = AntichthonBlocks.mirrorMetalFloor;
                }
            }

            float olivine = Simplex.noise3d(SEED + 5000, 4, 0.55f, 1f / 2f, px, py + 999f, pz);
            if (olivine > 0.55f && !visualOnly) {
                return AntichthonBlocks.olivineSand;
            }

            if (res == AntichthonBlocks.paleMoss && !visualOnly) {
                float lichenNoise = Simplex.noise3d(SEED + 6000, 3, 0.5f, 1f / 4f, px, py + 500f, pz);
                if (lichenNoise > 0.65f) return AntichthonBlocks.lichen;
            }

            return res;
        } catch (Exception e) {
            return Blocks.stone;
        }
    }

    private float rawHeight(Vec3 pos) {
        try {
            float n = Simplex.noise3d(SEED, 7, 0.5f, 1f / 3f,
                    pos.x * scl, pos.y * scl + heightYOffset, pos.z * scl);

            if (Float.isNaN(n)) n = 0f;
            float safeN = n * heightScl;
            if (safeN < 0) safeN = 0f;

            float p = (float) Math.pow(safeN, 2.3f);
            if (Float.isNaN(p)) p = 0f;

            float result = (p + waterOffset) / (1f + waterOffset);
            return Float.isNaN(result) ? 0.5f : result;
        } catch (Exception e) {
            return 0.5f;
        }
    }

    /**
     * 综合地形高度（0~1）：大陆基底 + 山脊隆起 + 丘陵细节。
     * 用于地板 / 墙面种类分层、星球明暗与立体起伏。
     */
    private float elevation(Vec3 pos) {
        try {
            //与 getHeight 同源（平滑山脊、低八度、归一化），保证贴图分层与球面起伏一致
            float base = rawHeight(pos);
            float px = pos.x * scl, py = pos.y * scl, pz = pos.z * scl;

            float ridge = Ridged.noise3d(SEED + 2024, px, py + 300f, pz, 2, 1.6f);
            ridge = Mathf.clamp(ridge, 0f, 1f);
            ridge = ridge * ridge * (3f - 2f * ridge);
            float hills = Simplex.noise3d(SEED + 2025, 3, 0.5f, 1f / 2.2f, px, py + 700f, pz) * 0.5f + 0.5f;
            float mountain = ridge * ridge * (0.55f + 0.45f * base);

            return Mathf.clamp(base * 0.72f + mountain * 0.30f + hills * 0.05f, 0f, 1f);
        } catch (Exception e) {
            return rawHeight(pos);
        }
    }

    /** 极地冰层：按高度 + 噪声分出深靛 / 靛蓝 / 干冰 / 深层干冰四层。 */
    private Floor polarFloor(float elev, float px, float py, float pz) {
        float n = Simplex.noise3d(SEED + 1200, 3, 0.5f, 1f / 2.6f, px, py + 2500f, pz) * 0.045f;
        float h = elev + n;

        if (h < polarDeepIndigoLine) return AntichthonBlocks.deepIndigoIce;
        if (h < polarIndigoLine) return AntichthonBlocks.indigoIce;
        if (h > polarPeakLine) return AntichthonBlocks.deepDryIce;

        // 中高地带用裂隙噪声让干冰与深层干冰交错，避免一条直线分界
        float crack = Simplex.noise3d(SEED + 1201, 3, 0.55f, 1f / 1.1f, px, py + 2800f, pz);
        if (h > 0.40f && crack > 0.10f) return AntichthonBlocks.deepDryIce;
        return AntichthonBlocks.dryIce;
    }

    /** 极地过渡带：低处冰层染上靛蓝，高处保持原样。 */
    private Block polarBlend(Block res, float elev, float px, float py, float pz) {
        float n = Simplex.noise3d(SEED + 1200, 3, 0.5f, 1f / 2.6f, px, py + 2500f, pz) * 0.04f;
        float h = elev + n;
        if (h < polarDeepIndigoLine) return AntichthonBlocks.deepIndigoIce;
        if (h < polarIndigoLine) return AntichthonBlocks.indigoIce;
        return res;
    }

    /**
     * 高度 + 地板共同决定墙面种类：
     * 极地冰层随高度切换 深靛 / 靛蓝 / 干冰 / 深层干冰 墙；
     * 其他地形随高度抬升切换为红岩墙、赤铁矿墙，形成山体与低地的层次。
     */
    private Block heightWall(Floor f, float elev) {
        if (f == null || f.isLiquid || f.wall == null || f.wall == Blocks.air) return null;

        // 特殊地形保持自身墙面，不被岩石墙覆盖
        if (f == AntichthonBlocks.crimsonCarpet || f == AntichthonBlocks.olivineSand
                || f == AntichthonBlocks.mirrorMetalFloor || f == AntichthonBlocks.lichen) {
            return f.wall;
        }
        if (f == AntichthonBlocks.deepIndigoIce) return f.wall;
        if (f == AntichthonBlocks.indigoIce) {
            return elev < polarDeepIndigoLine ? AntichthonBlocks.deepIndigoIce.wall : f.wall;
        }
        if (f == AntichthonBlocks.dryIce || f == AntichthonBlocks.deepDryIce) {
            if (elev < polarDeepIndigoLine) return AntichthonBlocks.deepIndigoIce.wall;
            if (elev < polarIndigoLine) return AntichthonBlocks.indigoIce.wall;
            if (elev < polarPeakLine) return AntichthonBlocks.dryIce.wall;
            return AntichthonBlocks.deepDryIce.wall;
        }
        if (f == AntichthonBlocks.paleMoss || f == AntichthonBlocks.deepPaleMoss) {
            return elev > 0.58f ? AntichthonBlocks.redRock.wall : f.wall;
        }

        if (elev > 0.60f) return AntichthonBlocks.hematiteRock.wall;
        if (elev > 0.45f) return AntichthonBlocks.redRock.wall;
        if (elev < 0.14f && f == AntichthonBlocks.redSand) return AntichthonBlocks.darkRedSand.wall;
        return f.wall;
    }

    /** 最终墙体分层：cells / trimDark / inverseFloodFill 会把墙重置成 floor.wall，这里统一按高度重涂。 */
    private void applyHeightWalls(Tiles tiles) {
        int w = tiles.width, h = tiles.height;
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                Tile t = tiles.getn(x, y);
                if (t == null || t.floor() == null) continue;
                Block cur = t.block();
                // 只重涂自然墙，保留绯红墙、遗迹、深板等人工/特殊墙
                if (cur == null || cur != t.floor().wall) continue;
                Vec3 pos = sector.rect.project(x, y);
                Block wall = heightWall(t.floor(), elevation(pos));
                if (wall != null && wall != cur) t.setBlock(wall);
            }
        }
    }

    @Override
    public float getSizeScl() {
        // 与赛普罗一致：区块尺寸 = sector.rect.radius * 3200。
        return 3200f;
    }

    /* ============================================================
     *  原版 Serpulo 结构：房间（Room）系统
     *  墙壁除 genTile 的 Ridged 挖空外，还由以下步骤塑形（逐行照抄）：
     *    cells(4) + distort → 随机房间 erase（挖出开阔地）→ 房间互通
     *    （pathfind 刷出走廊）→ cells(1) + distort → trimDark → median
     *    → inverseFloodFill（消除独立空腔）。
     * ============================================================ */

    /** generate() 阶段确定的出生点（原版在角落环上搜索开阔位置） */
    protected int genSpawnX = -1, genSpawnY = -1;
    /** 敌方房间（原版在出生点对面生成） */
    protected final Seq<int[]> enemyRooms = new Seq<>();

    /** 原版 SerpuloPlanetGenerator 的房间：位置 + 半径 + 连接记录 */
    private class Room{
        final int x, y, radius;
        final ObjectSet<Room> connected = new ObjectSet<>();

        Room(int x, int y, int radius){
            this.x = x;
            this.y = y;
            this.radius = radius;
            connected.add(this);
        }

        void join(int x1, int y1, int x2, int y2){
            float nscl = rand.random(100f, 140f) * 6f;
            int stroke = rand.random(3, 9);
            brush(pathfind(x1, y1, x2, y2, tile -> (tile.solid() ? 50f : 0f) + noise(tile.x, tile.y, 2, 0.4f, 1f / nscl) * 500, Astar.manhattan), stroke);
        }

        void connect(Room to){
            if(!connected.add(to) || to == this) return;

            Vec2 midpoint = Tmp.v1.set(to.x, to.y).add(x, y).scl(0.5f);
            rand.nextFloat();

            //add randomized offset to avoid straight lines
            midpoint.add(Tmp.v2.setToRandomDirection(rand).scl(Tmp.v1.dst(x, y)));
            midpoint.sub(width/2f, height/2f).limit(width / 2f / Mathf.sqrt3).add(width/2f, height/2f);

            int mx = (int)midpoint.x, my = (int)midpoint.y;

            join(x, y, mx, my);
            join(mx, my, to.x, to.y);
        }
    }

    @Override
    protected void generate(){
        try{
            // ===== 原版第一步：细胞自动机平滑墙体 + 噪声扭曲 =====
            cells(4);
            distort(10f, 12f);

            float constraint = 1.3f;
            float radius = width / 2f / Mathf.sqrt3;
            int rooms = rand.random(2, 5);
            Seq<Room> roomseq = new Seq<>();

            for(int i = 0; i < rooms; i++){
                Tmp.v1.trns(rand.random(360f), rand.random(radius / constraint));
                float rx = (width/2f + Tmp.v1.x);
                float ry = (height/2f + Tmp.v1.y);
                float maxrad = radius - Tmp.v1.len();
                float rrad = Math.min(rand.random(9f, maxrad / 2f), 30f);
                roomseq.add(new Room((int)rx, (int)ry, (int)rrad));
            }

            // 出生点：原版在角落环上按角度搜索（检查水量），本星球改为检查墙面密度
            Room spawn = null;
            int enemySpawns = rand.random(1, Math.max((int)(sector.threat * 4), 1));
            int offset = rand.nextInt(360);
            float length = width/2.55f - rand.random(13, 23);
            int angleStep = 5;
            int waterCheckRad = 5;
            enemyRooms.clear();
            for(int i = 0; i < 360; i+= angleStep){
                int angle = offset + i;
                int cx = (int)(width/2 + Angles.trnsx(angle, length));
                int cy = (int)(height/2 + Angles.trnsy(angle, length));

                int solidTiles = 0;

                //check for solid presence（原版检查水，这里检查墙与液体）
                for(int rx = -waterCheckRad; rx <= waterCheckRad; rx++){
                    for(int ry = -waterCheckRad; ry <= waterCheckRad; ry++){
                        Tile tile = tiles.get(cx + rx, cy + ry);
                        if(tile == null || tile.block() != Blocks.air || tile.floor().liquidDrop != null){
                            solidTiles ++;
                        }
                    }
                }

                if(solidTiles <= 4 || (i + angleStep >= 360)){
                    roomseq.add(spawn = new Room(cx, cy, rand.random(8, 15)));

                    for(int j = 0; j < enemySpawns; j++){
                        float enemyOffset = rand.range(60f);
                        Tmp.v1.set(cx - width/2, cy - height/2).rotate(180f + enemyOffset).add(width/2, height/2);
                        Room espawn = new Room((int)Tmp.v1.x, (int)Tmp.v1.y, rand.random(8, 16));
                        roomseq.add(espawn);
                        enemyRooms.add(new int[]{espawn.x, espawn.y});
                    }

                    break;
                }
            }

            if(spawn == null){
                roomseq.add(spawn = new Room(width / 2, height / 2, 12));
            }

            //clear radius around each room
            for(Room room : roomseq){
                erase(room.x, room.y, room.radius);
            }

            //randomly connect rooms together
            int connections = rand.random(Math.max(rooms - 1, 1), rooms + 3);
            for(int i = 0; i < connections; i++){
                roomseq.random(rand).connect(roomseq.random(rand));
            }

            for(Room room : roomseq){
                spawn.connect(room);
            }

            // ===== 原版第二步：再平滑 + 扭曲 =====
            cells(1);
            distort(10f, 6f);

            genSpawnX = spawn.x;
            genSpawnY = spawn.y;
        }catch(Throwable e){
            Log.err("AntichthonGenerator.generate (rooms) failed", e);
            genSpawnX = -1;
        }
    }

    @Override
    public void postGenerate(Tiles tiles) {
        try{
        int w = tiles.width;
        int h = tiles.height;

        /* ===== 出生点：generate() 阶段已按原版结构挖好房间，直接使用 ===== */
        int spawnX = genSpawnX;
        int spawnY = genSpawnY;
        if (spawnX < 2 || spawnY < 2 || spawnX >= w - 2 || spawnY >= h - 2) {
            spawnX = w / 2;
            spawnY = h / 2;
            Log.info("Room spawn invalid, falling back to map center.");
        }

        /* 核心周围开阔：清除核心缓冲带内的墙/装饰，保证落地不嵌墙 */
        try {
            for (int dx = -16; dx <= 16; dx++) {
                for (int dy = -16; dy <= 16; dy++) {
                    int tx = spawnX + dx, ty = spawnY + dy;
                    if (tx < 1 || ty < 1 || tx >= w - 1 || ty >= h - 1) continue;
                    Tile t = tiles.getn(tx, ty);
                    if (t == null || t.floor() == null || t.floor().isLiquid) continue;
                    if (t.block() != Blocks.air) t.setBlock(Blocks.air);
                    // 确保核心不会生成在真菌上面：清掉出生点范围内的绯红菌地毯
                    if (t.floor() == AntichthonBlocks.crimsonCarpet) {
                        t.setFloorNet(AntichthonBlocks.redSand);
                    }
                }
            }
        } catch (Exception ignored) {}

        /* ===== 矿物：原版 pass 结构；必要矿全部无条件参与生成 ===== */
        Seq<Block> ores = Seq.with(
                Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium,
                AntichthonBlocks.oreBauxite, AntichthonBlocks.oreLimonite, AntichthonBlocks.oreNickel,
                AntichthonBlocks.oreTungsten, AntichthonBlocks.oreMolybdenum, AntichthonBlocks.oreUranium
        );
        float poles = Math.abs(sector.tile.v.y);
        FloatSeq frequencies = new FloatSeq();
        for(int i = 0; i < ores.size; i++){
            frequencies.add(rand.random(-0.1f, 0.01f) - i * 0.01f + poles * 0.04f);
        }

        pass((x, y) -> {
            if(!floor.asFloor().hasSurface()) return;

            int offsetX = x - 4, offsetY = y + 23;
            for(int i = ores.size - 1; i >= 0; i--){
                Block entry = ores.get(i);
                float freq = frequencies.get(i);
                if(Math.abs(0.5f - noise(offsetX, offsetY + i*999, 2, 0.7, (40 + i * 2))) > 0.22f + i*0.01 &&
                        Math.abs(0.5f - noise(offsetX, offsetY - i*999, 1, 1, (30 + i * 4))) > 0.37f + freq){
                    ore = entry;
                    break;
                }
            }
        });

        /* ===== 原版收尾结构：边缘墙 trimDark → 平滑 median → 黑暗度墙 → 消除空腔 → 科技废墟 ===== */
        trimDark();
        median(2);
        applyDarknessWalls(tiles, spawnX, spawnY);
        // 只保留与主空腔（出生点所在区域）连通的空地，其余空腔全部填为墙壁
        inverseFloodFill(tiles.getn(spawnX, spawnY));
        // 高度分层：按地形高度把自然墙重涂成对应的冰墙 / 岩墙 / 赤铁墙
        applyHeightWalls(tiles);
        tech();

        /* ===== 装饰散布：蘑菇簇 / 石头 / 巨型蘑菇 ===== */
        try {
            for (int x = 0; x < w; x++) {
                for (int y = 0; y < h; y++) {
                    Tile t = tiles.getn(x, y);
                    if (t == null || t.block() != Blocks.air) continue;
                    Floor f = t.floor();
                    if (f == null || f.liquidDrop != null) continue;
                    if (Mathf.within(x, y, spawnX, spawnY, 10)) continue;

                    float n = noise(x, y, 3, 0.62f, 28f, 1f);
                    boolean crimson = f == AntichthonBlocks.crimsonCarpet;

                    if (crimson) {
                        if (n > 0.993f) t.setBlock(AntichthonBlocks.giantMushroom);
                        else if (n > 0.966f) t.setBlock(AntichthonBlocks.giantMushroomStump);
                        else if (n > 0.935f) t.setBlock(AntichthonBlocks.crimsonMushroomCluster);
                    } else if (f == AntichthonBlocks.redRock || f == AntichthonBlocks.hematiteRock
                            || f == AntichthonBlocks.rustyGravel) {
                        if (n > 0.945f) t.setBlock(AntichthonBlocks.crimsonRock);
                        else if (n > 0.915f) t.setBlock(AntichthonBlocks.paleRock);
                    }
                }
            }
        } catch (Exception ignored) {}

        /* ===== 保证必要资源：每个区块每种矿都有裸露的存量 ===== */
        try {
            ensureOres(tiles, ores, spawnX, spawnY);
        } catch (Exception ignored) {}

        /* ===== 移除非法矿覆盖（原版同款检查） ===== */
        for(Tile tile : tiles){
            if(tile.overlay().needsSurface && !tile.floor().hasSurface()){
                tile.setOverlay(Blocks.air);
            }
        }

        Schematics.placeLaunchLoadout(spawnX, spawnY);

        /* ===== 敌方出生点：原版结构（敌方房间中心放 spawn 覆盖）+ 波次 ===== */
        try {
            Seq<Tile> enemySpawns = new Seq<>();
            for(int[] r : enemyRooms){
                Tile t = findOpenNear(tiles, r[0], r[1], 8);
                if(t != null){
                    t.setOverlay(Blocks.spawn);
                    enemySpawns.add(t);
                }
            }

            int buildable = countBuildable(tiles);
            float richness = oreRichness(tiles, buildable);
            if(enemySpawns.isEmpty()){
                enemySpawns = placeEnemySpawns(tiles, spawnX, spawnY, buildable);
            }
            setupWaves(buildable, richness, w, h);

            // 原版 BaseGenerator：在敌人出生点周围建造真正的哨站
            //（敌军核心、护墙、炮塔），让波次从有实际存在的据点涌出。
            if(enemySpawns.size > 0
                    && state.rules.sector != null && !state.isEditor()){
                basegen.generate(tiles, enemySpawns, tiles.getn(spawnX, spawnY),
                        state.rules.waveTeam, state.rules.sector, state.rules.sector.threat);
                basegen.postGenerate();
            }

            // 白队遗迹（硅基前体文明）：远离玩家出生点与敌军哨站的静默据点，剧情触发点
            placePrecursorRuins(tiles, spawnX, spawnY, enemySpawns);
        } catch (Exception ignored) {}

        try {
            placeBlueprints(tiles, 5 + rand.nextInt(4), spawnX, spawnY);
        } catch (Exception ignored) {}

        }catch(Throwable e){
            Log.err("AntichthonGenerator.postGenerate failed", e);
        }
    }

    /* ================= 资源保障与寻位辅助 ================= */

    /**
     * 必要资源保障：逐一清点每种矿的裸露存量（overlay 且无墙遮盖），
     * 少于 minTiles 的矿在开阔地补放裸露矿簇，确保每个区块都齐备。
     */
    private void ensureOres(Tiles tiles, Seq<Block> ores, int spawnX, int spawnY){
        int w = tiles.width, h = tiles.height;
        for(Block need : ores){
            if(need == null) continue;

            int count = 0;
            for(Tile t : tiles){
                if(t.overlay() == need && t.block() == Blocks.air) count++;
            }
            if(count >= 10) continue;

            int want = Math.min(16, 14 - count);
            int placed = 0, attempts = 0;
            while(placed < want && attempts < 1200){
                attempts++;
                int x = 6 + rand.nextInt(Math.max(1, w - 12));
                int y = 6 + rand.nextInt(Math.max(1, h - 12));
                Tile t = tiles.getn(x, y);
                if(t == null || t.build != null || t.block() != Blocks.air) continue;
                if(t.overlay() != Blocks.air) continue;
                if(!t.floor().hasSurface() || t.floor().isLiquid) continue;
                if(Mathf.within(x, y, spawnX, spawnY, 12f)) continue;
                t.setOverlay(need);
                placed++;
            }
        }
    }

    /** 在 (cx, cy) 附近找一片开阔地（无墙、非液体的表面格），找不到返回 null。 */
    private Tile findOpenNear(Tiles tiles, int cx, int cy, int rad){
        int w = tiles.width, h = tiles.height;
        cx = Mathf.clamp(cx, 0, w - 1);
        cy = Mathf.clamp(cy, 0, h - 1);
        for(int r = 0; r <= rad; r++){
            for(int dx = -r; dx <= r; dx++){
                for(int dy = -r; dy <= r; dy++){
                    if(Math.max(Math.abs(dx), Math.abs(dy)) != r) continue;
                    int x = cx + dx, y = cy + dy;
                    if(x < 1 || y < 1 || x >= w - 1 || y >= h - 1) continue;
                    Tile t = tiles.getn(x, y);
                    if(t != null && t.block() == Blocks.air && t.build == null
                            && t.floor() != null && t.floor().hasSurface() && !t.floor().isLiquid){
                        return t;
                    }
                }
            }
        }
        return null;
    }

    /* ================= 辅助方法 ================= */

    private boolean isPassable(Tile t){
        return t != null && t.block() == Blocks.air && t.floor() != null;
    }

    private int countBuildable(Tiles tiles){
        int n = 0;
        for(int y = 0; y < tiles.height; y++){
            for(int x = 0; x < tiles.width; x++){
                Tile t = tiles.getn(x, y);
                if(t != null && t.block() == Blocks.air && t.floor() != null
                        && t.floor().hasSurface() && !t.floor().isLiquid){
                    n++;
                }
            }
        }
        return n;
    }

    private float oreRichness(Tiles tiles, int buildable){
        if(buildable <= 0) return 0f;
        int oreTiles = 0;
        for(int y = 0; y < tiles.height; y++){
            for(int x = 0; x < tiles.width; x++){
                Tile t = tiles.getn(x, y);
                if(t == null) continue;
                Block o = t.overlay();
                if(o == AntichthonBlocks.oreBauxite || o == AntichthonBlocks.oreNickel
                        || o == AntichthonBlocks.oreTungsten || o == AntichthonBlocks.oreMolybdenum
                        || o == AntichthonBlocks.oreUranium || o == Blocks.oreCopper
                        || o == Blocks.oreLead || o == Blocks.oreCoal
                        || o == Blocks.oreTitanium || o == Blocks.oreThorium){
                    oreTiles++;
                }
            }
        }
        return Mathf.clamp(oreTiles / (float)buildable / 0.12f);
    }

    /** 在远离出生点、且不在水里/墙里的空地上放置敌方出生点。 */
    /** 原版敌人基地生成器：为核心与出生点建造护墙、炮塔与敌军核心。 */
    public final mindustry.maps.generators.BaseGenerator basegen = new mindustry.maps.generators.BaseGenerator();

    private Seq<Tile> placeEnemySpawns(Tiles tiles, int spawnX, int spawnY, int buildable){
        int w = tiles.width, h = tiles.height;
        int count = 2 + Mathf.clamp((int)(buildable / 30000f), 0, 3);
        int minDist = (int)(Math.min(w, h) * 0.3f);

        Seq<Tile> spawns = new Seq<>();
        int placed = 0;
        int attempts = 0;
        while(placed < count && attempts < 3000){
            attempts++;

            int x, y;
            if(rand.nextBoolean()){
                x = spawnX < w / 2 ? w / 2 + rand.nextInt(Math.max(1, w / 2 - 20)) : rand.nextInt(Math.max(1, w / 2 - 20));
                y = 20 + rand.nextInt(Math.max(1, h - 40));
            }else{
                x = 20 + rand.nextInt(Math.max(1, w - 40));
                y = spawnY < h / 2 ? h / 2 + rand.nextInt(Math.max(1, h / 2 - 20)) : rand.nextInt(Math.max(1, h / 2 - 20));
            }

            if(x < 10 || y < 10 || x >= w - 10 || y >= h - 10) continue;
            if(Mathf.within(x, y, spawnX, spawnY, minDist)) continue;

            Tile t = tiles.getn(x, y);
            if(!isPassable(t) || t.floor().isLiquid) continue;

            boolean clear = true;
            for(int dx = -6; dx <= 6 && clear; dx++){
                for(int dy = -6; dy <= 6; dy++){
                    int nx = x + dx, ny = y + dy;
                    if(nx < 0 || ny < 0 || nx >= w || ny >= h){ clear = false; break; }
                    Tile o = tiles.getn(nx, ny);
                    if(!isPassable(o) || o.floor().isLiquid){ clear = false; break; }
                }
            }
            if(!clear) continue;

            t.setOverlay(Blocks.spawn);
            spawns.add(t);
            placed++;
        }

        return spawns;
    }

    /* ================= 白队遗迹（硅基前体文明，剧情触发点） ================= */

    /**
     * 放置 2 处白队遗迹：arkCore 前体核心 + prismWall 墙环 + 沉默的 glintTurret。
     * 核心里封存前体物资（carbon-steel / armor-plate / optical-lens），摧毁后掉落。
     */
    private void placePrecursorRuins(Tiles tiles, int spawnX, int spawnY, Seq<Tile> enemySpawns){
        int w = tiles.width, h = tiles.height;
        Team white = PrecursorTeam.get();
        if(white == null) return;

        int placed = 0;
        int attempts = 0;
        while(placed < 2 && attempts < 4000){
            attempts++;
            int x = 30 + rand.nextInt(Math.max(1, w - 60));
            int y = 30 + rand.nextInt(Math.max(1, h - 60));

            // 距玩家出生点 ≥ 70：先遣队不会一落地就撞见遗迹
            if(Mathf.within(x, y, spawnX, spawnY, 70f)) continue;

            // 距敌军出生点 ≥ 60：遗迹与敌军哨站互不重叠
            boolean tooClose = false;
            for(Tile s : enemySpawns){
                if(s != null && Mathf.within(x, y, s.x, s.y, 60f)){ tooClose = true; break; }
            }
            if(tooClose) continue;

            // 中心 5 半径净空：陆地、无墙、无液体
            boolean clear = true;
            for(int dx = -5; dx <= 5 && clear; dx++){
                for(int dy = -5; dy <= 5; dy++){
                    int nx = x + dx, ny = y + dy;
                    if(nx < 3 || ny < 3 || nx >= w - 3 || ny >= h - 3){ clear = false; break; }
                    Tile t = tiles.getn(nx, ny);
                    if(t == null || !isPassable(t) || t.floor().isLiquid){ clear = false; break; }
                }
            }
            if(!clear) continue;

            buildRuinsSite(tiles, x, y, white);
            placed++;
        }

        Log.info("[MirrorWorld] precursor ruins placed: " + placed);
    }

    /** 单处遗迹：墙环（随机缺口）+ 3x3 前体核心（封存物资）+ 四角沉默炮塔。 */
    private void buildRuinsSite(Tiles tiles, int cx, int cy, Team white){
        // 墙环：切比雪夫半径 4
        try{
            for(int dx = -4; dx <= 4; dx++){
                for(int dy = -4; dy <= 4; dy++){
                    int r = Math.max(Math.abs(dx), Math.abs(dy));
                    if(r != 4) continue;
                    Tile t = tiles.getn(cx + dx, cy + dy);
                    if(t == null || t.floor() == null || t.floor().isLiquid) continue;
                    if(t.block() == Blocks.air && rand.nextBoolean()){
                        t.setBlock(MrBlocks.prismWall, white, 0);
                    }
                }
            }
        }catch(Throwable t2){
            Log.err("[MirrorWorld] ruin wall ring failed", t2);
        }

        // 前体核心（3x3）+ 封存物资
        try{
            Tile core = tiles.getn(cx, cy);
            if(core != null && core.block() == Blocks.air){
                core.setBlock(MrBlocks.arkCore, white, 0);
                if(core.build != null){
                    core.build.items.add(MrItems.carbonSteel, 700);
                    core.build.items.add(MrItems.armorPlate, 400);
                    core.build.items.add(MrItems.opticalLens, 250);
                }
            }
        }catch(Throwable t2){
            Log.err("[MirrorWorld] ruin core failed", t2);
        }

        // 四角沉默炮塔：无弹药、无电力，只为遗迹气氛
        try{
            int[][] corners = {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}};
            for(int[] c : corners){
                Tile t = tiles.getn(cx + c[0], cy + c[1]);
                if(t != null && t.block() == Blocks.air && t.floor() != null && !t.floor().isLiquid){
                    t.setBlock(MrBlocks.glintTurret, white, 0);
                }
            }
        }catch(Throwable t2){
            Log.err("[MirrorWorld] ruin turrets failed", t2);
        }
    }

    /** 波次限制在 20~40，并按可建造面积与资源丰富度缩放规模/强度。 */
    private void setupWaves(int buildable, float richness, int w, int h){
        float areaScore = Mathf.clamp(buildable / (float)(w * h));
        float richScore = Mathf.clamp(richness);
        float combined = areaScore * 0.6f + richScore * 0.4f;

        int winWave = 20 + Mathf.clamp((int)(20f * combined), 0, 20);
        state.rules.waves = true;
        state.rules.winWave = winWave;
        state.rules.waveSpacing = Mathf.lerp(60f * 60f * 2.5f, 60f * 60f * 1.2f, combined);

        float difficulty = Mathf.clamp(3f + combined * 9f, 3f, 12f);
        state.rules.spawns = Waves.generate(difficulty, new Rand(sector.id),
                state.rules.attackMode,
                state.rules.attackMode && spawner.countGroundSpawns() == 0,
                false);
    }

    /** 噪声：照抄原版 SerpuloPlanetGenerator（sector.rect 投影到星球表面 + 逐区块 seed）。 */
    @Override
    protected float noise(float x, float y, double octaves, double falloff, double scl, double mag) {
        try {
            Vec3 v = sector.rect.project(x, y).scl(5f);
            return Simplex.noise3d(seed, octaves, falloff, 1f / scl, v.x, v.y, v.z) * (float) mag;
        } catch (Exception e) {
            return 0f;
        }
    }

    /** 黑暗度生成：多层噪声叠加的暗区。 */
    private float darkness(float x, float y) {
        float base = Math.abs(noise(x, y, 4, 0.55f, 16f, 1f));
        float detail = Math.abs(noise(x, y, 2, 0.6f, 34f, 1f));
        float patch = Math.abs(noise(x, y, 3, 0.5f, 8f, 1f));
        return base * 0.55f + detail * 0.35f + patch * 0.25f;
    }

    /**
     * 按黑暗度生成墙壁：
     *   只在紧邻现有墙体的空地中，挑选最暗的一小部分（约 10%）覆盖绯红墙系，
     *   避免把主空腔堵死或让整张图变成墙体。随后由 inverseFloodFill 消除独立空腔。
     */
    private void applyDarknessWalls(Tiles tiles, int spawnX, int spawnY) {
        int w = tiles.width, h = tiles.height;
        Seq<Tile> candidates = new Seq<>();
        FloatSeq vals = new FloatSeq();

        for (int x = 2; x < w - 2; x++) {
            for (int y = 2; y < h - 2; y++) {
                Tile t = tiles.getn(x, y);
                if (t == null || t.block() != Blocks.air) continue;
                Floor f = t.floor();
                if (f == null || f.isLiquid || f.liquidDrop != null) continue;
                // 出生点周围保持开阔，避免堵住核心与初始通路
                if (Mathf.within(x, y, spawnX, spawnY, 14f)) continue;
                if (!hasSolidNeighbor(tiles, x, y, w, h)) continue;
                candidates.add(t);
                vals.add(darkness(x, y));
            }
        }

        if (vals.size < 50) return;
        vals.sort();
        // 动态阈值：取最暗的约 10%，不依赖噪声绝对数值范围
        float cutoff = vals.get((int) (vals.size * 0.90f));
        int maxCount = Math.max(8, (int) (candidates.size * 0.10f));
        int placed = 0;

        for (int i = 0; i < candidates.size && placed < maxCount; i++) {
            Tile t = candidates.get(i);
            if (t == null || t.block() != Blocks.air) continue;
            if (darkness(t.x, t.y) < cutoff) continue;

            Vec3 pos = sector.rect.project(t.x, t.y);
            Block wall = AntichthonBlocks.pickWall(pos, seed);
            t.setBlock(wall != null ? wall : AntichthonBlocks.crimsonCarpetWall);
            placed++;
        }
    }

    private boolean hasSolidNeighbor(Tiles tiles, int x, int y, int w, int h) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx == 0 && dy == 0) continue;
                int nx = x + dx, ny = y + dy;
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                Tile n = tiles.getn(nx, ny);
                if (n != null && n.solid()) return true;
            }
        }
        return false;
    }

    private void placeBlueprints(Tiles tiles, int count, int spawnX, int spawnY) {
        if (bp1 == null) return;
        int placed = 0;
        int attempts = 0;

        while (placed < count && attempts < 1000) {
            attempts++;
            int cx = 20 + rand.nextInt(tiles.width - 40);
            int cy = 20 + rand.nextInt(tiles.height - 40);

            if (Mathf.within(cx, cy, spawnX, spawnY, 30)) continue;

            float r = rand.nextFloat();
            Schematic bp = bp1;
            if (r > 0.6f && r <= 0.85f) bp = bp2;
            else if (r > 0.85f) bp = bp3;

            int bw = bp.width;
            int bh = bp.height;

            int startX = cx - bw / 2;
            int startY = cy - bh / 2;

            if (startX < 5 || startY < 5 || startX + bw >= tiles.width - 5 || startY + bh >= tiles.height - 5) continue;

            boolean canPlace = true;
            for (int i = 0; i < bw; i++) {
                for (int j = 0; j < bh; j++) {
                    Tile t = tiles.getn(startX + i, startY + j);
                    if (t.block() != Blocks.air || (t.floor() instanceof Floor && ((Floor) t.floor()).liquidDrop != null)) {
                        canPlace = false;
                        break;
                    }
                }
                if (!canPlace) break;
            }

            if (canPlace) {
                for (Stile stile : bp.tiles) {
                    int tx = startX + stile.x;
                    int ty = startY + stile.y;
                    Tile t = tiles.getn(tx, ty);

                    if (t != null) {
                        if (stile.block != null && stile.block != Blocks.air) {
                            t.setBlock(stile.block, Team.derelict, stile.rotation);
                            if (t.build != null) {
                                t.build.rotation = stile.rotation;
                                t.build.health = t.build.maxHealth * rand.random(0.2f, 1f);
                            }
                        }
                    }
                }
                placed++;
            }
        }
    }

    /* ================= 发射规则：必须建造核心发射器 ================= */

    private final IntSet launchReach = new IntSet();
    private Planet launchCachePlanet;
    private float launchCacheTime = -10000f;

    /**
     * 星图里哪些区块可以被“发射过去”。
     * 原版只允许与已占领区块相邻的区块，这里额外允许被发射器射程覆盖的区块。
     */
    @Override
    public boolean allowLanding(Sector sector){
        if(super.allowLanding(sector)) return true;
        if(!sector.planet.allowLaunchToNumbered) return false;

        if(launchCachePlanet != sector.planet || Time.time - launchCacheTime > 30f){
            rebuildLaunchReach(sector.planet);
        }
        return launchReach.contains(sector.id);
    }

    private void rebuildLaunchReach(Planet p){
        launchCachePlanet = p;
        launchCacheTime = Time.time;
        launchReach.clear();
        if(p == null) return;

        for(Sector src : p.sectors){
            if(!src.hasBase()) continue;

            CoreLauncher launcher = CoreLaunchers.byLevel(CoreLaunchers.level(src));
            if(launcher == null) continue;

            Block core = CoreLaunchers.bestCore(src);
            if(core != null && core.size > launcher.maxCoreSize) continue;

            if(launcher.sectorRange <= 0){
                for(Sector dest : p.sectors){
                    if(dest != src) launchReach.add(dest.id);
                }
                continue;
            }

            ObjectSet<Sector> seen = new ObjectSet<>();
            Seq<Sector> frontier = new Seq<>();
            seen.add(src);
            frontier.add(src);

            for(int depth = 1; depth <= launcher.sectorRange; depth++){
                Seq<Sector> next = new Seq<>();
                for(Sector s : frontier){
                    for(Sector n : s.near()){
                        if(n == null || seen.contains(n)) continue;
                        seen.add(n);
                        next.add(n);
                        launchReach.add(n.id);
                    }
                }
                if(next.isEmpty()) break;
                frontier = next;
            }
        }
    }

    /** 发射来源：优先当前正在玩的区块，其次找射程内最近的、装有发射器的区块。 */
    @Override
    public Sector findLaunchCandidate(Sector destination, @Nullable Sector selected){
        if(selected != null && selected.planet == destination.planet && CoreLaunchers.canLaunch(selected, destination)){
            return selected;
        }

        Sector best = null;
        float bestDist = Float.MAX_VALUE;

        for(Sector s : destination.planet.sectors){
            if(s == destination || !s.hasBase()) continue;
            if(!CoreLaunchers.canLaunch(s, destination)) continue;

            float dist = s.tile.v.dst2(destination.tile.v);
            if(best == null || dist < bestDist){
                best = s;
                bestDist = dist;
            }
        }
        return best;
    }
}