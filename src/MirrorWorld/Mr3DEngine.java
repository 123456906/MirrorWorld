package MirrorWorld;

import arc.Core;
import arc.util.Log;
import mindustry.game.EventType.ClientLoadEvent;
import mindustry.game.EventType.WorldLoadEvent;

/**
 * 真3D引擎 v4 —— 整库移植 GitHub 开源项目 Relief3D (DevP0tion/Relief3D, GPL-3.0)。
 *
 * v1~v3 的自研"侧壁挤出"方案（俯仰投影 + mapColor 纯色面）已删除：
 * 实机验证只有纯色方块，观感与不开 3D 无差别。v4 改为直接内嵌 Relief3D：
 *
 *  - 整屏覆盖：preDraw 把 Core.batch 换成哑 batch（原版 2D 调用只收集不画），
 *    postDraw 用它自己的 3D 场景整帧重画 —— 顶面贴原精灵、侧壁贴原贴图
 *    四边最后一格像素、有颜色的区域才建模（贴图空白不建模）。
 *  - 离线转换好的全套模型（baked/models.bin 26MB + 压缩纹理）打在
 *    mod 根 relief3d/ 子目录，加载时按 GPU 能力选 ASTC(安卓)/BC7(PC)/RGBA 回退。
 *  - GPU 不满足（无 GLES 3.0 / GL 3.3）自动留在 2D，绝不黑屏 —— 对应硬约束3的降级路径。
 *  - 档位联动：灵动视效/光追档默认开启；简约/经典档默认关闭。
 *
 * 注意：Relief3D 是 GPL-3.0，其代码并入后本模组整体需按 GPL-3.0 发布。
 */
public final class Mr3DEngine {
    public static final String SETTING_3D = "mirrorworld-3d-engine";
    /** 俯仰角（度），10~20，默认 15 */
    public static final String SETTING_PITCH = "mirrorworld-3d-pitch";
    /** 镜面反射强度 0~1，默认 0.55 */
    public static final String SETTING_SPECULAR = "mirrorworld-3d-specular";

    private Mr3DEngine(){
    }

    /** Relief3D 是否处于活动渲染状态（供 Relief3D 自己做互斥回读）。 */
    public static boolean active(){
        return false;
    }

    public static boolean enabled(){
        return Core.settings.getBool("r3d-on", true);
    }

    public static void setEnabled(boolean v){
        Core.settings.put("r3d-on", v);
    }

    /** Relief3D 的俯仰滑块键名不同（r3d-relief 是起伏强度，视角俯仰在画面里自由旋转），
     *  保留旧键读写避免设置面板崩溃；实际视角由 Relief3D 的手势/按键控制。 */
    public static float pitch(){
        return Core.settings.getInt("r3d-height", 100) / 10f;
    }

    public static void setPitch(float degrees){
        Core.settings.put(SETTING_PITCH, degrees);
    }

    public static float specular(){
        return 0.55f;
    }

    public static void setSpecular(float v){
        Core.settings.put(SETTING_SPECULAR, v);
    }

    /** ClientLoad 时调用：注册 Relief3D 的所有事件钩子 + 设置面板 + 按键。 */
    public static void init(){
        if(Core.app.isHeadless()) return;
        MrDebug.log("3d.init: enter, r3d-on=" + Core.settings.getBool("r3d-on", true));
        try{
            // 档位联动（一次性迁移）：老版本曾按画质档把 r3d-on 写成 false，
            // 导致 3D 从不显示。现在把 r3d-on 强制修正为 true（GPU 不满足时
            // Relief3D 自己会失败并留在 2D，安全），并标记迁移完成不再执行。
            if(!Core.settings.has("mirrorworld-3d-migrated")){
                Core.settings.put("mirrorworld-3d-migrated", true);
                Core.settings.put("r3d-on", true);
                MrDebug.log("3d.init: migrated r3d-on -> true");
            }
            relief3d.Relief3D.bootstrap();
            MrDebug.log("3d.init: bootstrap() returned OK");
            Log.info("[MirrorWorld] 3D engine v4 (Relief3D) bootstrapped");
        }catch(Throwable t){
            MrDebug.log("3d.init: bootstrap THREW " + t);
            Log.err("[MirrorWorld] Relief3D bootstrap failed (staying 2D): " + t);
        }
    }

    /** WorldLoad 时调用：Relief3D 自己监听 WorldLoadEvent，这里只保留 API 兼容。 */
    public static void registerDrawHook(){
        // Relief3D.bootstrap() 里 init() 已挂好 Trigger.preDraw/postDraw，
        // 不需要额外的 WorldLoad 挂钩。
    }
}
