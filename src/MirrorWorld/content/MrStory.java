package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.scene.Element;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import arc.input.KeyCode;
import arc.scene.ui.Label;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import arc.util.Align;
import arc.util.Log;
import arc.util.Time;
import mindustry.Vars;
import mindustry.game.EventType.BlockBuildEndEvent;
import mindustry.game.EventType.WorldLoadEvent;
import mindustry.gen.Building;
import mindustry.gen.Unit;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.Tile;
import mindustry.world.blocks.storage.CoreBlock;
import MirrorWorld.content.MirrorSystemPlanets;
import MirrorWorld.content.MrBlocks;
import MirrorWorld.content.PrecursorTeam;

import static mindustry.Vars.state;

/**
 * 镜界剧情系统：赛普罗先遣队 x 白队（硅基前体工业文明）。
 *
 * 背景：跃迁事故把玩家抛进镜界，核心数据库只剩赛普罗本地科技；
 * 行星上沉睡着前人类工业文明——纯硅基的"白队"遗迹。
 *
 * 五幕，严格按序播放（前幕未看完不会弹出后幕）：
 *   0 先遣队     —— 战役首次降落在镜界行星。
 *   1 数据库残响 —— 建成第一座回声核心。
 *   2 白色信号   —— 单位/核心接近白队遗迹。
 *   3 硅基回声   —— 建成全息投影阵列（波形与遗迹同源）。
 *   4 档案终结   —— 白队遗迹核心被摧毁。
 *
 * 进度与待触发标记全部存 Core.settings，跨存档持久。
 * 全程 try/catch：剧情系统任何异常都不影响游戏本体运行。
 */
public class MrStory {

    static final Color accent = Color.valueOf("9fd8ff");
    static final Color amber = Color.valueOf("ffb35c");
    static final String PROGRESS = "mw-story-progress";

    /* ============================================================
     *  剧情文本
     * ============================================================ */

    static class Page {
        final String title;
        final String[] text;

        Page(String title, String... text){
            this.title = title;
            this.text = text;
        }

        String full(){
            StringBuilder sb = new StringBuilder();
            for(String s : text){
                if(sb.length() > 0) sb.append("\n\n");
                sb.append(s);
            }
            return sb.toString();
        }
    }

    static final Seq<Page> STAGES = Seq.with(
            new Page("先遣队 // PROBE TEAM",
                    "这里是赛普罗先遣队旗舰「回声号」。跃迁事故把我们抛进了未知的星域。",
                    "核心数据库在跃迁中受损——里面只剩赛普罗本地的科技档案。铜、铅、煤、沙，还有几份残缺的图纸，仅此而已。",
                    "窗外是一颗悬挂着巨大人造星环的行星。数据库对它一无所知。我们需要从零开始，重建一切。"),
            new Page("数据库残响 // DATABASE ECHO",
                    "回声核心上线。数据库分片试图匹配这颗星球的坐标——失败。",
                    "所有已知星图里，都不存在这个星系。我们不在任何人的地图上。",
                    "那就把「这里」写进数据库。第一行：镜潮世界，可居住。"),
            new Page("白色信号 // WHITE SIGNAL",
                    "接近未知结构。测量结果超出了数据库的容错范围：这不是人类的手笔。",
                    "纯硅基逻辑阵列。白色涂装，无火控信号，无热源。它们已经沉默了很久，很久。",
                    "在人类抵达之前，这个星系属于另一个工业文明。它们不需要氧气，也不需要——我们。"),
            new Page("硅基回声 // SILICON ECHO",
                    "全息阵列校准完成。投影波形与遗迹防御矩阵完全同源。",
                    "它们在用同样的语言说话。只是，隔着数千年的静默。",
                    "数据库新增条目：前体文明——白队。状态：休眠。敌意：未知。"),
            new Page("档案终结 // ARCHIVE SEALED",
                    "前体核心静默。最后一束白色信号熄灭在星环之下。",
                    "核心舱里封存着它们的物资——锈蚀的钢材、打磨过的棱晶。它们也曾这样，一点一点地建造。",
                    "数据库最后一行：先遣队抵达，镜界苏醒。我们不再只是路过。")
    );

    /* ============================================================
     *  状态
     * ============================================================ */

    /** 白队遗迹核心（读档/生成后周期性重扫） */
    static final Seq<Tile> ruins = new Seq<>();
    static boolean ruinsArmed;
    static boolean dialogOpen;
    static boolean inited;
    static int tick;
    /** 本次地图会话中见过的遗迹核心最大数量（用于判定"被摧毁"） */
    static int maxRuinsSeen;

    public static void install(){
        if(inited) return;
        inited = true;

        Events.on(WorldLoadEvent.class, e -> {
            ruins.clear();
            ruinsArmed = false;
            maxRuinsSeen = 0;
            // 生成器的遗迹在 postGenerate 放置，延后一次扫描确保读到
            Time.runTask(60f, MrStory::scanRuins);

            // 第 0 幕：战役首次降落镜界行星
            try{
                if(progress() == 0 && state != null && state.rules.sector != null
                        && state.rules.sector.planet == MirrorSystemPlanets.antichthon){
                    arm(0);
                }
            }catch(Throwable t){
                Log.err("[MirrorWorld] story stage0 failed", t);
            }
        });

        Events.on(BlockBuildEndEvent.class, e -> {
            try{
                if(e.breaking || e.team == null || e.tile == null || e.tile.build == null) return;
                if(e.team != Vars.player.team()) return;

                // 第 1 幕：第一座回声核心
                if(e.tile.build.block == MrBlocks.coreEcho){
                    arm(1);
                }
                // 第 3 幕：全息投影阵列
                if(e.tile.build.block == MrBlocks.hologramArray){
                    arm(3);
                }
            }catch(Throwable t){
                Log.err("[MirrorWorld] story build check failed", t);
            }
        });

        Time.runTask(1f, MrStory::loop);
    }

    /* ============================================================
     *  进度存取（Core.settings 持久化）
     * ============================================================ */

    static int progress(){
        return Core.settings.getInt(PROGRESS, 0);
    }

    /** 标记第 idx 幕的触发条件已满足（无论当前进度到哪，都会按序补播）。 */
    static void arm(int idx){
        try{
            if(idx < 0 || idx >= STAGES.size) return;
            Core.settings.put("mw-story-arm-" + idx, true);
        }catch(Throwable ignored){
        }
    }

    static boolean armed(int idx){
        return Core.settings.getBool("mw-story-arm-" + idx, false);
    }

    /* ============================================================
     *  白队遗迹扫描
     * ============================================================ */

    /** 全图扫描白队（前体文明）核心建筑；周期调用以追踪摧毁进度。 */
    static void scanRuins(){
        try{
            if(Vars.world == null || Vars.world.tiles == null) return;
            mindustry.game.Team white = PrecursorTeam.get();
            if(white == null) return;
            ruins.clear();
            int w = Vars.world.width(), h = Vars.world.height();
            for(int x = 0; x < w; x++){
                for(int y = 0; y < h; y++){
                    Tile t = Vars.world.tile(x, y);
                    if(t == null || t.build == null) continue;
                    Building b = t.build;
                    if(b.team == white && b.block instanceof CoreBlock){
                        ruins.add(t);
                    }
                }
            }

            if(ruins.size > 0){
                ruinsArmed = true;
                if(ruins.size > maxRuinsSeen) maxRuinsSeen = ruins.size;
                // 第 2 幕具备触发条件：遗迹存在，等待玩家接近
                arm(2);
            }

            // 第 4 幕：遗迹核心数量减少 => 有前体核心被摧毁
            if(maxRuinsSeen > 0 && ruins.size < maxRuinsSeen){
                arm(4);
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] story ruin scan failed", t);
        }
    }

    /* ============================================================
     *  每帧循环：按序播放已触发的幕
     * ============================================================ */

    static void loop(){
        try{
            tick++;
            if(dialogOpen) return;

            // 周期重扫遗迹：追踪生成结果与摧毁进度
            if(tick % 120 == 0){
                scanRuins();
            }

            if(tick % 60 != 0) return;

            int p = progress();
            if(p < 0 || p >= STAGES.size) return;
            if(!armed(p)) return;

            // 第 2 幕：动态条件——玩家单位或核心当前帧仍接近遗迹才播
            if(p == 2 && !checkNearRuins()) return;

            show(p);
        }catch(Throwable t){
            Log.err("[MirrorWorld] story loop failed", t);
        }
    }

    /** 第 2 幕条件：玩家单位或任意己方核心接近遗迹核心。 */
    static boolean checkNearRuins(){
        try{
            if(ruins.isEmpty()) return false;
            float range = 220f;

            Unit u = Vars.player.unit();
            if(u != null && !u.dead){
                for(Tile t : ruins){
                    if(t.build != null && u.within(t.build, range)) return true;
                }
            }
            for(Building b : Vars.player.team().cores()){
                for(Tile t : ruins){
                    if(t.build != null && b.within(t.build, range)) return true;
                }
            }
        }catch(Throwable ignored){
        }
        return false;
    }

    /* ============================================================
     *  剧情对话框：全息打字机 + 45° 分隔线
     * ============================================================ */

    public static void show(int stage){
        try{
            if(stage < 0 || stage >= STAGES.size) return;
            Page page = STAGES.get(stage);
            dialogOpen = true;

            BaseDialog dialog = new BaseDialog("");
            dialog.cont.margin(0f);

            float maxW = Math.max(300f, Math.min(620f, Core.graphics.getWidth() / Scl.scl(1f) - 60f));

            Table panel = new Table();
            if(MrUI.panelGlass != null) panel.background(MrUI.panelGlass);
            panel.margin(22f);

            // 标题
            Label title = new Label(page.title);
            title.setColor(accent);
            title.setFontScale(1.1f);
            panel.add(title).left().row();

            // 45° 斜线分隔
            panel.add(new DiagLine()).height(12f).growX().padTop(6f).padBottom(10f).row();

            // 正文（打字机）
            Label body = new Label("");
            body.setWrap(true);
            body.setColor(Color.lightGray);
            body.setAlignment(Align.left, Align.top);

            Table inner = new Table();
            inner.add(body).width(maxW - 50f).left();
            ScrollPane sp = new ScrollPane(inner);
            sp.setScrollingDisabled(true, false);
            sp.setFadeScrollBars(false);
            // 点击正文：立即补完打字机
            sp.addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    completeTyping();
                    return false;
                }
            });

            panel.add(sp).growX().height(160f).row();

            // 页码 + 按钮
            Table bottom = new Table();
            bottom.add("[gray]// 传输 " + (stage + 1) + " / " + STAGES.size + " //")
                    .left().expandX().padRight(10f);
            bottom.button("跳过", () -> closeStage(dialog, stage));
            bottom.button("继续传输", () -> {
                if(typeIdx < typeFull.length()){
                    completeTyping();
                }else{
                    closeStage(dialog, stage);
                }
            });
            panel.add(bottom).growX().padTop(12f).row();

            dialog.cont.add(panel).size(maxW, 340f);

            dialog.show();
            startTypewriter(dialog, body, page.full());
        }catch(Throwable t){
            Log.err("[MirrorWorld] story show failed", t);
            dialogOpen = false;
        }
    }

    /** 收尾：推进进度、清触发标记、关闭对话框。 */
    static void closeStage(BaseDialog dialog, int stage){
        try{
            Core.settings.put(PROGRESS, stage + 1);
            Core.settings.put("mw-story-arm-" + stage, false);
        }catch(Throwable t){
            Log.err("[MirrorWorld] story save progress failed", t);
        }
        dialogOpen = false;
        try{
            dialog.hide();
        }catch(Throwable ignored){
        }
    }

    /* ============================================================
     *  打字机
     * ============================================================ */

    static final StringBuilder typed = new StringBuilder();
    static int typeIdx;
    static String typeFull = "";
    static Label typeLabel;
    static BaseDialog typeDialog;

    static void startTypewriter(BaseDialog dialog, Label label, String full){
        typeDialog = dialog;
        typeLabel = label;
        typeFull = full == null ? "" : full;
        typeIdx = 0;
        typed.setLength(0);
        label.setText("");
        Time.runTask(1f, MrStory::typeLoop);
    }

    /** 打字机自续循环；对话框关闭时自动终止。 */
    static void typeLoop(){
        try{
            if(typeDialog == null || typeDialog.parent == null){
                typeDialog = null;
                return;
            }
            if(typeIdx < typeFull.length()){
                typeIdx = Math.min(typeFull.length(), typeIdx + 2);
                typed.setLength(0);
                typed.append(typeFull, 0, typeIdx);
                if(typeLabel != null) typeLabel.setText(typed.toString());
            }
            Time.runTask(1f, MrStory::typeLoop);
        }catch(Throwable t){
            typeDialog = null;
        }
    }

    static void completeTyping(){
        try{
            if(typeIdx < typeFull.length()){
                typeIdx = typeFull.length();
                if(typeLabel != null) typeLabel.setText(typeFull);
            }
        }catch(Throwable ignored){
        }
    }

    /* ============================================================
     *  45° 斜线分隔元素
     * ============================================================ */

    static class DiagLine extends Element {
        @Override
        public void draw(){
            float len = Math.min(width, 40f);
            Lines.stroke(1.4f * Scl.scl(1f));
            Draw.color(accent, 0.85f);
            Lines.line(x, y + height, x + len, y);
            Draw.color(amber, 0.6f);
            Lines.line(x + len + 6f, y + height, x + len + 6f + len * 0.4f, y + height - len * 0.4f);
            Draw.reset();
        }
    }
}
