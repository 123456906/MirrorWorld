package MirrorWorld.content;

import arc.Core;
import arc.func.*;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.math.Angles;
import arc.math.Interp;
import arc.math.Mathf;
import arc.scene.ui.layout.Table;
import arc.struct.*;
import arc.util.Eachable;
import arc.util.Time;
import arc.util.Tmp;
import arc.util.io.Reads;
import arc.util.io.Writes;
import mindustry.content.Fx;
import mindustry.core.UI;
import mindustry.entities.*;
import mindustry.entities.units.*;
import mindustry.gen.Building;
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
 * 可控核聚变：聚变核心（3x3）+ 四角聚变约束模块（2x2）。
 *
 * 玩法：
 *   1. 先放下聚变核心，核心会在四角显示缺失模块的几何矢量蓝图（不绘制建筑贴图）；
 *   2. 玩家需要手动在四角放上 4 个聚变约束模块；
 *   3. 向核心输入大量聚变燃料，并让电网储存 1,000,000 电力；
 *   4. 在核心面板点击「启动聚变」，消耗燃料与电网储能并进入点火流程；
 *   5. 点火完成后持续输出大量电力（{@link #powerProduction}）与热量（{@link #heatOutput}）。
 *
 * 视觉参考原版 Accelerator / ImpactReactor：全直角几何矢量底座、旋转方框与箭头、
 * 充能环、闪电与加色辉光，不绘制任何自定义贴图。
 */
public class FusionCore extends PowerGenerator {

    public static final Color FUSION_HEAT = Color.valueOf("ffffff");
    public static final Color FUSION_BLUE = Color.valueOf("ffffff");

    public static FusionCore core;
    public static FusionModule module;

    private static boolean loaded;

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

        core = new FusionCore("fusion-core"){{
            size = 3;
            health = 5200;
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

        module = new FusionModule("fusion-module"){{
            size = 2;
            health = 1400;
            armor = 4f;
            requirements(Category.power, with(
                    tungstenAlloy, 300,
                    borosilicateGlass, 150,
                    lithiumBattery, 100,
                    circuitBoard, 120
            ));
        }};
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

        if(module == null) return;
        float cx = x * tilesize + offset;
        float cy = y * tilesize + offset;
        float dist = 2.5f * tilesize;
        float ghostSize = module.size * tilesize;
        float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 18f, 1f);
        float z = Draw.z();

        for(int i = 0; i < 4; i++){
            float sx = (i % 2 == 0) ? -1f : 1f;
            float sy = (i / 2 == 0) ? -1f : 1f;
            Draw.z(z);
            drawGhostModule(cx + sx * dist, cy + sy * dist, ghostSize, pulse, valid ? 1f : 0.55f, cx, cy);
        }
        Draw.reset();
        Draw.z(z);
    }

    /** 在指定位置绘制一个约束模块的蓝图幽灵（纯几何矢量描边，不绘制建筑贴图）。 */
    private void drawGhostModule(float gx, float gy, float s, float pulse, float alpha, float coreX, float coreY){
        if(module == null) return;

        Draw.color(blueprintColor, (0.10f + 0.06f * pulse) * alpha);
        Fill.rect(gx, gy, s, s);

        Draw.color(blueprintColor, (0.55f + 0.25f * pulse) * alpha);
        Lines.stroke(1.2f);
        Lines.rect(gx - s / 2f, gy - s / 2f, s, s);

        Lines.stroke(2.2f);
        float c = s * 0.22f;
        float h = s / 2f;
        for(int i = 0; i < 4; i++){
            float sx = (i % 2 == 0) ? -1f : 1f;
            float sy = (i / 2 == 0) ? -1f : 1f;
            float px = gx + sx * h, py = gy + sy * h;
            Lines.line(px, py, px - sx * c, py);
            Lines.line(px, py, px, py - sy * c);
        }

        // 模块的几何蓝图标记：嵌套方框 + 菱形，不使用建筑贴图
        Draw.color(blueprintColor, (0.35f + 0.20f * pulse) * alpha);
        Lines.stroke(1.1f);
        Lines.square(gx, gy, s * 0.24f, 45f);
        Lines.rect(gx - s * 0.16f, gy - s * 0.16f, s * 0.32f, s * 0.32f);
        Draw.color(blueprintColor, (0.50f + 0.30f * pulse) * alpha);
        Fill.poly(gx, gy, 4, s * 0.10f, 45f);

        // 手动绘制虚线连接到核心（不依赖 Drawf.dashLine 的版本差异）
        Draw.color(blueprintColor, 0.45f * alpha);
        Lines.stroke(1f);
        int segments = 8;
        float dx = (coreX - gx) / segments, dy = (coreY - gy) / segments;
        for(int i = 0; i < segments; i += 2){
            Lines.line(gx + dx * i, gy + dy * i, gx + dx * (i + 1), gy + dy * (i + 1));
        }
    }

    public class FusionCoreBuild extends GeneratorBuild implements HeatBlock {
        public boolean running;
        public boolean igniting;
        public float igniteTime;
        public float warmup;
        public float heat;
        public float totalProgress;
        public float fxTimer;

        public int moduleCount(){
            int count = 0;
            for(int i = 0; i < 4; i++){
                int sx = (i % 2 == 0) ? -1 : 1;
                int sy = (i / 2 == 0) ? -1 : 1;
                if(hasModule(sx, sy)) count++;
            }
            return count;
        }

        public boolean hasModule(int sx, int sy){
            int mx = tile.x + (sx < 0 ? -3 : 2);
            int my = tile.y + (sy < 0 ? -3 : 2);
            Tile t = world.tile(mx, my);
            return t != null && t.build instanceof FusionModule.FusionModuleBuild;
        }

        public boolean allModulesPresent(){
            return moduleCount() == 4;
        }

        public boolean hasPowerBuffer(){
            return powerBufferRequirement <= 0f || (power != null && power.graph.getBatteryStored() >= powerBufferRequirement - 0.0001f);
        }

        public boolean canStart(){
            return !running && !igniting && allModulesPresent() && items.has(startupItems, 1f) && hasPowerBuffer();
        }

        /** 点火/运行强度 0~1，供约束模块同步发光。 */
        public float glow(){
            if(running) return Mathf.clamp(warmup);
            if(igniting) return Mathf.clamp(igniteTime / igniteDuration);
            return 0f;
        }

        public float progressFraction(){
            if(running) return Mathf.clamp(warmup);
            if(igniting) return Mathf.clamp(igniteTime / igniteDuration);
            return moduleCount() / 4f;
        }

        public String statusText(){
            if(running) return Core.bundle.get("mirror-world.fusion.status.running");
            if(igniting) return Core.bundle.get("mirror-world.fusion.status.igniting");
            if(!allModulesPresent()) return Core.bundle.format("mirror-world.fusion.status.modules", moduleCount(), 4);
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

            // 缺失模块的蓝图幽灵
            if(!running && moduleCount() < 4 && FusionCore.module != null){
                float dist = 2.5f * tilesize;
                float ghostSize = FusionCore.module.size * tilesize;
                for(int i = 0; i < 4; i++){
                    int sx = (i % 2 == 0) ? -1 : 1;
                    int sy = (i / 2 == 0) ? -1 : 1;
                    if(!hasModule(sx, sy)){
                        Draw.z(z);
                        drawGhostModule(x + sx * dist, y + sy * dist, ghostSize, pulse, 1f, x, y);
                    }
                }
            }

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
            float scale = block.size / 7f;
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
            table.label(() -> Core.bundle.format("mirror-world.fusion.modules", moduleCount(), 4)).row();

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

    /** 聚变约束模块：放在核心四角的 2x2 结构件。 */
    public static class FusionModule extends Block {

        public FusionModule(String name){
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

        public class FusionModuleBuild extends Building {

            /** 寻找邻近的聚变核心（模块放在核心四角）。 */
            public FusionCore.FusionCoreBuild nearbyCore(){
                for(int dx = -3; dx <= 3; dx++){
                    for(int dy = -3; dy <= 3; dy++){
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

                // 约束线圈（嵌套方框 + 对角结构线）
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
}
