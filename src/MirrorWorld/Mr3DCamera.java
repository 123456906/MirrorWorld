package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.g2d.Draw;
import arc.math.Mat;
import arc.math.Mathf;
import arc.util.Log;
import mindustry.Vars;
import mindustry.game.EventType.Trigger;

/**
 * 3D 视角：把正交相机的投影矩阵做垂直压缩（y *= cos(倾角)），
 * 配合 MrFake3D 的侧立面挤出形成 2.5D 俯视效果。
 *
 * 原理：正交投影 P 将世界坐标映射到裁剪空间。对 P 右乘缩放矩阵
 * S = diag(1, cos(tilt))，屏幕 y 方向被压缩 cos(tilt) 倍，
 * 视觉上等价于把相机绕屏幕水平轴倾斜 tilt 度（正交投影无透视收敛，
 * 但配合伪3D侧立面即可获得"斜过来看"的立体感）。
 *
 * 挂接点：Renderer.draw() 中 Draw.proj(camera) 之后触发 Trigger.draw，
 * 此时对 Draw.proj() 返回的矩阵右乘缩放，即可影响整帧所有图层绘制。
 *
 * 已知限制：输入拾取（点击/框选）仍按原始正交矩阵反投影，
 * 垂直方向会有 cos(tilt) 倍的偏差，属可接受的近似。
 */
public final class Mr3DCamera {
    public static final String SETTING_3D_CAM = "mirrorworld-3dcam";
    /** 倾角（度），默认 15，可调范围 10~20 */
    public static final String SETTING_TILT = "mirrorworld-3dcam-tilt";

    private static final Mat scale = new Mat();
    private static boolean hooks;
    private static boolean enabled;
    private static float tilt = 15f;

    private Mr3DCamera(){
    }

    public static boolean enabled(){
        return enabled;
    }

    public static void setEnabled(boolean v){
        enabled = v;
        Core.settings.put(SETTING_3D_CAM, v);
    }

    public static float tilt(){
        return tilt;
    }

    public static void setTilt(float degrees){
        tilt = Mathf.clamp(degrees, 10f, 20f);
        Core.settings.put(SETTING_TILT, tilt);
    }

    public static void init(){
        if(hooks || Vars.headless) return;
        hooks = true;

        enabled = Core.settings.getBool(SETTING_3D_CAM, false);
        tilt = Core.settings.getFloat(SETTING_TILT, 15f);

        Events.run(Trigger.draw, Mr3DCamera::apply);

        Log.info("[MirrorWorld] 3d camera ready, enabled=" + enabled + ", tilt=" + tilt);
    }

    /** 每帧 Trigger.draw 时点对投影矩阵施加垂直压缩。 */
    private static void apply(){
        if(!enabled || tilt <= 0.001f) return;
        // y' = y * cos(tilt)：相机绕水平轴倾斜的效果
        scale.setToScaling(1f, Mathf.cosDeg(tilt));
        Draw.proj(Draw.proj().mul(scale));
    }
}
