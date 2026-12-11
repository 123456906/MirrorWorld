package MirrorWorld;

import arc.Core;
import arc.scene.Element;
import arc.scene.actions.Actions;
import arc.scene.ui.Dialog;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import arc.util.Time;
import arc.util.Log;

/**
 * 全局界面切换动画：
 *   - 每帧扫描场景根节点，新弹出的对话框自动获得流畅的淡入；
 *   - 对原生 Dialog 及其所有子类生效（设置、星球、数据库、模组……
 *     以及本模组的全息选择框、发射器面板等）；
 *   - 定期清理集合，无内存泄漏；全部 try/catch 保护。
 */
public class MrTrans {

    private static final ObjectSet<Element> seen = new ObjectSet<>();
    private static boolean inited;
    private static int tick;

    private MrTrans(){
    }

    public static void init(){
        if(inited) return;
        inited = true;
        Time.runTask(1f, MrTrans::loop);
    }

    /** 每帧自续的任务循环（菜单与游戏内均生效）。 */
    private static void loop(){
        tick();
        Time.runTask(1f, MrTrans::loop);
    }

    private static void tick(){
        try{
            if(Core.scene == null || Core.scene.root == null) return;
            tick++;

            Seq<Element> children = Core.scene.root.getChildren();
            for(int i = 0; i < children.size; i++){
                Element el = children.get(i);
                if(!(el instanceof Dialog)) continue;
                if(seen.contains(el)) continue;
                seen.add(el);

                // 流畅入场：从全透明淡入（跳过已在做动画的元素）
                if(el.color.a >= 0.99f){
                    el.color.a = 0f;
                    el.addAction(Actions.fadeIn(0.16f));
                }
            }

            // 定期清理已被移除的元素
            if(tick % 300 == 0){
                Seq<Element> dead = new Seq<>();
                for(Element e : seen){
                    if(e.parent == null) dead.add(e);
                }
                for(Element e : dead){
                    seen.remove(e);
                }
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] transition tick failed: " + t);
            // 出错时停止循环，避免刷屏
            inited = false;
        }
    }
}
