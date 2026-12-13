package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.Mathf;
import arc.scene.Element;
import arc.scene.ui.layout.Stack;
import arc.scene.ui.layout.Scl;
import arc.util.Log;
import arc.util.Tmp;
import mindustry.content.TechTree.TechNode;
import mindustry.game.EventType.ResearchEvent;
import mindustry.ui.dialogs.ResearchDialog;
import mindustry.ui.layout.BranchTreeLayout;
import mindustry.ui.layout.BranchTreeLayout.TreeLocation;
import mindustry.ui.layout.TreeLayout.TreeNode;

import java.util.Arrays;

/**
 * 原版科技树美化版（整体替换 ui.research）。
 *
 * 排列方式：
 *   - 沿用原版「根居中、左右两半分治」的 BranchTreeLayout 结构，
 *     但把节点间距 / 层间距放大（原版 20px 固定 → 按节点尺寸比例放大），
 *     整棵树垂直居中，打开 / 切换科技树时自动对准根节点；
 *
 * 样子：
 *   - 科技树视图底层加 45° 几何网格 + 中央柔光（与主菜单风格统一）；
 *   - 全局强调色已由 MrUI 换为镜潮淡黄，连线随主题变色；
 *
 * 解锁逻辑、多人同步、行星科技树切换等行为全部沿用原版 ResearchDialog。
 */
public class MrResearchDialog extends ResearchDialog {

    /** 打开 / 切换树后是否需要把视图对准根节点 */
    private boolean pendingPan;

    public MrResearchDialog(){
        super();

        // 在科技树视图下面垫一层装饰背景（45° 网格 + 柔光）
        try{
            Element bg = new Element(){
                @Override
                public void draw(){
                    drawTreeBg();
                }
            };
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
            Log.err("[MirrorWorld] tech tree background install failed: " + t);
        }

        // 原版 shown 回调（treeLayout）先执行，此处紧随其后覆盖为美化布局
        shown(() -> {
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

            // 间距：节点间隙 / 层间隙都按节点尺寸比例放大（原版固定 20px）
            float nodeGap = nodeSize * 0.85f;
            float levelGap = nodeSize * 1.0f;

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
            bounds = new arc.math.geom.Rect(minx, miny, maxx - minx, maxy - miny);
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

    /** 布局包装节点：比原版 LayoutNode 更大，拉开间距。 */
    class LNode extends TreeNode<LNode>{
        final ResearchDialog.TechTreeNode node;

        LNode(ResearchDialog.TechTreeNode node, LNode parent){
            this.node = node;
            this.parent = parent;
            this.width = this.height = nodeSize * 1.3f;
            if(node.children != null && node.children.length > 0){
                children = arc.struct.Seq.with(node.children).map(t -> new LNode(t, this)).toArray(LNode.class);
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
