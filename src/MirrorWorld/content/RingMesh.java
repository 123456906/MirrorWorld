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
 * 立体人造星环（木星风格）：
 *   - 环面相对行星赤道面倾斜 20°；
 *   - 三层带状结构：内尘环（暗砂）→ 主环（淡黄白，径向渐变）→ 外环（极淡薄层）；
 *   - 顶面 / 底面双层网格，侧面观察时有真实厚度；
 *   - 仍复用原版 PlanetMesh + Shaders.planet 渲染路径，稳定不闪退。
 */
public class RingMesh extends PlanetMesh{
    /** 环面倾斜角（度） */
    public static final float tilt = 20f;
    /** 环带圆周分段数 */
    public static final int segments = 180;
    /** 环层定义：{rIn, rOut, 亮度峰值, 亮度边缘} */
    protected static final float[][] layers = {
            {1.18f, 1.34f, 0.42f, 0.22f},   // 内尘环：暗
            {1.34f, 1.74f, 1.00f, 0.30f,},  // 主环：亮
            {1.78f, 1.96f, 0.30f, 0.10f}    // 外环：极淡
    };

    public RingMesh(Planet planet){
        this(planet, Color.valueOf("ffe9b0"), Color.valueOf("d9c48f"));
    }

    public RingMesh(Planet planet, Color inner, Color outer){
        super(planet, build(planet, inner, outer), Shaders.planet);
    }

    private static Mesh build(Planet planet, Color inner, Color outer){
        float thickness = planet.radius * 0.014f;

        /* 每层 × 顶/底两面 × segments 段 × 6 顶点 × 8 float */
        int vertsPerLayer = segments * 6;
        float[] buf = new float[layers.length * 2 * vertsPerLayer * 8];
        Color c = new Color();

        float cosT = Mathf.cosDeg(tilt), sinT = Mathf.sinDeg(tilt);
        int p = 0;

        for(int li = 0; li < layers.length; li++){
            float rIn = planet.radius * layers[li][0];
            float rOut = planet.radius * layers[li][1];
            float peak = layers[li][2];
            float edge = layers[li][3];

            for(int face = 0; face < 2; face++){
                float yOff = face == 0 ? thickness : -thickness;

                for(int i = 0; i < segments; i++){
                    float a0 = (float)i / segments * 360f;
                    float a1 = (float)(i + 1) / segments * 360f;
                    float am = (a0 + a1) / 2f;

                    float cos0 = Mathf.cosDeg(a0), sin0 = Mathf.sinDeg(a0);
                    float cos1 = Mathf.cosDeg(a1), sin1 = Mathf.sinDeg(a1);

                    // 圆周细微变化（人造环的自然不均匀感）
                    float wobble = 0.86f + 0.14f * Mathf.sinDeg(am * 13f + li * 71f);

                    // 顶点：内0 内1 外0 / 内1 外1 外0
                    float ix0 = cos0 * rIn, iz0 = sin0 * rIn;
                    float ix1 = cos1 * rIn, iz1 = sin1 * rIn;
                    float ox0 = cos0 * rOut, oz0 = sin0 * rOut;
                    float ox1 = cos1 * rOut, oz1 = sin1 * rOut;

                    float ci0 = color(c, inner, outer, 0f, peak, edge, wobble, face);
                    float co0 = color(c, inner, outer, 1f, edge, edge, wobble, face);
                    float co1 = co0, ci1 = ci0;
                    float ei0 = emissive(c, face), eo0 = ei0, ei1 = ei0, eo1 = ei0;

                    // 绕 X 轴倾斜 20°：(y, z) -> (y·cos - z·sin, y·sin + z·cos)
                    p = put(buf, p, ix0, yOff, iz0, ci0, ei0, cosT, sinT);
                    p = put(buf, p, ix1, yOff, iz1, ci1, ei1, cosT, sinT);
                    p = put(buf, p, ox0, yOff, oz0, co0, eo0, cosT, sinT);
                    p = put(buf, p, ix1, yOff, iz1, ci1, ei1, cosT, sinT);
                    p = put(buf, p, ox1, yOff, oz1, co1, eo1, cosT, sinT);
                    p = put(buf, p, ox0, yOff, oz0, co0, eo0, cosT, sinT);
                }
            }
        }

        Mesh mesh = new Mesh(true, p / 8, 0,
                VertexAttribute.position3,
                VertexAttribute.normal,
                VertexAttribute.color,
                new VertexAttribute(4, GL20.GL_UNSIGNED_BYTE, true, "a_emissive"));
        // setVertices 第三参数是 float 数量（不是字节数）
        mesh.setVertices(buf, 0, p);
        return mesh;
    }

    /** 径向渐变 + 双面明暗（底面更暗），f: 0=内缘 1=外缘 */
    private static float color(Color out, Color inner, Color outer, float f, float peak, float edge, float wobble, int face){
        // 亮度沿径向：内缘->峰值->外缘 平滑过渡
        float b = Mathf.lerp(peak, edge, f) * wobble;
        if(face == 1) b *= 0.55f; // 底面背光更暗
        out.set(inner).lerp(outer, f).mul(b);
        // 原版 planet.vert 把 alpha 当作高光 albedo 使用，不是透明度
        out.a = 0.3f;
        return out.toFloatBits();
    }

    private static float emissive(Color c, int face){
        c.a = face == 0 ? 1f : 0.55f;
        return c.toFloatBits();
    }

    /** 写入顶点：位置做倾斜变换，法线随环面旋转 */
    private static int put(float[] buf, int p, float x, float y, float z, float colorBits, float emissiveBits, float cosT, float sinT){
        // 环面法线 (0, 1, 0) 绕 X 轴倾斜后 = (0, cosT, sinT)；底面由调用侧颜色区分即可
        buf[p] = x;
        buf[p + 1] = y * cosT - z * sinT;
        buf[p + 2] = y * sinT + z * cosT;
        buf[p + 3] = 0f;
        buf[p + 4] = cosT;
        buf[p + 5] = sinT;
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
