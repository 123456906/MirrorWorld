package MirrorWorld;

import arc.files.Fi;
import arc.graphics.Color;
import arc.graphics.gl.Shader;
import arc.math.Mathf;
import arc.math.geom.Vec3;
import arc.util.Log;
import arc.util.Tmp;
import mindustry.Vars;
import mindustry.graphics.Shaders;
import mindustry.graphics.g3d.GenericMesh;
import mindustry.graphics.g3d.MultiMesh;
import mindustry.graphics.g3d.PlanetMesh;
import mindustry.mod.Mods;
import mindustry.type.Planet;
import MirrorWorld.content.MirrorSystemPlanets;
import MirrorWorld.content.RingMesh;

import java.lang.reflect.Field;

/**
 * 模组重写的光影系统（行星表面 / 云层 / 星环）：
 *   - 用更接近真实球体的光照替换原版 planet.vert 的粗略半兰伯特着色：
 *     球面法线平滑、柔和晨昏线、基于粗糙度的镜面高光、边缘大气散射、夜面微弱环境光、
 *     自发光保持原版行为，并为带环行星叠加星环在行星/云层上的投影；
 *   - 云层改为平滑球面法线 + 柔和晨昏线 + 逆光银边；
 *   - 星环使用独立着色器实现木星式尘埃环（径向密度、行星阴影、前向散射）。
 * 安装时会遍历所有行星网格，把原版 Shaders.planet / Shaders.clouds 的网格替换为模组着色器，
 * 所以星图里所有行星都会获得新光影，而不只是 A 星。
 */
public class MrPlanetShaders{
    /** 星环倾角（度），与矢量图保持一致 */
    public static final float RING_TILT = 20f;

    private static MrPlanetShader planetShader;
    private static MrCloudShader cloudShader;
    private static MrRingShader ringShader;
    private static boolean installed;
    private static boolean failed;

    private static Field multiMeshField, planetMeshShaderField;
    static{
        try{
            multiMeshField = MultiMesh.class.getDeclaredField("meshes");
            multiMeshField.setAccessible(true);
        }catch(Throwable ignored){}
        try{
            planetMeshShaderField = PlanetMesh.class.getDeclaredField("shader");
            planetMeshShaderField.setAccessible(true);
        }catch(Throwable ignored){}
    }

    private MrPlanetShaders(){}

    public static synchronized MrPlanetShader planetShader(){
        if(planetShader == null) planetShader = new MrPlanetShader();
        return planetShader;
    }

    public static synchronized MrCloudShader cloudShader(){
        if(cloudShader == null) cloudShader = new MrCloudShader();
        return cloudShader;
    }

    /** 不触发懒加载的云层着色器访问（用于资源加载线程等无 GL 上下文的场合）。 */
    public static MrCloudShader cloudShaderOrNull(){
        return cloudShader;
    }

    public static synchronized MrRingShader ringShader(){
        if(ringShader == null) ringShader = new MrRingShader();
        return ringShader;
    }

    private static Fi shaderFi(String name){
        try{
            Mods.LoadedMod mod = Vars.mods == null ? null : Vars.mods.getMod(MirrorWorld.class);
            if(mod != null){
                Fi dir = mod.root.child("shaders");
                if(dir.exists() && dir.child(name).exists()) return dir.child(name);
            }
        }catch(Throwable ignored){}
        return Shaders.getShaderFi(name);
    }

    /** 遍历星图里所有行星，把原版 planet/clouds 网格替换成模组光影着色器。 */
    public static void install(){
        if(installed || failed) return;
        installed = true;
        try{
            MrPlanetShader ps = planetShader();
            MrCloudShader cs = cloudShader();
            MrRingShader rs = ringShader();
            for(Planet planet : Vars.content.planets()){
                replace(planet.mesh, ps, cs, rs);
                replace(planet.cloudMesh, ps, cs, rs);
            }
            Log.info("[MirrorWorld] planet lighting shaders installed");
        }catch(Throwable t){
            failed = true;
            Log.err("[MirrorWorld] planet shader install failed: " + t);
        }
    }

    private static void replace(GenericMesh root, Shader planetReplacement, Shader cloudReplacement, Shader ringReplacement){
        if(root == null) return;
        if(root instanceof MultiMesh){
            try{
                GenericMesh[] arr = (GenericMesh[])multiMeshField.get(root);
                if(arr != null){
                    for(GenericMesh child : arr) replace(child, planetReplacement, cloudReplacement, ringReplacement);
                }
            }catch(Throwable ignored){}
            return;
        }
        if(root instanceof RingMesh){
            try{
                planetMeshShaderField.set(root, ringReplacement);
            }catch(Throwable ignored){}
            return;
        }
        if(root instanceof PlanetMesh){
            try{
                Shader cur = (Shader)planetMeshShaderField.get(root);
                if(cur == Shaders.planet){
                    planetMeshShaderField.set(root, planetReplacement);
                }else if(cur == Shaders.clouds){
                    planetMeshShaderField.set(root, cloudReplacement);
                }
            }catch(Throwable ignored){}
        }
    }

    /* ================= 着色器实现 ================= */

    /** 行星表面：替换原版 planet.vert / planet.frag 的粗略着色。 */
    public static class MrPlanetShader extends Shader{
        public MrPlanetShader(){
            super(shaderFi("mr_planet.vert"), shaderFi("mr_planet.frag"));
        }

        @Override
        public void apply(){
            Shaders.PlanetShader src = Shaders.planet;
            Planet planet = src.planet;
            setUniformf("u_lightdir", src.lightDir.x, src.lightDir.y, src.lightDir.z);
            setUniformf("u_ambient", src.ambientColor.r, src.ambientColor.g, src.ambientColor.b);
            // 自发光开关跟随每个网格自己的 preRender（HexMesh 会按 planet.generator.isEmissive() 更新），
            // 但要防止上一个行星的 true 泄漏到本行星：只有本行星生成器声明 emissive 才开
            boolean emissive = src.emissive && planet != null && planet.generator != null && planet.generator.isEmissive();
            setUniformf("u_emissive", emissive ? 1f : 0f);

            float radius = planet == null ? 1f : Math.max(planet.radius, 0.0001f);
            setUniformf("u_planetRadius", radius);

            boolean ring = planet == MirrorSystemPlanets.antichthon;
            setUniformf("u_ringShadow", ring ? 1f : 0f);
            setUniformf("u_ringNormal", 0f, Mathf.cosDeg(RING_TILT), Mathf.sinDeg(RING_TILT));

            if(planet != null && Vars.renderer != null && Vars.renderer.planets != null){
                Tmp.v31.set(Vars.renderer.planets.cam.position).sub(planet.position).rotate(Vec3.Y, -planet.getRotation());
                setUniformf("u_camlocal", Tmp.v31.x, Tmp.v31.y, Tmp.v31.z);
            }else{
                setUniformf("u_camlocal", 0f, 0f, 5f);
            }
        }
    }

    /** 云层：替换原版 clouds.vert / clouds.frag。 */
    public static class MrCloudShader extends Shader{
        public boolean useCustomRot;
        public float customRot;

        public MrCloudShader(){
            super(shaderFi("mr_clouds.vert"), shaderFi("mr_clouds.frag"));
        }

        @Override
        public void apply(){
            Shaders.CloudShader src = Shaders.clouds;
            Planet planet = src.planet;
            setUniformf("u_lightdir", src.lightDir.x, src.lightDir.y, src.lightDir.z);
            setUniformf("u_ambient", src.ambientColor.r, src.ambientColor.g, src.ambientColor.b);
            setUniformf("u_alpha", src.alpha);

            float radius = planet == null ? 1f : Math.max(planet.radius, 0.0001f);
            setUniformf("u_planetRadius", radius);

            boolean ring = planet == MirrorSystemPlanets.antichthon;
            setUniformf("u_ringShadow", ring ? 1f : 0f);
            setUniformf("u_ringNormal", 0f, Mathf.cosDeg(RING_TILT), Mathf.sinDeg(RING_TILT));

            float rot = planet == null ? 0f : (useCustomRot ? customRot : planet.getRotation());
            useCustomRot = false;

            if(planet != null && Vars.renderer != null && Vars.renderer.planets != null){
                Tmp.v31.set(Vars.renderer.planets.cam.position).sub(planet.position).rotate(Vec3.Y, -rot);
                setUniformf("u_camlocal", Tmp.v31.x, Tmp.v31.y, Tmp.v31.z);
            }else{
                setUniformf("u_camlocal", 0f, 0f, 5f);
            }
        }
    }

    /** 星环：木星式尘埃环专用着色器。 */
    public static class MrRingShader extends Shader{
        public final Vec3 lightDir = new Vec3(1f, 1f, 1f).nor();
        public final Color ambientColor = new Color(Color.white);
        public final Vec3 camLocal = new Vec3(0f, 0f, 5f);
        public float planetRadius = 1f;
        public float fade = 1f;

        public MrRingShader(){
            super(shaderFi("mr_ring.vert"), shaderFi("mr_ring.frag"));
        }

        @Override
        public void apply(){
            setUniformf("u_lightdir", lightDir.x, lightDir.y, lightDir.z);
            setUniformf("u_ambient", ambientColor.r, ambientColor.g, ambientColor.b);
            setUniformf("u_camlocal", camLocal.x, camLocal.y, camLocal.z);
            setUniformf("u_planetRadius", planetRadius);
            setUniformf("u_fade", fade);
        }
    }
}
