package MirrorWorld.content;

import arc.graphics.Blending;
import arc.graphics.Gl;
import arc.graphics.Mesh;
import arc.graphics.VertexAttribute;
import arc.math.Mathf;
import arc.math.geom.Mat3D;
import arc.math.geom.Vec3;
import arc.util.Tmp;
import mindustry.Vars;
import mindustry.graphics.g3d.PlanetMesh;
import mindustry.graphics.g3d.PlanetParams;
import mindustry.type.Planet;
import MirrorWorld.MrPlanetShaders;

/**
 * 木星式尘埃星环（3D 行星视图）：
 *   - 环面相对行星赤道面倾斜 20°；
 *   - 真实木星环结构：光环 Halo（1.56–2.00R，厚而极淡）→ 主环 Main（2.00–2.185R，
 *     内缘柔和、外缘锐利、带一条细暗缝）→ 阿马尔塞薄纱环（2.19–3.03R）→
 *     底比薄纱环（3.04–3.62R）；内缘从原来的 1.28R 外移到 1.56R，与行星间距再次拉大；
 *   - 径向密度、颜色、行星阴影（圆柱投影 + 半影）、前向散射、外缘淡出全部在片元着色器中
 *     解析计算，顶点只有 180 段共 360 个三角形，比逐帧重算顶点更省性能；
 *   - 使用 alpha 混合真正半透明渲染（原版 planet 着色器输出 alpha=1，无法做透明）。
 * 主界面 / 加载页 / 过渡层的矢量 A 星环带（MrMenu.ringBand）保持不变。
 */
public class RingMesh extends PlanetMesh{
    /** 环面倾斜角（度），与矢量图一致 */
    public static final float tilt = 20f;
    /** 环带圆周分段数 */
    public static final int segments = 180;
    /** 环带内外半径（行星半径倍数），与着色器中的径向密度函数对应 */
    public static final float inner = 1.55f, outer = 3.64f;

    public RingMesh(Planet planet){
        // 占位着色器：木星环专用着色器在 ClientLoadEvent 中由 MrPlanetShaders.install() 创建并替换
        super(planet, build(planet), mindustry.graphics.Shaders.planet);
    }

    private static Mesh build(Planet planet){
        float rIn = planet.radius * inner;
        float rOut = planet.radius * outer;
        float cosT = Mathf.cosDeg(tilt), sinT = Mathf.sinDeg(tilt);

        float[] buf = new float[segments * 6 * 6]; // 每顶点 position3 + normal3
        int p = 0;

        for(int i = 0; i < segments; i++){
            float a0 = i / (float)segments * 360f;
            float a1 = (i + 1) / (float)segments * 360f;
            float c0 = Mathf.cosDeg(a0), s0 = Mathf.sinDeg(a0);
            float c1 = Mathf.cosDeg(a1), s1 = Mathf.sinDeg(a1);

            p = put(buf, p, c0 * rIn, s0 * rIn, cosT, sinT);
            p = put(buf, p, c1 * rIn, s1 * rIn, cosT, sinT);
            p = put(buf, p, c0 * rOut, s0 * rOut, cosT, sinT);

            p = put(buf, p, c1 * rIn, s1 * rIn, cosT, sinT);
            p = put(buf, p, c1 * rOut, s1 * rOut, cosT, sinT);
            p = put(buf, p, c0 * rOut, s0 * rOut, cosT, sinT);
        }

        Mesh mesh = new Mesh(true, segments * 6, 0, VertexAttribute.position3, VertexAttribute.normal);
        mesh.setVertices(buf, 0, p);
        return mesh;
    }

    /** 写入顶点：XZ 平面上的点绕 X 轴倾斜 20°，法线同步旋转。 */
    private static int put(float[] buf, int p, float x, float z, float cosT, float sinT){
        buf[p++] = x;
        buf[p++] = -z * sinT;   // y' = y*cos - z*sin, y = 0
        buf[p++] = z * cosT;    // z' = y*sin + z*cos
        buf[p++] = 0f;          // 环面法线
        buf[p++] = cosT;
        buf[p++] = sinT;
        return p;
    }

    @Override
    public void preRender(PlanetParams params){
        if(!(shader instanceof MrPlanetShaders.MrRingShader sh)) return;
        sh.lightDir.set(planet.solarSystem.position).sub(planet.position).rotate(Vec3.Y, planet.getRotation()).nor();
        sh.ambientColor.set(planet.solarSystem.lightColor);
        Tmp.v31.set(Vars.renderer.planets.cam.position).sub(planet.position).rotate(Vec3.Y, -planet.getRotation());
        sh.camLocal.set(Tmp.v31);
        sh.planetRadius = planet.radius;
        // 放大查看行星（区块显示）时降低环带不透明度，避免遮挡区块
        sh.fade = Mathf.lerp(0.35f, 1f, Mathf.clamp((params.zoom - 1.3f) / 0.6f, 0f, 1f));
    }

    @Override
    public void render(PlanetParams params, Mat3D projection, Mat3D transform){
        if(!(shader instanceof MrPlanetShaders.MrRingShader)){
            super.render(params, projection, transform);
            return;
        }
        // 半透明尘埃环：关闭背面剔除、正常 alpha 混合、关闭深度写入（只做深度测试）
        Gl.disable(Gl.cullFace);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.depthMask(false);

        super.render(params, projection, transform);

        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Blending.normal.apply();
    }
}
