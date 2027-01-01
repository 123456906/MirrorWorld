package MirrorWorld;

import MirrorWorld.content.AntichthonBlocks;
import MirrorWorld.content.AntichthonGenerator;
import MirrorWorld.content.CoreLaunchers;
import MirrorWorld.content.CoreLauncher;
import MirrorWorld.content.MrBlocks;
import MirrorWorld.content.MrFx;
import MirrorWorld.content.MrTechTree;
import MirrorWorld.content.MrUnits;
import MirrorWorld.content.MirrorSystemPlanets;
import MirrorWorld.content.MrStatus;
import MirrorWorld.content.PrecursorTeam;
import arc.*;
import arc.graphics.Color;
import arc.graphics.Texture;
import arc.graphics.Texture.TextureFilter;
import arc.graphics.g2d.TextureRegion;
import arc.scene.Element;
import arc.scene.actions.Actions;
import arc.scene.event.ClickListener;
import arc.scene.event.InputEvent;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.CheckBox;
import arc.scene.ui.Dialog;
import arc.scene.ui.Image;
import arc.scene.ui.Label;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.layout.Table;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import arc.util.*;
import mindustry.Vars;
import mindustry.content.Planets;
import mindustry.ctype.UnlockableContent;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Icon;
import mindustry.gen.Player;
import mindustry.gen.Unit;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import mindustry.graphics.Pal;
import mindustry.mod.*;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.type.UnitType;
import mindustry.ui.Styles;
import mindustry.world.Block;
import mindustry.world.Tile;

public class MirrorWorld extends Mod {

    // 航母舰载机面板（任务 3）
    private Table carrierHud;
    private Label pulseLabel;
    private static final float CARRIER_W = 210f;
    private static final float CARRIER_H = 164f;

    // 镜面地板按钮（任务 9）
    private Table mirrorHud;
    private static final float MIRROR_W = 210f;
    private static final float MIRROR_H = 46f;

    private static final String SETTING_SHOW_LAUNCHER = "mirrorworld-showlauncher";
    private static final String SETTING_ANTIALIAS = "mirrorworld-antialias";
    private static final String SETTING_POSTFX = MrPostFx.SETTING_ENABLE;
    private static final String SETTING_FX_DETAILS = MrPostFx.SETTING_DETAILS;

    // 迁越目标区块加载完成后，在新区块核心旁重新生成迁越单位
    private UnitType pendingWarpType;
    private float pendingWarpHealth;

    public MirrorWorld() {
        Log.info("Loaded Mirror World mod constructor.");

        // 注册世界处理器的新字段：对话框（dialog open / dialog stop）
        MrLogicDialog.install();

        // 反射接管加载画面：MrBoot 继承原版 LoadRenderer，复制原版绘制代码后改造——
        // 保留原版画面与配色，按计算好的空白区域放置 A 星矢量图（不挡进度条），
        // 加载完成后把整屏快照交给 MrTransition 做丝滑过渡。
        // mod 构造器运行在资源加载线程（无当前 GL 上下文），而 LoadRenderer
        // 构造时就会编译着色器，因此切回主线程后再替换。
        Core.app.post(this::swapLoadingScreen);

        Events.on(WorldLoadEvent.class, e -> {
            // 真3D引擎：世界加载后挂每帧渲染回调（不能在 ClientLoad 挂——
            // batch 未就绪时 Draw.draw 的 Runnable 会被同步执行，即 v1 崩溃栈）
            Mr3DEngine.registerDrawHook();
            spawnPendingWarp();
            // 第一关开局强制把地图里原有的白队建筑 / 单位转换为黄队
            enforceFirstLevelYellowTeam();
            // 玩家单位可能在世界加载后才生成，再补一次确保全部为黄队
            Time.runTask(30f, this::enforceFirstLevelYellowTeam);
        });
        Events.on(PlayEvent.class, e -> enforceFirstLevelYellowTeam());
        // 原版在读档（SaveVersion.readRules / Logic 的 SaveLoadEvent）与扇区规则重载
        // （World.setSectorRules / Control.playSector）时都会调用 planet.applyRules()，
        // 把 defaultTeam 重置回 A 星规则里的白队；而第一关实际使用黄队核心，
        // 若不在这些回调之后恢复 defaultTeam，Control.playSector 会因
        // state.rules.defaultTeam.cores().isEmpty() 误判为“无核心”并重新生成区块，导致进度丢失。
        Events.on(SaveLoadEvent.class, e -> {
            if(!e.isMap) restoreFirstLevelDefaultTeam();
        });
        Events.on(RulesLoadEvent.class, e -> restoreFirstLevelDefaultTeam());

        // 点击屏幕特效：桌面 / 手机端在世界中点击时，于点击点绽开镜潮几何涟漪；
        // 多人时过滤他人点击（TapEvent 两端都会触发），游戏内只有自己能看到自己的特效
        Events.on(TapEvent.class, e -> {
            try {
                if (e.tile == null || !Vars.state.isPlaying()) return;
                if (e.player != null && e.player != Vars.player) return;
                MrFx.tapPulse.at(e.tile.worldx(), e.tile.worldy());
            } catch (Throwable t) {
                // 特效失败不影响交互
            }
        });

        Events.on(ClientLoadEvent.class, e -> {
            // 原版首次进战役会弹出只含 Serpulo / Erekir 的“选择起始战役”窗口；
            // 模组战役以 A 星为第一关，这里直接跳过它。
            Core.settings.put("campaignselect", true);
            MrUI.init();
            MrPostFx.init();
            MrFxGlow.init();
            // 重写行星 / 云层 / 星环光影着色器（遍历星图里所有行星网格）
            MrPlanetShaders.install();
            // 游戏内轻量光影：昼夜环境色 + 随太阳高度变化的单位影子
            MrWorldLight.init();
            // 画质档位框架 + 渲染管线（简约/经典/灵动视效/光追）
            MrGraphicsPipeline.init();
            // 真3D引擎（俯仰投影 + 网格侧壁 + Blinn-Phong 光照）
            Mr3DEngine.init();
            MrGraphicsUI.init();
            MrTransition.init();
            installAntichthonIcon();
            removeStartupFade();
            MrMenu.install();
            MrMenu.installDeco();
            installResearchDialog();
            MrTrans.init();
            MrStory.install();
            introHook = this::showLauncherDialog;
            createCarrierHud();
            createMirrorHud();
            setupSettings();
            CoreLaunchers.install();
            if (Core.settings.getBool(SETTING_SHOW_LAUNCHER, true)) {
                // 启动过渡期间不弹导览对话框，等加载页完全淡出、A 星落位后再显示
                Time.runTask(10f, () -> {
                    if (MrTransition.active()) {
                        float remain = Math.max(0.2f, MrTransition.DURATION - MrTransition.progress() * MrTransition.DURATION);
                        Time.runTask(remain * Time.toSeconds + 36f, this::showLauncherDialog);
                    } else {
                        this.showLauncherDialog();
                    }
                });
            }
        });
    }

    /** 是否为第一关（「受命于天」/ A 星 96 号初始区块）。 */
    private boolean isFirstLevelSector(Sector sector) {
        return sector != null && sector.planet == MirrorSystemPlanets.antichthon && sector.id == MirrorSystemPlanets.START_SECTOR;
    }

    /**
     * 原版在读档 / 扇区规则重载时会调用 planet.applyRules() 把 defaultTeam 重置回白队；
     * 第一关的世界里只有黄队核心，这里在之后把 defaultTeam 恢复成黄队，
     * 否则 Control.playSector 会判定“默认队伍没有核心”而重新生成区块、覆盖存档。
     */
    private void restoreFirstLevelDefaultTeam() {
        try{
            if(Vars.headless || Vars.net.client() || Vars.state == null || !Vars.state.isCampaign()) return;
            Sector sector = Vars.state.getSector();
            if(!isFirstLevelSector(sector)) return;

            Team yellow = Team.sharded;
            // 只有世界里确实存在黄队核心时才接管，真正无核心的新区块仍走原版流程
            if(Vars.state.teams.cores(yellow).isEmpty()) return;

            Vars.state.rules.defaultTeam = yellow;
            Vars.state.teams.updateActive(yellow);
            Vars.state.gameOver = false;

            if(sector.info != null && sector.info.spawnPosition == 0){
                CoreBuild core = Vars.state.teams.cores(yellow).first();
                if(core != null){
                    sector.info.spawnPosition = core.pos();
                    sector.saveInfo();
                }
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] first level default team restore failed", t);
        }
    }

    /**
     * 第一关（「受命于天」/ A 星 96 号初始区块）开局时，强制把地图内所有白队（PrecursorTeam）
     * 建筑与单位转换为黄队（Team.sharded），并把默认队伍设为黄队。其它区块保持白队不变。
     */
    private void enforceFirstLevelYellowTeam() {
        try{
            if(Vars.headless || Vars.net.client() || Vars.state == null || !Vars.state.isCampaign()) return;
            Sector sector = Vars.state.getSector();
            if(!isFirstLevelSector(sector)) return;

            Team yellow = Team.sharded;
            Team white = PrecursorTeam.get();
            Vars.state.rules.defaultTeam = yellow;

            // 1. 解除白队旧核心登记
            Seq<CoreBuild> whiteCores = new Seq<>(Vars.state.teams.cores(white));
            for(CoreBuild c : whiteCores){
                if(c != null) Vars.state.teams.unregisterCore(c);
            }

            // 2. 地图内所有白队建筑改为黄队
            Seq<Building> converts = new Seq<>();
            for(Building b : Groups.build){
                if(b != null && b.team == white) converts.add(b);
            }
            for(Building b : converts){
                Call.setTeam(b, yellow);
            }

            // 3. 地图内所有白队单位改为黄队（含玩家当前单位）
            for(Unit u : Groups.unit){
                if(u == null || u.team != white) continue;
                if(u.controller() instanceof Player pl) pl.team(yellow);
                else u.team(yellow);
            }
            for(Player pl : Groups.player){
                if(pl != null && pl.team() == white) pl.team(yellow);
            }

            // 4. 同步登记黄队核心并清除游戏结束标记，防止切换期间被判定为丢区块
            for(Building b : Groups.build){
                if(b instanceof CoreBuild core && core.team == yellow){
                    Vars.state.teams.registerCore(core);
                }
            }
            Vars.state.teams.updateActive(yellow);
            Vars.state.teams.updateTeamStats();
            Vars.state.gameOver = false;
            Call.setRules(Vars.state.rules);

            if(sector.info != null && converts.size > 0){
                sector.info.hasCore = true;
                Seq<CoreBuild> yellowCores = Vars.state.teams.cores(yellow);
                if(yellowCores.size > 0){
                    sector.info.bestCoreType = yellowCores.max(e -> e.block.size).block;
                }
                sector.saveInfo();
                Log.info("[MirrorWorld] first level team enforced to yellow: converted " + converts.size + " buildings");
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] first level team enforce failed", t);
        }
    }

    /**
     * 移除原版启动黑幕：UI.build() 会在 Core.scene.root 最上层加一个 FadeInFragment，
     * 从加载结束第一帧起用 40 帧把纯黑遮罩淡出。它盖在菜单与我们的加载页快照之上，
     * 造成加载页切主菜单时先黑一下再显示动画。加载页 → 主界面的过渡已由
     * {@link MrTransition} 负责，这里直接把这个黑幕元素摘掉。
     */
    private void removeStartupFade() {
        try {
            if (Core.scene == null || Core.scene.root == null) return;
            Seq<Element> children = Core.scene.root.getChildren();
            for (int i = children.size - 1; i >= 0; i--) {
                Element e = children.get(i);
                if (e != null && e.getClass().getName().contains("FadeInFragment")) {
                    e.remove();
                }
            }
            Log.info("[MirrorWorld] startup fade overlay removed");
        } catch (Throwable t) {
            Log.err("[MirrorWorld] startup fade removal failed: " + t);
        }
    }

    /** 用自定义贴图替换安通提克（A星）在星图星球列表中的图标。 */
    private void installAntichthonIcon() {
        try {
            TextureRegion region = Core.atlas.find("mirror-world-antichthon-icon");
            if (region == null || !region.found()) {
                Log.err("[MirrorWorld] antichthon icon region not found");
                return;
            }
            TextureRegionDrawable drawable = new TextureRegionDrawable(region);
            Icon.icons.put("antichthon-icon", drawable);
            Icon.icons.put("antichthon-iconSmall", drawable);
            MirrorSystemPlanets.antichthon.icon = "antichthon-icon";
            Log.info("[MirrorWorld] antichthon planet icon installed");
        } catch (Throwable t) {
            Log.err("[MirrorWorld] antichthon icon install failed: " + t);
        }
    }

    /** 供菜单按钮打开镜界导览。 */
    public static void openIntro() {
        if (introHook != null) {
            try {
                introHook.run();
            } catch (Throwable t) {
                Log.err("Failed to open intro: " + t);
            }
        }
    }

    /** 用美化版科技树对话框替换原版 ResearchDialog（解锁逻辑不变，仅排列与样式更美观）。 */
    private void installResearchDialog() {
        try {
            if (!(Vars.ui.research instanceof MrResearchDialog)) {
                Vars.ui.research = new MrResearchDialog();
                Log.info("[MirrorWorld] custom research dialog installed");
            }
        } catch (Throwable t) {
            Log.err("[MirrorWorld] research dialog replacement failed: " + t);
        }
    }

    private static Runnable introHook;

    /**
     * 反射替换 ClientLauncher 的私有 loader 字段，让加载动画剩余部分
     * 完全由 MrBoot 渲染。失败时静默回退原版加载画面。
     */
    private void swapLoadingScreen() {
        try {
            if (!(Vars.platform instanceof mindustry.ClientLauncher)) return;
            java.lang.reflect.Field f = mindustry.ClientLauncher.class.getDeclaredField("loader");
            f.setAccessible(true);
            Object old = f.get(Vars.platform);
            if (old instanceof MrBoot) return;
            f.set(Vars.platform, new MrBoot());
            if (old instanceof arc.util.Disposable) {
                try {
                    ((arc.util.Disposable) old).dispose();
                } catch (Throwable ignored) {
                }
            }
            Log.info("[MirrorWorld] custom loading screen installed");
        } catch (Throwable t) {
            Log.err("[MirrorWorld] loading screen swap failed: " + t);
        }
    }

    private void setupSettings() {
        try {
            Vars.ui.settings.game.checkPref(SETTING_SHOW_LAUNCHER, true);
        } catch (Exception ex) {
            Log.err("Failed to add settings pref: " + ex);
        }

        try {
            // 抗锯齿开关：由主菜单右下角悬浮按钮移入 设置 → 图形；
            // 默认值迁移旧的 "linear" 键，避免老玩家设置丢失
            boolean migrated = Core.settings.getBool("linear", false);
            Vars.ui.settings.graphics.checkPref(SETTING_ANTIALIAS, migrated, v -> {
                Core.settings.put("linear", v);
                applyLinearFilter(v);
            });
            // 启动时应用已保存的状态
            applyLinearFilter(Core.settings.getBool(SETTING_ANTIALIAS, migrated));
        } catch (Exception ex) {
            Log.err("Failed to add antialiasing setting: " + ex);
        }

        try {
            // 镜潮屏幕后处理（充能/迁越时的涟漪与色散）：可在设置中关闭
            Vars.ui.settings.graphics.checkPref(SETTING_POSTFX, true);
            // 高细节特效：关闭后跳过多余的 bloom 与火花，节省性能
            Vars.ui.settings.graphics.checkPref(SETTING_FX_DETAILS, true);
        } catch (Exception ex) {
            Log.err("Failed to add fx settings: " + ex);
        }
    }

    // ================= 启动界面 =================
    private void showLauncherDialog() {
        Dialog dialog = new Dialog("", Styles.defaultDialog);
        dialog.setBackground(MrUI.panelGlass != null ? MrUI.panelGlass : Styles.black8);
        dialog.setFillParent(true);
        dialog.cont.clear();
        dialog.cont.margin(0f);

        // 圆角玻璃面板，居中显示
        Table panel = new Table();
        panel.setBackground(MrUI.panelGlass != null ? MrUI.panelGlass : Styles.black6);
        panel.margin(18f);

        // 顶部品牌区
        TextureRegion logo = Core.atlas.find("logo");
        if (!logo.found()) logo = Core.atlas.find("ui/logo");
        if (logo.found()) {
            float aspect = logo.height / (float) logo.width;
            panel.add(new Image(logo)).height(96f).width(96f / Math.max(0.01f, aspect)).padTop(4f).padBottom(6f).row();
        } else {
            Label title = new Label("PARALLAX", Styles.outlineLabel);
            title.setColor(MrUI.mirrorAccent);
            panel.add(title).padTop(6f).padBottom(4f).row();
        }

        Label subtitle = new Label("MIRROR SECTOR // CONTENT TERMINAL");
        subtitle.setColor(MrUI.mirrorAccent);
        panel.add(subtitle).padBottom(14f).row();

        Table body = new Table();
        body.top();

        Table leftList = new Table();
        leftList.top().left();
        ScrollPane leftScroll = new ScrollPane(leftList);
        leftScroll.setScrollingDisabled(true, false);
        leftScroll.setFadeScrollBars(false);

        Table leftWrap = new Table();
        leftWrap.setBackground(Styles.black6);
        leftWrap.add(leftScroll).grow().pad(8f);

        Table rightDetail = new Table();
        rightDetail.top().left();
        ScrollPane rightScroll = new ScrollPane(rightDetail);
        rightScroll.setScrollingDisabled(true, false);
        rightScroll.setFadeScrollBars(false);

        Table rightWrap = new Table();
        rightWrap.setBackground(Styles.black3);
        rightWrap.add(rightScroll).grow().pad(10f);

        Seq<Block> modBlocks = new Seq<>();
        Mods.LoadedMod thisMod = Vars.mods.getMod(MirrorWorld.class);
        if (thisMod != null) {
            for (Block b : Vars.content.blocks()) {
                if (b.minfo != null && b.minfo.mod == thisMod) {
                    if (!b.isHidden() && b.uiIcon != null) {
                        modBlocks.add(b);
                    }
                }
            }
        }

        // 使用标准 lambda 排序，不再依赖 Structs
        modBlocks.sort((a, b) -> a.localizedName.compareTo(b.localizedName));

        Table[] selected = {null};

        if (modBlocks.isEmpty()) {
            rightDetail.add(new Label(MrUI.tr("mirror-world.launcher.empty", "暂无建筑"))).pad(20f);
        } else {
            for (int i = 0; i < modBlocks.size; i++) {
                Block b = modBlocks.get(i);
                Table item = new Table();
                item.setBackground(i == 0 ? Styles.flatDown : Styles.black6);
                item.margin(4f);

                TextureRegion icon = b.uiIcon;
                if (icon != null && icon.found()) {
                    item.add(new Image(icon)).size(32f).padRight(8f);
                }
                item.add(new Label(b.localizedName)).left().growX();

                item.addListener(new ClickListener(){
                    @Override
                    public void enter(InputEvent event, float x, float y, int pointer, Element from){
                        if (selected[0] != item) item.setBackground(Styles.flatOver);
                    }

                    @Override
                    public void exit(InputEvent event, float x, float y, int pointer, Element to){
                        if (selected[0] != item) item.setBackground(Styles.black6);
                    }

                    @Override
                    public void clicked(InputEvent event, float x, float y){
                        if (selected[0] != null) selected[0].setBackground(Styles.black6);
                        selected[0] = item;
                        item.setBackground(Styles.flatDown);
                        updateDetail(rightDetail, b);
                    }
                });

                if (i == 0) selected[0] = item;
                leftList.add(item).growX().height(44f).padBottom(4f).row();
            }

            updateDetail(rightDetail, modBlocks.get(0));
        }

        body.add(leftWrap).width(300f).growY().padRight(12f);
        body.add(rightWrap).grow();
        panel.add(body).grow().row();

        Table bottom = new Table();
        CheckBox showAgain = new CheckBox(MrUI.tr("mirror-world.launcher.hidesetting", "不再显示"));
        showAgain.setChecked(!Core.settings.getBool(SETTING_SHOW_LAUNCHER, true));
        showAgain.changed(() -> {
            Core.settings.put(SETTING_SHOW_LAUNCHER, !showAgain.isChecked());
        });
        bottom.add(showAgain).padRight(20f);
        bottom.button(MrUI.tr("mirror-world.launcher.enter", "进入游戏"), Styles.defaultt, dialog::hide).size(180f, 48f).pad(8f);
        bottom.button(MrUI.tr("mirror-world.launcher.qq", "加入 QQ 群 / 反馈"), Styles.defaultt, () -> {
            try {
                // 群号 1127248641：mqqapi 直跳群名片（手机端 QQ 一键加群）
                Core.app.openURI("mqqapi://card/show_pslcard?src_type=internal&version=1&uin=1127248641&card_type=group&source=qrcode");
            } catch (Exception e) {
                Log.err("Failed to open URL: " + e);
            }
        }).size(200f, 48f).pad(8f);

        panel.add(bottom).growX().padTop(12f);

        // 按窗口自适应，避免小屏溢出
        float panelW = 960f, panelH = 620f;
        if (Core.scene != null) {
            panelW = Math.min(960f, Math.max(480f, Core.scene.getWidth() - 80f));
            panelH = Math.min(620f, Math.max(360f, Core.scene.getHeight() - 80f));
        }
        dialog.cont.add(panel).size(panelW, panelH);

        // 入场过渡：整体淡入
        dialog.color.a = 0f;
        dialog.show();
        dialog.addAction(Actions.fadeIn(0.24f));
    }

    private void updateDetail(Table detail, Block b) {
        detail.clear();
        detail.top().left();
        detail.margin(10f);

        if (b.uiIcon != null && b.uiIcon.found()) {
            detail.add(new Image(b.uiIcon)).size(112f).padTop(6f).padBottom(8f).row();
        }
        Label name = new Label(b.localizedName, Styles.outlineLabel);
        name.setColor(Pal.accent);
        detail.add(name).padBottom(10f).row();

        String desc = b.description;
        if (desc == null || desc.isEmpty()) {
            desc = MrUI.tr("mirror-world.launcher.nodesc", "暂无描述");
        }
        Label descLabel = new Label(desc);
        descLabel.setWrap(true);
        descLabel.setAlignment(Align.left);
        descLabel.setColor(Color.lightGray);
        detail.add(descLabel).width(560f).pad(8f).row();

        // 切换建筑时轻微淡入，避免内容瞬间跳变
        detail.color.a = 0f;
        detail.addAction(Actions.fadeIn(0.16f));
    }

    // ================= 抗锯齿（线性过滤）应用 =================
    private void applyLinearFilter(boolean linear) {
        TextureFilter filter = linear ? TextureFilter.linear : TextureFilter.nearest;
        try {
            for (Texture tex : Core.atlas.getTextures()) {
                tex.setFilter(filter);
            }
            Log.info("Applied " + filter + " to all textures.");
        } catch (Exception ex) {
            Log.err("Failed to apply filter: " + ex);
        }
    }

    // ================= 航母舰载机面板（任务 3） =================
    private void createCarrierHud() {
        carrierHud = new Table();
        carrierHud.name = "carrierHud";
        carrierHud.visible = false;
        carrierHud.setBackground(Styles.black6);
        carrierHud.setSize(CARRIER_W, CARRIER_H);

        carrierHud.button(MrUI.tr("mirror-world.carrier.launch", "发射一架舰载机"), Styles.defaultt, () -> {
            Unit u = Vars.player == null ? null : Vars.player.unit();
            if (u != null) MrUnits.CarrierAbility.launchOne(u);
        }).size(CARRIER_W - 16f, 42f).padBottom(6f).row();

        carrierHud.button(MrUI.tr("mirror-world.carrier.launch-all", "全部发射"), Styles.defaultt, () -> {
            Unit u = Vars.player == null ? null : Vars.player.unit();
            if (u != null) MrUnits.CarrierAbility.launchAll(u);
        }).size(CARRIER_W - 16f, 42f).padBottom(4f).row();

        // NH 式主动技能：镜潮脉冲（冷却显示在下方）
        carrierHud.button(MrUI.tr("mirror-world.carrier.pulse", "镜潮脉冲"), Styles.defaultt, () -> {
            Unit u = Vars.player == null ? null : Vars.player.unit();
            if (u != null) MrUnits.PulseAbility.trigger(u);
        }).size(CARRIER_W - 16f, 42f).padBottom(2f).row();

        pulseLabel = new Label(MrUI.tr("mirror-world.pulse.ready", "镜潮脉冲：就绪"));
        pulseLabel.setAlignment(Align.center);
        pulseLabel.setFontScale(0.85f);
        carrierHud.add(pulseLabel).width(CARRIER_W - 16f).height(18f).row();

        Events.run(Trigger.update, () -> {
            if (carrierHud == null || Core.scene == null || Core.scene.root == null) return;

            Unit u = Vars.player == null ? null : Vars.player.unit();
            boolean show = u != null && (MrUnits.CarrierAbility.of(u) != null || MrUnits.PulseAbility.of(u) != null);
            boolean was = carrierHud.visible;
            carrierHud.visible = show;

            if (show && pulseLabel != null) {
                MrUnits.PulseAbility pulse = MrUnits.PulseAbility.of(u);
                if (pulse == null) {
                    pulseLabel.setText("");
                } else if (pulse.ready()) {
                    pulseLabel.setText(MrUI.tr("mirror-world.pulse.ready", "镜潮脉冲：就绪"));
                } else {
                    pulseLabel.setText(MrUI.tr("mirror-world.pulse.cooldown", "镜潮脉冲：{0}s", String.format("%.1f", pulse.remainSeconds())));
                }
            }

            // 出现时淡入，避免面板硬切
            if (show && !was) {
                carrierHud.color.a = 0f;
                carrierHud.addAction(Actions.fadeIn(0.18f));
            }

            if (carrierHud.parent == null) {
                Core.scene.root.addChild(carrierHud);
            }
            if (show && carrierHud.parent != null) {
                carrierHud.toFront();
                carrierHud.setPosition(24f, Core.scene.getHeight() / 2f - CARRIER_H / 2f);
            }
        });
    }

    /** 列出所有已占领区块（可跨行星），供玩家选择迁越目标。 */
    private void showWarpTargets(){
        Dialog dialog = new Dialog(MrUI.tr("mirror-world.warp.title", "迁越"));
        dialog.cont.add(MrUI.tr("mirror-world.warp.hint", "选择已占领的区块（可跨行星）")).padBottom(8f).row();

        Table list = new Table();
        int count = 0;

        for(Planet planet : Vars.content.planets()){
            for(Sector sector : planet.sectors){
                if(!sector.hasBase() || sector == Vars.state.getSector()) continue;

                count++;
                list.button(planet.localizedName + " - " + sector.name(), Styles.defaultt, () -> {
                    dialog.hide();
                    warpTo(sector);
                }).size(460f, 46f).pad(4f).row();
            }
        }

        if(count == 0){
            list.add(MrUI.tr("mirror-world.warp.empty", "暂无可迁越的已占领区块")).pad(16f);
        }

        dialog.cont.add(new ScrollPane(list)).size(490f, 380f).row();
        dialog.cont.button(MrUI.tr("mirror-world.warp.cancel", "取消"), Styles.defaultt, dialog::hide).size(160f, 44f).padTop(8f);
        dialog.show();
    }

    /** 把玩家当前附身的迁越单位送往目标区块。 */
    private void warpTo(Sector target){
        if(Vars.player == null || target == null || !target.hasBase()) return;
        if(Vars.state.getSector() == target) return;

        Unit unit = Vars.player.unit();
        if(unit == null) return;

        // 跨区块迁越涉及存档读写，多人模式下不处理
        if(Vars.net.active()){
            Vars.ui.showInfoToast(MrUI.tr("mirror-world.warp.multiplayer", "多人模式下无法迁越"), 3f);
            return;
        }

        pendingWarpType = unit.type;
        pendingWarpHealth = unit.health;

        // 单位离开当前区块，避免目标区块出现重复单位
        unit.remove();

        // playSector 会先保存当前区块，再加载目标区块
        Vars.control.playSector(target);
    }

    /** 目标区块加载完成后，在核心旁重新生成迁越单位。 */
    private void spawnPendingWarp(){
        if(pendingWarpType == null) return;

        UnitType type = pendingWarpType;
        float health = pendingWarpHealth;
        pendingWarpType = null;

        Time.runTask(5f, () -> {
            if(Vars.player == null || Vars.player.team() == null) return;

            Building core = Vars.player.team().core();
            if(core == null) return;

            Unit unit = type.create(Vars.player.team());
            unit.x = core.x;
            unit.y = core.y;
            unit.rotation = 90f;
            unit.health = Math.min(unit.maxHealth, health);
            unit.add();
        });
    }

    // ================= 迁越按钮 =================
    private void createMirrorHud() {
        mirrorHud = new Table();
        mirrorHud.name = "mirrorHud";
        mirrorHud.visible = false;
        mirrorHud.setBackground(Styles.black6);
        mirrorHud.setSize(MIRROR_W, MIRROR_H);

        mirrorHud.button(MrUI.tr("mirror-world.warp.button", "迁越"), Styles.defaultt, () -> {
            if (Vars.state.isCampaign()) {
                showWarpTargets();
            }
        }).size(MIRROR_W, MIRROR_H);

        Events.run(Trigger.update, () -> {
            if (mirrorHud == null || Core.scene == null || Core.scene.root == null) return;

            Unit u = Vars.player == null ? null : Vars.player.unit();
            // 必须由玩家手动附身具备迁越能力的单位，屏幕才显示迁越按钮
            boolean warpCapable = false;
            if(u != null && u.type != null){
                for(mindustry.entities.abilities.Ability a : u.type.abilities){
                    if(a instanceof MrUnits.WarpAbility){
                        warpCapable = true;
                        break;
                    }
                }
            }
            boolean show = Vars.state.isCampaign() && warpCapable;
            boolean was = mirrorHud.visible;
            mirrorHud.visible = show;

            if (show && !was) {
                mirrorHud.color.a = 0f;
                mirrorHud.addAction(Actions.fadeIn(0.18f));
            }

            if (mirrorHud.parent == null) {
                Core.scene.root.addChild(mirrorHud);
            }
            if (show && mirrorHud.parent != null) {
                mirrorHud.toFront();
                mirrorHud.setPosition(24f, Core.scene.getHeight() / 2f - CARRIER_H / 2f - MIRROR_H - 12f);
            }
        });
    }

    // ================= 内容加载 =================
    @Override
    public void loadContent() {
        Log.info("Loading Mirror World content...");

        MrUnits.load();
        MrBlocks.load();
        CoreLauncher.loadContent();
        MrStatus.load();
        MrCustomTech.load();
        AntichthonBlocks.load();
        AntichthonGenerator.loadBlueprints();
        PrecursorTeam.load();
        MirrorSystemPlanets.load();
        MrTechTree.load();

        Events.on(ContentInitEvent.class, e -> {
            Planet antichthon = MirrorSystemPlanets.antichthon;
            if (antichthon == null) {
                Log.err("Antichthon planet is null!");
                return;
            }

            ObjectSet<Planet> allPlanets = new ObjectSet<>();
            allPlanets.add(Planets.sun);
            allPlanets.add(Planets.serpulo);
            allPlanets.add(Planets.erekir);
            allPlanets.add(Planets.tantros);
            allPlanets.add(Planets.gier);
            allPlanets.add(Planets.notva);
            allPlanets.add(Planets.verilus);
            allPlanets.add(antichthon);

            for (UnlockableContent c : Vars.content.blocks()) {
                if (c.minfo.mod == null) {
                    c.alwaysUnlocked = true;
                    c.shownPlanets = allPlanets;
                }
            }
            for (UnlockableContent c : Vars.content.items()) {
                if (c.minfo.mod == null) {
                    c.alwaysUnlocked = true;
                    c.shownPlanets = allPlanets;
                }
            }
            for (UnlockableContent c : Vars.content.liquids()) {
                if (c.minfo.mod == null) {
                    c.alwaysUnlocked = true;
                    c.shownPlanets = allPlanets;
                }
            }
            for (UnlockableContent c : Vars.content.units()) {
                if (c.minfo.mod == null) {
                    c.alwaysUnlocked = true;
                    c.shownPlanets = allPlanets;
                }
            }
            for (UnlockableContent c : Vars.content.statusEffects()) {
                if (c.minfo.mod == null) {
                    c.alwaysUnlocked = true;
                    c.shownPlanets = allPlanets;
                }
            }
            // 任务 8：反转原版星球解锁——原本直接解锁的关闭，原本锁定的打开，
            // 以突出“镜界”主题。
            Planets.serpulo.alwaysUnlocked = false;
            Planets.erekir.alwaysUnlocked = false;
            Planets.serpulo.visible = false;
            Planets.erekir.visible = false;
            Planets.tantros.alwaysUnlocked = true;
            Planets.tantros.accessible = true;
            Planets.tantros.visible = true;

            Log.info("All vanilla content unlocked on all planets!");
        });

        Log.info("Mirror World loaded!");
    }
}