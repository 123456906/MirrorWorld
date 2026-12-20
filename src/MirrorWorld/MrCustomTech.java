package MirrorWorld;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.input.KeyCode;
import arc.math.Mathf;
import arc.math.Rand;
import arc.scene.Element;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import arc.scene.ui.Label;
import arc.scene.ui.Slider;
import arc.scene.ui.TextField;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import arc.util.Log;
import arc.util.Time;
import mindustry.Vars;
import mindustry.content.Items;
import mindustry.entities.Units;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Tex;
import mindustry.gen.Unit;
import MirrorWorld.content.MrFx;
import MirrorWorld.content.MrItems;
import mindustry.type.Category;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.Block;
import mindustry.world.meta.BuildVisibility;
import mindustry.world.meta.Env;

import static mindustry.type.ItemStack.with;

/**
 * 自定义科技矩阵（custom-tech）：可编程的前体科技模块。
 *
 * 玩家可以把任意一座自定义科技当作"空白科技"来定制：
 *   - 内置 16x16 像素画板：画笔 / 橡皮 / 清空 / 撤销，
 *     自动保存用过的颜色（调色板），支持 16 进制颜色代码直接输入；
 *   - 自定义用途（炮台 / 供能 / 护墙 / 维修）并用强度滑杆调控强度；
 *   - 建筑造价由系统按强度随机给出（种子随数据保存，重掷可换一批）；
 *   - 数据可一键复制成文本分享给其他人（粘贴导入即可复现）；
 *   - 完全兼容原版蓝图：蓝图会携带全部自定义数据；
 *   - 战役模式首次配置需要支付随机资源，沙盒模式免费且可直接编辑。
 *
 * 底板与像素画均由运行时程序化贴图渲染，无需 PNG 资源。
 */
public class MrCustomTech {

    public static final Color accent = Color.valueOf("ffd37f");
    public static final Color neon = Color.valueOf("00ff9d");

    public static CustomTechBlock customTech;
    static boolean gfxDone;

    /** 用途：0 炮台 / 1 供能 / 2 护墙 / 3 维修 */
    public static final String[] PURPOSES = {"炮台", "供能", "护墙", "维修"};

    static String purposeName(int i){
        return MrUI.tr("mirror-world.tech.purpose." + i, PURPOSES[i]);
    }

    /* ============================================================
     *  内容注册 + 默认底板贴图
     * ============================================================ */

    public static void load(){
        customTech = new CustomTechBlock("custom-tech");
    }

    /* ============================================================
     *  造价随机（按强度缩放，种子决定具体结果）
     * ============================================================ */

    static final Item[] COST_POOL = {
            Items.copper, Items.lead, Items.coal, Items.titanium, Items.thorium,
            Items.graphite, Items.silicon, Items.plastanium, Items.metaglass,
            MrItems.bauxite, MrItems.nickelOre,
            MrItems.aluminumPlate, MrItems.circuitBoard,
            MrItems.carbonSteel, MrItems.opticalLens
    };

    public static ItemStack[] rollCost(int strength, int seed){
        Rand r = new Rand(seed);
        boolean[] used = new boolean[COST_POOL.length];
        int picks = Math.min(3, COST_POOL.length);
        ItemStack[] out = new ItemStack[picks];
        for(int i = 0; i < picks; i++){
            int idx;
            do{
                idx = r.nextInt(COST_POOL.length);
            }while(used[idx]);
            used[idx] = true;
            int base = 12 + r.nextInt(26);
            int amount = Math.max(10, (int)(base * (0.5f + strength * 0.15f)));
            out[i] = new ItemStack(COST_POOL[idx], amount);
        }
        return out;
    }

    /* ============================================================
     *  自定义数据（序列化 / 反序列化，用于分享与蓝图）
     * ============================================================ */

    public static class TechData {
        public int purpose;
        public int strength;
        public int seed;
        public int[] pixels;

        public String serialize(){
            StringBuilder sb = new StringBuilder("MWT1;");
            sb.append(purpose).append(';').append(strength).append(';').append(seed).append(';');
            for(int i = 0; i < 256; i++){
                int c = pixels[i];
                if(c == 0){
                    sb.append("------");
                }else{
                    sb.append(String.format("%06x", c & 0xFFFFFF));
                }
            }
            return sb.toString();
        }

        public static TechData parse(String s){
            try{
                if(s == null) return null;
                String[] parts = s.split(";");
                if(parts.length != 5 || !parts[0].equals("MWT1")) return null;
                TechData d = new TechData();
                d.purpose = Math.max(0, Math.min(3, Integer.parseInt(parts[1])));
                d.strength = Math.max(1, Math.min(10, Integer.parseInt(parts[2])));
                d.seed = Integer.parseInt(parts[3]);
                d.pixels = new int[256];
                String pix = parts[4];
                if(pix.length() != 256 * 7) return null;
                for(int i = 0; i < 256; i++){
                    String one = pix.substring(i * 7, i * 7 + 6);
                    d.pixels[i] = one.equals("------") ? 0 : Integer.parseInt(one, 16);
                }
                return d;
            }catch(Throwable t){
                return null;
            }
        }
    }

    /* ============================================================
     *  方块
     * ============================================================ */

    public static class CustomTechBlock extends Block {

        public CustomTechBlock(String name){
            super(name);
            size = 2;
            health = 420;
            solid = true;
            update = true;
            destructible = true;
            configurable = true;
            // 直接加入建筑列表：无需科技树解锁即可在建造菜单中看到
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            hasPower = true;
            outputsPower = true;
            // Block 默认 consumesPower=true 且我们从未注册 ConsumePower 消费者，
            // 电力图会在此类建筑落成时对 null consPower 解引用（PowerGraph.add -> NPE 崩溃）
            consumesPower = false;
            requirements(Category.effect, BuildVisibility.shown,
                    with(MrItems.bauxite, 180,
                            MrItems.circuitBoard, 90,
                            MrItems.aluminumPlate, 60));
            config(String.class, (build, s) -> ((CustomTechBuild)build).applyCode(s));
            buildType = () -> new CustomTechBuild();
        }

        public class CustomTechBuild extends Building {

            public String code;
            public TechData data;
            public TextureRegion tex;
            public Texture texSource;
            public BasicBulletType bulletTemplate;
            public float shootT;
            public float repairT;

            @Override
            public Object config(){
                return code;
            }

            @Override
            public void tapped(){
                openEditor(this);
            }

            @Override
            public void buildConfiguration(Table table){
                // configurable=true 时点击走原版 config 面板（consumed=true，tapped 不会触发），
                // 必须在这里提供界面入口，否则点开是空面板
                table.button(MrUI.tr("mirror-world.tech.btn.open", "打开编辑器"), Styles.defaultt, () -> {
                    openEditor(this);
                    Vars.control.input.config.hideConfig();
                }).size(150f, 44f);
            }

            public void applyCode(String s){
                TechData d = TechData.parse(s);
                if(d == null) return;
                applyData(d);
                code = d.serialize();
            }

            public void applyData(TechData d){
                data = d;
                rebuildTexture();

                float hp = 300f + d.strength * 260f;
                if(hp > maxHealth){
                    maxHealth = hp;
                    health(hp);
                }else if(health() > hp){
                    maxHealth = hp;
                    health(hp);
                }else{
                    maxHealth = hp;
                }

                bulletTemplate = null;
                if(d.purpose == 0){
                    BasicBulletType b = new BasicBulletType(5.5f + d.strength * 0.35f, 8f + d.strength * 6.5f);
                    float range = 90f + d.strength * 24f;
                    b.lifetime = range / b.speed;
                    b.statusDuration = 100f + d.strength * 20f;
                    bulletTemplate = b;
                }
            }

            void rebuildTexture(){
                if(texSource != null){
                    try{
                        texSource.dispose();
                    }catch(Throwable ignored){
                    }
                    texSource = null;
                    tex = null;
                }
                if(data == null || Vars.headless) return;
                try{
                    Pixmap p = new Pixmap(16, 16);
                    for(int i = 0; i < 256; i++){
                        int c = data.pixels[i];
                        if(c != 0){
                            p.set(i % 16, i / 16, 0xFF000000 | (c & 0xFFFFFF));
                        }
                    }
                    texSource = new Texture(p);
                    p.dispose();
                    tex = new TextureRegion(texSource);
                }catch(Throwable t){
                    Log.err("[MirrorWorld] custom-tech texture failed", t);
                }
            }

            @Override
            public void draw(){
                // 底板：纯几何绘制（不再使用运行期生成的贴图）
                float full = block.size * 8f;
                Draw.color(Color.valueOf("0c0f15"));
                Fill.rect(x, y, full, full);
                Draw.color(accent, 0.75f);
                Lines.stroke(1.2f);
                Lines.rect(x - full / 2f + 1f, y - full / 2f + 1f, full - 2f, full - 2f);
                Draw.color(Color.valueOf("9fd8ff"), 0.16f);
                Lines.stroke(0.7f);
                for(int i = 1; i < 4; i++){
                    float o = -full / 2f + full * i / 4f;
                    Lines.line(x + o, y - full / 2f + 2f, x + o, y + full / 2f - 2f);
                    Lines.line(x - full / 2f + 2f, y + o, x + full / 2f - 2f, y + o);
                }
                if(tex != null){
                    float s = full - 6f;
                    Draw.rect(tex, x, y, s, s);
                }
                // 用途指示灯（菱形，几何风）
                if(data != null){
                    Draw.color(purposeColor(data.purpose), 0.9f);
                    float lx = x - block.size * 4f + 3f, ly = y + block.size * 4f - 3f;
                    Fill.quad(lx - 1.6f, ly, lx, ly + 1.6f, lx + 1.6f, ly, lx, ly - 1.6f);
                }
                Draw.reset();
            }

            @Override
            public void updateTile(){
                if(data == null) return;
                switch(data.purpose){
                    case 0:
                        shootT -= Time.delta;
                        if(shootT <= 0f && bulletTemplate != null){
                            float range = 90f + data.strength * 24f;
                            Unit u = Units.closestEnemy(team, x, y, range, t -> t.checkTarget(true, true));
                            if(u != null){
                                float ang = angleTo(u);
                                bulletTemplate.create(this, team, x, y, ang);
                                MrFx.triPulse.at(x, y, ang);
                                shootT = Math.max(8f, 44f - data.strength * 3.4f);
                            }
                        }
                        break;
                    case 3:
                        repairT -= Time.delta;
                        if(repairT <= 0f){
                            repairT = 24f;
                            float range = 80f + data.strength * 10f;
                            float amt = 1.5f + data.strength * 1.1f;
                            for(Building b : Groups.build){
                                if(b != this && b.team == team && !b.dead
                                        && b.within(x, y, range) && b.health() < b.maxHealth()){
                                    b.health(Math.min(b.maxHealth(), b.health() + amt));
                                    b.healthChanged();
                                }
                            }
                        }
                        break;
                }
            }

            @Override
            public float getPowerProduction(){
                if(data != null && data.purpose == 1) return 0.25f + data.strength * 0.3f;
                return 0f;
            }

            /* 持久化：存档时携带全部自定义数据 */
            @Override
            public void write(arc.util.io.Writes w){
                super.write(w);
                w.str(code == null ? "" : code);
            }

            @Override
            public void read(arc.util.io.Reads r, byte revision){
                super.read(r, revision);
                String s = r.str();
                if(s != null && !s.isEmpty()) applyCode(s);
            }

            @Override
            public void remove(){
                if(texSource != null){
                    try{
                        texSource.dispose();
                    }catch(Throwable ignored){
                    }
                    texSource = null;
                    tex = null;
                }
                super.remove();
            }
        }
    }

    static Color purposeColor(int p){
        switch(p){
            case 0: return neon;
            case 1: return Color.valueOf("ffb35c");
            case 2: return Color.lightGray;
            default: return accent;
        }
    }

    /* ============================================================
     *  编辑器界面
     * ============================================================ */

    static BaseDialog editor;
    static CustomTechBlock.CustomTechBuild editing;

    static final int[] px = new int[256];
    static final Seq<Integer> palette = new Seq<>();
    static final Seq<int[]> undoStack = new Seq<>();
    static int curColor = 0x00FF9D;
    static int purpose;
    static int strength;
    static int seed;
    static ItemStack[] cost;
    static Table paletteTable, costTable;
    static Label statsLabel, purposeLabel, strengthLabel;
    static PixelCanvas canvas;
    static boolean eraser;

    static final int CANVAS_PX = 208;

    static void openEditor(CustomTechBlock.CustomTechBuild build){
        if(editor != null) return;
        try{
            editing = build;
            undoStack.clear();
            eraser = false;

            if(build.data != null){
                TechData d = build.data;
                System.arraycopy(d.pixels, 0, px, 0, 256);
                purpose = d.purpose;
                strength = d.strength;
                seed = d.seed;
            }else{
                for(int i = 0; i < 256; i++) px[i] = 0;
                purpose = 0;
                strength = 5;
                seed = (int)(Mathf.random(1f, 100000f));
            }

            palette.clear();
            addPalette(0x00FF9D);
            addPalette(0xE6E6E6);
            addPalette(0x9FD8FF);
            addPalette(0x0C0F15);
            addPalette(0xFF4A4A);
            addPalette(0xFFD24A);
            curColor = 0x00FF9D;
            cost = rollCost(strength, seed);

            buildDialog();
            editor.show();
        }catch(Throwable t){
            Log.err("[MirrorWorld] custom-tech editor open failed", t);
            closeEditor();
        }
    }

    static void addPalette(int c){
        if(!palette.contains(c)) palette.add(c);
    }

    static void closeEditor(){
        if(editor != null){
            try{
                editor.hide();
            }catch(Throwable ignored){
            }
            editor = null;
        }
        editing = null;
    }

    static void buildDialog(){
        editor = new BaseDialog("");
        editor.cont.margin(0f);
        Table panel = new Table();
        if(MrUI.panelGlass != null) panel.background(MrUI.panelGlass);
        panel.margin(16f);

        float maxW = Math.max(420f, Math.min(560f, Core.graphics.getWidth() / Scl.scl(1f) - 60f));

        // 标题
        Label title = new Label(MrUI.tr("mirror-world.tech.title", "自定义科技 // CUSTOM TECH"));
        title.setColor(accent);
        title.setFontScale(1.1f);
        panel.add(title).left().row();

        Table main = new Table();
        canvas = new PixelCanvas();
        main.add(canvas).size(CANVAS_PX).padRight(12f).top();

        // ---- 右侧控制面板 ----
        Table ctl = new Table();
        ctl.left().top();

        purposeLabel = new Label("");
        purposeLabel.setColor(accent);
        ctl.add(purposeLabel).left().row();

        Table purposeRow = new Table();
        for(int i = 0; i < PURPOSES.length; i++){
            final int p = i;
            purposeRow.button(purposeName(i), () -> {
                purpose = p;
                refreshLabels();
            }).size(76f, 30f).pad(1f);
        }
        ctl.add(purposeRow).left().row();

        strengthLabel = new Label("");
        ctl.add(strengthLabel).left().row();

        Slider slider = new Slider(1, 10, 1, false);
        slider.setValue(strength);
        slider.moved(v -> {
            strength = Math.max(1, Math.min(10, (int)(float)v));
            cost = rollCost(strength, seed);
            refreshLabels();
            rebuildCostTable();
        });
        ctl.add(slider).growX().height(26f).padTop(2f).row();

        statsLabel = new Label("");
        statsLabel.setColor(Color.lightGray);
        ctl.add(statsLabel).left().row();

        // 造价
        ctl.add(MrUI.tr("mirror-world.tech.cost.hint", "[gray]// 系统随机造价（不满意可重掷）")).left().row();
        costTable = new Table();
        ctl.add(costTable).left().row();

        Table rollRow = new Table();
        rollRow.button(MrUI.tr("mirror-world.tech.btn.reroll", "重掷造价"), () -> {
            seed = (int)(Mathf.random(1f, 100000f));
            cost = rollCost(strength, seed);
            rebuildCostTable();
        }).height(30f);
        ctl.add(rollRow).left().row();

        // 十六进制颜色输入
        Table hexRow = new Table();
        TextField hex = new TextField();
        hex.setMaxLength(7);
        hex.setMessageText("#00ff9d");
        hexRow.add(hex).width(92f).height(30f);
        hexRow.button(MrUI.tr("mirror-world.tech.btn.addcolor", "添加颜色"), () -> {
            int c = parseHex(hex.getText());
            if(c >= 0){
                curColor = c;
                addPalette(c);
                rebuildPalette();
                eraser = false;
            }else{
                toast(MrUI.tr("mirror-world.tech.invalid.hex", "颜色代码无效，应为 #RRGGBB"));
            }
        }).height(30f).padLeft(6f);
        ctl.add(hexRow).left().padTop(6f).row();

        main.add(ctl).top().left();
        panel.add(main).left().row();

        // ---- 调色板（自动保存用过的颜色） ----
        paletteTable = new Table();
        rebuildPalette();
        panel.add(paletteTable).left().row();

        // ---- 工具行 ----
        Table tools = new Table();
        tools.button(MrUI.tr("mirror-world.tech.btn.pen", "画笔"), () -> eraser = false).size(64f, 30f);
        tools.button(MrUI.tr("mirror-world.tech.btn.eraser", "橡皮"), () -> eraser = true).size(64f, 30f).padLeft(6f);
        tools.button(MrUI.tr("mirror-world.tech.btn.undo", "撤销"), MrCustomTech::undo).size(64f, 30f).padLeft(6f);
        tools.button(MrUI.tr("mirror-world.tech.btn.clear", "清空"), () -> {
            pushUndo();
            for(int i = 0; i < 256; i++) px[i] = 0;
        }).size(64f, 30f).padLeft(6f);
        panel.add(tools).left().padTop(8f).row();

        // ---- 底部按钮 ----
        Table bottom = new Table();
        bottom.button(MrUI.tr("mirror-world.tech.btn.copy", "复制数据"), () -> {
            TechData d = snapshot();
            Core.app.setClipboardText(d.serialize());
            toast(MrUI.tr("mirror-world.tech.toast.copied", "已复制自定义数据，可分享给其他人粘贴导入"));
        }).height(34f);
        bottom.button(MrUI.tr("mirror-world.tech.btn.import", "导入数据"), MrCustomTech::importDialog).height(34f).padLeft(6f);
        bottom.add("").expandX();
        bottom.button(MrUI.tr("mirror-world.tech.btn.cancel", "取消"), MrCustomTech::closeEditor).height(34f).padLeft(6f);
        bottom.button(MrUI.tr("mirror-world.tech.btn.apply", "应用并保存"), MrCustomTech::apply).height(34f).padLeft(6f);
        panel.add(bottom).growX().padTop(10f).row();

        editor.cont.add(panel).size(maxW, 400f);
        refreshLabels();
        rebuildCostTable();
    }

    static int parseHex(String s){
        try{
            if(s == null) return -1;
            s = s.trim().replace("#", "");
            if(s.length() != 6) return -1;
            return Integer.parseInt(s, 16);
        }catch(Throwable t){
            return -1;
        }
    }

    static void toast(String msg){
        try{
            if(Vars.ui != null && Vars.ui.hudfrag != null) Vars.ui.hudfrag.showToast(msg);
        }catch(Throwable ignored){
        }
    }

    static void refreshLabels(){
        if(purposeLabel != null) purposeLabel.setText(MrUI.tr("mirror-world.tech.label.purpose", "[accent]用途：{0}（点击切换）", purposeName(purpose)));
        if(strengthLabel != null) strengthLabel.setText(MrUI.tr("mirror-world.tech.label.strength", "[accent]强度：{0} / 10", strength));
        if(statsLabel != null){
            switch(purpose){
                case 0:
                    statsLabel.setText(MrUI.tr("mirror-world.tech.stats.turret", "[gray]伤害 {0} / 射程 {1} / 间隔 {2} 帧", (int)(8 + strength * 6.5f), (int)(90 + strength * 24f), (int)Math.max(8, 44 - strength * 3.4f)));
                    break;
                case 1:
                    statsLabel.setText(MrUI.tr("mirror-world.tech.stats.power", "[gray]电力输出 {0} / 秒", (int)((0.25f + strength * 0.3f) * 60f)));
                    break;
                case 2:
                    statsLabel.setText(MrUI.tr("mirror-world.tech.stats.wall", "[gray]生命值 {0}", (int)(300 + strength * 260f)));
                    break;
                default:
                    statsLabel.setText(MrUI.tr("mirror-world.tech.stats.repair", "[gray]修复范围 {0} / 修复力 {1} 每秒", (int)(80 + strength * 10f), (int)(1.5f + strength * 1.1f) * 60f / 24f));
                    break;
            }
        }
    }

    static void rebuildCostTable(){
        if(costTable == null || cost == null) return;
        try{
            costTable.clearChildren();
            for(ItemStack is : cost){
                costTable.image(is.item.uiIcon).size(22f);
                costTable.add(String.valueOf(is.amount)).padLeft(2f).padRight(10f).color(Color.lightGray);
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] custom-tech cost ui failed", t);
        }
    }

    static void rebuildPalette(){
        if(paletteTable == null) return;
        try{
            paletteTable.clearChildren();
            paletteTable.add(MrUI.tr("mirror-world.tech.palette", "[gray]调色板（自动保存用过的颜色）：")).left().colspan(10).row();
            Table row = new Table();
            for(int c : palette){
                final int col = c;
                row.button(b -> b.image(Tex.whiteui).color(colorOf(col)).size(20f),
                        () -> {
                            curColor = col;
                            eraser = false;
                        }).size(26f).pad(1f);
            }
            paletteTable.add(row).left();
        }catch(Throwable t){
            Log.err("[MirrorWorld] custom-tech palette ui failed", t);
        }
    }

    static Color colorOf(int rgb){
        return new Color((rgb >> 16 & 0xFF) / 255f, (rgb >> 8 & 0xFF) / 255f, (rgb & 0xFF) / 255f, 1f);
    }

    static void pushUndo(){
        undoStack.add(px.clone());
        if(undoStack.size > 40) undoStack.remove(0);
    }

    static void undo(){
        if(undoStack.isEmpty()) return;
        int[] snap = undoStack.pop();
        System.arraycopy(snap, 0, px, 0, 256);
    }

    static TechData snapshot(){
        TechData d = new TechData();
        d.purpose = purpose;
        d.strength = strength;
        d.seed = seed;
        d.pixels = px.clone();
        return d;
    }

    static void importDialog(){
        BaseDialog d = new BaseDialog("");
        d.cont.add(MrUI.tr("mirror-world.tech.import.hint", "[accent]粘贴自定义数据（MWT1 开头）")).row();
        TextField f = new TextField();
        d.cont.add(f).width(420f).height(60f).padTop(8f).row();
        d.buttons.button(MrUI.tr("mirror-world.tech.btn.import.confirm", "导入"), () -> {
            TechData parsed = TechData.parse(f.getText().trim());
            if(parsed == null){
                toast(MrUI.tr("mirror-world.tech.import.invalid", "数据无效或已损坏"));
                return;
            }
            pushUndo();
            System.arraycopy(parsed.pixels, 0, px, 0, 256);
            purpose = parsed.purpose;
            strength = parsed.strength;
            seed = parsed.seed;
            cost = rollCost(strength, seed);
            refreshLabels();
            rebuildCostTable();
            toast(MrUI.tr("mirror-world.tech.import.ok", "导入成功，确认无误后点击「应用并保存」"));
            d.hide();
        }).height(34f);
        d.buttons.button(MrUI.tr("mirror-world.tech.btn.cancel", "取消"), d::hide).height(34f);
        d.show();
    }

    static void apply(){
        try{
            boolean free = Vars.state.rules.infiniteResources || Vars.state.isEditor();

            if(!free && editing.data == null){
                // 首次配置：支付随机造价
                if(!canPay(cost)){
                    toast(MrUI.tr("mirror-world.tech.no.resources", "资源不足！需要："));
                    return;
                }
                pay(cost);
            }

            TechData d = snapshot();
            String code = d.serialize();
            editing.configure(code);

            // 保存并退出时：把数据复制给系统（剪贴板 + 设置存档），并把自定义科技直接加入建筑列表
            try{
                Core.app.setClipboardText(code);
            }catch(Throwable ignored){
            }
            try{
                Core.settings.put("mirrorworld-customtech-last", code);
            }catch(Throwable ignored){
            }
            customTech.alwaysUnlocked = true;
            customTech.buildVisibility = BuildVisibility.shown;

            closeEditor();
            toast(MrUI.tr("mirror-world.tech.saved", "已保存：数据已复制到系统剪贴板，自定义科技已加入建筑列表"));
        }catch(Throwable t){
            Log.err("[MirrorWorld] custom-tech apply failed", t);
            closeEditor();
        }
    }

    static boolean canPay(ItemStack[] stacks){
        try{
            Building core = Vars.player.team().core();
            if(core == null) return false;
            for(ItemStack is : stacks){
                if(!core.items.has(is.item, is.amount)) return false;
            }
            return true;
        }catch(Throwable t){
            return false;
        }
    }

    static void pay(ItemStack[] stacks){
        try{
            Building core = Vars.player.team().core();
            if(core == null) return;
            for(ItemStack is : stacks){
                core.items.remove(is.item, is.amount);
            }
        }catch(Throwable ignored){
        }
    }

    /* ============================================================
     *  像素画板
     * ============================================================ */

    static class PixelCanvas extends Element {
        static final int N = 16;
        float cell = CANVAS_PX / N;
        boolean painting;

        PixelCanvas(){
            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    painting = true;
                    pushUndo();
                    paintAt(x, y);
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    paintAt(x, y);
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    painting = false;
                }
            });
        }

        void paintAt(float tx, float ty){
            int c = (int)(tx / cell);
            int r = (int)(ty / cell);
            if(c < 0 || r < 0 || c >= N || r >= N) return;
            px[r * N + c] = eraser ? 0 : (curColor & 0xFFFFFF);
            int rgb = px[r * N + c];
            if(rgb != 0){
                int before = palette.size;
                addPalette(rgb);
                if(palette.size != before) rebuildPalette();
            }
        }

        @Override
        public void draw(){
            // 底
            Draw.color(Color.valueOf("0a0d13"));
            Fill.rect(x + width / 2f, y + height / 2f, width, height);
            // 像素
            float cs = width / N;
            float rh = height / N;
            for(int r = 0; r < N; r++){
                for(int c = 0; c < N; c++){
                    int col = px[r * N + c];
                    if(col != 0){
                        Draw.color(colorOf(col));
                        Fill.rect(x + c * cs + cs / 2f, y + r * rh + rh / 2f, cs - 0.5f, rh - 0.5f);
                    }
                }
            }
            // 网格
            Draw.color(1f, 1f, 1f, 0.08f);
            for(int i = 0; i <= N; i++){
                Fill.rect(x + i * cs, y + height / 2f, 0.6f, height);
                Fill.rect(x + width / 2f, y + i * rh, width, 0.6f);
            }
            // 边框
            Draw.color(MrCustomTech.accent, 0.7f);
            Lines.stroke(1.2f);
            Lines.rect(x, y, width, height);
            Draw.reset();
        }
    }
}
