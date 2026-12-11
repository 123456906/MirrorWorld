package MirrorWorld.content;

import arc.graphics.Color;
import arc.graphics.Gl;
import arc.graphics.Mesh;
import arc.graphics.VertexAttribute;
import arc.graphics.GL20;
import arc.math.Mathf;
import arc.math.geom.Mat3D;
import arc.math.geom.Vec3;
import mindustry.graphics.Shaders;
import mindustry.graphics.g3d.PlanetMesh;
import mindustry.graphics.g3d.PlanetParams;
import mindustry.type.Planet;

/**
 * 人造星环：位于行星赤道平面的环带。
 *
 * 直接复用原版 PlanetMesh + Shaders.planet 的渲染路径，
 * 和行星本体的渲染完全一致，避免自定义着色器/GL 状态导致星环不显示。
 */
public class RingMesh extends PlanetMesh{
    /** 环带圆周分段数 */
    public static final int segments = 180;
    /** 明暗分段的“面板”数量 */
    public static final int panels = 28;

    public RingMesh(Planet planet){
        this(planet, Color.valueOf("ffe9b0"), Color.valueOf("6fc6e0"));
    }

    public RingMesh(Planet planet, Color inner, Color outer){
        super(planet, build(planet, inner, outer), Shaders.planet);
    }

    private static Mesh build(Planet planet, Color inner, Color outer){
        float rIn = planet.radius * 1.28f;
        float rOut = planet.radius * 1.85f;

        // 每个顶点 8 个 float：
        // position(3) + normal(3) + color(1 packed) + emissive(1 packed)
        float[] buf = new float[segments * 6 * 8];
        Color c = new Color();

        int p = 0;
        for(int i = 0; i < segments; i++){
            float a0 = (float)i / segments * 360f;
            float a1 = (float)(i + 1) / segments * 360f;

            float cos0 = Mathf.cosDeg(a0), sin0 = Mathf.sinDeg(a0);
            float cos1 = Mathf.cosDeg(a1), sin1 = Mathf.sinDeg(a1);

            // 沿圆周做周期性明暗，形成人造面板感
            float band = 0.72f + 0.28f * Math.abs(Mathf.sinDeg(a0 * panels));

            float ci0 = color(c, inner, outer, 0f, band);
            float ei0 = emissive(c);
            float ci1 = ci0;
            float ei1 = ei0;
            float co0 = color(c, inner, outer, 1f, band);
            float eo0 = emissive(c);
            float co1 = co0;
            float eo1 = eo0;

            float ix0 = cos0 * rIn, iz0 = sin0 * rIn;
            float ix1 = cos1 * rIn, iz1 = sin1 * rIn;
            float ox0 = cos0 * rOut, oz0 = sin0 * rOut;
            float ox1 = cos1 * rOut, oz1 = sin1 * rOut;

            // 三角形 1：内0 -> 内1 -> 外0
            p = put(buf, p, ix0, iz0, ci0, ei0);
            p = put(buf, p, ix1, iz1, ci1, ei1);
            p = put(buf, p, ox0, oz0, co0, eo0);
            // 三角形 2：内1 -> 外1 -> 外0
            p = put(buf, p, ix1, iz1, ci1, ei1);
            p = put(buf, p, ox1, oz1, co1, eo1);
            p = put(buf, p, ox0, oz0, co0, eo0);
        }

        Mesh mesh = new Mesh(true, segments * 6, 0,
                VertexAttribute.position3,
                VertexAttribute.normal,
                VertexAttribute.color,
                new VertexAttribute(4, GL20.GL_UNSIGNED_BYTE, true, "a_emissive"));
        mesh.setVertices(buf);
        return mesh;
    }

    private static float color(Color out, Color inner, Color outer, float f, float band){
        out.set(inner).lerp(outer, f);
        out.r *= band;
        out.g *= band;
        out.b *= band;
        // 原版 planet.vert 把 alpha 当作高光 albedo 使用，不是透明度
        out.a = 0.3f;
        return out.toFloatBits();
    }

    private static float emissive(Color c){
        c.a = 1f;
        return c.toFloatBits();
    }

    private static int put(float[] buf, int p, float x, float z, float colorBits, float emissiveBits){
        buf[p] = x;
        buf[p + 1] = 0f;
        buf[p + 2] = z;
        // 法线朝上，保证受光可见
        buf[p + 3] = 0f;
        buf[p + 4] = 1f;
        buf[p + 5] = 0f;
        buf[p + 6] = colorBits;
        buf[p + 7] = emissiveBits;
        return p + 8;
    }

    @Override
    public void preRender(PlanetParams params){
        Shaders.planet.planet = planet;
        // 环带强制自发光，避免背光面完全看不见
        Shaders.planet.emissive = true;
        Shaders.planet.lightDir.set(planet.solarSystem.position).sub(planet.position).rotate(Vec3.Y, planet.getRotation()).nor();
        Shaders.planet.ambientColor.set(planet.solarSystem.lightColor);
    }

    @Override
    public void render(PlanetParams params, Mat3D projection, Mat3D transform){
        // 环带是平面，正反面都要能看到
        Gl.disable(Gl.cullFace);
        super.render(params, projection, transform);
        Gl.enable(Gl.cullFace);

        // 关键：恢复原版 HexMesh 的着色器状态，避免 emissive=true 泄漏到
        // 后续渲染的其它行星（否则别的星球会被错误地整体自发光）
        Shaders.planet.planet = planet;
        Shaders.planet.emissive = planet.generator != null && planet.generator.isEmissive();
    }
}
