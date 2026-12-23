package MirrorWorld.content;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.math.Angles;
import arc.math.Mathf;
import arc.scene.ui.layout.Table;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Icon;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.type.Category;
import mindustry.type.ItemStack;
import mindustry.world.Block;
import mindustry.world.Tile;

import static MirrorWorld.content.MrItems.*;
import static mindustry.Vars.player;
import static mindustry.Vars.ui;

/**
 * 核心发射器（四档）。
 *
 * 规则：
 *   1. 每张地图 / 每个区块最多只能建造同型号的一台，可随时拆除；
 *   2. 只有建造了发射器且其处于运转状态（已输入资源与电力）的区块，
 *      才允许把核心发射到相邻 / 更远的区块；
 *   3. 发射范围随型号变大：小型 1 跳、中型 2 跳、大型 3 跳、终极全星球；
 *   4. 每档只能发射不大于自身尺寸的核心（4/5/6/7，即 4x4、5x5、6x6、7x7 及以下）。
 *
 * 视觉模仿原版行星发射终端（Accelerator）：四向箭头叠层 + 运转时的双层旋转方框/箭头。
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

    /** 暖色低饱和配色（与整体暖灰风格一致） */
    public Color glowColor = Color.valueOf("efe6d4");
    public Color ringColor = Color.valueOf("d8c8a8");

    /** 原版发射终端箭头贴图 */
    public TextureRegion arrowRegion;

    public CoreLauncher(String name){
        super(name);
        update = true;
        solid = true;
        hasItems = true;
        itemCapacity = 60;
        configurable = true;
        saveConfig = false;
        canOverdrive = false;
        squareSprite = false;
    }

    @Override
    public void load(){
        super.load();
        arrowRegion = Core.atlas.find("launch-arrow");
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
        if(player != null && hasOne(player.team())){
            drawPlaceText(Core.bundle.get("mirror-world.launcher.exists"), x, y, false);
        }
    }

    public class CoreLauncherBuild extends Building {

        public float time;
        /** 运转强度（跟随 efficiency 平滑，仿原版发射终端 heat） */
        public float heat;
        public float statusLerp;
        /** 资源消耗节拍器：每满 60 刻消耗一次 */
        public float consTimer;

        public int launcherLevel(){
            return CoreLauncher.this.launcherLevel;
        }

        /** 是否处于可发射状态：必须同时满足供电与资源输入 */
        public boolean active(){
            return efficiency > 0.01f;
        }

        @Override
        public void updateTile(){
            boolean act = active();

            if(act){
                // 每 60 刻触发一次物品消耗（consumeItems 的消耗量即为每秒用量）
                consTimer += edelta();
                while(consTimer >= 60f){
                    consTimer -= 60f;
                    consume();
                }
                time += Time.delta * (0.5f + efficiency);
            }else{
                consTimer = 0f;
                // 断电/断料时缓慢退回待机相位
                time += Time.delta * 0.15f;
            }
            if(time > 3600f) time %= 3600f;

            heat = Mathf.lerpDelta(heat, act ? 1f : 0f, 0.05f);
            statusLerp = Mathf.lerpDelta(statusLerp, power == null ? 0f : power.status, 0.05f);
        }

        @Override
        public void draw(){
            super.draw();

            float z = Draw.z();
            float base = block.size * 4f;
            float pulse = 0.5f + 0.5f * Mathf.absin(Time.time, 24f, 1f);

            // ---- 四向箭头叠层（仿原版行星发射终端 Accelerator） ----
            if(arrowRegion != null && arrowRegion.found()){
                for(int l = 0; l < 4; l++){
                    float length = 7f + l * 5f;
                    Draw.color(Tmp.c1.set(ringColor).lerp(team.color, statusLerp * 0.55f),
                            ringColor, Mathf.absin(Time.time + l * 50f, 10f, 1f) * (0.45f + 0.45f * statusLerp));
                    for(int i = 0; i < 4; i++){
                        float rot = i * 90f + 45f;
                        Draw.rect(arrowRegion, x + Angles.trnsx(rot, length), y + Angles.trnsy(rot, length), rot + 180f);
                    }
                }
            }

            // 未运转：灰色待机提示（双斜线暗框）
            float sec = time / Time.toSeconds;
            float tsec = Time.time / Time.toSeconds;
            if(heat < 0.01f){
                Draw.color(ringColor, 0.18f + 0.08f * pulse);
                Lines.stroke(1.4f);
                Lines.square(x, y, base * 0.62f, 45f + sec * 9f);
                Lines.stroke(1f);
                Draw.color(ringColor, 0.30f);
                Lines.square(x, y, base * 0.40f, 45f - sec * 13f);
            }else{
                // ---- 运转态：双层旋转方框 + 旋转箭头（原版 Accelerator 的 heat 表现） ----
                Draw.z(Layer.bullet - 0.0001f);
                float rad = base * 0.74f;

                Draw.color(ringColor, 0.85f * heat);
                Lines.stroke(1.75f * heat);
                Lines.square(x, y, rad * 1.22f, 45f);

                Lines.stroke(3f * heat);
                Lines.square(x, y, rad, tsec * 22f);
                Lines.square(x, y, rad, -tsec * 22f);

                Draw.color(glowColor, Mathf.clamp(heat * 3f));
                if(arrowRegion != null && arrowRegion.found()){
                    for(int i = 0; i < 4; i++){
                        float rot = i * 90f + 45f + (-tsec * 20f) % 360f;
                        float length = 26f * heat;
                        Draw.rect(arrowRegion, x + Angles.trnsx(rot, length), y + Angles.trnsy(rot, length), rot + 180f);
                    }
                }else{
                    for(int i = 0; i < 4; i++){
                        float rot = i * 90f + 45f + (-tsec * 20f) % 360f;
                        Drawf.tri(x + Angles.trnsx(rot, 26f * heat), y + Angles.trnsy(rot, 26f * heat),
                                4.5f * heat, 10f * heat, rot + 180f);
                    }
                }

                // 中心菱形核心 + 旋转内框
                Draw.color(glowColor, 0.20f + 0.18f * pulse * heat);
                Lines.stroke(2f);
                Lines.square(x, y, base * 0.40f, 45f + sec * 14f);
                Draw.color(Color.white, 0.55f + 0.25f * pulse);
                Lines.stroke(1.2f);
                Lines.square(x, y, base * 0.22f, 45f - sec * 20f);

                // 软光晕（暖色）
                Drawf.light(x, y, base * 2.0f * (0.95f + 0.08f * pulse), glowColor, 0.22f + 0.14f * pulse * heat);
            }

            Draw.reset();
            Draw.z(z);
        }

        @Override
        public void drawSelect(){
            super.drawSelect();
            Drawf.dashCircle(x, y, block.size * 4f + 6f, glowColor.cpy().a(0.45f));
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
                t.add(Core.bundle.format("mirror-world.launcher.power",
                        active() ? Core.bundle.get("mirror-world.launcher.on") : Core.bundle.get("mirror-world.launcher.off"))).padTop(4f).row();
                t.button(Core.bundle.get("mirror-world.launcher.openmap"), Icon.map, () -> {
                    deselect();
                    ui.planet.show();
                }).size(200f, 44f).padTop(6f).row();
            }).pad(10f);
        }
    }
}
