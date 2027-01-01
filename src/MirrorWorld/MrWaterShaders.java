package MirrorWorld;

import arc.Core;
import arc.graphics.g2d.Draw;
import arc.graphics.gl.Shader;
import arc.util.Log;
import arc.util.Time;
import mindustry.graphics.CacheLayer;
import mindustry.graphics.Shaders;
import mindustry.Vars;

import static arc.Core.camera;
import static mindustry.Vars.headless;

/**
 * 液体反射着色器（第二轮实机反馈"液体地板没有反射"）。
 *
 * 调研结论：
 *  - 原版 water.frag（Anuken/Mindustry core/assets/shaders）只有波纹位移动画
 *    和波光条纹，没有任何反射。
 *  - GitHub 先例 b-919/Water-Reflections（★1，纯源码 mod 已删空）思路是换
 *    water shader；液体反射在 2D 俯视下主流落地是"法线扰动 + 天空反射色 +
 *    菲涅尔 + sparkle 高光"（手机游戏水体标准做法）。
 *
 * 实现：运行时替换 CacheLayer.water / cryofluid / slag / tar / arkycite /
 * mud 这些 ShaderLayer 的 public shader 字段（只换渲染器不改注册表，符合
 * 硬约束1"不碰效果注册表"）。shader 在原版 water 波纹基础上叠加：
 *   1. 噪声双层流动 → 扰动法线 nx/ny；
 *   2. 反射天空色（随 MrWorldLight 昼夜因子变化：白天亮蓝 / 黄昏橙 / 夜晚深蓝）；
 *   3. 菲涅尔（近屏边缘更反光）+ 视角点高光（specular）；
 *   4. sparkle：高频噪声阈值出星点闪光。
 * effectBuffer 里只有液体地板像素，因此反射的是"天空+高光"近似而非真倒影
 * ——这在 2D 俯视视角下是与渲染架构兼容的最大保真度，零新增 FBO 开销。
 *
 * 开关：mirrorworld-water-reflection（默认开，光线追踪/灵动视效档拉满强度）。
 */
public final class MrWaterShaders {
    public static final String SETTING = "mirrorworld-water-reflection";

    private static MrLiquidShader waterShader;
    private static boolean installed, failed;
    private static float intensity = 1f;

    // CacheLayer.water 等字段的静态类型是 CacheLayer，运行时实例才是 ShaderLayer，
    // 数组必须按父类声明，使用时再向下转型（ShaderLayer.init 后必然全部是 ShaderLayer）
    private static final CacheLayer[] targets = {
        CacheLayer.water, CacheLayer.cryofluid, CacheLayer.slag,
        CacheLayer.tar, CacheLayer.arkycite, CacheLayer.mud
    };
    private static final Shader[] originals = new Shader[6];

    private MrWaterShaders(){
    }

    public static void init(){
        if(installed || headless) return;
        installed = true;
        intensity = Core.settings.getBool(SETTING, true) ? 1f : 0f;

        // 档位联动：简约/经典档回归原版水，灵动视效/光追档满强度反射
        MrGraphicsEvents.listen((mode, profile, degraded) -> {
            if(mode == GraphicsQuality.Mode.vibrant || mode == GraphicsQuality.Mode.raytraced){
                setIntensity(1f);
            }else if(mode == GraphicsQuality.Mode.fancy){
                setIntensity(0.6f);
            }else{
                setIntensity(0f);
            }
        });

        Log.info("[MirrorWorld] water shaders ready, intensity=" + intensity);
    }

    public static void setIntensity(float v){
        intensity = v;
        apply();
    }

    public static float intensity(){
        return intensity;
    }

    /** ContentInit 后调用（CacheLayer.init 在此之前已完成）。 */
    public static void install(){
        if(failed || headless) return;
        try{
            if(waterShader == null){
                waterShader = new MrLiquidShader("mr_water.frag");
                if(!waterShader.isCompiled()){
                    Log.err("[MirrorWorld] water shader compile failed: " + waterShader.getLog());
                    waterShader = null;
                    failed = true;
                    return;
                }
            }
            apply();
            Log.info("[MirrorWorld] water reflection installed on " + targets.length + " liquid layers");
        }catch(Throwable t){
            failed = true;
            Log.err("[MirrorWorld] water shader install failed: " + t);
        }
    }

    private static void apply(){
        if(waterShader == null || intensity <= 0f){
            restoreOriginals();
            return;
        }
        for(int i = 0; i < targets.length; i++){
            CacheLayer raw = targets[i];
            if(!(raw instanceof CacheLayer.ShaderLayer)) continue;
            var layer = (CacheLayer.ShaderLayer)raw;
            if(originals[i] == null) originals[i] = layer.shader;
            if(layer.shader != waterShader){
                layer.shader = waterShader;
            }
        }
    }

    private static void restoreOriginals(){
        for(int i = 0; i < targets.length; i++){
            if(targets[i] instanceof CacheLayer.ShaderLayer && originals[i] != null
                && ((CacheLayer.ShaderLayer)targets[i]).shader == waterShader){
                ((CacheLayer.ShaderLayer)targets[i]).shader = originals[i];
            }
        }
    }

    /**
     * 仿 mindustry.Shaders.SurfaceShader 的 screenspace blit 结构：
     * begin/end 由 CacheLayer.ShaderLayer 调用，effectBuffer blit 时传
     * u_texture = 液体地板 FBO。
     */
    public static class MrLiquidShader extends Shader{
        protected final String name;

        public MrLiquidShader(String frag){
            super(Shaders.getShaderFi("screenspace.vert"), MrShaders.fi(frag));
            this.name = frag;
        }

        @Override
        public void apply(){
            setUniformf("u_campos",
                camera.position.x - camera.width / 2f,
                camera.position.y - camera.height / 2f);
            setUniformf("u_resolution", camera.width, camera.height);
            setUniformf("u_time", Time.time);
            setUniformf("u_reflection", intensity);
            setUniformf("u_dayfactor", MrWorldLight.dayFactorPublic());
            setUniformf("u_duskfactor", MrWorldLight.duskFactorPublic());
            setUniformf("u_nightfactor", MrWorldLight.nightFactorPublic());
        }
    }
}
