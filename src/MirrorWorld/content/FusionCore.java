package MirrorWorld.content;

import arc.Core;
import arc.Events;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.math.Angles;
import arc.math.Interp;
import arc.math.Mathf;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;
import arc.struct.*;
import arc.util.Eachable;
import arc.util.Time;
import arc.util.Tmp;
import arc.util.io.Reads;
import arc.util.io.Writes;
import mindustry.content.Blocks;
import mindustry.content.Fx;
import mindustry.core.UI;
import mindustry.entities.*;
import mindustry.entities.units.*;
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
import mindustry.logic.LAccess;
import mindustry.type.Category;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.ui.Bar;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.blocks.heat.HeatBlock;
import mindustry.world.blocks.power.PowerGenerator;
import mindustry.world.meta.BlockFlag;
import mindustry.world.meta.Stat;
import mindustry.world.meta.StatUnit;
import mindustry.world.meta.StatValues;

import static MirrorWorld.content.MrItems.*;
import static mindustry.Vars.*;
import static mindustry.type.ItemStack.with;

/**
 * 可控核聚变：聚变蓝图模块（2x2）+ 聚变核心模块（4x4）+ 聚变管道模块（2x2）。
 *
 * 玩法：
 *   1. 先放下 2x2 的聚变蓝图模块，它会显示需要建造的建筑：
 *      1 个 4x4 核心模块与 12 个 2x2 管道模块（半透明、缩小的建筑贴图）；
 *   2. 点击蓝图可放大并显示建筑名称；
 *   3. 玩家手动按蓝图放好核心模块与管道模块后，蓝图模块自动爆炸并播放白色特效；
 *   4. 向核心输入大量聚变燃料，并让电网储存 1,000,000 电力；
 *   5. 在核心面板点击「启动聚变」，消耗燃料与电网储能并进入点火流程；
 *   6. 点火完成后持续输出大量电力（{@link #powerProduction}）与热量（{@link #heatOutput}）。
 *
 * 布局（以蓝图模块原点为基准，每个 P 为 2x2 管道，C 为核心 4x4，B 为蓝图模块 2x2）：
 * <pre>
 *     P P P P
 *     P . B . P
 *     P C C P
 *   P P C C P P
 * </pre>
 *
 * 视觉参考原版 Accelerator / ImpactReactor：全直角几何矢量底座、旋转方框与箭头、
 * 充能环、闪电与白色加色辉光，不绘制任何自定义贴图。
 */
public class FusionCore extends PowerGenerator {

    public static final Color FUSION_HEAT = Color.valueOf("ffffff");
    public static final Color FUSION_BLUE = Color.valueOf("ffffff");

    public static FusionBlueprint blueprint;
    public static FusionCore core;
    public static FusionPipe pipe;

    private static boolean loaded;

    /** 管道模块相对核心原点（核心建筑中心 tile）的偏移；管道 2x2 的原点即其左下角 tile。 */
    public static final int[][] pipeOffsets = {
            {-5, -1}, {-3, -1}, {-3, 1}, {-3, 3},
            {5, -1}, {3, -1}, {3, 1}, {3, 3},
            {-3, 5}, {-1, 5}, {1, 5}, {3, 5}
    };
    /** 需要的管道模块数量。 */
    public static final int pipeCount = pipeOffsets.length;
    /** 蓝图模块相对核心原点的偏移（核心正上方居中）。 */
    public static final int blueprintOffsetX = 0, blueprintOffsetY = 3;

    /** 蓝图完成时的白色几何爆炸特效 */
    public static final Effect whiteExplosion = new Effect(30f, e -> {
        Draw.color(Color.white, e.fout());
        Lines.stroke(3f * e.fout());
        Lines.circle(e.x, e.y, 6f + e.finpow() * 46f);
        Angles.randLenVectors(e.id, 10, 6f + 40f * e.finpow(), (x, y) -> {
            Lines.lineAngle(e.x + x, e.y + y, Mathf.angle(x, y), 2f + 6f * e.fout());
        });
    });

    /** 启动时需要核心内备齐的聚变燃料 */
    public ItemStack[] startupItems = {};
    /** 启动时需要电网储存的电力 */
    public float powerBufferRequirement = 1_000_000f;
    /** 热量输出（原版热量单位） */
    public float heatOutput = 120f;
    /** 点火时长（帧） */
    public float igniteDuration = 300f;
    /** 点火后暖机速度 */
    public float warmupSpeed = 0.008f;

    public Color heatColor = FUSION_HEAT;
    public Color blueprintColor = FUSION_BLUE;

    /** 充能环参数（参考原版 Accelerator） */
    public int chargeRings = 4;
    public float ringRadBase = 60f, ringRadSpacing = 25f, ringRadPow = 1.6f, ringStroke = 3f, ringSpeedup = 1.4f, chargeRingMerge = 2f;
    public float ringHandleTilt = 0.8f, ringHandleLen = 30f;

    public TextureRegion selectArrowRegion;

    public FusionCore(String name){
        super(name);
        update = true;
        solid = true;
        hasItems = true;
        acceptsItems = true;
        configurable = true;
        saveConfig = false;
        canOverdrive = false;
        emitLight = true;
        lightRadius = 90f;
        lightColor = heatColor;
        flags = EnumSet.of(BlockFlag.reactor, BlockFlag.generator);

        explosionRadius = 12;
        explosionDamage = 2000;
        explosionMinWarmup = 0.3f;
        explodeEffect = Fx.impactReactorExplosion;
        explodeSound = Sounds.explosionReactor2;
        ambientSound = Sounds.loopPulse;
        ambientSoundVolume = 0.12f;

        config(Integer.class, (FusionCoreBuild build, Integer value) -> {
            if(value != null && value == 1){
                build.tryStart();
            }else{
                build.stop();
            }
        });
    }

    public static void loadContent(){
        if(loaded) return;
        loaded = true;

        MrItems.load();

        blueprint = new FusionBlueprint("fusion-blueprint"){{
            size = 2;
            health = 800;
            armor = 2f;
            requirements(Category.power, with(
                    tungstenAlloy, 100,
                    borosilicateGlass, 80,
                    circuitBoard, 60
            ));
        }};

        core = new FusionCore("fusion-core"){{
            size = 4;
            health = 7200;
            armor = 6f;
            startupItems = with(
                    uraniumOre, 2000,
                    plutonium, 1200,
                    tungstenAlloy, 1500,
                    lithiumBattery, 1000,
                    circuitBoard, 1200
            );
            itemCapacity = 0;
            for(ItemStack stack : startupItems) itemCapacity += stack.amount;

            powerProduction = 240f;
            heatOutput = 120f;
            powerBufferRequirement = 1_000_000f;
            igniteDuration = 300f;

            requirements(Category.power, with(
                    molybdenumOre, 1500,
                    tungstenAlloy, 1200,
                    lithiumBattery, 800,
                    circuitBoard, 900,
                    borosilicateGlass, 600
            ));
        }};

        pipe = new FusionPipe("fusion-pipe"){{
            size = 2;
            health = 1400;
            armor = 4f;
            requirements(Category.power, with(
                    tungstenAlloy, 120,
                    borosilicateGlass, 60,
                    lithiumBattery, 40,
                    circuitBoard, 50
            ));
        }};

        // 由核心坐标系推导蓝图坐标系，保证两处布局完全一致
        blueprint.coreOffsetX = -blueprintOffsetX;
        blueprint.coreOffsetY = -blueprintOffsetY;
        blueprint.pipeOffsets = new int[pipeCount][2];
        for(int i = 0; i < pipeCount; i++){
            blueprint.pipeOffsets[i][0] = pipeOffsets[i][0] + blueprint.coreOffsetX;
            blueprint.pipeOffsets[i][1] = pipeOffsets[i][1] + blueprint.coreOffsetY;
        }

        if(!headless){
            // 蓝图幽灵独立于建筑自身的绘制范围，避免蓝图本体离开屏幕后幽灵消失
            Events.run(Trigger.draw, () -> {
                if(state == null || state.isMenu() || world == null) return;
                Draw.draw(Layer.blockOver, () -> {
                    for(Building b : Groups.build){
                        if(b instanceof FusionBlueprint.FusionBlueprintBuild bb && bb.isValid()){
                            if(!Core.camera.bounds(Tmp.r1).overlaps(bb.x - 8f * tilesize, bb.y - 8f * tilesize, 16f * tilesize, 16f * tilesize)) continue;
                            bb.drawGhosts();
                        }
                    }
                });
            });

            // 点击蓝图幽灵：放大并显示建筑名称
            Events.on(TapEvent.class, e -> {
                if(state == null || state.isMenu() || e.tile == null || e.player == null || !e.player.isLocal()) return;
                // 建造模式下点击用于放置建筑，不拦截
                if(control.input.block != null) return;

                FusionBlueprint.FusionBlueprintBuild hit = null;
                for(Building b : Groups.build){
                    if(b instanceof FusionBlueprint.FusionBlueprintBuild bb && bb.isValid() && bb.selectAt(e.tile.x, e.tile.y)){
                        hit = bb;
                        break;
                    }
                }
                for(Building b : Groups.build){
                    if(b instanceof FusionBlueprint.FusionBlueprintBuild bb && bb != hit){
                        bb.clearSelection();
                    }
                }
            });
        }
    }

    @Override
    public void load(){
        super.load();
        if(!Core.atlas.has(name)){
            region = Core.atlas.find("impact-reactor");
        }
        selectArrowRegion = Core.atlas.find("select-arrow-small");
    }

    @Override
    public void loadIcon(){
        super.loadIcon();
        if(!Core.atlas.has(name)){
            fullIcon = Core.atlas.find("impact-reactor");
            uiIcon = fullIcon;
        }
    }

    @Override
    public void drawPlanRegion(BuildPlan plan, Eachable<BuildPlan> list){
        float s = size * tilesize;
        Draw.rect(fullIcon, plan.drawx(), plan.drawy(), s, s);
        drawPlanConfig(plan, list);
    }

    @Override
    public boolean outputsItems(){
        return false;
    }

    @Override
    public boolean consumesItem(Item item){
        return startupAmount(item) > 0;
    }

    public int startupAmount(Item item){
        for(ItemStack stack : startupItems){
            if(stack.item == item) return stack.amount;
        }
        return 0;
    }

    @Override
    public void setStats(){
        super.setStats();
        stats.add(Stat.input, StatValues.items(startupItems));
        stats.add(Stat.output, heatOutput, StatUnit.heatUnits);
    }

    @Override
    public void setBars(){
        super.setBars();

        addBar("heat", (FusionCoreBuild b) -> new Bar("bar.heat", Color.white,
                () -> b.heat / Math.max(heatOutput, 0.001f)));

        addBar("fusionProgress", (FusionCoreBuild b) -> new Bar(
                () -> b.statusText(),
                () -> heatColor,
                () -> b.progressFraction()
        ));

        if(powerBufferRequirement > 0f){
            addBar("powerBufferRequirement", (FusionCoreBuild b) -> new Bar(
                    () -> Core.bundle.format("bar.powerbuffer",
                            UI.formatAmount((long)b.power.graph.getBatteryStored()),
                            UI.formatAmount((long)powerBufferRequirement)),
                    () -> Pal.powerBar,
                    () -> b.power.graph.getBatteryStored() / powerBufferRequirement
            ));
        }
    }

    @Override
    public void drawPlace(int x, int y, int rotation, boolean valid){
        super.drawPlace(x, y, rotation, valid);

        // 放置核心时显示周围管道位置的蓝图（半透明缩小的建筑贴图）
        if(pipe == null) return;
        float alpha = valid ? 1f : 0.4f;
        for(int[] o : pipeOffsets){
            FusionBlueprint.drawGhostAt(x + o[0], y + o[1], pipe, 0f, alpha, null);
        }
        Draw.reset();
    }

    public class FusionCoreBuild extends GeneratorBuild implements HeatBlock {
        public boolean running;
        public boolean igniting;
        public float igniteTime;
        public float warmup;
        public float heat;
        public float totalProgress;
        public float fxTimer;

        public boolean hasPipe(int dx, int dy){
            int px = tile.x + dx, py = tile.y + dy;
            Tile t = world.tile(px, py);
            return t != null && t.build != null && t.build.block == FusionCore.pipe
                    && t.build.tileX() == px && t.build.tileY() == py;
        }

        public int moduleCount(){
            int count = 0;
            for(int[] o : pipeOffsets){
                if(hasPipe(o[0], o[1])) count++;
            }
            return count;
        }

        public boolean allModulesPresent(){
            return moduleCount() == pipeCount;
        }

        public boolean hasPowerBuffer(){
            return powerBufferRequirement <= 0f || (power != null && power.graph.getBatteryStored() >= powerBufferRequirement - 0.0001f);
        }

        public boolean canStart(){
            return !running && !igniting && allModulesPresent() && items.has(startupItems, 1f) && hasPowerBuffer();
        }

        /** 点火/运行强度 0~1，供管道模块同步发光。 */
        public float glow(){
            if(running) return Mathf.clamp(warmup);
            if(igniting) return Mathf.clamp(igniteTime / igniteDuration);
            return 0f;
        }

        public float progressFraction(){
            if(running) return Mathf.clamp(warmup);
            if(igniting) return Mathf.clamp(igniteTime / igniteDuration);
            return moduleCount() / (float)pipeCount;
        }

        public String statusText(){
            if(running) return Core.bundle.get("mirror-world.fusion.status.running");
            if(igniting) return Core.bundle.get("mirror-world.fusion.status.igniting");
            if(!allModulesPresent()) return Core.bundle.format("mirror-world.fusion.status.modules", moduleCount(), pipeCount);
            if(!items.has(startupItems, 1f)) return Core.bundle.get("mirror-world.fusion.status.items");
            if(!hasPowerBuffer()) return Core.bundle.get("mirror-world.fusion.status.power");
            return Core.bundle.get("mirror-world.fusion.status.ready");
        }

        public void tryStart(){
            if(!canStart()) return;

            for(ItemStack stack : startupItems){
                items.remove(stack.item, stack.amount);
            }
            if(power != null && powerBufferRequirement > 0f){
                power.graph.useBatteries(powerBufferRequirement);
            }

            igniting = true;
            igniteTime = 0f;
            fxTimer = 0f;

            Sounds.acceleratorCharge.at(this);
            Sounds.acceleratorConstruct.at(this);
            CoreLauncher.whiteConstruct.at(x, y, block.size);
            Effect.shake(6f, 10f, this);
        }

        public void stop(){
            if(!running && !igniting) return;
            running = false;
            igniting = false;
            igniteTime = 0f;
        }

        @Override
        public void updateTile(){
            boolean modules = allModulesPresent();

            if((running || igniting) && !modules){
                stop();
            }

            if(igniting){
                igniteTime += Time.delta;

                fxTimer += delta();
                if(fxTimer >= 30f){
                    fxTimer -= 30f;
                    CoreLauncher.whiteConstruct.at(x, y, block.size);
                }

                if(Mathf.chanceDelta(0.10f)){
                    float a = Mathf.random(360f);
                    Lightning.create(team, heatColor, 0f,
                            x + Angles.trnsx(a, 16f), y + Angles.trnsy(a, 16f), a, (int)Mathf.random(4f, 16f));
                }

                if(igniteTime >= igniteDuration){
                    igniting = false;
                    running = true;
                    warmup = 0f;

                    Sounds.acceleratorLaunch.at(this);
                    CoreLauncher.whiteLaunchRing.at(x, y);
                    Effect.shake(10f, 14f, this);
                    for(int i = 0; i < 20; i++){
                        float a = Mathf.random(360f);
                        Lightning.create(team, heatColor, 0f,
                                x + Angles.trnsx(a, 22f), y + Angles.trnsy(a, 22f), a, (int)Mathf.random(5f, 25f));
                    }
                }
            }

            if(running && modules){
                warmup = Mathf.approachDelta(warmup, 1f, warmupSpeed);
                if(warmup >= 0.999f) warmup = 1f;
                totalProgress += warmup * Time.delta;
            }else{
                warmup = Mathf.approachDelta(warmup, 0f, 0.03f);
            }

            productionEfficiency = running ? Mathf.pow(warmup, 2f) : 0f;
            heat = Mathf.approachDelta(heat, heatOutput * productionEfficiency, 0.02f);
        }

        @Override
        public void draw(){
            float z = Draw.z();
            float s = block.size * tilesize;
            float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 18f, 1f);
            float glow = glow();
            float status = Mathf.clamp(heat / Math.max(heatOutput, 0.001f));

            drawBase(s, status, pulse);
            drawChamber(s, glow, pulse);

            if(igniting){
                drawChargeRings(Mathf.clamp(igniteTime / igniteDuration));
            }

            Draw.reset();
            Draw.z(z);
        }

        private void drawBase(float s, float status, float pulse){
            float half = s / 2f;

            Draw.color(Pal.darkestMetal);
            Fill.rect(x, y, s - 1f, s - 1f);
            Draw.color(Pal.darkMetal);
            Fill.rect(x, y, s - 3f, s - 3f);
            Draw.color(Pal.darkerMetal);
            Fill.rect(x, y, s - 7f, s - 7f);

            // 四角队伍色装甲片
            float plate = s * 0.20f;
            float poff = half - plate / 2f - 1.5f;
            Draw.color(Tmp.c1.set(Pal.darkestMetal).lerp(team.color, 0.55f + 0.25f * status));
            for(int i = 0; i < 4; i++){
                float sx = (i % 2 == 0) ? -1f : 1f;
                float sy = (i / 2 == 0) ? -1f : 1f;
                Fill.rect(x + sx * poff, y + sy * poff, plate, plate);
            }

            // 对角结构线
            Draw.color(Pal.darkOutline);
            Lines.stroke(1.1f);
            Lines.line(x - half + 4f, y - half + 4f, x + half - 4f, y + half - 4f);
            Lines.line(x - half + 4f, y + half - 4f, x + half - 4f, y - half + 4f);

            // 中央腔体方框
            float inner = s * 0.5f;
            Draw.color(Pal.darkestMetal);
            Fill.rect(x, y, inner, inner);
            Draw.color(Tmp.c1.set(blueprintColor).lerp(heatColor, status), 0.65f + 0.25f * pulse);
            Lines.stroke(1.5f);
            Lines.rect(x - inner / 2f, y - inner / 2f, inner, inner);
        }

        private void drawChamber(float s, float glow, float pulse){
            float coreR = s * 0.18f;
            float sec = (running ? totalProgress : Time.time) / 60f;

            if(glow > 0.01f){
                Blending prev = Draw.getBlend();
                Draw.blend(Blending.additive);
                Draw.color();
                Fill.light(x, y, 16, s * 0.55f * (0.55f + 0.45f * glow),
                        Tmp.c1.set(heatColor).a(0.55f * glow), Color.clear);
                Draw.blend(prev);
            }

            Draw.z(Layer.bullet - 0.0001f);

            float vis = Math.max(glow, igniting ? 0.5f : 0f);
            if(vis > 0.01f){
                Draw.color(heatColor, 0.85f * vis);
                Lines.stroke(2.4f * vis);
                Lines.square(x, y, coreR * 1.55f, 45f + sec * 40f);
                Lines.stroke(1.6f * vis);
                Lines.square(x, y, coreR * 1.05f, 45f - sec * 55f);
                Draw.color(Color.white, 0.85f * vis);
                Fill.poly(x, y, 4, coreR * 0.55f * (0.82f + 0.18f * pulse), 45f + sec * 30f);
            }else{
                Draw.color(blueprintColor, 0.22f + 0.10f * pulse);
                Lines.stroke(1.2f);
                Lines.square(x, y, coreR * 1.25f, 45f);
            }

            // 运行时的上升几何火花
            if(running && glow > 0.05f){
                for(int i = 0; i < 6; i++){
                    float p = (Time.time / 90f + i / 6f) % 1f;
                    float ang = i * 60f + Time.time * 0.05f;
                    float rad = s * 0.18f + p * s * 0.35f;
                    float px = x + Angles.trnsx(ang, rad * 0.4f);
                    float py = y + p * s * 0.55f;
                    Draw.color(heatColor, (1f - p) * 0.65f * glow);
                    Fill.poly(px, py, 4, 1.3f + 1.2f * (1f - p), 45f);
                }
            }
        }

        private void drawChargeRings(float chargeFin){
            float scale = block.size / 4f;
            float chargeFout = 1f - chargeFin;
            float spacing = 1f / (chargeRings + chargeRingMerge);

            for(int i = 0; i < chargeRings; i++){
                float cfin = Mathf.clamp((chargeFout * ringSpeedup - spacing * i) / (spacing * (1f + chargeRingMerge)));
                if(cfin > 0f){
                    drawRing((ringRadBase + ringRadSpacing * Mathf.pow(i, ringRadPow)) * scale, cfin);
                }
            }
        }

        private void drawRing(float radius, float fin){
            Draw.z(Layer.effect);

            float fout = 1f - fin;
            float rotate = Interp.pow4In.apply(fout) * 90f;
            float rad = radius + 20f * Interp.pow4In.apply(fout);

            Lines.stroke(ringStroke * fin, Color.white);
            Draw.color(Color.white, fin);

            for(int i = 0; i < 4; i++){
                float angle = i * 90f + 45f + rotate;
                Lines.beginLine();
                Lines.linePoint(Tmp.v1.trns(angle - ringHandleLen, rad * ringHandleTilt).add(x, y));
                Lines.linePoint(Tmp.v2.trns(angle, rad).add(x, y));
                Lines.linePoint(Tmp.v3.trns(angle + ringHandleLen, rad * ringHandleTilt).add(x, y));
                Lines.endLine();
            }

            for(int i = 0; i < 4; i++){
                float angle = i * 90f + rotate;
                float px = x + Angles.trnsx(angle, rad), py = y + Angles.trnsy(angle, rad);
                if(selectArrowRegion != null && selectArrowRegion.found()){
                    Draw.scl(fin);
                    Draw.rect(selectArrowRegion, px, py, angle + 180f + 45f);
                    Draw.scl();
                }else{
                    Drawf.tri(px, py, 4f * fin, 8f * fin, angle + 180f);
                }
            }
        }

        @Override
        public void drawLight(){
            float g = glow();
            if(g > 0.01f){
                Drawf.light(x, y, lightRadius * (0.5f + 0.5f * g), heatColor, 0.8f * g);
            }
        }

        @Override
        public float warmup(){
            return warmup;
        }

        @Override
        public float totalProgress(){
            return totalProgress;
        }

        @Override
        public float ambientVolume(){
            return Mathf.clamp(warmup);
        }

        @Override
        public float heat(){
            return heat;
        }

        @Override
        public float heatFrac(){
            return heat / Math.max(heatOutput, 0.001f);
        }

        @Override
        public double sense(LAccess sensor){
            if(sensor == LAccess.heat) return heat;
            return super.sense(sensor);
        }

        @Override
        public int getMaximumAccepted(Item item){
            return startupAmount(item);
        }

        @Override
        public boolean acceptItem(Building source, Item item){
            return startupAmount(item) > 0 && items.get(item) < getMaximumAccepted(item);
        }

        @Override
        public void buildConfiguration(Table table){
            table.defaults().pad(3f);

            table.label(() -> Core.bundle.get("mirror-world.fusion.title")).padBottom(4f).row();
            table.label(() -> statusText()).row();
            table.label(() -> Core.bundle.format("mirror-world.fusion.modules", moduleCount(), pipeCount)).row();

            table.table(req -> {
                int i = 0;
                for(ItemStack stack : startupItems){
                    req.image(stack.item.uiIcon).size(iconSmall).padRight(3f);
                    req.label(() -> (items.get(stack.item) >= stack.amount ? "[lightgray]" : "[scarlet]")
                            + items.get(stack.item) + "[lightgray]/" + stack.amount).padRight(8f);
                    if(++i % 2 == 0) req.row();
                }
            }).padTop(4f).row();

            table.label(() -> Core.bundle.format("mirror-world.fusion.powerbuffer",
                    UI.formatAmount((long)(power == null ? 0f : power.graph.getBatteryStored())),
                    UI.formatAmount((long)powerBufferRequirement))).row();

            if(running || igniting){
                table.button(Core.bundle.get("mirror-world.fusion.stop"), Icon.cancel, () -> configure(0))
                        .size(200f, 44f).padTop(6f).row();
            }else{
                table.button(Core.bundle.get("mirror-world.fusion.start"), Icon.play, () -> configure(1))
                        .disabled(b -> !canStart()).size(200f, 44f).padTop(6f).row();
            }
        }

        @Override
        public byte version(){
            return 1;
        }

        @Override
        public void write(Writes write){
            super.write(write);
            write.b(running ? 1 : 0);
            write.f(warmup);
            write.f(heat);
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            if(revision >= 1){
                running = read.b() != 0;
                warmup = read.f();
                heat = read.f();
            }
        }
    }

    /** 聚变管道模块：2x2 的约束管道，按蓝图放置在核心周围。 */
    public static class FusionPipe extends Block {

        public FusionPipe(String name){
            super(name);
            update = false;
            solid = true;
            squareSprite = false;
        }

        @Override
        public void load(){
            super.load();
            if(!Core.atlas.has(name)){
                region = Core.atlas.find("small-heat-redirector");
            }
        }

        @Override
        public void loadIcon(){
            super.loadIcon();
            if(!Core.atlas.has(name)){
                fullIcon = Core.atlas.find("small-heat-redirector");
                uiIcon = fullIcon;
            }
        }

        @Override
        public void drawPlanRegion(BuildPlan plan, Eachable<BuildPlan> list){
            float s = size * tilesize;
            Draw.rect(fullIcon, plan.drawx(), plan.drawy(), s, s);
            drawPlanConfig(plan, list);
        }

        public class FusionPipeBuild extends Building {

            /** 寻找邻近的聚变核心（管道放在核心周围 3~5 格内）。 */
            public FusionCore.FusionCoreBuild nearbyCore(){
                for(int dx = -6; dx <= 6; dx++){
                    for(int dy = -6; dy <= 6; dy++){
                        Tile t = world.tile(tile.x + dx, tile.y + dy);
                        if(t != null && t.build instanceof FusionCore.FusionCoreBuild fc){
                            return fc;
                        }
                    }
                }
                return null;
            }

            @Override
            public void draw(){
                float z = Draw.z();
                float s = block.size * tilesize;
                float half = s / 2f;
                float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 16f, 1f);

                FusionCore.FusionCoreBuild core = nearbyCore();
                float glow = core != null ? core.glow() : 0f;

                // 几何矢量底座
                Draw.color(Pal.darkestMetal);
                Fill.rect(x, y, s - 1f, s - 1f);
                Draw.color(Pal.darkMetal);
                Fill.rect(x, y, s - 3f, s - 3f);
                Draw.color(Pal.darkerMetal);
                Fill.rect(x, y, s - 6f, s - 6f);

                float plate = s * 0.18f;
                float poff = half - plate / 2f - 1.5f;
                Draw.color(Tmp.c1.set(Pal.darkestMetal).lerp(team.color, 0.6f));
                for(int i = 0; i < 4; i++){
                    float sx = (i % 2 == 0) ? -1f : 1f;
                    float sy = (i / 2 == 0) ? -1f : 1f;
                    Fill.rect(x + sx * poff, y + sy * poff, plate, plate);
                }

                // 管道约束线圈（嵌套方框 + 对角结构线）
                Draw.color(Tmp.c1.set(FusionCore.FUSION_BLUE).lerp(FusionCore.FUSION_HEAT, glow), 0.65f + 0.25f * pulse);
                Lines.stroke(1.4f);
                Lines.rect(x - s * 0.30f, y - s * 0.30f, s * 0.60f, s * 0.60f);
                Lines.stroke(1.0f);
                Lines.rect(x - s * 0.16f, y - s * 0.16f, s * 0.32f, s * 0.32f);

                Draw.color(FusionCore.FUSION_BLUE, 0.35f + 0.25f * glow);
                Lines.stroke(1f);
                Lines.line(x - half + 4f, y - half + 4f, x + half - 4f, y + half - 4f);
                Lines.line(x - half + 4f, y + half - 4f, x + half - 4f, y - half + 4f);

                if(glow > 0.01f){
                    Draw.color(FusionCore.FUSION_HEAT, 0.55f * glow);
                    Lines.stroke(2.2f * glow);
                    Lines.rect(x - s * 0.36f, y - s * 0.36f, s * 0.72f, s * 0.72f);
                    Draw.color(Color.white, 0.75f * glow);
                    Fill.poly(x, y, 4, s * 0.12f * (0.85f + 0.15f * pulse), 45f);
                }

                Draw.reset();
                Draw.z(z);
            }
        }
    }

    /** 聚变蓝图模块：2x2 的建造标记，显示需要放置的核心与管道，全部建好后自动爆炸。 */
    public static class FusionBlueprint extends Block {

        /** 需要的核心模块相对蓝图原点的偏移（核心 4x4，原点为中心 tile）。 */
        public int coreOffsetX = 0, coreOffsetY = -3;
        /** 需要的管道模块相对蓝图原点的偏移（管道 2x2，原点即左下角 tile）。 */
        public int[][] pipeOffsets = {};

        public FusionBlueprint(String name){
            super(name);
            update = true;
            solid = true;
            hasItems = false;
            acceptsItems = false;
            configurable = false;
            saveConfig = false;
            canOverdrive = false;
            rotate = false;
            squareSprite = false;
        }

        @Override
        public void load(){
            super.load();
            if(!Core.atlas.has(name)){
                region = Core.atlas.find("small-heat-redirector");
            }
        }

        @Override
        public void loadIcon(){
            super.loadIcon();
            if(!Core.atlas.has(name)){
                fullIcon = Core.atlas.find("small-heat-redirector");
                uiIcon = fullIcon;
            }
        }

        @Override
        public void drawPlanRegion(BuildPlan plan, Eachable<BuildPlan> list){
            float s = size * tilesize;
            Draw.rect(fullIcon, plan.drawx(), plan.drawy(), s, s);
            drawPlanConfig(plan, list);
        }

        @Override
        public boolean canPlaceOn(Tile tile, Team team, int rotation){
            if(!super.canPlaceOn(tile, team, rotation)) return false;
            return layoutFree(tile.x, tile.y);
        }

        @Override
        public void drawPlace(int x, int y, int rotation, boolean valid){
            super.drawPlace(x, y, rotation, valid);

            float alpha = valid ? 1f : 0.4f;
            if(core != null){
                drawGhostAt(x + coreOffsetX, y + coreOffsetY, core, 0f, alpha, null);
            }
            if(pipe != null){
                for(int[] o : pipeOffsets){
                    drawGhostAt(x + o[0], y + o[1], pipe, 0f, alpha, null);
                }
            }
            if(!layoutFree(x, y)){
                drawPlaceText(Core.bundle.get("mirror-world.fusion.needspace"), x, y, false);
            }
            Draw.reset();
        }

        /** 蓝图所需的整片区域是否都可建造（无建筑、无墙体、无深水）。 */
        public boolean layoutFree(int bx, int by){
            if(!areaFree(bx, by, 2)) return false;
            if(core != null && !areaFree(bx + coreOffsetX - (core.size - 1) / 2, by + coreOffsetY - (core.size - 1) / 2, core.size)) return false;
            for(int[] o : pipeOffsets){
                if(!areaFree(bx + o[0], by + o[1], 2)) return false;
            }
            return true;
        }

        private boolean areaFree(int fx, int fy, int size){
            for(int x = fx; x < fx + size; x++){
                for(int y = fy; y < fy + size; y++){
                    Tile t = world.tile(x, y);
                    if(t == null) return false;
                    if(t.block() != Blocks.air || t.build != null) return false;
                    if(t.floor().isDeep() || !t.floor().placeableOn) return false;
                }
            }
            return true;
        }

        /**
         * 以建筑原点 tile (ox, oy) 为中心绘制建筑贴图幽灵：
         * 默认 0.72 倍大小、50% 透明度；selectLerp 接近 1 时放大并显示建筑名称。
         */
        public static void drawGhostAt(int ox, int oy, Block block, float selectLerp, float alphaMul, String name){
            if(block == null) return;

            int size = block.size;
            float cx = (ox + (size % 2 == 0 ? 0.5f : 0f)) * tilesize;
            float cy = (oy + (size % 2 == 0 ? 0.5f : 0f)) * tilesize;
            float base = size * tilesize;

            float scale = Mathf.lerp(0.72f, 1.08f, selectLerp) * (1f + 0.03f * selectLerp * Mathf.absin(Time.time, 12f, 1f));
            float alpha = Mathf.lerp(0.5f, 1f, selectLerp) * alphaMul;

            Draw.color(Color.white, alpha);
            Draw.rect(block.fullIcon, cx, cy, base * scale, base * scale);

            if(selectLerp > 0.01f){
                Draw.color(Color.white, 0.85f * selectLerp * alphaMul);
                Lines.stroke(1.2f);
                Lines.rect(cx - base * 0.5f, cy - base * 0.5f, base, base);

                if(name != null){
                    Draw.z(Layer.blockOver + 0.1f);
                    float old = Drawf.text();
                    Drawf.text(name, cx, cy + base * 0.5f + 8f,
                            Tmp.c1.set(Color.white).a(selectLerp * alphaMul),
                            0.9f * (Scl.scl(4f) / renderer.getDisplayScale()));
                    Draw.z(old);
                }
            }
        }

        public class FusionBlueprintBuild extends Building {
            public int selectedIndex = -1;
            public float[] selectLerps = new float[1 + pipeOffsets.length];

            public boolean hasAt(Block req, int ox, int oy){
                if(req == null) return false;
                Tile t = world.tile(ox, oy);
                if(t == null || t.build == null) return false;
                Building b = t.build;
                return b.block == req && b.tileX() == ox && b.tileY() == oy;
            }

            public boolean isSatisfied(int index){
                if(index == 0){
                    return hasAt(core, tile.x + coreOffsetX, tile.y + coreOffsetY);
                }
                int[] o = pipeOffsets[index - 1];
                return hasAt(pipe, tile.x + o[0], tile.y + o[1]);
            }

            public boolean allPlaced(){
                for(int i = 0; i < selectLerps.length; i++){
                    if(!isSatisfied(i)) return false;
                }
                return true;
            }

            /** 点击检测：命中的是某个尚未放置的蓝图位置，则选中并返回 true。 */
            public boolean selectAt(int tx, int ty){
                for(int i = 0; i < selectLerps.length; i++){
                    if(isSatisfied(i)) continue;
                    Block req = i == 0 ? core : pipe;
                    if(req == null) continue;
                    int ox = i == 0 ? tile.x + coreOffsetX : tile.x + pipeOffsets[i - 1][0];
                    int oy = i == 0 ? tile.y + coreOffsetY : tile.y + pipeOffsets[i - 1][1];
                    int s = req.size;
                    int minX = ox - (s - 1) / 2, minY = oy - (s - 1) / 2;
                    if(tx >= minX && tx < minX + s && ty >= minY && ty < minY + s){
                        selectedIndex = i;
                        return true;
                    }
                }
                return false;
            }

            public void clearSelection(){
                selectedIndex = -1;
            }

            @Override
            public void updateTile(){
                if(!net.client() && allPlaced()){
                    complete();
                    return;
                }

                if(selectedIndex >= 0 && isSatisfied(selectedIndex)){
                    selectedIndex = -1;
                }
                for(int i = 0; i < selectLerps.length; i++){
                    selectLerps[i] = Mathf.lerpDelta(selectLerps[i], i == selectedIndex ? 1f : 0f, 0.25f);
                }
            }

            /** 全部按蓝图建好：自动爆炸并播放白色特效，随后移除蓝图模块。 */
            public void complete(){
                whiteExplosion.at(x, y);
                CoreLauncher.whiteLaunchRing.at(x, y);
                CoreLauncher.whiteConstruct.at(x, y, block.size);
                Sounds.blockExplode2.at(x, y);
                Effect.shake(5f, 8f, this);
                Call.removeTile(tile);
            }

            public void drawGhosts(){
                if(core == null || pipe == null) return;

                float z = Draw.z();
                Draw.z(Layer.blockOver);
                for(int i = 0; i < selectLerps.length; i++){
                    if(isSatisfied(i)) continue;
                    Block req = i == 0 ? core : pipe;
                    int ox = i == 0 ? tile.x + coreOffsetX : tile.x + pipeOffsets[i - 1][0];
                    int oy = i == 0 ? tile.y + coreOffsetY : tile.y + pipeOffsets[i - 1][1];
                    drawGhostAt(ox, oy, req, selectLerps[i], 1f, req.localizedName);
                }
                Draw.reset();
                Draw.z(z);
            }

            @Override
            public void draw(){
                float z = Draw.z();
                float s = block.size * tilesize;
                float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 18f, 1f);

                // 几何矢量底座
                Draw.color(Pal.darkestMetal);
                Fill.rect(x, y, s - 1f, s - 1f);
                Draw.color(Pal.darkMetal);
                Fill.rect(x, y, s - 3f, s - 3f);
                Draw.color(Pal.darkerMetal);
                Fill.rect(x, y, s - 6f, s - 6f);

                // 蓝图方框与四角角标
                Draw.color(Color.white, 0.45f + 0.35f * pulse);
                Lines.stroke(1.2f);
                Lines.rect(x - s * 0.32f, y - s * 0.32f, s * 0.64f, s * 0.64f);

                Lines.stroke(2f);
                float c = s * 0.14f, h = s * 0.42f;
                for(int i = 0; i < 4; i++){
                    float sx = (i % 2 == 0) ? -1f : 1f;
                    float sy = (i / 2 == 0) ? -1f : 1f;
                    float px = x + sx * h, py = y + sy * h;
                    Lines.line(px, py, px - sx * c, py);
                    Lines.line(px, py, px, py - sy * c);
                }

                // 中央菱形标记
                Draw.color(Color.white, 0.7f + 0.3f * pulse);
                Fill.poly(x, y, 4, s * 0.14f, 45f);

                Draw.reset();
                Draw.z(z);
            }
        }
    }
}
