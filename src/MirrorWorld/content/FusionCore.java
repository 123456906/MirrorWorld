package MirrorWorld.content;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.math.Angles;
import arc.math.Mathf;
import arc.scene.ui.layout.Table;
import arc.util.Eachable;
import arc.util.Time;
import arc.util.Tmp;
import arc.util.io.Reads;
import arc.util.io.Writes;
import mindustry.content.Blocks;
import mindustry.core.UI;
import mindustry.entities.Effect;
import mindustry.entities.Lightning;
import mindustry.entities.units.BuildPlan;
import mindustry.game.EventType.TapEvent;
import mindustry.game.EventType.Trigger;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Icon;
import mindustry.gen.Sounds;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.type.Category;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.ui.Bar;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.blocks.heat.HeatBlock;
import mindustry.world.blocks.power.PowerGenerator;
import mindustry.world.draw.DrawBlock;

import static MirrorWorld.content.MrItems.*;
import static mindustry.Vars.*;

/**
 * 可控核聚变。
 *
 * 放置顺序：
 *   1. 先放 2x2 的「聚变蓝图模块」，放上后会显示 1 个 4x4 核心模块与 12 个 2x2 管道模块的蓝图；
 *   2. 按蓝图手动放置全部模块（半透明缩小的幽灵，点击后放大并显示建筑名称）；
 *   3. 全部放好后蓝图模块自动爆炸解体并播放白色特效；
 *   4. 核心在满足「12 个约束管道齐全 + 启动燃料 + 电网储能」后可以点火，
 *      点火完成后持续消耗运行燃料，输出大量电力与热量。
 *
 * 布局（以核心模块原点为基准，B = 蓝图 2x2，C = 核心 4x4，P = 管道 2x2）：
 * <pre>
 *       P P P P
 *       P . B . P
 *       P C C P
 *     P P C C P P
 * </pre>
 *
 * 坐标约定（与 Mindustry 原版一致）：
 *   - 建筑的 tileX()/tileY() 是「原点 tile」，即放置时光标经过 block.offset 修正后取整的 tile；
 *   - 偶数尺寸（2x2 / 4x4）的 footprint 最小角 tile = 原点 - (size - 1) / 2，
 *     建筑视觉中心 = 原点 * tilesize + block.offset（偶数尺寸 offset = tilesize / 2）；
 *   - 因此幽灵绘制、放置预览与检测全部以「原点偏移」为唯一数据源，检测时再按 footprint 对齐，
 *     避免偶数尺寸建筑原点相差 1 格导致「明明放好了却显示没放」。
 */
public class FusionCore extends PowerGenerator {

    public static FusionBlueprint blueprint;
    public static FusionCore core;
    public static FusionPipe pipe;

    /** 以核心原点为基准的 12 个管道模块原点偏移。 */
    public static final int[][] pipeOffsets = {
            {-5, -1}, {-3, -1}, {-3, 1}, {-3, 3},
            {5, -1}, {3, -1}, {3, 1}, {3, 3},
            {-3, 5}, {-1, 5}, {1, 5}, {3, 5}
    };
    public static final int pipeCount = pipeOffsets.length;

    /** 蓝图模块相对核心原点的偏移。 */
    public static final int blueprintOffsetX = 0, blueprintOffsetY = 3;

    public static final Color FUSION_WHITE = Color.valueOf("ffffff");

    /** 蓝图解体 / 点火完成的白色爆发。 */
    public static final Effect whiteExplosion = new Effect(40f, 110f, e -> {
        float fin = e.fin(), fout = e.fout();
        float rad = 10f + 42f * fin;

        Draw.color(FUSION_WHITE, fout * 0.9f);
        Lines.stroke(2.6f * fout + 0.4f);
        Lines.circle(e.x, e.y, rad);
        Lines.stroke(1.5f * fout + 0.2f);
        Lines.circle(e.x, e.y, rad * 0.62f);

        for (int i = 0; i < 12; i++) {
            float ang = i * 30f + e.rotation;
            float r1 = 6f + 30f * fin;
            float len = (i % 2 == 0 ? 16f : 10f) * fout;
            Lines.line(e.x + Angles.trnsx(ang, r1), e.y + Angles.trnsy(ang, r1),
                    e.x + Angles.trnsx(ang, r1 + len), e.y + Angles.trnsy(ang, r1 + len));
        }

        Drawf.light(e.x, e.y, rad * 2f, FUSION_WHITE, fout * 0.6f);
        Draw.reset();
    });

    /** 点火过程中的白色脉冲。 */
    public static final Effect whitePulse = new Effect(26f, e -> {
        float fin = e.fin(), fout = e.fout();

        Draw.color(FUSION_WHITE, fout * 0.85f);
        Lines.stroke(1.8f * fout + 0.3f);
        Lines.circle(e.x, e.y, 6f + 22f * fin);
        Lines.stroke(1.2f * fout + 0.2f);
        Lines.square(e.x, e.y, 4f + 16f * fin, 45f + 90f * fin);

        Draw.reset();
    });

    /** 点火消耗的启动燃料（一次性）。 */
    public ItemStack[] startupItems;
    /** 运行期间消耗的燃料（每批）。 */
    public ItemStack[] recipeItems;

    public float heatOutput = 120f;
    /** 启动所需的电网储能。 */
    public float powerBufferRequirement = 1_000_000f;
    /** 点火时长（帧，60 帧 = 1 秒）。 */
    public float igniteDuration = 300f;
    /** 每批运行燃料可维持的时长（帧）。 */
    public float recipeDuration = 60f * 60f;

    private static boolean loaded;

    public FusionCore(String name) {
        super(name);
        update = true;
        solid = true;
        destructible = true;
        hasItems = true;
        acceptsItems = true;
        itemCapacity = 3000;
        outputsPower = true;
        consumesPower = false;
        powerProduction = 240f;
        configurable = true;
        saveConfig = false;
        rotate = false;
        canOverdrive = false;
        explosionMinWarmup = 2f;
        explosionBreaksProps = false;
        // 不使用原版贴图绘制，运行态全部由几何矢量绘制
        drawer = new DrawBlock();

        config(Integer.class, (FusionCoreBuild build, Integer action) -> {
            if (action == null) return;
            if (action == 1) build.tryStart();
            else if (action == 2) build.stop();
        });
    }

    public static void loadContent() {
        if (loaded) return;
        loaded = true;

        MrItems.load();

        blueprint = new FusionBlueprint("fusion-blueprint") {{
            size = 2;
            health = 600;
            requirements(Category.power, ItemStack.with(
                    tungstenAlloy, 100,
                    borosilicateGlass, 80,
                    circuitBoard, 60
            ));
        }};

        core = new FusionCore("fusion-core") {{
            size = 4;
            health = 7200;
            armor = 2f;
            itemCapacity = 3000;
            powerProduction = 240f;
            heatOutput = 120f;
            requirements(Category.power, ItemStack.with(
                    molybdenumOre, 1500,
                    tungstenAlloy, 1200,
                    lithiumBattery, 800,
                    circuitBoard, 900,
                    borosilicateGlass, 600
            ));
        }};

        pipe = new FusionPipe("fusion-pipe") {{
            size = 2;
            health = 900;
            requirements(Category.power, ItemStack.with(
                    tungstenAlloy, 120,
                    borosilicateGlass, 60,
                    lithiumBattery, 40,
                    circuitBoard, 50
            ));
        }};

        core.startupItems = new ItemStack[]{
                new ItemStack(uraniumOre, 2000),
                new ItemStack(plutonium, 1200),
                new ItemStack(tungstenAlloy, 1500),
                new ItemStack(lithiumBattery, 1000),
                new ItemStack(circuitBoard, 1200)
        };
        core.recipeItems = new ItemStack[]{
                new ItemStack(molybdenumOre, 1500),
                new ItemStack(tungstenAlloy, 1200),
                new ItemStack(lithiumBattery, 800),
                new ItemStack(circuitBoard, 900),
                new ItemStack(borosilicateGlass, 600)
        };

        // 蓝图自身的偏移全部由核心坐标系推导，保证幽灵、放置预览与检测共用同一套数据
        blueprint.coreDx = -blueprintOffsetX;
        blueprint.coreDy = -blueprintOffsetY;
        blueprint.moduleOffsets = new int[pipeOffsets.length][2];
        for (int i = 0; i < pipeOffsets.length; i++) {
            blueprint.moduleOffsets[i][0] = pipeOffsets[i][0] - blueprintOffsetX;
            blueprint.moduleOffsets[i][1] = pipeOffsets[i][1] - blueprintOffsetY;
        }

        if (!headless) {
            // 在方块之上绘制蓝图幽灵
            Events.run(Trigger.draw, () -> {
                if (state == null || !state.isPlaying() || renderer == null) return;
                Draw.draw(Layer.blockOver, () -> {
                    for (Building b : Groups.build) {
                        if (b instanceof FusionBlueprint.FusionBlueprintBuild bb && bb.isValid()) {
                            bb.drawGhosts();
                        }
                    }
                });
            });

            // 点击蓝图幽灵放大并显示建筑名称
            Events.on(TapEvent.class, e -> {
                if (state == null || !state.isPlaying() || e.tile == null || e.player == null || !e.player.isLocal()) return;
                if (control.input.block != null) return;

                for (Building b : Groups.build) {
                    if (b instanceof FusionBlueprint.FusionBlueprintBuild bb && bb.isValid()) {
                        bb.selectAt(e.tile.x, e.tile.y);
                    }
                }
            });
        }
    }

    /**
     * 检查期望原点附近是否放置了指定模块（允许 ±tol 格原点偏差）。
     * 偶数尺寸建筑放置时原点会随光标位置偏移，玩家点击幽灵边缘时可能偏差 1 格，
     * 这里按原点 tile 匹配并给出少量容差，避免「明明放好了却判定没放」。
     */
    public static boolean hasModuleNear(Block req, int expectedOriginX, int expectedOriginY, int tol) {
        if (req == null || world == null) return false;
        for (int dx = -tol; dx <= tol; dx++) {
            for (int dy = -tol; dy <= tol; dy++) {
                int x = expectedOriginX + dx, y = expectedOriginY + dy;
                Tile t = world.tile(x, y);
                if (t == null || t.build == null) continue;
                Building b = t.build;
                if (b.block == req && b.tileX() == x && b.tileY() == y) return true;
            }
        }
        return false;
    }

    /**
     * 以核心原点为基准，计算 12 个管道槽位是否已放置。
     * 第一轮做精确原点匹配；第二轮再按最近槽位分配 ±1 格偏差的管道，
     * 每个管道最多只计一次，避免相邻槽位共用同一个管道。
     */
    public static boolean[] pipeSatisfied(int coreOriginX, int coreOriginY) {
        int n = pipeOffsets.length;
        boolean[] satisfied = new boolean[n];
        if (world == null) return satisfied;

        // 收集布局范围内的管道建筑（只在建筑自身原点 tile 记录一次，避免多格重复）
        Building[] pipes = new Building[32];
        int pipeTotal = 0;
        for (int x = coreOriginX - 7; x <= coreOriginX + 7; x++) {
            for (int y = coreOriginY - 3; y <= coreOriginY + 8; y++) {
                Tile t = world.tile(x, y);
                if (t == null || t.build == null) continue;
                Building b = t.build;
                if (b.block == pipe && b.tileX() == x && b.tileY() == y) {
                    if (pipeTotal >= pipes.length) pipes = java.util.Arrays.copyOf(pipes, pipes.length * 2);
                    pipes[pipeTotal++] = b;
                }
            }
        }
        boolean[] pipeUsed = new boolean[pipeTotal];

        // 第一轮：精确匹配
        for (int i = 0; i < n; i++) {
            int ex = coreOriginX + pipeOffsets[i][0];
            int ey = coreOriginY + pipeOffsets[i][1];
            for (int p = 0; p < pipeTotal; p++) {
                if (pipeUsed[p]) continue;
                Building b = pipes[p];
                if (b.tileX() == ex && b.tileY() == ey) {
                    satisfied[i] = true;
                    pipeUsed[p] = true;
                    break;
                }
            }
        }

        // 第二轮：±1 格容差，按距离最近且槽位未占用分配
        for (int p = 0; p < pipeTotal; p++) {
            if (pipeUsed[p]) continue;
            Building b = pipes[p];
            int ax = b.tileX(), ay = b.tileY();
            int best = -1, bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                if (satisfied[i]) continue;
                int ex = coreOriginX + pipeOffsets[i][0];
                int ey = coreOriginY + pipeOffsets[i][1];
                int d = Math.max(Math.abs(ax - ex), Math.abs(ay - ey));
                if (d <= 1 && d < bestDist) {
                    bestDist = d;
                    best = i;
                }
            }
            if (best >= 0) {
                satisfied[best] = true;
                pipeUsed[p] = true;
            }
        }

        return satisfied;
    }

    @Override
    public boolean consumesItem(Item item) {
        return item == uraniumOre || item == plutonium || item == tungstenAlloy || item == lithiumBattery
                || item == circuitBoard || item == borosilicateGlass || item == molybdenumOre;
    }

    @Override
    public void loadIcon() {
        super.loadIcon();
        if (fullIcon == null || !fullIcon.found()) {
            fullIcon = Core.atlas.find("impact-reactor");
            uiIcon = fullIcon;
        }
    }

    @Override
    public TextureRegion[] icons() {
        return new TextureRegion[]{fullIcon};
    }

    @Override
    public void drawPlanRegion(BuildPlan plan, Eachable<BuildPlan> list) {
        Draw.rect(fullIcon, plan.drawx(), plan.drawy());
    }

    @Override
    public void drawPlace(int x, int y, int rotation, boolean valid) {
        super.drawPlace(x, y, rotation, valid);
        if (pipe == null) return;
        for (int[] o : pipeOffsets) {
            FusionBlueprint.drawGhostAt(x + o[0], y + o[1], pipe, 0f, valid ? 1f : 0.4f, null);
        }
    }

    @Override
    public void setBars() {
        super.setBars();

        addBar("fusion-heat", (FusionCoreBuild entity) -> new Bar(
                () -> Core.bundle.format("bar.heatamount", (int) (entity.heat + 0.001f)),
                () -> FUSION_WHITE,
                entity::heatFrac
        ));

        addBar("fusion-progress", (FusionCoreBuild entity) -> new Bar(
                () -> Core.bundle.get("mirror-world.fusion.bar.progress"),
                () -> FUSION_WHITE,
                entity::fusionFrac
        ));

        addBar("fusion-buffer", (FusionCoreBuild entity) -> new Bar(
                () -> Core.bundle.get("mirror-world.fusion.bar.buffer"),
                () -> Pal.powerBar,
                entity::bufferFrac
        ));
    }

    public class FusionCoreBuild extends GeneratorBuild implements HeatBlock {
        public boolean running, igniting;
        public float igniteTime, warmup, heat, fuelTime, fxTimer, totalProgress;

        /** 点火 / 运行强度，供管道发光与绘制使用。 */
        public float glow() {
            if (running) return Mathf.clamp(0.25f + 0.75f * productionEfficiency);
            if (igniting) return 0.2f + 0.5f * Mathf.absin(Time.time, 12f, 1f);
            return 0f;
        }

        public int moduleCount() {
            boolean[] sat = pipeSatisfied(tile.x, tile.y);
            int count = 0;
            for (boolean b : sat) {
                if (b) count++;
            }
            return count;
        }

        public boolean allModulesPresent() {
            return moduleCount() >= pipeCount;
        }

        public boolean hasStartupItems() {
            return items != null && startupItems != null && items.has(startupItems, 1f);
        }

        public boolean hasFuel() {
            return items != null && recipeItems != null && items.has(recipeItems, 1f);
        }

        public boolean hasPowerBuffer() {
            return power != null && power.graph != null && power.graph.getBatteryStored() >= powerBufferRequirement;
        }

        public boolean canStart() {
            return !running && !igniting && allModulesPresent() && hasStartupItems() && hasPowerBuffer();
        }

        public void tryStart() {
            if (!canStart()) return;
            igniting = true;
            igniteTime = 0f;
            fxTimer = 0f;
            whitePulse.at(x, y);
        }

        public void stop() {
            running = false;
            igniting = false;
            igniteTime = 0f;
            fxTimer = 0f;
            fuelTime = 0f;
            productionEfficiency = 0f;
        }

        @Override
        public void updateTile() {
            boolean modules = allModulesPresent();

            if (igniting) {
                if (!modules) {
                    igniting = false;
                    igniteTime = 0f;
                    fxTimer = 0f;
                } else {
                    igniteTime += edelta();
                    fxTimer += edelta();

                    if (fxTimer >= 10f) {
                        fxTimer -= 10f;
                        whitePulse.at(x + Mathf.range(block.size * tilesize * 0.35f),
                                y + Mathf.range(block.size * tilesize * 0.35f));
                        if (Mathf.chance(0.35f)) {
                            int[] o = pipeOffsets[Mathf.random(pipeOffsets.length - 1)];
                            float tx = (tile.x + o[0] + 0.5f) * tilesize;
                            float ty = (tile.y + o[1] + 0.5f) * tilesize;
                            Lightning.create(team, FUSION_WHITE, 0f, x, y,
                                    Angles.angle(x, y, tx, ty),
                                    Math.max(1, (int) (Mathf.dst(x, y, tx, ty) / tilesize)));
                        }
                    }

                    if (igniteTime >= igniteDuration) {
                        igniting = false;
                        igniteTime = 0f;
                        fxTimer = 0f;
                        running = true;
                        warmup = 0f;
                        heat = 0f;

                        if (items != null && startupItems != null) {
                            items.remove(startupItems);
                        }
                        if (hasFuel()) {
                            items.remove(recipeItems);
                            fuelTime = recipeDuration;
                        } else {
                            fuelTime = 0f;
                        }
                        if (power != null && power.graph != null) {
                            power.graph.useBatteries(powerBufferRequirement);
                        }

                        whiteExplosion.at(x, y);
                        Effect.shake(6f, 10f, this);
                        Sounds.blockExplode2.at(x, y, 0.8f, 1.1f);
                    }
                }
            } else if (running) {
                if (!modules) {
                    stop();
                } else {
                    fuelTime -= edelta();
                    if (fuelTime <= 0f && hasFuel()) {
                        items.remove(recipeItems);
                        fuelTime = recipeDuration;
                    }

                    boolean fueled = fuelTime > 0f;
                    warmup = Mathf.approachDelta(warmup, fueled ? 1f : 0f, 1f / (60f * 25f));
                    productionEfficiency = fueled ? warmup * warmup : 0f;
                    heat = Mathf.approachDelta(heat, fueled ? heatOutput * productionEfficiency : 0f,
                            1f / (60f * 8f));
                }
            } else {
                productionEfficiency = 0f;
                warmup = Mathf.approachDelta(warmup, 0f, 1f / (60f * 10f));
                heat = Mathf.approachDelta(heat, 0f, 1f / (60f * 8f));
            }

            if (running) {
                totalProgress += edelta() * Mathf.clamp(productionEfficiency);
                if (totalProgress > 3600f) totalProgress %= 3600f;
            }
        }

        @Override
        public void draw() {
            float s = block.size * tilesize;
            float half = s / 2f;
            float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 18f, 1f);
            float glow = glow();
            float tsec = Time.time / 60f;

            // 深色底座
            Draw.color(0.07f, 0.08f, 0.10f, 1f);
            Fill.rect(x, y, s - 1f, s - 1f);
            Draw.color(FUSION_WHITE, 0.08f);
            Fill.rect(x, y, s - 7f, s - 7f);

            // 外框
            Draw.color(FUSION_WHITE, 0.55f);
            Lines.stroke(1.2f);
            Lines.rect(x - half + 0.5f, y - half + 0.5f, s - 1f, s - 1f);

            // 四角角标
            Draw.color(FUSION_WHITE, 0.85f);
            Lines.stroke(1.6f);
            float c = half - 4f, len = 4f;
            Lines.line(x - c, y + c, x - c + len, y + c);
            Lines.line(x - c, y + c, x - c, y + c - len);
            Lines.line(x + c, y + c, x + c - len, y + c);
            Lines.line(x + c, y + c, x + c, y + c - len);
            Lines.line(x - c, y - c, x - c + len, y - c);
            Lines.line(x - c, y - c, x - c, y - c + len);
            Lines.line(x + c, y - c, x + c - len, y - c);
            Lines.line(x + c, y - c, x + c, y - c + len);

            // 中心反应腔
            Draw.color(FUSION_WHITE, 0.10f + 0.55f * glow);
            Fill.rect(x, y, s * 0.42f, s * 0.42f);
            Draw.color(FUSION_WHITE, 0.6f + 0.3f * glow);
            Lines.stroke(1.3f);
            Lines.rect(x - s * 0.21f, y - s * 0.21f, s * 0.42f, s * 0.42f);

            // 旋转方框
            Draw.color(FUSION_WHITE, 0.35f + 0.55f * glow);
            Lines.stroke(1.1f);
            Lines.square(x, y, s * 0.30f, tsec * (0.6f + 2.4f * glow));

            // 运转 / 点火时的内圈与辐射线
            if (glow > 0.01f) {
                Draw.color(FUSION_WHITE, 0.25f + 0.5f * glow * pulse);
                Lines.stroke(1f);
                Lines.circle(x, y, s * 0.16f);
                for (int i = 0; i < 8; i++) {
                    float ang = i * 45f + tsec * 30f;
                    float r1 = s * 0.24f, r2 = s * (0.30f + 0.06f * pulse);
                    Lines.line(x + Angles.trnsx(ang, r1), y + Angles.trnsy(ang, r1),
                            x + Angles.trnsx(ang, r2), y + Angles.trnsy(ang, r2));
                }
            }

            // 点火进度环
            if (igniting && igniteDuration > 0f) {
                float frac = Mathf.clamp(igniteTime / igniteDuration);
                Draw.color(FUSION_WHITE, 0.9f);
                Lines.stroke(2f);
                Lines.arc(x, y, s * 0.46f, frac, 0f);
            }

            Draw.reset();
        }

        @Override
        public void drawLight() {
            float g = glow();
            if (g > 0.01f) {
                Drawf.light(x, y, (70f + 20f * Mathf.absin(Time.time, 20f, 1f)) * g, FUSION_WHITE, 0.6f * g);
            }
        }

        @Override
        public void drawSelect() {
            super.drawSelect();
            Drawf.dashCircle(x, y, block.size * tilesize / 2f + 6f, FUSION_WHITE);
        }

        @Override
        public void buildConfiguration(Table table) {
            table.table(t -> {
                t.defaults().left().padBottom(4f);

                if (running) {
                    t.add(Core.bundle.get("mirror-world.fusion.status.running")).row();
                } else if (igniting) {
                    t.add(Core.bundle.format("mirror-world.fusion.status.igniting",
                            (int) (igniteTime / 60f), (int) (igniteDuration / 60f))).row();
                } else if (!allModulesPresent()) {
                    t.add(Core.bundle.format("mirror-world.fusion.status.modules", moduleCount(), pipeCount)).row();
                } else {
                    t.add(Core.bundle.get("mirror-world.fusion.status.ready")).row();
                }

                t.add(Core.bundle.format("mirror-world.fusion.modules", moduleCount(), pipeCount)).row();
                t.add(Core.bundle.format("mirror-world.fusion.fuel",
                        Core.bundle.get(hasFuel() ? "mirror-world.fusion.fuel.ok" : "mirror-world.fusion.fuel.empty"))).row();

                float stored = power != null && power.graph != null ? power.graph.getBatteryStored() : 0f;
                t.add(Core.bundle.format("mirror-world.fusion.power",
                        UI.formatAmount((long) stored),
                        UI.formatAmount((long) powerBufferRequirement))).row();
                t.add(Core.bundle.format("mirror-world.fusion.output",
                        (int) (getPowerProduction() * 60f), (int) heat)).row();

                if (running || igniting) {
                    t.button(Core.bundle.get("mirror-world.fusion.stop"), Icon.cancel, () -> configure(2))
                            .size(240f, 44f).padTop(6f).row();
                } else {
                    t.button(Core.bundle.get("mirror-world.fusion.start"), Icon.play, () -> configure(1))
                            .size(240f, 44f).padTop(6f).disabled(b -> !canStart()).row();
                }
            }).pad(10f);
        }

        @Override
        public float heat() {
            return heat;
        }

        @Override
        public float heatFrac() {
            return heatOutput <= 0f ? 0f : Mathf.clamp(heat / heatOutput);
        }

        public float fusionFrac() {
            if (igniting) return igniteDuration <= 0f ? 0f : Mathf.clamp(igniteTime / igniteDuration);
            return running ? Mathf.clamp(warmup) : 0f;
        }

        public float bufferFrac() {
            if (power == null || power.graph == null || powerBufferRequirement <= 0f) return 0f;
            return Mathf.clamp(power.graph.getBatteryStored() / powerBufferRequirement);
        }

        @Override
        public byte version() {
            return 1;
        }

        @Override
        public void write(Writes write) {
            super.write(write);
            write.bool(running);
            write.bool(igniting);
            write.f(igniteTime);
            write.f(warmup);
            write.f(heat);
            write.f(fuelTime);
        }

        @Override
        public void read(Reads read, byte revision) {
            super.read(read, revision);
            running = read.bool();
            igniting = read.bool();
            igniteTime = read.f();
            warmup = read.f();
            heat = read.f();
            fuelTime = read.f();
        }
    }

    /* ============================================================
     *  蓝图模块（2x2）
     * ============================================================ */

    public static class FusionBlueprint extends Block {
        /** 相对蓝图原点的核心模块原点偏移。 */
        public int coreDx = 0, coreDy = -3;
        /** 相对蓝图原点的管道模块原点偏移。 */
        public int[][] moduleOffsets = new int[0][2];

        public FusionBlueprint(String name) {
            super(name);
            size = 2;
            update = true;
            solid = true;
            destructible = true;
            hasItems = false;
            acceptsItems = false;
            configurable = false;
            rotate = false;
            canOverdrive = false;
        }

        @Override
        public void loadIcon() {
            super.loadIcon();
            if (fullIcon == null || !fullIcon.found()) {
                fullIcon = Core.atlas.find("small-heat-redirector");
                uiIcon = fullIcon;
            }
        }

        @Override
        public TextureRegion[] icons() {
            return new TextureRegion[]{fullIcon};
        }

        @Override
        public void drawPlanRegion(BuildPlan plan, Eachable<BuildPlan> list) {
            Draw.rect(fullIcon, plan.drawx(), plan.drawy());
        }

        @Override
        public boolean canPlaceOn(Tile tile, Team team, int rotation) {
            return super.canPlaceOn(tile, team, rotation) && layoutFree(tile.x, tile.y);
        }

        /** 检查蓝图整体（蓝图自身 + 核心 + 全部管道）所需区域是否空闲。 */
        public boolean layoutFree(int bx, int by) {
            if (!areaFree(bx, by, size, size)) return false;

            if (FusionCore.core != null) {
                int off = (FusionCore.core.size - 1) / 2;
                int cx = bx + coreDx, cy = by + coreDy;
                if (!areaFree(cx - off, cy - off, FusionCore.core.size, FusionCore.core.size)) return false;
            }

            if (FusionCore.pipe != null && moduleOffsets != null) {
                int off = (FusionCore.pipe.size - 1) / 2;
                for (int[] o : moduleOffsets) {
                    int px = bx + o[0], py = by + o[1];
                    if (!areaFree(px - off, py - off, FusionCore.pipe.size, FusionCore.pipe.size)) return false;
                }
            }
            return true;
        }

        private boolean areaFree(int minX, int minY, int w, int h) {
            for (int x = minX; x < minX + w; x++) {
                for (int y = minY; y < minY + h; y++) {
                    Tile t = world.tile(x, y);
                    if (t == null) return false;
                    if (t.build != null || t.block() != Blocks.air) return false;
                    if (t.floor().isDeep() || !t.floor().placeableOn) return false;
                }
            }
            return true;
        }

        @Override
        public void drawPlace(int x, int y, int rotation, boolean valid) {
            super.drawPlace(x, y, rotation, valid);
            float alpha = valid ? 1f : 0.4f;

            if (FusionCore.core != null) {
                drawGhostAt(x + coreDx, y + coreDy, FusionCore.core, 0f, alpha, null);
            }
            if (FusionCore.pipe != null && moduleOffsets != null) {
                for (int[] o : moduleOffsets) {
                    drawGhostAt(x + o[0], y + o[1], FusionCore.pipe, 0f, alpha, null);
                }
            }
            if (!valid) {
                drawPlaceText(Core.bundle.get("mirror-world.fusion.needspace"), x, y, false);
            }
        }

        /**
         * 在指定原点绘制建筑幽灵。
         * 中心位置使用 block.offset（偶数尺寸为 tilesize/2），与建筑真实视觉中心完全一致，
         * 玩家对准幽灵中心放置时得到的原点与检测使用的原点相同。
         */
        public static void drawGhostAt(int originX, int originY, Block block, float selectLerp, float alphaMul, String name) {
            if (block == null || block.fullIcon == null || !block.fullIcon.found()) return;

            float cx = originX * tilesize + block.offset;
            float cy = originY * tilesize + block.offset;
            float base = block.size * tilesize;
            float scale = Mathf.lerp(0.72f, 1.08f, selectLerp)
                    * (1f + 0.03f * selectLerp * Mathf.absin(Time.time, 10f, 1f));
            float alpha = Mathf.lerp(0.5f, 1f, selectLerp) * alphaMul;

            float z = Draw.z();
            Draw.z(Layer.blockOver + 0.05f + selectLerp * 0.02f);
            Draw.color(1f, 1f, 1f, alpha);
            Draw.rect(block.fullIcon, cx, cy, base * scale, base * scale);

            if (selectLerp > 0.01f) {
                Draw.color(FUSION_WHITE, 0.7f * selectLerp * alphaMul);
                Lines.stroke(1.4f);
                Lines.rect(cx - base * 0.5f * scale, cy - base * 0.5f * scale, base * scale, base * scale);
            }

            if (name != null && selectLerp > 0.05f) {
                Draw.z(Layer.blockOver + 0.3f);
                Drawf.text(name, cx, cy + base * 0.5f * scale + 6f,
                        Tmp.c1.set(Color.white).a(selectLerp * alphaMul), 0.9f);
            }

            Draw.z(z);
            Draw.reset();
        }

        public class FusionBlueprintBuild extends Building {
            public int selectedIndex = -1;
            public float[] selectLerps = new float[0];
            public boolean coreSat;
            public boolean[] pipeSat = new boolean[0];

            public void ensureLerps() {
                int want = 1 + (moduleOffsets == null ? 0 : moduleOffsets.length);
                if (selectLerps == null || selectLerps.length != want) {
                    selectLerps = new float[want];
                }
            }

            /** 刷新各槽位的满足状态（每 tick 一次，供绘制与点击复用）。 */
            public void refreshSatisfaction() {
                int n = moduleOffsets == null ? 0 : moduleOffsets.length;
                if (pipeSat.length != n) pipeSat = new boolean[n];

                if (tile == null) {
                    coreSat = false;
                    java.util.Arrays.fill(pipeSat, false);
                    return;
                }

                coreSat = hasModuleNear(FusionCore.core, tile.x + coreDx, tile.y + coreDy, 1);

                boolean[] sat = pipeSatisfied(tile.x + coreDx, tile.y + coreDy);
                for (int i = 0; i < n; i++) {
                    pipeSat[i] = i < sat.length && sat[i];
                }
            }

            public boolean isSatisfied(int index) {
                if (index == 0) return coreSat;
                int i = index - 1;
                return i >= 0 && i < pipeSat.length && pipeSat[i];
            }

            public boolean allPlaced() {
                if (moduleOffsets == null || moduleOffsets.length != pipeCount) return false;
                if (!coreSat) return false;
                for (boolean b : pipeSat) {
                    if (!b) return false;
                }
                return pipeSat.length == pipeCount;
            }

            private boolean hits(int tx, int ty, Block block, int originX, int originY) {
                if (block == null) return false;
                int off = (block.size - 1) / 2;
                int minX = originX - off, minY = originY - off;
                return tx >= minX && tx < minX + block.size && ty >= minY && ty < minY + block.size;
            }

            /** 点击幽灵：命中则选中对应槽位，否则取消选中。 */
            public int selectAt(int tx, int ty) {
                if (tile == null) return -1;

                if (!isSatisfied(0) && hits(tx, ty, FusionCore.core, tile.x + coreDx, tile.y + coreDy)) {
                    selectedIndex = 0;
                    return 0;
                }
                if (moduleOffsets != null) {
                    for (int i = 0; i < moduleOffsets.length; i++) {
                        if (isSatisfied(i + 1)) continue;
                        int[] o = moduleOffsets[i];
                        if (hits(tx, ty, FusionCore.pipe, tile.x + o[0], tile.y + o[1])) {
                            selectedIndex = i + 1;
                            return selectedIndex;
                        }
                    }
                }
                selectedIndex = -1;
                return -1;
            }

            @Override
            public void updateTile() {
                ensureLerps();
                refreshSatisfaction();

                if (!net.client() && allPlaced()) {
                    complete();
                    return;
                }

                if (selectedIndex >= 0 && isSatisfied(selectedIndex)) {
                    selectedIndex = -1;
                }
                for (int i = 0; i < selectLerps.length; i++) {
                    selectLerps[i] = Mathf.lerpDelta(selectLerps[i], i == selectedIndex ? 1f : 0f, 0.15f);
                }
            }

            /** 全部模块放置完成：白色爆炸特效并移除蓝图模块。 */
            public void complete() {
                if (tile == null || tile.build != this) return;
                float cx = x, cy = y;
                whiteExplosion.at(cx, cy);
                whitePulse.at(cx, cy);
                Effect.shake(4f, 8f, this);
                Sounds.blockExplode2.at(cx, cy, 0.8f, 1.1f);
                Call.removeTile(tile);
            }

            /** 在方块层之上绘制所有尚未放置的模块幽灵。 */
            public void drawGhosts() {
                if (tile == null || tile.build != this) return;
                ensureLerps();

                if (!isSatisfied(0)) {
                    float l = selectLerps[0];
                    drawGhostAt(tile.x + coreDx, tile.y + coreDy, FusionCore.core, l, 1f,
                            l > 0.05f ? FusionCore.core.localizedName : null);
                }

                if (moduleOffsets != null) {
                    for (int i = 0; i < moduleOffsets.length; i++) {
                        if (isSatisfied(i + 1)) continue;
                        int[] o = moduleOffsets[i];
                        float l = selectLerps[i + 1];
                        drawGhostAt(tile.x + o[0], tile.y + o[1], FusionCore.pipe, l, 1f,
                                l > 0.05f ? FusionCore.pipe.localizedName : null);
                    }
                }
            }

            @Override
            public void draw() {
                float s = block.size * tilesize;
                float half = s / 2f;
                float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 24f, 1f);

                Draw.color(0.07f, 0.08f, 0.10f, 1f);
                Fill.rect(x, y, s - 2f, s - 2f);

                Draw.color(FUSION_WHITE, 0.10f + 0.06f * pulse);
                Fill.rect(x, y, s - 6f, s - 6f);

                Draw.color(FUSION_WHITE, 0.45f + 0.25f * pulse);
                Lines.stroke(1.1f);
                Lines.rect(x - half + 1f, y - half + 1f, s - 2f, s - 2f);

                // 四角角标
                Draw.color(FUSION_WHITE, 0.85f);
                Lines.stroke(1.5f);
                float c = half - 3f, len = 3.5f;
                Lines.line(x - c, y + c, x - c + len, y + c);
                Lines.line(x - c, y + c, x - c, y + c - len);
                Lines.line(x + c, y + c, x + c - len, y + c);
                Lines.line(x + c, y + c, x + c, y + c - len);
                Lines.line(x - c, y - c, x - c + len, y - c);
                Lines.line(x - c, y - c, x - c, y - c + len);
                Lines.line(x + c, y - c, x + c - len, y - c);
                Lines.line(x + c, y - c, x + c, y - c + len);

                // 中心菱形
                Draw.color(FUSION_WHITE, 0.35f + 0.3f * pulse);
                Lines.stroke(1.2f);
                Lines.square(x, y, s * 0.16f, 45f + Time.time * 0.3f);

                Draw.reset();
            }
        }
    }

    /* ============================================================
     *  管道模块（2x2）
     * ============================================================ */

    public static class FusionPipe extends Block {

        public FusionPipe(String name) {
            super(name);
            size = 2;
            update = false;
            solid = true;
            destructible = true;
            hasItems = false;
            acceptsItems = false;
            configurable = false;
            rotate = false;
            canOverdrive = false;
        }

        @Override
        public void loadIcon() {
            super.loadIcon();
            if (fullIcon == null || !fullIcon.found()) {
                fullIcon = Core.atlas.find("small-heat-redirector");
                uiIcon = fullIcon;
            }
        }

        @Override
        public TextureRegion[] icons() {
            return new TextureRegion[]{fullIcon};
        }

        @Override
        public void drawPlanRegion(BuildPlan plan, Eachable<BuildPlan> list) {
            Draw.rect(fullIcon, plan.drawx(), plan.drawy());
        }

        public class FusionPipeBuild extends Building {
            public float glow;

            public FusionCoreBuild nearbyCore() {
                int cx = tile.x, cy = tile.y;
                for (int dx = -8; dx <= 8; dx++) {
                    for (int dy = -8; dy <= 8; dy++) {
                        Tile t = world.tile(cx + dx, cy + dy);
                        if (t != null && t.build instanceof FusionCoreBuild core && core.isValid()) {
                            return core;
                        }
                    }
                }
                return null;
            }

            @Override
            public void draw() {
                float s = block.size * tilesize;
                float half = s / 2f;

                FusionCoreBuild core = nearbyCore();
                glow = Mathf.approachDelta(glow, core != null ? core.glow() : 0f, 0.06f);

                Draw.color(0.07f, 0.08f, 0.10f, 1f);
                Fill.rect(x, y, s - 2f, s - 2f);

                Draw.color(FUSION_WHITE, 0.10f + 0.22f * glow);
                Fill.rect(x, y, s - 6f, s - 6f);

                Draw.color(FUSION_WHITE, 0.45f + 0.35f * glow);
                Lines.stroke(1.1f);
                Lines.rect(x - half + 1f, y - half + 1f, s - 2f, s - 2f);

                // 约束线圈
                Draw.color(FUSION_WHITE, 0.35f + 0.55f * glow);
                Lines.stroke(1.3f);
                Lines.square(x, y, s * 0.27f, 45f);

                Draw.color(FUSION_WHITE, 0.22f + 0.5f * glow);
                Lines.stroke(1f);
                Lines.circle(x, y, s * 0.16f);

                if (glow > 0.02f) {
                    Draw.color(FUSION_WHITE, 0.25f * glow);
                    Fill.rect(x, y, s * 0.16f, s * 0.16f);
                }

                Draw.reset();
            }
        }
    }
}
