package MirrorWorld;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.ui.Label;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;
import arc.util.Align;
import arc.util.Log;
import arc.util.Time;
import mindustry.Vars;
import mindustry.game.EventType.ResetEvent;
import mindustry.gen.LogicIO;
import mindustry.logic.LAssembler;
import mindustry.logic.LCategory;
import mindustry.logic.LExecutor;
import mindustry.logic.LStatement;
import mindustry.logic.LVar;
import mindustry.ui.Styles;

import java.util.Locale;

/**
 * 世界处理器（world processor）的新逻辑字段：对话框（dialog）。
 *
 * 用法：
 *   dialog open "文本" 打字时间 清除时间
 *   dialog stop
 *
 *   - 文本支持字符串字面量或变量，打字机效果逐字显示；
 *   - 打字时间：打完整个文本所需秒数（<=0 立即显示）；
 *   - 清除时间：打字结束后经过多少秒清空对话框内文字（<=0 不清空）；
 *   - 对话框一旦打开会一直保留，必须执行 dialog stop 才会关闭。
 */
public final class MrLogicDialog {

    private static boolean installed;

    private static Table root, panel;
    private static Label textLabel;
    private static boolean uiBuilt;
    private static boolean open, cleared;

    private static String fullText = "";
    private static float typeTime, clearTime, elapsed;
    private static int lastShown = -1;

    private MrLogicDialog() {
    }

    /** 在模组构造器中调用：注册逻辑语句、解析器与重置监听。 */
    public static void install() {
        if (installed) return;
        installed = true;

        try {
            // 移除旧版本（模组热重载时可能残留）同名语句，再注册新语句
            LogicIO.allStatements.removeAll(p -> {
                try {
                    LStatement st = p.get();
                    return st != null && "dialog".equals(st.statementKey());
                } catch (Throwable t) {
                    return false;
                }
            });
            LogicIO.allStatements.add(DialogStatement::new);
            LAssembler.customParsers.put("dialog", MrLogicDialog::parse);
            Log.info("[MirrorWorld] world processor dialog statement registered");
        } catch (Throwable t) {
            Log.err("[MirrorWorld] failed to register dialog statement", t);
        }

        try {
            arc.Events.on(ResetEvent.class, e -> reset());
        } catch (Throwable t) {
            Log.err("[MirrorWorld] dialog reset listener failed", t);
        }
    }

    /* ============================================================
     *  逻辑语句（编辑器界面 + 代码读写）
     * ============================================================ */

    public enum DialogAction {
        open, stop;

        public static final DialogAction[] all = values();
    }

    public static class DialogStatement extends LStatement {
        public DialogAction action = DialogAction.open;
        public String text = "\"Hello\"";
        public String typeTime = "1";
        public String clearTime = "5";

        @Override
        public void build(Table table) {
            table.clearChildren();

            table.button(b -> {
                b.label(() -> bundle(action)).growX().wrap().labelAlign(Align.center);
                b.clicked(() -> showSelect(b, DialogAction.all, action, o -> {
                    action = o;
                    build(table);
                }, 2, c -> c.width(120f)));
            }, Styles.logict, () -> {}).size(120f, 40f).padLeft(2).color(table.color);

            if (action == DialogAction.open) {
                fields(table, "text", text, str -> text = str);
                fields(table, "dialogTypeTime", typeTime, str -> typeTime = str);
                fields(table, "dialogClearTime", clearTime, str -> clearTime = str);
            }
        }

        @Override
        public LExecutor.LInstruction build(LAssembler builder) {
            if (action == DialogAction.stop) {
                return new DialogI(true, null, null, null);
            }
            return new DialogI(false, builder.var(text), builder.var(typeTime), builder.var(clearTime));
        }

        @Override
        public void write(StringBuilder builder) {
            builder.append("dialog ").append(action.name());
            if (action == DialogAction.open) {
                builder.append(' ').append(text == null ? "\"\"" : text)
                        .append(' ').append(typeTime == null ? "0" : typeTime)
                        .append(' ').append(clearTime == null ? "0" : clearTime);
            }
        }

        @Override
        public String statementKey() {
            return "dialog";
        }

        @Override
        public boolean privileged() {
            return true;
        }

        @Override
        public LCategory category() {
            return LCategory.world;
        }
    }

    private static LStatement parse(String[] tokens) {
        DialogStatement st = new DialogStatement();
        if (tokens.length > 1 && tokens[1] != null && "stop".equals(tokens[1].toLowerCase(Locale.ROOT))) {
            st.action = DialogAction.stop;
            return st;
        }
        st.action = DialogAction.open;
        if (tokens.length > 2 && tokens[2] != null) st.text = tokens[2];
        if (tokens.length > 3 && tokens[3] != null) st.typeTime = tokens[3];
        if (tokens.length > 4 && tokens[4] != null) st.clearTime = tokens[4];
        return st;
    }

    /** 执行逻辑指令：打开/更新对话框，或执行 stop 关闭对话框。 */
    public static class DialogI implements LExecutor.LInstruction {
        public boolean stop;
        public LVar text, typeTime, clearTime;

        public DialogI(boolean stop, LVar text, LVar typeTime, LVar clearTime) {
            this.stop = stop;
            this.text = text;
            this.typeTime = typeTime;
            this.clearTime = clearTime;
        }

        public DialogI() {
        }

        @Override
        public void run(LExecutor exec) {
            if (Vars.headless) return;

            if (stop) {
                MrLogicDialog.stop();
                return;
            }

            String str;
            if (text == null) {
                str = "";
            } else if (text.isobj) {
                str = LExecutor.PrintI.toString(text.objval);
            } else {
                double v = text.numval;
                str = Math.abs(v - Math.round(v)) < 0.00001 ? String.valueOf(Math.round(v)) : String.valueOf(v);
            }

            float tt = typeTime == null ? 0f : typeTime.numf();
            float ct = clearTime == null ? 0f : clearTime.numf();
            MrLogicDialog.open(str, tt, ct);
        }
    }

    /* ============================================================
     *  客户端对话框渲染
     * ============================================================ */

    private static void ensureUi() {
        if (uiBuilt || Vars.headless) return;
        uiBuilt = true;
        try {
            root = new Table();
            root.setFillParent(true);
            root.bottom();
            root.touchable = Touchable.disabled;

            panel = new Table();
            panel.setBackground(MrUI.dialogGlass != null ? MrUI.dialogGlass : Styles.black6);
            panel.margin(16f);
            panel.touchable = Touchable.disabled;

            float w = Math.max(240f, Math.min(Core.graphics.getWidth() / Scl.scl(1f) * 0.7f, 620f));

            // 顶部几何装饰（与镜界八角风格呼应）
            panel.add(new DialogOrnament()).growX().height(18f).padTop(2f).row();

            Label title = new Label(Core.bundle.get("mr.dialog.title", "Dialog"), Styles.outlineLabel);
            title.setColor(MrUI.mirrorAccent);
            title.setAlignment(Align.center);
            panel.add(title).padBottom(4f).row();

            textLabel = new Label("", Styles.outlineLabel);
            textLabel.setWrap(true);
            textLabel.setAlignment(Align.center);
            panel.add(textLabel).width(w).minHeight(60f).wrap().pad(4f).row();

            // 底部收尾装饰
            panel.add(new DialogOrnament()).growX().height(14f).padBottom(2f);

            root.add(panel).padBottom(150f);

            if (Vars.ui != null && Vars.ui.hudGroup != null) {
                Vars.ui.hudGroup.addChild(root);
            } else {
                Core.scene.root.addChild(root);
            }

            root.visible = false;
            root.update(() -> {
                if (open) tick();
            });
        } catch (Throwable t) {
            Log.err("[MirrorWorld] dialog UI build failed", t);
            root = null;
            panel = null;
            textLabel = null;
        }
    }

    /** 打开或更新对话框；相同内容重复调用不会重置打字进度。 */
    public static void open(String text, float type, float clear) {
        if (Vars.headless) return;
        try {
            float tt = Math.max(0f, type);
            float ct = Math.max(0f, clear);
            String str = text == null ? "" : text;

            // 处理器循环执行时，同一对话框保持当前状态（包括已清空文字的状态）
            if (open && str.equals(fullText) && tt == typeTime && ct == clearTime) {
                return;
            }

            ensureUi();
            if (root == null || textLabel == null) return;

            fullText = str;
            typeTime = tt;
            clearTime = ct;
            elapsed = 0f;
            cleared = false;
            lastShown = -1;
            open = true;

            textLabel.setText("");
            root.visible = true;
        } catch (Throwable t) {
            Log.err("[MirrorWorld] dialog open failed", t);
        }
    }

    /** 关闭对话框并清除状态。 */
    public static void stop() {
        open = false;
        cleared = false;
        fullText = "";
        elapsed = 0f;
        lastShown = -1;
        if (root != null) root.visible = false;
        if (textLabel != null) textLabel.setText("");
    }

    public static void reset() {
        stop();
    }

    /** 对话框的几何装饰：中央菱形 + 两侧渐展的细线与小菱形。 */
    private static class DialogOrnament extends Element {
        @Override
        public void draw() {
            float cx = x + width / 2f, cy = y + height / 2f;
            float half = Math.max(48f, Math.min(width * 0.42f, 190f));

            // 外端小菱形
            Draw.color(MrUI.mirrorAccent, 0.75f);
            Fill.poly(cx - half, cy, 4, 3.2f, 45f);
            Fill.poly(cx + half, cy, 4, 3.2f, 45f);

            // 横线
            Draw.color(MrUI.mirrorAccent, 0.55f);
            Lines.stroke(1.1f);
            Lines.line(cx - half + 6f, cy, cx - 14f, cy);
            Lines.line(cx + 14f, cy, cx + half - 6f, cy);

            // 两侧小菱形点缀
            Draw.color(MrUI.mirrorAccent, 0.8f);
            Fill.poly(cx - half * 0.55f, cy, 4, 2.2f, 45f);
            Fill.poly(cx + half * 0.55f, cy, 4, 2.2f, 45f);

            // 中央主菱形 + 深色内芯
            Fill.poly(cx, cy, 4, 5.2f, 45f);
            Draw.color(Color.valueOf("141414"));
            Fill.poly(cx, cy, 4, 2.1f, 45f);
            Draw.reset();
        }
    }

    private static void tick() {
        if (!open || cleared) return;

        elapsed += Time.delta / 60f;
        int len = fullText.length();
        int shown = typeTime <= 0f ? len : (int) Math.min(len, Math.floor(elapsed / typeTime * len));
        if (shown < 0) shown = 0;

        if (shown != lastShown && textLabel != null) {
            lastShown = shown;
            textLabel.setText(shown <= 0 ? "" : fullText.substring(0, shown));
        }

        if (clearTime > 0f && elapsed >= typeTime + clearTime) {
            cleared = true;
            if (textLabel != null) textLabel.setText("");
        }
    }
}
