package MirrorWorld.content;

import arc.Core;
import arc.Events;
import arc.audio.RandomSound;
import arc.audio.Sound;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.math.Angles;
import arc.math.Interp;
import arc.math.Mathf;
import arc.scene.actions.Actions;
import arc.scene.event.Touchable;
import arc.scene.ui.Image;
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
import mindustry.ctype.UnlockableContent;
import mindustry.entities.*;
import mindustry.entities.units.*;
import mindustry.game.EventType.Trigger;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Sounds;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.type.Category;
import mindustry.type.ItemSeq;
import mindustry.type.ItemStack;
import mindustry.type.Sector;
import mindustry.ui.Bar;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.blocks.LaunchAnimator;
import mindustry.world.blocks.storage.CoreBlock;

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
 * 发射流程与界面完全参考原版行星发射终端（Accelerator）：
 *   - 点击就绪的发射器直接打开原版“选择发射目标”星图界面（showPlanetLaunch）；
 *   - 选定目标区块后由发射器自身执行原版 LaunchAnimator 发射演出（镜头拉近、充能环、
 *     闪电、升空），随后通过原版发射装载数据进入目标区块，而不是从核心发射；
 *   - 全程只使用几何矢量与白色特效，不自行绘制建筑贴图。
 * 判定与存档逻辑在 {@link CoreLaunchers}。
 */
public class CoreLauncher extends Block {

    public static CoreLauncher small, medium, large, finalLauncher;

    private static boolean loaded;

    /** 白色几何发射特效（替代原版橙色的 coreLaunchConstruct / launchAccelerator） */
    public static final Effect whiteConstruct = new Effect(35f, e -> {
        Draw.color(Color.white);
        Lines.stroke(4f - e.fin() * 3f);
        Lines.square(e.x, e.y, tilesize / 2f * e.rotation * 1.2f + e.fin() * 5f);

        Angles.randLenVectors(e.id, 5 + (int)(e.rotation * 5), e.rotation * 3f + (tilesize * e.rotation) * e.finpow() * 1.5f, (x, y) -> {
            Lines.lineAngle(e.x + x, e.y + y, Mathf.angle(x, y), 1f + e.fout() * (4f + e.rotation));
        });
    });

    public static final Effect whiteLaunchRing = new Effect(22f, e -> {
        Draw.color(Color.white);
        Lines.stroke(e.fout() * 2f);
        Lines.circle(e.x, e.y, 4f + e.finpow() * 160f);
    });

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
    /** 升空时长（帧，与 chargeDuration 相加为完整发射演出时长）。 */
    public float launchDuration = 120f;

    /** 白色特效配色 */
    public Color glowColor = Color.white;
    public Color ringColor = Color.white;

    /** 原版发射终端箭头贴图 */
    public TextureRegion arrowRegion, selectArrowRegion;

    /* ---- 发射演出参数（与原件 Accelerator 同源） ---- */
    public Sound lightningSound = new RandomSound(Sounds.acceleratorLightning1, Sounds.acceleratorLightning2, Sounds.shootArc);
    public float lightningSoundVolume = 0.85f;
    public Sound chargeSound = Sounds.acceleratorCharge;
    public Sound launchSound = Sounds.acceleratorLaunch;
    public Sound constructSound = Sounds.acceleratorConstruct;
    public Interp landZoomInterp = Interp.pow4In, chargeZoomInterp = Interp.pow4In;
    public float landZoomFrom = 0.02f, landZoomTo = 4f, chargeZoomTo = 5f;

    public int chargeRings = 4;
    public float ringRadBase = 60f, ringRadSpacing = 25f, ringRadPow = 1.6f, ringStroke = 3f, ringSpeedup = 1.4f, chargeRingMerge = 2f, ringArrowRad = 3f;
    public float ringHandleTilt = 0.8f, ringHandleLen = 30f;

    public int launchLightning = 20;
    public Color lightningColor = Color.white;
    public float lightningDamage = 40f;
    public float lightningOffset = 24f;
    public int lightningLengthMin = 5, lightningLengthMax = 25;
    public double lightningLaunchChance = 0.8;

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
        lightColor = Color.white;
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
            () -> Color.white,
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
    public CoreBlock previewCore(){
        Sector sec = state != null && state.rules != null ? state.rules.sector : null;
        Block core = CoreLaunchers.bestCore(sec);
        if(core instanceof CoreBlock cb && core.size <= maxCoreSize) return cb;
        if(maxCoreSize >= 6) return (CoreBlock)Blocks.coreAcropolis;
        if(maxCoreSize >= 5) return (CoreBlock)Blocks.coreNucleus;
        return (CoreBlock)Blocks.coreFoundation;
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

    public class CoreLauncherBuild extends Building implements LaunchAnimator {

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
        protected float cloudSeed;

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

        /** 原版 Accelerator 的就绪判定 */
        public boolean canLaunch(){
            return isValid() && !net.client() && state.isCampaign() && active();
        }

        @Override
        public boolean consumeTriggerValid(){
            return consTimer > 0f;
        }

        @Override
        public void updateTile(){
            boolean act = efficiency > 0.01f;

            heat = Mathf.lerpDelta(heat, launching ? 1f : efficiency, 0.05f);
            statusLerp = Mathf.lerpDelta(statusLerp, power == null ? 0f : power.status, 0.05f);

            if(!launching){
                time += Time.delta * efficiency;
            }else{
                time = Mathf.slerpDelta(time, 0f, 0.4f);
            }
            launchHeat = Mathf.lerpDelta(launchHeat, launching ? 1f : 0f, 0.1f);

            if(act && !launching){
                // 每 60 刻触发一次物品消耗（consumeItems 的消耗量即为每秒用量）
                consTimer += edelta();
                while(consTimer >= 60f){
                    consTimer -= 60f;
                    consume();
                }

                // 构建发射核心
                progress += edelta() / buildDuration;
                progress = Math.min(progress, 1f);
            }else if(!act){
                consTimer = 0f;
            }

            if(time > 3600f) time %= 3600f;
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

            // ---- 运转态：原版 Accelerator 的双层旋转方框 + 四向箭头（白色） ----
            if(heat >= 0.0001f){
                float rad = block.size * tilesize / 2f * 0.74f * Mathf.lerp(1f, 1.3f, launchHeat);
                float scl = 2f;

                Draw.z(Layer.bullet - 0.0001f);
                Draw.color(Color.white);
                Lines.stroke(1.75f * heat);
                Lines.square(x, y, rad * 1.22f, Mathf.lerp(45f, 0f, launchHeat));

                Lines.stroke(3f * heat);
                Lines.square(x, y, rad * Mathf.lerp(1f, 1.3f, launchHeat), 45f + time / scl);
                Lines.square(x, y, rad * Mathf.lerp(1f, 1.8f, launchHeat),
                        Mathf.lerp(45f, 0f, launchHeat) - time / scl);

                Draw.color(Color.white);
                Draw.alpha(Mathf.clamp(heat * 3f));
                for(int i = 0; i < 4; i++){
                    float rot = i * 90f + 45f + (-time / 3f) % 360f;
                    float length = 26f * heat * Mathf.lerp(1f, 1.5f, launchHeat);
                    drawArrow(x + Angles.trnsx(rot, length), y + Angles.trnsy(rot, length), rot + 180f);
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

        /**
         * 与原件行星发射终端一致：点击就绪的发射器直接打开星图发射选择界面。
         * 未就绪时不打开（悬停可查看构建进度与电网储能条）。
         */
        @Override
        public void buildConfiguration(Table table){
            deselect();

            if(!canLaunch()) return;
            if(state == null || state.rules == null || state.rules.sector == null) return;

            Sector from = state.rules.sector;
            ui.planet.state.planet = from.planet;
            ui.planet.lookAt(from);

            // 空候选列表 + 行星 allowSelfSectorLaunch：只能选择本行星上的区块
            ui.planet.showPlanetLaunch(from, new Seq<>(), sector -> {
                if(canLaunch()){
                    launchTo(sector);
                }
            });

            Events.fire(Trigger.acceleratorUse);
        }

        /** 原版 Accelerator 的发射流程：消耗、启动发射演出、写入装载数据并进入目标区块。 */
        protected void launchTo(Sector sector){
            if(sector == null || state == null || state.rules == null || state.rules.sector == null) return;

            Sector from = state.rules.sector;
            if(!CoreLaunchers.canLaunch(from, sector)) return;

            CoreBlock launchCore = previewCore();
            if(launchCore == null) return;

            consume();
            ItemSeq resources = new ItemSeq();
            resources.add(items);
            items.clear();

            if(power != null && powerBufferRequirement > 0f){
                power.graph.useBatteries(powerBufferRequirement);
            }
            progress = 0f;
            consTimer = 0f;

            CoreLaunchers.refresh();
            renderer.showLaunch(this);

            Time.runTask(launchDuration() - 6f, () -> {
                launching = false;
                sector.planet.unlockedOnLand.each(UnlockableContent::unlock);

                universe.clearLoadoutInfo();
                universe.updateLaunchResources(resources);
                universe.updateLoadout(launchCore);
                control.playSector(from, sector);
            });
        }

        public CoreBlock launchCore(){
            return CoreLauncher.this.previewCore();
        }

        /* ================= LaunchAnimator（原版行星发射终端发射演出） ================= */

        @Override
        public float launchDuration(){
            return launchDuration + chargeDuration;
        }

        @Override
        public arc.audio.Music landMusic(){
            return null;
        }

        @Override
        public void beginLaunch(boolean launching){
            if(!launching) return;

            this.launching = true;
            CoreBlock core = launchCore();
            int coreSize = core == null ? block.size : core.size;
            whiteConstruct.at(x, y, coreSize);
            cloudSeed = Mathf.random(1f);
            float margin = 30f;

            Image image = new Image();
            image.color.a = 0f;
            image.touchable = Touchable.disabled;
            image.setFillParent(true);
            image.actions(Actions.delay((launchDuration() - margin) / 60f), Actions.fadeIn(margin / 60f, Interp.pow2In), Actions.delay(6f / 60f), Actions.remove());
            image.update(() -> {
                image.toFront();
                ui.loadfrag.toFront();
                if(state.isMenu()){
                    image.remove();
                }
            });
            Core.scene.add(image);
            chargeSound.at(this);
            constructSound.at(this);

            Time.run(chargeDuration, () -> {
                whiteConstruct.at(x, y, coreSize);
                whiteLaunchRing.at(x, y);
                Effect.shake(10f, 14f, this);
                launchSound.at(this);

                for(int i = 0; i < launchLightning; i++){
                    float a = Mathf.random(360f);
                    Lightning.create(team, lightningColor, lightningDamage, x + Angles.trnsx(a, lightningOffset), y + Angles.trnsy(a, lightningOffset), a, Mathf.random(lightningLengthMin, lightningLengthMax));
                }

                float spacing = 12f;
                for(int i = 0; i < 13; i++){
                    int fi = i;
                    Time.run(i * 2f, () -> {
                        float radius = block.size / 2f + 1 + spacing * fi;
                        int rays = Mathf.ceil(radius * Mathf.PI * 2f / 6f);
                        for(int r = 0; r < rays; r++){
                            if(Mathf.chance(0.7f - fi * 0.02f)){
                                float angle = r * 360f / (float)rays;
                                float ox = Angles.trnsx(angle, radius), oy = Angles.trnsy(angle, radius);
                                Tile t = world.tileWorld(x + ox, y + oy);
                                if(t != null){
                                    Fx.coreLandDust.at(t.worldx(), t.worldy(), angle + Mathf.range(30f), Tmp.c1.set(Color.white).mul(1.2f + Mathf.range(0.15f)));
                                }
                            }
                        }
                    });
                }
            });
        }

        @Override
        public void endLaunch(){
            launching = false;
            launchTime = 0f;
        }

        @Override
        public float zoomLaunch(){
            float rawTime = launchDuration() - renderer.getLandTime();
            float shake = rawTime < chargeDuration ? Interp.pow10In.apply(Mathf.clamp(rawTime / chargeDuration)) : 0f;

            Core.camera.position.set(x, y).add(Tmp.v1.setToRandomDirection().scl(shake * 2f));

            if(rawTime < chargeDuration){
                float fin = rawTime / chargeDuration;
                return chargeZoomInterp.apply(Scl.scl(landZoomTo), Scl.scl(chargeZoomTo), fin);
            }else{
                float rawFin = renderer.getLandTimeIn();
                float fin = 1f - Mathf.clamp((1f - rawFin) - (chargeDuration / (launchDuration + chargeDuration))) / (1f - (chargeDuration / (launchDuration + chargeDuration)));
                return landZoomInterp.apply(Scl.scl(landZoomFrom), Scl.scl(landZoomTo), fin);
            }
        }

        @Override
        public void updateLaunch(){
            float in = renderer.getLandTimeIn() * launchDuration();
            launchTime = launchDuration() - in;

            float rawFin = renderer.getLandTimeIn();
            float chargeFin = 1f - Mathf.clamp((1f - rawFin) / (chargeDuration / (launchDuration + chargeDuration)));
            float chargeFout = 1f - chargeFin;

            if(in > launchDuration){
                if(Mathf.chanceDelta(lightningLaunchChance * Interp.pow3In.apply(chargeFout))){
                    float a = Mathf.random(360f);
                    lightningSound.at(this, 1f + Mathf.range(0.1f), lightningSoundVolume);
                    Lightning.create(team, lightningColor, lightningDamage, x + Angles.trnsx(a, lightningOffset), y + Angles.trnsy(a, lightningOffset), a, Mathf.random(lightningLengthMin, lightningLengthMax));
                }
            }
        }

        @Override
        public void drawLaunch(){
            float rawFin = renderer.getLandTimeIn();
            float rawTime = launchDuration() - renderer.getLandTime();
            float fin = 1f - Mathf.clamp((1f - rawFin) - (chargeDuration / (launchDuration + chargeDuration))) / (1f - (chargeDuration / (launchDuration + chargeDuration)));

            float cameraScl = renderer.getDisplayScale();
            float fout = 1f - fin;
            float scl = Scl.scl(4f) / cameraScl;
            float pfin = Interp.pow3Out.apply(fin), pf = Interp.pow2In.apply(fout);

            // 升空粒子（白色几何线段）
            Draw.color(Color.white);
            Angles.randLenVectors(1, pfin, 100, 800f * scl * pfin, (ax, ay, ffin, ffout) -> {
                Lines.stroke(scl * ffin * pf * 3f);
                Lines.lineAngle(x + ax, y + ay, Mathf.angle(ax, ay), (ffin * 20 + 1f) * scl);
            });
            Draw.color();

            if(rawTime >= chargeDuration){
                drawLanding(fin, x, y);
            }

            Draw.color();
            Draw.mixcol(Color.white, Interp.pow5In.apply(fout));
            Draw.reset();
        }

        /** 几何矢量升空核心：只绘制白色几何体与尾焰，不绘制建筑贴图。 */
        protected void drawLanding(float fin, float x, float y){
            float rawTime = launchDuration() - renderer.getLandTime();
            float fout = 1f - fin;
            float scl = rawTime < chargeDuration ? 1f : Scl.scl(4f) / renderer.getDisplayScale();
            float rotation = Interp.pow2In.apply(fout) * 135f;

            CoreBlock core = launchCore();
            int coreBlocks = core == null ? block.size : core.size;
            float coreSize = coreBlocks * tilesize;

            // 地面光晕
            float s = coreSize * scl * 3.6f * Interp.pow2Out.apply(fout);
            Draw.color(Color.white, 0.10f * Interp.pow2Out.apply(fout));
            Fill.circle(x, y, s * 0.5f);

            // 四向推进器尾焰
            float strength = (1f + (coreBlocks - 3) / 2.5f) * scl * Interp.pow2Out.apply(Mathf.clamp(fout * 9f)) * (0.95f + Mathf.absin(2f, 0.1f));
            float offset = (coreBlocks - 3) * 3f * scl;

            for(int i = 0; i < 4; i++){
                Tmp.v1.trns(i * 90 + rotation, 1f);
                Tmp.v1.setLength((coreSize / 2f + 1f) * scl + strength * 2f + offset);
                Draw.color(Color.white, 0.55f);
                Fill.circle(Tmp.v1.x + x, Tmp.v1.y + y, 6f * strength);

                Tmp.v1.setLength((coreSize / 2f + 1f) * scl + strength * 0.5f + offset);
                Draw.color(Color.white);
                Fill.circle(Tmp.v1.x + x, Tmp.v1.y + y, 3.5f * strength);
            }

            // 核心几何体
            float half = coreSize / 2f * scl;
            float alpha = Interp.pow2Out.apply(fout);
            Draw.color(Color.white, 0.85f * alpha);
            Fill.poly(x, y, 4, half * 0.92f, rotation + 45f);
            Draw.color(Color.white, alpha);
            Lines.stroke(2f * scl);
            Lines.square(x, y, half, rotation);
            Lines.stroke(1.4f * scl);
            Lines.square(x, y, half * 0.62f, rotation + 45f);
            Draw.color(Color.white, 0.9f * alpha);
            Fill.poly(x, y, 4, half * 0.28f, rotation);
            Draw.reset();
        }

        @Override
        public void drawLaunchGlobalZ(){
            float rawFin = renderer.getLandTimeIn();

            float chargeFin = 1f - Mathf.clamp((1f - rawFin) / (chargeDuration / (launchDuration + chargeDuration)));
            float fin = 1f - Mathf.clamp((1f - rawFin) - (chargeDuration / (launchDuration + chargeDuration))) / (1f - (chargeDuration / (launchDuration + chargeDuration)));
            float fout = 1f - fin;
            float chargeFout = 1f - chargeFin;

            // 升空时淡出充能环
            chargeFout = Mathf.clamp(chargeFout - fout * 2f);

            float spacing = 1f / (chargeRings + chargeRingMerge);

            for(int i = 0; i < chargeRings; i++){
                float cfin = Mathf.clamp((chargeFout * ringSpeedup - spacing * i) / (spacing * (1f + chargeRingMerge)));
                if(cfin > 0f){
                    drawRing(ringRadBase + ringRadSpacing * Mathf.pow(i, ringRadPow), cfin);
                }
            }
        }

        protected void drawRing(float radius, float fin){
            Draw.z(Layer.effect);

            float fout = 1f - fin;
            float rotate = Interp.pow4In.apply(fout) * 90f;
            float rad = radius + 20f * Interp.pow4In.apply(fout);

            Lines.stroke(ringStroke * fin, ringColor);
            Draw.color(Color.white, fin);

            // 四向把手
            for(int i = 0; i < 4; i++){
                float angle = i * 90f + 45f + rotate;
                Lines.beginLine();
                Lines.linePoint(Tmp.v1.trns(angle - ringHandleLen, rad * ringHandleTilt).add(x, y));
                Lines.linePoint(Tmp.v2.trns(angle, rad).add(x, y));
                Lines.linePoint(Tmp.v3.trns(angle + ringHandleLen, rad * ringHandleTilt).add(x, y));
                Lines.endLine(false);
            }

            // 四向箭头（白色）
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
            Draw.reset();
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
