package MirrorWorld.content;

import arc.graphics.Color;
import arc.math.Mathf;
import arc.math.Rand;
import arc.math.geom.Vec3;
import arc.struct.IntSeq;
import arc.struct.IntSet;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import arc.util.Log;
import arc.util.Nullable;
import arc.util.Time;
import arc.util.noise.Ridged;
import arc.util.noise.Simplex;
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

    /* ================= 新增：外观调参区（想改观感只动这里） ================= */

    /** 墙壁生成 A：黑暗度阈值（针对 darkness() 噪声输出 0~1.4 的标度）。调高墙更少更成块 */
    public static final float darkWallThreshold = 0.58f;

    /** 墙壁生成 B：峰脊菌脉。threshold 越大墙脉越细越少（0.88~0.93 比较好看） */
    public static final float veinScale = 52f;
    public static final float veinThreshold = 0.905f;

    /** 墙壁生成 C：团块菌室。阈值 0.78~0.84 */
    public static final float blobScale = 34f;
    public static final float blobThreshold = 0.8f;

    /** 出生点留白半径，避免落地就被墙围死 */
    public static final int spawnClearRadius = 22;

    /** 绯红白杆菌生物群系：覆盖率与边缘过渡 */
    public static final float crimsonScale = 1.9f;
    public static final float crimsonThreshold = 0.52f;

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
        float h = rawHeight(pos);
        return Math.max(h, 2.0f / marsArr[0].length);
    }

    @Override
    public void getColor(Vec3 pos, Color out) {
        try {
            Block block = getBlock(pos, true);
            if (block != null) {
                out.set(block.mapColor);
                if (block instanceof Floor && ((Floor) block).liquidDrop != null) {
                    out.mul(0.7f);
                    out.a = 1.0f;
                } else {
                    float a = 1.0f - block.albedo;
                    out.a = Float.isNaN(a) ? 1.0f : a;
                }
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
            tile.block = Blocks.air;

            /* ===== 墙壁生成：照搬原版 SerpuloPlanetGenerator =====
               tile.block = tile.floor.wall 全铺；
               Ridged 噪声 > 0.31 挖空成 air（原版同款参数 2 octaves / 22 scale）。 */
            if (f.liquidDrop == null && f.wall != null && f.wall != Blocks.air) {
                tile.block = f.wall;
                if (Ridged.noise3d(SEED + 1, pos.x, pos.y, pos.z, 2, 22) > 0.31f) {
                    tile.block = Blocks.air;
                }
            }
        }catch(Throwable e){
            tile.floor = Blocks.stone.asFloor();
            tile.block = Blocks.air;
        }
    }

    public Block getBlock(Vec3 pos, boolean visualOnly) {
        try {
            float height = rawHeight(pos);
            float px = pos.x * scl;
            float py = pos.y * scl;
            float pz = pos.z * scl;

            float latNoise1 = Simplex.noise3d(SEED + 333, 3, 0.5f, 4.0f, pos.x, pos.y, pos.z);
            float latNoise2 = Simplex.noise3d(SEED + 444, 2, 0.5f, 12.0f, pos.x, pos.y, pos.z);

            float yRot = pos.y * TILT_COS + pos.z * TILT_SIN;
            float absLat = Math.abs(yRot + latNoise1 * 0.08f + latNoise2 * 0.03f);

            if (absLat > 0.72f) {
                return absLat > 0.85f ? AntichthonBlocks.deepDryIce : AntichthonBlocks.dryIce;
            }

            float rad = scl;
            float temp = Mathf.clamp(Math.abs(yRot * 2f) / rad);
            float tnoise = Simplex.noise3d(SEED, 7, 0.56f, 1f / 3f, px, py + 999f - 0.1f, pz);
            temp = temp + (tnoise - temp) * 0.5f;

            height *= 1.2f;
            height = Mathf.clamp(height);

            int ti = Mathf.clamp((int) (temp * marsArr.length), 0, marsArr.length - 1);
            int hi = Mathf.clamp((int) (height * marsArr[0].length), 0, marsArr[0].length - 1);
            Block res = marsArr[ti][hi];

            if (res == null) return Blocks.stone;

            if (absLat < 0.45f) {
                if (res == AntichthonBlocks.dryIce || res == AntichthonBlocks.deepDryIce) res = AntichthonBlocks.redSand;
                if (res == AntichthonBlocks.paleMoss || res == AntichthonBlocks.deepPaleMoss) res = AntichthonBlocks.rustyGravel;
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

            // ===== 绯红白杆菌生物群系（新增） =====
            // 独立噪声场，边界再叠一层高频噪声做“蔓延”过渡，避免色块硬切
            if (res != AntichthonBlocks.co2Deep && res != AntichthonBlocks.co2Shallow) {
                float crimsonField = Simplex.noise3d(SEED + 9101, 4, 0.55f, 1f / crimsonScale, px, py + 1300f, pz);
                float crimsonEdge = Simplex.noise3d(SEED + 9102, 3, 0.6f, 1f / 0.45f, px, py + 1700f, pz) * 0.055f;

                if (crimsonField > crimsonThreshold + crimsonEdge && absLat > 0.16f) {
                    float whiteField = Simplex.noise3d(SEED + 9103, 3, 0.5f, 1f / 0.9f, px, py + 2100f, pz);
                    res = whiteField > 0.5f ? AntichthonBlocks.whiteStalkCarpet : AntichthonBlocks.crimsonCarpet;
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

            // ===== 镜面金属地板：只在极地低地生成（任务 9） =====
            if (!visualOnly && absLat > 0.55f && absLat < 0.72f && height < 0.34f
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

    @Override
    public float getSizeScl() {
        // 与赛普罗一致：区块尺寸 = sector.rect.radius * 3200。
        return 3200f;
    }

    @Override
    public void postGenerate(Tiles tiles) {
        try{
        int w = tiles.width;
        int h = tiles.height;
        int cx = w / 2;
        int cy = h / 2;

        int spawnX = cx;
        int spawnY = cy;
        boolean safeFound = false;

        for (int attempt = 0; attempt < 1000; attempt++) {
            int testX = 30 + rand.nextInt(w - 60);
            int testY = 30 + rand.nextInt(h - 60);

            boolean isSafe = true;
            for (int dx = -8; dx <= 8; dx++) {
                for (int dy = -8; dy <= 8; dy++) {
                    int tx = testX + dx;
                    int ty = testY + dy;
                    if (tx < 0 || ty < 0 || tx >= w || ty >= h) continue;
                    Tile t = tiles.getn(tx, ty);
                    if (t.block() != Blocks.air || (t.floor() instanceof Floor && ((Floor) t.floor()).liquidDrop != null)) {
                        isSafe = false;
                        break;
                    }
                }
                if (!isSafe) break;
            }

            if (isSafe) {
                spawnX = testX;
                spawnY = testY;
                safeFound = true;
                break;
            }
        }

        if (!safeFound) Log.info("Could not find a safe spawn location, using map center.");

        /* 出生点净空：清除 loadout 区域及缓冲带内的墙/装饰，保证核心不嵌在墙里 */
        try {
            for (int dx = -16; dx <= 16; dx++) {
                for (int dy = -16; dy <= 16; dy++) {
                    int tx = spawnX + dx, ty = spawnY + dy;
                    if (tx < 1 || ty < 1 || tx >= w - 1 || ty >= h - 1) continue;
                    Tile t = tiles.getn(tx, ty);
                    if (t == null || t.floor() == null || t.floor().isLiquid) continue;
                    if (t.block() != Blocks.air) t.setBlock(Blocks.air);
                }
            }
        } catch (Exception ignored) {}

        Schematics.placeLaunchLoadout(spawnX, spawnY);

        Block[] ores = new Block[]{Blocks.oreCopper, Blocks.oreLead};
        if (Simplex.noise3d(SEED, 2, 0.5f, 1f, 0f, 0f, 0f) * 0.5f > 0.25f * 1.3f) {
            ores = append(ores, Blocks.oreCoal);
        }
        if (Simplex.noise3d(SEED, 2, 0.5f, 1f, 1f, 0f, 0f) * 0.5f > 0.5f * 1.3f) {
            ores = append(ores, Blocks.oreTitanium);
        }
        if (Simplex.noise3d(SEED, 2, 0.5f, 1f, 2f, 0f, 0f) * 0.5f > 0.7f * 1.3f) {
            ores = append(ores, Blocks.oreThorium);
        }

        // ===== 镜潮矿物：接入生成器后才能在自然地图上刷出 =====
        ores = append(ores, AntichthonBlocks.oreMirrorShard);
        ores = append(ores, AntichthonBlocks.oreRust);
        ores = append(ores, AntichthonBlocks.orePrismCrystal);
        ores = append(ores, AntichthonBlocks.oreLumenCrystal);
        ores = append(ores, AntichthonBlocks.oreVoid);
        ores = append(ores, AntichthonBlocks.oreAbyss);

        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                Tile tile = tiles.getn(i, j);
                if (!tile.floor().hasSurface()) continue;
                if (tile.block() != Blocks.air) continue;

                // 提速预筛：一次廉价噪声先跳过大部分无矿区，矿层 noise 调用大幅减少
                if (noise(i, j, 1, 0.9f, 55f, 1f) < 0.30f) continue;

                int offsetX = i - 4;
                int offsetY = j + 23;
                for (int oi = ores.length - 1; oi >= 0; oi--) {
                    Block entry = ores[oi];
                    float freq = -0.1f - oi * 0.01f;
                    if (Math.abs(0.5f - noise(offsetX, offsetY + oi * 999, 2, 0.7f, 40 + oi * 2f, 1f)) > 0.32f + oi * 0.01f &&
                            Math.abs(0.5f - noise(offsetX, offsetY - oi * 999, 1, 1f, 30 + oi * 4f, 1f)) > 0.48f + freq) {
                        tile.setOverlay(entry);
                        break;
                    }
                }
            }
        }

        /* ===== 墙壁生成：已照搬原版（genTile 阶段 floor.wall + Ridged 挖空），此处不再重复 ===== */

        /* ===== 任务 10：边界封闭 + 空腔填充 ===== */
        try {
            encloseBoundary(tiles);
            fillIsolatedCavities(tiles, spawnX, spawnY);
        } catch (Exception ignored) {}

        /* ===== 装饰散布：蘑菇簇 / 石头 / 巨型蘑菇（新增） ===== */
        try {
            for (int x = 0; x < w; x++) {
                for (int y = 0; y < h; y++) {
                    Tile t = tiles.getn(x, y);
                    if (t == null || t.block() != Blocks.air) continue;
                    Floor f = t.floor();
                    if (f == null || f.liquidDrop != null) continue;
                    if (Mathf.within(x, y, spawnX, spawnY, 10)) continue;

                    float n = noise(x, y, 3, 0.62f, 28f, 1f);
                    boolean crimson = f == AntichthonBlocks.crimsonCarpet || f == AntichthonBlocks.whiteStalkCarpet;

                    if (crimson) {
                        if (n > 0.993f) t.setBlock(AntichthonBlocks.giantMushroom);
                        else if (n > 0.966f) t.setBlock(AntichthonBlocks.giantMushroomStump);
                        else if (n > 0.935f) t.setBlock(AntichthonBlocks.crimsonMushroomCluster);
                        else if (n > 0.905f) t.setBlock(AntichthonBlocks.whiteStalkCluster);
                    } else if (f == AntichthonBlocks.redRock || f == AntichthonBlocks.hematiteRock
                            || f == AntichthonBlocks.rustyGravel) {
                        if (n > 0.945f) t.setBlock(AntichthonBlocks.crimsonRock);
                        else if (n > 0.915f) t.setBlock(AntichthonBlocks.paleRock);
                    }
                }
            }
        } catch (Exception ignored) {}

        /* ===== 任务 10：敌方出生点 + 波次强度 ===== */
        try {
            int buildable = countBuildable(tiles);
            float richness = oreRichness(tiles, buildable);
            Seq<Tile> enemySpawns = placeEnemySpawns(tiles, spawnX, spawnY, buildable);
            setupWaves(buildable, richness, w, h);

            // 原版 BaseGenerator：在敌人出生点周围建造真正的哨站
            //（敌军核心、护墙、炮塔），让波次从有实际存在的据点涌出。
            if(enemySpawns != null && enemySpawns.size > 0
                    && state.rules.sector != null && !state.isEditor()){
                basegen.generate(tiles, enemySpawns, tiles.getn(spawnX, spawnY),
                        state.rules.waveTeam, state.rules.sector, state.rules.sector.threat);
                basegen.postGenerate();
            }

            // 白队遗迹（硅基前体文明）：远离玩家出生点与敌军哨站的静默据点，剧情触发点
            placePrecursorRuins(tiles, spawnX, spawnY, enemySpawns == null ? new Seq<>() : enemySpawns);
        } catch (Exception ignored) {}

        try {
            placeBlueprints(tiles, 5 + rand.nextInt(4), spawnX, spawnY);
        } catch (Exception ignored) {}

        }catch(Throwable e){
            Log.err("AntichthonGenerator.postGenerate failed", e);
        }
    }

    /* ================= 任务 10 辅助方法 ================= */

    private boolean isPassable(Tile t){
        return t != null && t.block() == Blocks.air && t.floor() != null;
    }

    /** 用墙体封住地图最外圈，保证扇区边界完整闭合。 */
    private void encloseBoundary(Tiles tiles){
        int w = tiles.width, h = tiles.height;
        for(int x = 0; x < w; x++){
            sealBoundary(tiles.getn(x, 0));
            sealBoundary(tiles.getn(x, h - 1));
        }
        for(int y = 0; y < h; y++){
            sealBoundary(tiles.getn(0, y));
            sealBoundary(tiles.getn(w - 1, y));
        }
    }

    private void sealBoundary(Tile t){
        if(t == null || t.floor() == null || t.floor().isLiquid) return;
        if(t.block() == Blocks.air){
            Block wall = t.floor().wall;
            t.setBlock(wall != null && wall != Blocks.air ? wall : Blocks.stoneWall);
        }
    }

    /**
     * 从出生点泛洪，标记与主腔体连通的可通行区域；
     * 其余未连通的空地（非液体）用墙填死，避免核心被独立空腔“困住”。
     */
    private void fillIsolatedCavities(Tiles tiles, int spawnX, int spawnY){
        int w = tiles.width, h = tiles.height;
        IntSet visited = new IntSet();
        IntSeq queue = new IntSeq();

        /* 起点修正：spawn 中心已被 loadout 核心（建筑）占据，
           从半径 4 内的任意可通行格（air 或建筑、非液体）开始泛洪 */
        int startIdx = -1;
        outer:
        for (int r = 0; r <= 4 && startIdx < 0; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    int tx = spawnX + dx, ty = spawnY + dy;
                    if (tx < 0 || ty < 0 || tx >= w || ty >= h) continue;
                    Tile t = tiles.getn(tx, ty);
                    if (t != null && floodPassable(t)) {
                        startIdx = ty * w + tx;
                        break outer;
                    }
                }
            }
        }
        if (startIdx < 0) return;

        visited.add(startIdx);
        queue.add(startIdx);

        int head = 0;
        int[] dxs = {1, -1, 0, 0};
        int[] dys = {0, 0, 1, -1};

        while(head < queue.size){
            int idx = queue.get(head++);
            int x = idx % w;
            int y = idx / w;
            for(int i = 0; i < 4; i++){
                int nx = x + dxs[i];
                int ny = y + dys[i];
                if(nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                int nidx = ny * w + nx;
                if(visited.contains(nidx)) continue;
                if(!floodPassable(tiles.getn(nx, ny))) continue;
                visited.add(nidx);
                queue.add(nidx);
            }
        }

        for(int y = 0; y < h; y++){
            for(int x = 0; x < w; x++){
                if(visited.contains(y * w + x)) continue;
                Tile t = tiles.getn(x, y);
                if(t == null || t.block() != Blocks.air || t.floor() == null) continue;
                // 独立小湖不填死，保留景观与液体资源
                if(t.floor().isLiquid) continue;
                Block wall = t.floor().wall;
                t.setBlock(wall != null && wall != Blocks.air ? wall : Blocks.stoneWall);
            }
        }
    }

    /** 泛洪可通行判定：空地或建筑格（蓝图/核心不算屏障），液体不算。 */
    private boolean floodPassable(Tile t){
        if (t == null || t.floor() == null || t.floor().isLiquid) return false;
        return t.block() == Blocks.air || t.build != null;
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
                if(o == AntichthonBlocks.oreMirrorShard || o == AntichthonBlocks.orePrismCrystal
                        || o == AntichthonBlocks.oreLumenCrystal || o == AntichthonBlocks.oreVoid
                        || o == AntichthonBlocks.oreAbyss || o == Blocks.oreCopper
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
     * 核心里封存前体物资（waste-steel / dune-plate / prism-lens），摧毁后掉落。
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
                    core.build.items.add(MrItems.wasteSteel, 700);
                    core.build.items.add(MrItems.dunePlate, 400);
                    core.build.items.add(MrItems.prismLens, 250);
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

    private Block[] append(Block[] arr, Block b) {
        Block[] res = new Block[arr.length + 1];
        System.arraycopy(arr, 0, res, 0, arr.length);
        res[arr.length] = b;
        return res;
    }

    private float noise(float x, float y, int octaves, float falloff, float scl, float mag) {
        try {
            Vec3 v = sector.rect.project(x, y).scl(5f);
            return Simplex.noise3d(SEED, octaves, falloff, 1f / scl, v.x, v.y, v.z) * mag;
        } catch (Exception e) {
            return 0f;
        }
    }

    /** 黑暗度生成：模仿原版生成器，用多层噪声叠加出暗区；值越大越暗，越容易在暗区边缘起墙 */
    private float darkness(float x, float y) {
        float base = Math.abs(noise(x, y, 4, 0.55f, 16f, 1f));
        float detail = Math.abs(noise(x, y, 2, 0.6f, 34f, 1f));
        float patch = Math.abs(noise(x, y, 3, 0.5f, 8f, 1f));
        return base * 0.55f + detail * 0.35f + patch * 0.25f;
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