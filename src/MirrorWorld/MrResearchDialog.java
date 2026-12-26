package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.input.KeyCode;
import arc.math.Interp;
import arc.math.Mathf;
import arc.math.geom.Rect;
import arc.scene.Element;
import arc.scene.actions.RelativeTemporalAction;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import arc.scene.event.Touchable;
import arc.scene.ui.ImageButton;
import arc.scene.ui.TextButton.TextButtonStyle;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Stack;
import arc.util.Align;
import arc.util.Log;
import arc.util.Time;
import arc.util.Tmp;
import arc.util.Nullable;
import mindustry.content.TechTree;
import mindustry.content.TechTree.TechNode;
import mindustry.game.EventType.ResearchEvent;
import mindustry.gen.Icon;
import mindustry.gen.Sounds;
import mindustry.gen.Tex;
import mindustry.graphics.Pal;
import mindustry.type.ItemStack;
import mindustry.ui.Fonts;
import mindustry.ui.Styles;
import mindustry.core.UI;
import mindustry.ui.dialogs.ResearchDialog;
import mindustry.ui.layout.BranchTreeLayout;
import mindustry.ui.layout.BranchTreeLayout.TreeLocation;
import mindustry.ui.layout.TreeLayout.TreeNode;

import java.util.Arrays;

import static mindustry.Vars.*;
import static mindustry.gen.Tex.*;

/**
 * 原版科技树美化版（整体替换 ui.research）。
 *
 * 排列方式：
 *   - 沿用原版「根居中、左右两半分治」的 BranchTreeLayout 结构，
 *     间距与原版一致（20px），整棵树垂直居中，打开时自动对准根节点；
 *
 * 样子：
 *   - 节点背景为菱形（镜潮几何风格）：已解锁 = 淡黄描边、可选 = 灰白、
 *     不可选 = 暗红；
 *   - 点击节点后：建筑图标平滑放大，菱形变为白色正方形；
 *   - 视图底层加 45° 几何网格 + 中央柔光（与主菜单风格统一）；
 *
 * 解锁逻辑、多人同步、行星科技树切换等行为全部沿用原版 ResearchDialog。
 */
public class MrResearchDialog extends ResearchDialog {

    /** 打开 / 切换树后是否需要把视图对准根节点 */
    private boolean pendingPan;

    public MrResearchDialog(){
        super();

        // 替换视图为自绘版（菱形节点），并在底层垫装饰背景
        try{
            Element bg = new Element(){
                @Override
                public void draw(){
                    drawTreeBg();
                }
            };
            view = new MrView();
            if(cont.getCells().size > 0 && cont.getCells().first().get() instanceof Stack){
                cont.clear();
                cont.stack(bg, titleTable, view, itemDisplay).grow();
                titleTable.toFront();
            }
        }catch(Throwable t){
            try{
                // 兜底：恢复原版排列
                cont.clear();
                cont.stack(titleTable, view, itemDisplay).grow();
                titleTable.toFront();
            }catch(Throwable ignored){
            }
            Log.err("[MirrorWorld] tech tree view install failed: " + t);
        }

        // 原版 shown 回调（treeLayout）先执行，此处紧随其后覆盖为美化布局
        shown(() -> {
            if(view instanceof MrView mv){
                mv.selBtn = null;
            }
            pendingPan = true;
            beautifyLayout();
        });

        // 解锁科技后原版会重跑 treeLayout，下一帧恢复美化布局
        Events.on(ResearchEvent.class, e -> Core.app.post(this::beautifyLayout));
    }

    @Override
    public void rebuildTree(TechNode node){
        super.rebuildTree(node);
        pendingPan = true;
        beautifyLayout();
    }

    /* ============================================================
     *  美化布局：在原版 treeLayout() 结果之后调用
     * ============================================================ */

    void beautifyLayout(){
        try{
            if(root.children.length == 0) return;

            LNode node = new LNode(root, null);
            if(node.children == null || node.children.length == 0) return;
            LNode[] children = node.children;
            LNode[] leftHalf = Arrays.copyOfRange(children, 0, Mathf.ceil(children.length / 2f));
            LNode[] rightHalf = Arrays.copyOfRange(children, Mathf.ceil(children.length / 2f), children.length);

            // 间距与原版一致（原版固定 20px）
            float nodeGap = 20f;
            float levelGap = 20f;

            node.children = leftHalf;
            new BranchTreeLayout(){{
                gapBetweenLevels = levelGap;
                gapBetweenNodes = nodeGap;
                rootLocation = TreeLocation.top;
            }}.layout(node);

            float lastY = node.y;
            if(rightHalf.length > 0){
                node.children = rightHalf;
                new BranchTreeLayout(){{
                    gapBetweenLevels = levelGap;
                    gapBetweenNodes = nodeGap;
                    rootLocation = TreeLocation.bottom;
                }}.layout(node);
                shiftHalf(leftHalf, node.y - lastY);
            }
            node.children = children;

            copyPos(node);

            // 整棵树垂直居中（原版不居中，初始视野偏离树心）
            float miny = Float.MAX_VALUE, maxy = -Float.MAX_VALUE;
            for(ResearchDialog.TechTreeNode n : nodes){
                miny = Math.min(miny, n.y - n.height / 2f);
                maxy = Math.max(maxy, n.y + n.height / 2f);
            }
            float shiftY = -(miny + maxy) / 2f;
            for(ResearchDialog.TechTreeNode n : nodes){
                n.y += shiftY;
            }

            // 重新计算可视范围（供视图拖拽 clamp 使用）
            float minx = 0f, maxx = 0f;
            miny = 0f; maxy = 0f;
            for(ResearchDialog.TechTreeNode n : nodes){
                if(!n.visible) continue;
                minx = Math.min(n.x - n.width / 2f, minx);
                maxx = Math.max(n.x + n.width / 2f, maxx);
                miny = Math.min(n.y - n.height / 2f, miny);
                maxy = Math.max(n.y + n.height / 2f, maxy);
            }
            bounds = new Rect(minx, miny, maxx - minx, maxy - miny);
            bounds.y += nodeSize * 1.5f;

            if(pendingPan){
                view.panX = 90f;
                view.panY = 0f;
                view.setScale(1f);
                pendingPan = false;
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] tech tree beautify failed: " + t);
        }
    }

    void shiftHalf(LNode[] list, float amount){
        for(LNode n : list){
            n.y += amount;
            if(n.children != null && n.children.length > 0) shiftHalf(n.children, amount);
        }
    }

    void copyPos(LNode n){
        n.node.x = n.x;
        n.node.y = n.y;
        if(n.children != null){
            for(LNode c : n.children){
                copyPos(c);
            }
        }
    }

    /** 布局包装节点（与原版 LayoutNode 一致）。 */
    class LNode extends TreeNode<LNode>{
        final ResearchDialog.TechTreeNode node;

        LNode(ResearchDialog.TechTreeNode node, LNode parent){
            this.node = node;
            this.parent = parent;
            this.width = this.height = nodeSize;
            if(node.children != null && node.children.length > 0){
                children = arc.struct.Seq.with(node.children).map(t -> new LNode(t, this)).toArray(LNode.class);
            }
        }
    }

    /* ============================================================
     *  自绘视图：菱形节点，点击后图标放大并变为白色正方形
     * ============================================================ */

    public class MrView extends View {
        /** 当前选中（桌面悬停 / 手机点按）的节点 */
        public NodeBtn selBtn;

        @Override
        public void rebuildAll(){
            clear();
            selBtn = null;
            hoverNode = null;
            infoTable.remove();
            infoTable.clear();
            infoTable.touchable = Touchable.enabled;

            for(ResearchDialog.TechTreeNode node : nodes){
                addChild(new NodeBtn(node));
            }

            // 手机端：点空白处取消选中
            if(mobile){
                addListener(new InputListener(){
                    @Override
                    public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                        if(pointer == -1) return false;
                        Element e = Core.scene.hit(Core.input.mouseX(pointer), Core.input.mouseY(pointer), true);
                        if(e == MrView.this){
                            selBtn = null;
                            rebuildInfo();
                        }
                        return false;
                    }
                });
            }

            setOrigin(Align.center);
            setTransform(true);
            released(() -> moved = false);
        }

        @Override
        public void drawChildren(){
            clamp();

            // 自绘连线：与按钮完全相同的坐标推导（布局坐标 + pan + 视图中心偏移），
            // 从当前节点排列实时重画，彻底保证连线与图标对齐；原版连线不再调用
            float offsetX = panX + width / 2f, offsetY = panY + height / 2f;
            Draw.sort(true);
            for(ResearchDialog.TechTreeNode node : nodes){
                if(!node.visible) continue;
                for(ResearchDialog.TechTreeNode child : node.children){
                    if(!child.visible) continue;
                    boolean lock = myLocked(node.node) || myLocked(child.node);
                    Draw.z(lock ? 1f : 2f);
                    Lines.stroke(Scl.scl(4f), lock ? Pal.gray : Pal.accent);
                    Draw.alpha(parentAlpha);
                    if(Mathf.equal(Math.abs(node.y - child.y), Math.abs(node.x - child.x), 1f)
                            && Mathf.dstm(node.x, node.y, child.x, child.y) <= node.width * 3){
                        Lines.line(node.x + offsetX, node.y + offsetY, child.x + offsetX, child.y + offsetY);
                    }else{
                        Lines.line(node.x + offsetX, node.y + offsetY, child.x + offsetX, node.y + offsetY);
                        Lines.line(child.x + offsetX, node.y + offsetY, child.x + offsetX, child.y + offsetY);
                    }
                }
            }
            Draw.sort(false);
            Draw.reset();

            // 直接绘制子元素（节点按钮、信息面板），绕过原版 View.drawChildren 的连线
            for(Element child : getChildren()){
                if(child.visible) child.draw();
            }
        }

        /** 视图拖拽范围约束（照抄原版 View.clamp）。 */
        void clamp(){
            float pad = nodeSize;

            float ox = width / 2f, oy = height / 2f;
            float rx = bounds.x + panX + ox, ry = panY + oy + bounds.y;
            float rw = bounds.width, rh = bounds.height;
            rx = Mathf.clamp(rx, -rw + pad, Core.graphics.getWidth() - pad);
            ry = Mathf.clamp(ry, -rh + pad, Core.graphics.getHeight() - pad);
            panX = rx - bounds.x - ox;
            panY = ry - bounds.y - oy;
        }

        boolean myLocked(TechNode node){
            return !node.content.unlockedHost();
        }

        boolean mySelectable(TechNode node){
            return node.content.unlockedHost() || !node.objectives.contains(i -> !i.complete());
        }

        boolean myCanSpend(TechNode node){
            if(!mySelectable(node) || net.client()) return false;

            if(node.requirements.length == 0) return true;

            for(int i = 0; i < node.requirements.length; i++){
                if(node.finishedRequirements[i].amount < node.requirements[i].amount && items.has(node.requirements[i].item)){
                    return true;
                }
            }

            return node.content.locked();
        }

        void myCheckNodes(ResearchDialog.TechTreeNode node){
            boolean locked = myLocked(node.node);
            if(!locked && (node.parent == null || node.parent.visible)) node.visible = true;
            node.selectable = mySelectable(node.node);
            for(ResearchDialog.TechTreeNode l : node.children){
                l.visible = !locked && l.parent.visible;
                myCheckNodes(l);
            }
            itemDisplay.rebuild(items);
        }

        void myCheckMargin(){
            boolean showSelect = TechTree.roots.count(node -> !(node.requiresUnlock && !node.content.unlockedHost())) > 1;
            if(Core.graphics.isPortrait() && showSelect){
                itemDisplay.marginTop(60f);
            }else{
                itemDisplay.marginTop(0f);
            }
            itemDisplay.invalidate();
            itemDisplay.layout();
        }

        void spend(TechNode node){
            if(net.client()) return;

            boolean complete = true;

            boolean[] shine = new boolean[node.requirements.length];
            boolean[] usedShine = new boolean[content.items().size];

            for(int i = 0; i < node.requirements.length; i++){
                ItemStack req = node.requirements[i];
                ItemStack completed = node.finishedRequirements[i];

                int used = Math.max(Math.min(req.amount - completed.amount, items.get(req.item)), 0);
                items.remove(req.item, used);
                completed.amount += used;

                if(used > 0){
                    shine[i] = true;
                    usedShine[req.item.id] = true;
                }

                if(completed.amount < req.amount){
                    complete = false;
                }
            }

            if(complete){
                unlock(node);
            }

            node.save();

            Core.scene.act();
            rebuildInfo(shine);
            itemDisplay.rebuild(items, usedShine);
            myCheckMargin();
        }

        void unlock(TechNode node){
            node.content.unlock();

            TechNode parent = node.parent;
            while(parent != null){
                parent.content.unlock();
                parent = parent.parent;
            }

            myCheckNodes(root);
            selBtn = null;
            beautifyLayout();
            rebuildInfo();
            Core.scene.act();
            Sounds.uiUnlock.play();
            Events.fire(new ResearchEvent(node.content));
        }

        void rebuildInfo(){
            rebuildInfo(null);
        }

        /** 信息面板（照抄原版 View.rebuild，样式微调）。 */
        void rebuildInfo(@Nullable boolean[] shine){
            NodeBtn button = selBtn;

            infoTable.remove();
            infoTable.clear();
            infoTable.update(null);
            infoTable.touchable = Touchable.enabled;

            if(button == null) return;

            TechNode node = button.tnode.node;

            infoTable.addListener(new InputListener(){
                @Override
                public void exit(InputEvent event, float x, float y, int pointer, Element fromActor){
                    Element e = Core.scene.hit(Core.input.mouseX(pointer == -1 ? 0 : pointer), Core.input.mouseY(pointer == -1 ? 0 : pointer), true);

                    if(selBtn == button && !(e != null && (e == infoTable || e.isDescendantOf(infoTable) || e == button || e.isDescendantOf(button))) && (Core.app.isDesktop() || pointer == 0)){
                        selBtn = null;
                        rebuildInfo();
                    }
                }
            });

            infoTable.update(() -> infoTable.setPosition(button.x + button.getWidth(), button.y + button.getHeight(), Align.topLeft));

            infoTable.left();
            infoTable.background(Tex.button).margin(8f);

            boolean selectable = mySelectable(node);

            infoTable.table(b -> {
                b.left();
                b.margin(0).left().defaults().left();

                if(selectable){
                    b.button(Icon.info, Styles.flati, () -> ui.content.show(node.content)).growY().width(50f);
                }
                b.add().grow();
                b.table(desc -> {
                    desc.left().defaults().left();
                    desc.add(selectable ? node.content.localizedName : "[accent]???");
                    desc.row();
                    if(myLocked(node)){

                        if(net.client()){
                            desc.add("@locked").color(Pal.remove);
                        }else{
                            desc.table(t -> {
                                t.left();
                                if(selectable){

                                    if(arc.util.Structs.contains(node.finishedRequirements, s -> s.amount > 0)){
                                        float sum = 0f, used = 0f;
                                        boolean shiny = false;

                                        for(int i = 0; i < node.requirements.length; i++){
                                            sum += node.requirements[i].item.cost * node.requirements[i].amount;
                                            used += node.finishedRequirements[i].item.cost * node.finishedRequirements[i].amount;
                                            if(shine != null) shiny |= shine[i];
                                        }

                                        var label = t.add(Core.bundle.format("research.progress", Math.min((int)(used / sum * 100), 99))).left().get();

                                        if(shiny){
                                            label.setColor(Pal.accent);
                                            label.actions(arc.scene.actions.Actions.color(Color.lightGray, 0.75f, Interp.fade));
                                        }else{
                                            label.setColor(Color.lightGray);
                                        }

                                        t.row();
                                    }

                                    for(int i = 0; i < node.requirements.length; i++){
                                        ItemStack req = node.requirements[i];
                                        ItemStack completed = node.finishedRequirements[i];

                                        if(req.amount <= completed.amount) continue;
                                        boolean shiny = shine != null && shine[i];

                                        t.table(list -> {
                                            int reqAmount = req.amount - completed.amount;

                                            list.left();
                                            list.image(req.item.uiIcon).size(8 * 3).padRight(3);
                                            list.add(req.item.localizedName).color(Color.lightGray);
                                            var label = list.label(() -> " " +
                                            UI.formatAmount(Math.min(items.get(req.item), reqAmount)) + " / "
                                            + UI.formatAmount(reqAmount)).get();

                                            Color targetColor = items.has(req.item) ? Color.lightGray : Color.scarlet;

                                            if(shiny){
                                                label.setColor(Pal.accent);
                                                label.actions(arc.scene.actions.Actions.color(targetColor, 0.75f, Interp.fade));
                                            }else{
                                                label.setColor(targetColor);
                                            }

                                        }).fillX().left();
                                        t.row();
                                    }
                                }else if(node.objectives.size > 0){
                                    t.table(r -> {
                                        r.add("@complete").colspan(2).left();
                                        r.row();
                                        for(var o : node.objectives){
                                            if(o.complete()) continue;

                                            r.add("> " + o.display()).color(Color.lightGray).left();
                                            r.image(o.complete() ? Icon.ok : Icon.cancel, o.complete() ? Color.lightGray : Color.scarlet).padLeft(3);
                                            r.row();
                                        }
                                    });
                                    t.row();
                                }
                            });
                        }
                    }else{
                        desc.add("@completed");
                    }
                }).pad(9).left().growX();

                if(mobile && myLocked(node) && !net.client()){
                    b.row();
                    b.button("@research", Icon.ok, new TextButtonStyle(){{
                        disabled = Tex.button;
                        font = Fonts.def;
                        fontColor = Color.white;
                        disabledFontColor = Color.gray;
                        up = buttonOver;
                        over = buttonDown;
                    }}, () -> spend(node)).disabled(i -> !myCanSpend(node)).growX().height(44f).colspan(3);
                }
            }).growX().left();

            infoTable.row();
            if(node.content.description != null && node.content.inlineDescription && selectable){
                // 介绍文字自动换行：maxWidth 限制换行宽度，避免长介绍撑出屏幕
                infoTable.table(t -> t.margin(3f).left().labelWrap(node.content.displayDescription()).color(Color.lightGray)
                .minWidth(node.content.displayDescription().length() > 20 ? 270f : 0f).maxWidth(300f).growX()).fillX();
            }

            addChild(infoTable);

            myCheckMargin();
            Core.app.post(() -> myCheckMargin());

            infoTable.pack();
            infoTable.act(Core.graphics.getDeltaTime());
        }

            /** 科技节点按钮：菱形背景，选中时平滑旋转 45° 变为白色正方形并放大图标。 */
        class NodeBtn extends ImageButton {
            final ResearchDialog.TechTreeNode tnode;
            float iconScale;
            float selT;

            NodeBtn(ResearchDialog.TechTreeNode node){
                super(node.node.content.uiIcon, Styles.nodei);
                this.tnode = node;
                this.iconScale = nodeSize * 0.7f;
                setSize(nodeSize);
                // 用 visible 谓词而不是在 update 里赋值：不可见的子节点会被 arc 跳过 act，
                // 一旦在 update 中置为不可见就再也无法恢复（研究后新子节点空白的根因）
                visible(() -> tnode.visible);

                update(() -> {
                    setDisabled(net.client() && !mobile);
                    float offset = (Core.graphics.getHeight() % 2) / 2f;
                    // 关键修复：布局坐标以视图中心为原点，偏移必须取「视图」尺寸的一半
                    // （此前误用按钮自身尺寸，导致图标整体错位、与连线对不上）
                    setPosition(node.x + panX + MrView.this.width / 2f,
                            node.y + panY + MrView.this.height / 2f + offset, Align.center);
                });

                if(!net.client()){
                    clicked(() -> {
                        if(moved) return;

                        if(mobile){
                            selBtn = this;
                            rebuildInfo();
                            float right = infoTable.getRight();
                            if(right > Core.graphics.getWidth()){
                                float moveBy = right - Core.graphics.getWidth();
                                addAction(new RelativeTemporalAction(){
                                    {
                                        setDuration(0.1f);
                                        setInterpolation(Interp.fade);
                                    }

                                    @Override
                                    protected void updateRelative(float percentDelta){
                                        panX -= moveBy * percentDelta;
                                    }
                                });
                            }
                        }else if(myCanSpend(node.node) && myLocked(node.node)){
                            spend(node.node);
                        }
                    });
                }

                hovered(() -> {
                    if(!mobile && selBtn != this && tnode.visible){
                        selBtn = this;
                        rebuildInfo();
                    }
                });
                exited(() -> {
                    if(!mobile && selBtn == this && !infoTable.hasMouse() && !this.hasMouse()){
                        selBtn = null;
                        rebuildInfo();
                    }
                });
                touchable(() -> !tnode.visible ? Touchable.disabled : Touchable.enabled);
            }

            @Override
            public void draw(){
                boolean selected = selBtn == this;
                boolean unlocked = !myLocked(tnode.node);
                boolean sel = mySelectable(tnode.node) || net.client();

                float cx = x + width / 2f, cy = y + height / 2f;
                // 图标尺寸：默认 0.7 倍节点尺寸，点开后 1.3 倍节点尺寸
                float iconBase = nodeSize * 0.7f;
                float iconSel = nodeSize * 1.3f;
                // 菱形外接半径：使 0.7 倍图标正好内接于菱形；点开后正方形外接半径按 1.3 倍图标 + 边距计算
                float baseRad = nodeSize * 0.5f;
                float selRad = (iconSel + 10f) * 0.7071f;

                // 选中进度：0 = 菱形，1 = 旋转 45° 后的正方形；平滑过渡
                float step = Mathf.clamp(10f * Time.delta / Time.toSeconds, 0f, 1f);
                selT += ((selected ? 1f : 0f) - selT) * step;
                float eased = Interp.pow2Out.apply(Mathf.clamp(selT, 0f, 1f));
                float rot = 45f * eased;
                float rad = Mathf.lerp(baseRad, selRad, eased);

                Color line = unlocked ? Pal.accent : (sel ? Color.lightGray : Pal.remove);

                // 底色：深色内芯
                Draw.color(Color.valueOf("10141a"), Mathf.lerp(0.90f, 0.94f, eased));
                Fill.poly(cx, cy, 4, rad, rot);

                // 边框：未选中为状态色（已解锁=淡黄、可选=灰白、不可选=暗红），选中渐变为纯白
                Tmp.c1.set(line).lerp(Color.white, eased);
                Draw.color(Tmp.c1, Mathf.lerp(unlocked ? 0.95f : 0.7f, 0.95f, eased));
                Lines.stroke(Mathf.lerp(3.6f, 3.0f, eased));
                Lines.poly(cx, cy, 4, rad, rot);

                // 内部小菱形装饰（选中时淡出）
                if(eased < 0.98f){
                    Draw.color(line, 0.28f * (1f - eased));
                    Lines.stroke(1f);
                    Lines.poly(cx, cy, 4, rad * 0.55f, rot);
                }

                // 图标：等比缩放（与原版 resizeImage 的 fit 逻辑一致，方形拉伸会压歪非方形贴图）
                iconScale = Mathf.lerp(iconBase, iconSel, eased);
                arc.graphics.g2d.TextureRegion icon = tnode.selectable
                        ? tnode.node.content.uiIcon
                        : Icon.lock.getRegion();
                float max = Math.max(icon.width, icon.height);
                float iw = icon.width / max * iconScale;
                float ih = icon.height / max * iconScale;
                Draw.color(unlocked ? Color.white : sel ? Color.gray : Pal.gray);
                Draw.rect(icon, cx, cy, iw, ih);
                Draw.reset();
            }
        }
    }

    /* ============================================================
     *  背景装饰：45° 几何网格 + 中央柔光（与主菜单风格统一）
     * ============================================================ */

    void drawTreeBg(){
        float w = width, h = height;
        if(w <= 0 || h <= 0) return;

        // 中央柔光
        Fill.light(w / 2f, h / 2f, 40, Math.max(w, h) * 0.62f, Tmp.c1.set(MrMenu.accent).a(0.05f), Color.clear);

        // 45° 双向网格
        Lines.stroke(1f);
        Draw.color(MrMenu.accent, 0.045f);
        float gap = 96f;
        for(float x = -h; x < w; x += gap){
            Lines.line(x, 0f, x + h, h);
        }
        Draw.color(MrMenu.accent, 0.028f);
        for(float x = 0f; x < w + h; x += gap){
            Lines.line(x, h, x + h, 0f);
        }

        Draw.reset();
    }
}
