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
import arc.util.Time;
import arc.util.Tmp;
import arc.util.io.Reads;
import arc.util.io.Writes;
import mindustry.content.Blocks;
import mindustry.content.Fx;
import mindustry.entities.Effect;
import mindustry.entities.Lightning;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Icon;
import mindustry.gen.Sounds;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.graphics.Shaders;
import mindustry.type.Category;
import mindustry.type.ItemStack;
import mindustry.type.Sector;
import mindustry.ui.Bar;
import mindustry.ui.UI;
import mindustry.world.Block;
import mindustry.world.Tile;

import static MirrorWorld.content.MrItems.*;
import static mindustry.Vars.*;

/**
 * 核心发射器（四档）。
 *
 * 规则：
 *   1. 每张地图 / 每个区块最多只能建造同型号的一台，可随时拆除；
 *   2. 需要持续供电与供料，并在内部完成发射核心的构建（原版 Accelerator 的 blockbuild 进度）；
 *   3. 发射前要求电网中储存足够的电力缓冲（powerBufferRequirement）；
 *   4. 发射范围随型号变大：小型 1 跳、中型 2 跳、大型 3 跳、终极全星球；
 *   5. 每档只能发射不大于自身尺寸的核心（4/5/6/7，即 4x4、5x5、6x6、7x7 及以下）。
 *
 * 视觉与表现参考原版行星发射终端（Accelerator）：几何矢量底座（无圆角、不绘制贴图）、
 * 四向箭头叠层、核心构建预览、运转时的双层旋转方框与箭头、发射时的充能环与闪电。
 * 判定与存档逻辑在 {@link CoreLaunchers}。
 */
public class CoreLauncher extends Block {

    public static CoreLauncher small, medium, large, finalLauncher;

    private static boolean loaded;

    /** 档位：1 小 / 2 中 / 3 大 / 4 终极。 */
    public int launcherLevel = 1;
    /** 可发射的区块跳数；<= 0 表示整颗星球任意区块。 */
    public int sectorRange = 1;
    /** 可发射的核心最大边长（4 表示 4x4 及以下）。 */
    public int maxCoreSize = 4;

    /** 发射前需要电网储存的电力。 */
    public float powerBufferRequirement = 100_000f;
    /** 构建发射核心所需时间（帧，60 帧 = 1 秒）。 */
    public float buildDuration = 120f;
    /** 发射充能时长（帧）。 */
    public float chargeDuration = 220f;

    /** 暖色低饱和配色（与整体暖灰风格一致） */
    public Color glowColor = Color.valueOf("efe6d4");
    public Color ringColor = Color.valueOf("d8c8a8");

    /** 原版发射终端箭头贴图 */
    public TextureRegion arrowRegion, selectArrowRegion;

    /** 充能环参数（与 FusionCore 同源，参考原版 Accelerator 的 drawRing） */
    public int chargeRings = 4;
    public float ringRadBase = 60f, ringRadSpacing = 25f, ringRadPow = 1.6f, ringStroke = 3f, ringSpeedup = 1.4f, chargeRingMerge = 2f;
    public float ringHandleTilt = 0.8f, ringHandleLen = 30f;

    public CoreLauncher(String name){
        super(name);
        update = true;
        solid = true;
        hasItems = true;
        acceptsItems = true;
        itemCapacity = 60;
        configurable = true;
        saveConfig = false;
        canOverdrive = false;
        squareSprite = false;
        emitLight = true;
        lightRadius = 70f;
        lightColor = Pal.accent;
    }

    @Override
    public void load(){
        super.load();
        // 不绘制自定义贴图：世界内使用几何矢量底座；这里仅为菜单/蓝图预览提供原版图标
        if(!Core.atlas.has(name)){
            region = Core.atlas.find("interplanetary-accelerator");
        }
        arrowRegion = Core.atlas.find("launch-arrow");
        selectArrowRegion = Core.atlas.find("select-arrow-small");
    }

    @Override
    public void loadIcon(){
        super.loadIcon();
        if(!Core.atlas.has(name)){
            fullIcon = Core.atlas.find("interplanetary-accelerator");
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
    public void setBars(){
        super.setBars();

        addBar("launcherProgress", (CoreLauncherBuild b) -> new Bar(
            () -> Core.bundle.format("mirror-world.launcher.buildprogress", (int)(b.progress * 100f)),
            () -> Pal.accent,
            () -> b.progress
        ));

        if(powerBufferRequirement > 0f){
            addBar("powerBufferRequirement", (CoreLauncherBuild b) -> new Bar(
                () -> Core.bundle.format("bar.powerbuffer",
                        UI.formatAmount((long)b.power.graph.getBatteryStored()),
                        UI.formatAmount((long)powerBufferRequirement)),
                () -> Pal.powerBar,
                () -> b.power.graph.getBatteryStored() / powerBufferRequirement
            ));
        }
    }

    public static void loadContent(){
        if(loaded) return;
        loaded = true;

        MrItems.load();

        small = new CoreLauncher("core-launcher-small"){{
            size = 4;
            health = 1600;
            launcherLevel = 1;
            sectorRange = 1;
            maxCoreSize = 4;
            powerBufferRequirement = 100_000f;
            buildDuration = 120f;
            chargeDuration = 200f;
            glowColor = Color.valueOf("efe6d4");
            ringColor = Color.valueOf("d8c8a8");
            requirements(Category.effect, ItemStack.with(
                    bauxite, 400,
                    aluminumPlate, 250,
                    nickelOre, 120
            ));
            // 运转输入：电力 + 资源
            consumePower(1.5f);
            consumeItems(ItemStack.with(bauxite, 1));
        }};

        medium = new CoreLauncher("core-launcher-medium"){{
            size = 5;
            health = 2600;
            launcherLevel = 2;
            sectorRange = 2;
            maxCoreSize = 5;
            powerBufferRequirement = 250_000f;
            buildDuration = 140f;
            chargeDuration = 220f;
            glowColor = Color.valueOf("efe6d4");
            ringColor = Color.valueOf("dccdae");
            requirements(Category.effect, ItemStack.with(
                    aluminumPlate, 900,
                    nickelOre, 600,
                    nickelAlloy, 300,
                    circuitBoard, 200
            ));
            consumePower(3f);
            consumeItems(ItemStack.with(aluminumPlate, 1, nickelOre, 1));
        }};

        large = new CoreLauncher("core-launcher-large"){{
            size = 6;
            health = 4200;
            launcherLevel = 3;
            sectorRange = 3;
            maxCoreSize = 6;
            powerBufferRequirement = 500_000f;
            buildDuration = 160f;
            chargeDuration = 240f;
            glowColor = Color.valueOf("efe6d4");
            ringColor = Color.valueOf("e4d6b8");
            requirements(Category.effect, ItemStack.with(
                    nickelOre, 1400,
                    nickelAlloy, 900,
                    borosilicateGlass, 450,
                    circuitBoard, 500
            ));
            consumePower(5f);
            consumeItems(ItemStack.with(nickelAlloy, 1, circuitBoard, 1));
        }};

        finalLauncher = new CoreLauncher("core-launcher-final"){{
            size = 7;
            health = 6800;
            armor = 4f;
            launcherLevel = 4;
            sectorRange = 0; // 0 => 全星球
            maxCoreSize = 7;
            powerBufferRequirement = 1_000_000f;
            buildDuration = 180f;
            chargeDuration = 260f;
            glowColor = Color.valueOf("efe6d4");
            ringColor = Color.valueOf("f0e2c0");
            requirements(Category.effect, ItemStack.with(
                    molybdenumOre, 1600,
                    plutonium, 600,
                    tungstenAlloy, 1000,
                    carbonFiber, 800,
                    circuitBoard, 900
            ));
            consumePower(8f);
            consumeItems(ItemStack.with(plutonium, 1, tungstenAlloy, 2));
        }};

        CoreLaunchers.init();
    }

    /** 当前区块待发射的核心；超出本档上限或不存在时回退到对应尺寸的原版核心。 */
    public Block previewCore(){
        Sector sec = state != null && state.rules != null ? state.rules.sector : null;
        Block core = CoreLaunchers.bestCore(sec);
        if(core != null && core.size <= maxCoreSize) return core;
        if(maxCoreSize >= 6) return Blocks.coreAcropolis;
        if(maxCoreSize >= 5) return Blocks.coreNucleus;
        return Blocks.coreFoundation;
    }

    @Override
    public boolean outputsItems(){
        return false;
    }

    @Override
    public boolean canPlaceOn(Tile tile, Team team, int rotation){
        if(!super.canPlaceOn(tile, team, rotation)) return false;
        return !hasOne(team);
    }

    public boolean hasOne(Team team){
        for(Building b : Groups.build){
            if(b.block == this && b.team == team) return true;
        }
        return false;
    }

    @Override
    public void drawPlace(int x, int y, int rotation, boolean valid){
        super.drawPlace(x, y, rotation, valid);
        if(player != null && hasOne(player.team())){
            drawPlaceText(Core.bundle.get("mirror-world.launcher.exists"), x, y, false);
        }
    }

    /** 真正开始一次发射：消耗一批资源与电网储能，并播放原版风格的充能演出。 */
    public static void launchFrom(Sector sector){
        if(headless || state == null || state.rules == null || state.rules.sector == null) return;
        if(sector != state.rules.sector) return;

        CoreLauncherBuild best = null;
        for(Building b : Groups.build){
            if(b instanceof CoreLauncherBuild cb && cb.active()){
                if(best == null || cb.block.size > best.block.size){
                    best = cb;
                }
            }
        }
        if(best != null){
            best.beginLaunch();
        }
    }

    public class CoreLauncherBuild extends Building {

        public float time;
        /** 运转强度（跟随 efficiency 平滑，仿原版发射终端 heat） */
        public float heat;
        public float statusLerp;
        public float launchHeat;
        /** 资源消耗节拍器：每满 60 刻消耗一次 */
        public float consTimer;
        /** 发射核心构建进度 0~1（仿原版 Accelerator progress） */
        public float progress;
        public boolean launching;
        public float launchTime;

        public int launcherLevel(){
            return CoreLauncher.this.launcherLevel;
        }

        /** 电网储能是否满足发射门槛 */
        public boolean hasPowerBuffer(){
            return powerBufferRequirement <= 0f || (power != null && power.graph.getBatteryStored() >= powerBufferRequirement - 0.0001f);
        }

        /** 是否处于可发射状态：供电、供料、核心构建完成、储能达标且未在发射中 */
        public boolean active(){
            return !launching && efficiency > 0.01f && progress >= 1f - 0.0001f && hasPowerBuffer();
        }

        @Override
        public boolean consumeTriggerValid(){
            return consTimer > 0f;
        }

        public void beginLaunch(){
            if(launching || !active()) return;

            consume();
            if(power != null && powerBufferRequirement > 0f){
                power.graph.useBatteries(powerBufferRequirement);
            }
            progress = 0f;
            consTimer = 0f;
            launching = true;
            launchTime = 0f;

            Sounds.acceleratorCharge.at(this);
            Sounds.acceleratorConstruct.at(this);
            Block core = CoreLauncher.this.previewCore();
            Fx.coreLaunchConstruct.at(x, y, core == null ? block.size : core.size);
            Effect.shake(6f, 10f, this);
            CoreLaunchers.refresh();
        }

        @Override
        public void updateTile(){
            boolean act = efficiency > 0.01f;

            if(launching){
                launchTime += Time.delta;
                time = Mathf.slerpDelta(time, 0f, 0.4f);

                if(Mathf.chanceDelta(0.12f)){
                    float a = Mathf.random(360f);
                    Lightning.create(team, Pal.accent, 0f,
                            x + Angles.trnsx(a, 20f), y + Angles.trnsy(a, 20f), a, Mathf.random(5, 18));
                }

                if(launchTime >= chargeDuration){
                    launching = false;
                    launchTime = 0f;
                    Sounds.acceleratorLaunch.at(this);
                    Fx.launchAccelerator.at(x, y);
                    Effect.shake(10f, 14f, this);
                    for(int i = 0; i < 20; i++){
                        float a = Mathf.random(360f);
                        Lightning.create(team, Pal.accent, 0f,
                                x + Angles.trnsx(a, 24f), y + Angles.trnsy(a, 24f), a, Mathf.random(5, 25));
                    }
                }
            }else{
                time += Time.delta * efficiency;

                if(act){
                    // 每 60 刻触发一次物品消耗（consumeItems 的消耗量即为每秒用量）
                    consTimer += edelta();
                    while(consTimer >= 60f){
                        consTimer -= 60f;
                        consume();
                    }

                    // 构建发射核心
                    progress += edelta() / buildDuration;
                    progress = Math.min(progress, 1f);
                }else{
                    consTimer = 0f;
                }
            }
            if(time > 3600f) time %= 3600f;

            heat = Mathf.lerpDelta(heat, launching ? 1f : efficiency, 0.05f);
            launchHeat = Mathf.lerpDelta(launchHeat, launching ? 1f : 0f, 0.1f);
            statusLerp = Mathf.lerpDelta(statusLerp, power == null ? 0f : power.status, 0.05f);
        }

        @Override
        public void draw(){
            float z = Draw.z();
            drawVectorBase();

            // ---- 四层环境箭头叠层（仿原版 Accelerator） ----
            for(int l = 0; l < 4; l++){
                float length = 7f + l * 5f;
                Draw.color(Tmp.c1.set(Pal.darkMetal).lerp(team.color, statusLerp), Pal.darkMetal,
                        Mathf.absin(Time.time + l * 50f, 10f, 1f));
                for(int i = 0; i < 4; i++){
                    float rot = i * 90f + 45f;
                    drawArrow(x + Angles.trnsx(rot, length), y + Angles.trnsy(rot, length), rot + 180f);
                }
            }

            // ---- 发射核心构建 / 发射预览 ----
            Block core = CoreLauncher.this.previewCore();
            if(core != null){
                float previewScale = Math.min(1f, (block.size - 1f) / core.size);
                float coreSize = core.size * tilesize * previewScale;
                if(launching){
                    float chargeFin = Mathf.clamp(launchTime / chargeDuration);
                    Draw.reset();
                    Blending prev = Draw.getBlend();
                    Draw.blend(Blending.additive);
                    Fill.light(x, y, 15, coreSize,
                            Tmp.c2.set(Pal.accent).a(chargeFin), Tmp.c1.set(Pal.accent).a(0f));
                    Draw.blend(prev);
                    Draw.rect(core.fullIcon, x, y, coreSize, coreSize);

                    Draw.z(Layer.bullet);
                    Draw.mixcol(Pal.accent, chargeFin);
                    Draw.color(1f, 1f, 1f, Interp.pow2In.apply(Mathf.clamp(chargeFin * 0.7f)));
                    Draw.rect(core.fullIcon, x, y, coreSize, coreSize);
                    Draw.reset();
                }else{
                    Drawf.shadow(x, y, coreSize * 2f, progress);
                    Draw.draw(Layer.blockBuilding, () -> {
                        Draw.color(Pal.accent, heat);
                        for(TextureRegion region : core.getGeneratedIcons()){
                            Shaders.blockbuild.region = region;
                            Shaders.blockbuild.time = time;
                            Shaders.blockbuild.progress = progress;
                            Draw.rect(region, x, y, coreSize, coreSize);
                            Draw.flush();
                        }
                        Draw.color();
                    });
                    Draw.reset();
                }
            }

            // ---- 运转态：原版 Accelerator 的双层旋转方框 + 四向箭头 ----
            if(heat >= 0.0001f){
                float rad = block.size * tilesize / 2f * 0.74f * Mathf.lerp(1f, 1.3f, launchHeat);
                float scl = 2f;

                Draw.z(Layer.bullet - 0.0001f);
                Lines.stroke(1.75f * heat, Pal.accent);
                Lines.square(x, y, rad * 1.22f, Mathf.lerp(45f, 0f, launchHeat));

                Lines.stroke(3f * heat, Pal.accent);
                Lines.square(x, y, rad * Mathf.lerp(1f, 1.3f, launchHeat), 45f + time / scl);
                Lines.square(x, y, rad * Mathf.lerp(1f, 1.8f, launchHeat),
                        Mathf.lerp(45f, 0f, launchHeat) - time / scl);

                Draw.color(team.color);
                Draw.alpha(Mathf.clamp(heat * 3f));
                for(int i = 0; i < 4; i++){
                    float rot = i * 90f + 45f + (-time / 3f) % 360f;
                    float length = 26f * heat * Mathf.lerp(1f, 1.5f, launchHeat);
                    drawArrow(x + Angles.trnsx(rot, length), y + Angles.trnsy(rot, length), rot + 180f);
                }
            }

            // ---- 发射充能环（仿原版 Accelerator 的 drawLaunchGlobalZ） ----
            if(launching){
                float chargeFin = Mathf.clamp(launchTime / chargeDuration);
                float chargeFout = 1f - chargeFin;
                float spacing = 1f / (chargeRings + chargeRingMerge);
                float scale = block.size / 7f;

                for(int i = 0; i < chargeRings; i++){
                    float cfin = Mathf.clamp((chargeFout * ringSpeedup - spacing * i) / (spacing * (1f + chargeRingMerge)));
                    if(cfin > 0f){
                        drawChargeRing((ringRadBase + ringRadSpacing * Mathf.pow(i, ringRadPow)) * scale, cfin);
                    }
                }
            }

            Draw.reset();
            Draw.z(z);
        }

        /** 几何矢量底座：全直角、无圆角、不使用贴图。 */
        private void drawVectorBase(){
            float s = block.size * tilesize;
            float half = s / 2f;
            float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 24f, 1f);

            Draw.color(Pal.darkestMetal);
            Fill.rect(x, y, s - 1f, s - 1f);
            Draw.color(Pal.darkMetal);
            Fill.rect(x, y, s - 3f, s - 3f);
            Draw.color(Pal.darkerMetal);
            Fill.rect(x, y, s - 7f, s - 7f);

            // 四角队伍色装甲片
            float plate = s * 0.16f;
            float poff = half - plate / 2f - 1.5f;
            Draw.color(Tmp.c1.set(Pal.darkestMetal).lerp(team.color, 0.55f + 0.25f * statusLerp));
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

            // 中央基座方框
            float inner = s * 0.5f;
            Draw.color(Pal.darkestMetal);
            Fill.rect(x, y, inner, inner);
            Draw.color(Tmp.c1.set(ringColor).lerp(team.color, 0.35f + 0.25f * statusLerp), 0.7f + 0.25f * pulse);
            Lines.stroke(1.5f);
            Lines.rect(x - inner / 2f, y - inner / 2f, inner, inner);
        }

        private void drawArrow(float px, float py, float rot){
            if(arrowRegion != null && arrowRegion.found()){
                Draw.rect(arrowRegion, px, py, rot);
            }else{
                Drawf.tri(px, py, 4.5f, 10f, rot);
            }
        }

        private void drawChargeRing(float radius, float fin){
            Draw.z(Layer.effect);

            float fout = 1f - fin;
            float rotate = Interp.pow4In.apply(fout) * 90f;
            float rad = radius + 20f * Interp.pow4In.apply(fout);

            Lines.stroke(ringStroke * fin, Pal.accent);
            Draw.color(Pal.command, Pal.accent, fin);

            // 四向把手
            for(int i = 0; i < 4; i++){
                float angle = i * 90f + 45f + rotate;
                Lines.beginLine();
                Lines.linePoint(Tmp.v1.trns(angle - ringHandleLen, rad * ringHandleTilt).add(x, y));
                Lines.linePoint(Tmp.v2.trns(angle, rad).add(x, y));
                Lines.linePoint(Tmp.v3.trns(angle + ringHandleLen, rad * ringHandleTilt).add(x, y));
                Lines.endLine(false);
            }

            Draw.scl(fin);

            // 四向选择箭头（原版 select-arrow-small）
            for(int i = 0; i < 4; i++){
                float angle = i * 90f + rotate;
                float px = x + Angles.trnsx(angle, rad), py = y + Angles.trnsy(angle, rad);
                if(selectArrowRegion != null && selectArrowRegion.found()){
                    Draw.rect(selectArrowRegion, px, py, angle + 180f + 45f);
                }else{
                    Drawf.tri(px, py, 4f, 8f, angle + 180f);
                }
            }

            Draw.scl();
        }

        @Override
        public void drawLight(){
            Drawf.light(x, y, lightRadius, lightColor, launchHeat);
        }

        @Override
        public void drawSelect(){
            super.drawSelect();
            Drawf.dashCircle(x, y, block.size * 4f + 6f, Tmp.c1.set(glowColor).a(0.45f));
            if(!launching && !hasPowerBuffer()){
                drawPlaceText(Core.bundle.get("bar.nobatterypower"), tile.x, tile.y, false);
            }
        }

        @Override
        public void buildConfiguration(Table table){
            CoreLauncher l = CoreLauncher.this;
            table.table(t -> {
                t.defaults().left().padBottom(4f);
                t.add(Core.bundle.format("mirror-world.launcher.level", l.launcherLevel)).row();
                t.add(Core.bundle.format("mirror-world.launcher.range",
                        l.sectorRange <= 0 ? Core.bundle.get("mirror-world.launcher.all") : String.valueOf(l.sectorRange))).row();
                t.add(Core.bundle.format("mirror-world.launcher.cores", l.maxCoreSize)).row();
                t.label(() -> Core.bundle.format("mirror-world.launcher.buildprogress", (int)(progress * 100f))).row();
                t.label(() -> Core.bundle.format("mirror-world.launcher.powerbuffer",
                        UI.formatAmount((long)(power == null ? 0f : power.graph.getBatteryStored())),
                        UI.formatAmount((long)l.powerBufferRequirement))).row();
                t.label(() -> Core.bundle.format("mirror-world.launcher.power",
                        active() ? Core.bundle.get("mirror-world.launcher.on") : Core.bundle.get("mirror-world.launcher.off")))
                        .padTop(4f).row();
                t.button(Core.bundle.get("mirror-world.launcher.openmap"), Icon.map, () -> {
                    deselect();
                    ui.planet.show();
                }).size(200f, 44f).padTop(6f).row();
            }).pad(10f);
        }

        @Override
        public byte version(){
            return 1;
        }

        @Override
        public void write(Writes write){
            super.write(write);
            write.f(progress);
            write.f(consTimer);
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            if(revision >= 1){
                progress = read.f();
                consTimer = read.f();
            }
        }
    }
}
