package MirrorWorld.content;

import arc.graphics.Color;
import mindustry.graphics.g3d.HexSkyMesh;
import mindustry.graphics.g3d.PlanetParams;
import mindustry.type.Planet;
import MirrorWorld.MrPlanetShaders;

/**
 * 云层网格：保留原版 HexSkyMesh 的生成与自转，仅换成模组云层着色器
 * （平滑球面法线、柔和晨昏线、逆光银边、星环投影）。
 */
public class MrCloudMesh extends HexSkyMesh{
    public MrCloudMesh(Planet planet, int seed, float speed, float radius, int divisions, Color color, int octaves, float persistence, float scl, float thresh){
        super(planet, seed, speed, radius, divisions, color, octaves, persistence, scl, thresh);
        // 着色器在 ClientLoadEvent 中由 MrPlanetShaders.install() 在主线程创建并替换
    }

    @Override
    public void preRender(PlanetParams params){
        super.preRender(params);
        MrPlanetShaders.MrCloudShader s = MrPlanetShaders.cloudShaderOrNull();
        if(s != null){
            s.useCustomRot = true;
            s.customRot = planet.getRotation() + relRot();
        }
    }
}
