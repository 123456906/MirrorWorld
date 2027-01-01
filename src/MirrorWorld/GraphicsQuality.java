package MirrorWorld;

import arc.Core;
import arc.util.Log;

/**
 * 阶段2：画质档位框架（MirrorWorld 承载，不改 Mindustry 游戏逻辑）。
 *
 * 四档语义对齐 Minecraft 基岩版：
 *   simple    简约      — 最低开销，简化光照/阴影/粒子
 *   fancy     经典      — 原版增强：Bloom + 连接纹理 + 轻量 raycast 阴影
 *   vibrant   灵动视效  — 延迟渲染思路 + PBR 近似 + 动态阴影 + 点光源
 *   raytraced 光线追踪  — 硬件光追；不可用自动降级 ssr，UI 标注"已降级"
 *
 * 所有档位可运行时切换（不重启）；切换时调用 apply() 重建缓冲/缓存。
 */
public final class GraphicsQuality {

    public enum Mode {
        simple, fancy, vibrant, raytraced;

        public String title(){
            return switch(this){
                case simple -> "简约 Simple";
                case fancy -> "经典 Fancy";
                case vibrant -> "灵动视效 Vibrant Visuals";
                case raytraced -> "光线追踪 Ray Traced";
            };
        }
    }

    public enum RTMode { off, ssr, hardware }

    /** 每档位的配置对象。 */
    public static class Profile {
        public boolean shadowEnabled;      // 动态(单位)阴影
        public int shadowResolution = 512; // raycast 阴影 FBO 分辨率
        public boolean bloomEnabled;
        public int bloomIntensity = 6;
        public boolean connectedTextures;  // 墙壁连接纹理
        public int particleLod = 2;        // 0=最低 2=正常
        public boolean deferredEnabled;    // 延迟管线
        public RTMode raytracingMode = RTMode.off;
        public boolean volumetricLights;
        public boolean engine3d;           // 真3D引擎（侧壁网格+法线光照）
        public float specular;             // 镜面反射强度（光追档拉满）

        public Profile(){
        }

        public static Profile simple(){
            Profile p = new Profile();
            p.shadowEnabled = false;
            p.bloomEnabled = false;
            p.connectedTextures = false;
            p.particleLod = 0;
            p.deferredEnabled = false;
            p.raytracingMode = RTMode.off;
            return p;
        }

        public static Profile fancy(){
            Profile p = new Profile();
            p.shadowEnabled = true;
            p.shadowResolution = 512;
            p.bloomEnabled = true;
            p.connectedTextures = true;
            p.particleLod = 2;
            p.deferredEnabled = false;
            p.raytracingMode = RTMode.off;
            return p;
        }

        public static Profile vibrant(){
            Profile p = fancy();
            p.shadowResolution = 1024;
            p.deferredEnabled = true;
            p.volumetricLights = true;
            p.engine3d = true;
            p.specular = 0.55f;
            return p;
        }

        public static Profile raytraced(){
            Profile p = vibrant();
            // 能力检测在 apply 时决定 hardware 或 ssr 降级
            p.raytracingMode = RTMode.ssr; // 默认降级路径，检测到硬件才升
            p.specular = 1f;               // 光追档镜面反射拉满：法线高光+菲涅尔全开
            return p;
        }
    }

    public static final String SETTING = "mirrorworld-graphics-mode";
    public static final String SETTING_RT_DEGRADED = "mirrorworld-rt-degraded";

    private static Mode mode = Mode.fancy;
    private static Profile profile = Profile.fancy();
    private static boolean initialized;

    /** 当前档位。 */
    public static Mode mode(){
        return mode;
    }

    /** 当前档位的配置（只读使用）。 */
    public static Profile profile(){
        return profile;
    }

    /** 是否标记为已降级（光追档硬件不可用回退 ssr 时置位）。 */
    public static boolean rtDegraded(){
        return Core.settings.getBool(SETTING_RT_DEGRADED, false);
    }

    public static void init(){
        if(initialized) return;
        initialized = true;
        String saved = Core.settings.getString(SETTING, "fancy");
        try{
            mode = Mode.valueOf(saved);
        }catch(Exception e){
            mode = Mode.fancy;
        }
        profile = profileFor(mode);
        Log.info("[MirrorWorld] graphics mode: " + mode);
    }

    public static Profile profileFor(Mode m){
        return switch(m){
            case simple -> Profile.simple();
            case fancy -> Profile.fancy();
            case vibrant -> Profile.vibrant();
            case raytraced -> Profile.raytraced();
        };
    }

    /**
     * 运行时切换档位：重建配置对象，通知渲染侧重建缓冲。
     * 不写入游戏逻辑状态，不要求重启。
     */
    public static void setMode(Mode m){
        if(m == null || m == mode) return;
        mode = m;
        profile = profileFor(m);
        Core.settings.put(SETTING, m.name());

        boolean degraded = false;
        if(m == Mode.raytraced){
            degraded = !hardwareRTAvailable();
            profile.raytracingMode = degraded ? RTMode.ssr : RTMode.hardware;
            Core.settings.put(SETTING_RT_DEGRADED, degraded);
        }else{
            Core.settings.put(SETTING_RT_DEGRADED, false);
        }

        Log.info("[MirrorWorld] graphics mode -> " + m + (degraded ? " (degraded to SSR)" : ""));
        // 通知渲染管线重建（MrPostFx/MrWorldLight 监听此事件）
        MrGraphicsEvents.fireModeChanged(mode, profile, degraded);
    }

    /** 硬件光速能力检测：非安卓 + GL30+ 可用即认为可开，否则降级。 */
    public static boolean hardwareRTAvailable(){
        try{
            if(Core.app.getType() == arc.Application.ApplicationType.android) return false;
            return Core.graphics.isGL30Available();
        }catch(Throwable t){
            return false;
        }
    }
}
