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
    /** 环层定义：{rIn, rOut, 亮度峰值, 亮度边缘}——内外缘与主菜单 2D 环带完全一致 */
    protected static final float[][] layers = {
            {1.28f, 1.46f, 0.42f, 0.22f},   // 内尘环：暗
            {1.46f, 1.92f, 1.00f, 0.30f},   // 主环：亮
            {2.00f, 2.24f, 0.30f, 0.10f}    // 外环：极淡
    };

    /** 每顶点基准数据：顶点缓冲 / 位置 / 基准颜色 / 基准自发光（背阳阴影与淡出逐帧重算用） */
    private static float[] verts, basePos, baseCol, baseEmi;
    private static int recCount;
    private static final Color shade = new Color();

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

        // 记录基准顶点数据，供每帧的背阳阴影 / 淡出重算
        verts = buf;
        basePos = new float[layers.length * 2 * vertsPerLayer * 3];
        baseCol = new float[layers.length * 2 * vertsPerLayer * 4];
        baseEmi = new float[layers.length * 2 * vertsPerLayer * 4];
        recCount = 0;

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
                    Color cin = new Color(c);
                    float co0 = color(c, inner, outer, 1f, edge, edge, wobble, face);
                    Color cout = new Color(c);
                    float co1 = co0, ci1 = ci0;
                    float ei0 = emissive(c, face), eo0 = ei0, ei1 = ei0, eo1 = ei0;
                    // 自发光基准：rgb 与外缘色一致（保持原实现），alpha 按面区分
                    Color cemi = new Color(c);

                    // 绕 X 轴倾斜 20°：(y, z) -> (y·cos - z·sin, y·sin + z·cos)
                    p = put(buf, p, ix0, yOff, iz0, ci0, ei0, cosT, sinT); rec(ix0, yOff, iz0, cin, cemi, cosT, sinT);
                    p = put(buf, p, ix1, yOff, iz1, ci1, ei1, cosT, sinT); rec(ix1, yOff, iz1, cin, cemi, cosT, sinT);
                    p = put(buf, p, ox0, yOff, oz0, co0, eo0, cosT, sinT); rec(ox0, yOff, oz0, cout, cemi, cosT, sinT);
                    p = put(buf, p, ix1, yOff, iz1, ci1, ei1, cosT, sinT); rec(ix1, yOff, iz1, cin, cemi, cosT, sinT);
                    p = put(buf, p, ox1, yOff, oz1, co1, eo1, cosT, sinT); rec(ox1, yOff, oz1, cout, cemi, cosT, sinT);
                    p = put(buf, p, ox0, yOff, oz0, co0, eo0, cosT, sinT); rec(ox0, yOff, oz0, cout, cemi, cosT, sinT);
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

    /** 记录顶点基准数据（位置做与 put 相同的倾斜变换 + 基准色 + 基准自发光），供 applyShading 逐帧重算明暗。 */
    private static void rec(float x, float y, float z, Color col, Color emi, float cosT, float sinT){
        int i = recCount++;
        basePos[i * 3] = x;
        basePos[i * 3 + 1] = y * cosT - z * sinT;
        basePos[i * 3 + 2] = y * sinT + z * cosT;
        baseCol[i * 4] = col.r;
        baseCol[i * 4 + 1] = col.g;
        baseCol[i * 4 + 2] = col.b;
        baseCol[i * 4 + 3] = col.a;
        baseEmi[i * 4] = emi.r;
        baseEmi[i * 4 + 1] = emi.g;
        baseEmi[i * 4 + 2] = emi.b;
        baseEmi[i * 4 + 3] = emi.a;
    }

    @Override
    public void preRender(PlanetParams params){
        Shaders.planet.planet = planet;
        // 环带强制自发光，避免背光面完全看不见
        Shaders.planet.emissive = true;
        Shaders.planet.lightDir.set(planet.solarSystem.position).sub(planet.position).rotate(Vec3.Y, planet.getRotation()).nor();
        Shaders.planet.ambientColor.set(planet.solarSystem.lightColor);

        applyShading(params);
    }

    /**
     * 逐帧逐顶点重算明暗：
     *   1. 背阳阴影：行星在环带上投下的圆柱形阴影——顶点位于背阳侧（与光向点积为负）
     *      且到光轴的垂距小于行星半径时进入阴影，边缘平滑过渡（半影）；
     *   2. 放大淡出：行星对话框放大查看（zoom 越小越近，区块可见）时，环带亮度
     *      压暗至 35%，模拟降低不透明度（原版 planet 着色器恒定输出 alpha=1，不支持真透明）。
     */
    private void applyShading(PlanetParams params){
        if(verts == null || basePos == null || mesh == null || mesh.isDisposed()) return;

        // 太阳方向（局部空间：原版 planet.vert 用局部法线直接点乘 u_lightdir）
        float lx = Shaders.planet.lightDir.x, ly = Shaders.planet.lightDir.y, lz = Shaders.planet.lightDir.z;
        float r = planet.radius, r2 = r * r;

        // 放大查看时淡出：zoom >= 1.9（星系远景）不衰减；zoom <= 1.3（近景，区块可见）衰减至 35%
        float fade = Mathf.lerp(0.35f, 1f, Mathf.clamp((params.zoom - 1.3f) / 0.6f, 0f, 1f));

        for(int i = 0; i < recCount; i++){
            float x = basePos[i * 3], y = basePos[i * 3 + 1], z = basePos[i * 3 + 2];

            // 圆柱阴影测试
            float f = 1f;
            float d = x * lx + y * ly + z * lz;
            if(d < 0f){
                float perp2 = x * x + y * y + z * z - d * d;
                if(perp2 < r2){
                    float perp = (float)Math.sqrt(Math.max(perp2, 0f));
                    float t = Mathf.clamp((perp - r * 0.9f) / (r * 0.2f), 0f, 1f);
                    f = 0.15f + 0.85f * t * t * (3f - 2f * t);
                }
            }
            f *= fade;

            shade.set(baseCol[i * 4], baseCol[i * 4 + 1], baseCol[i * 4 + 2], baseCol[i * 4 + 3]).mul(f);
            verts[i * 8 + 6] = shade.toFloatBits();
            shade.set(baseEmi[i * 4], baseEmi[i * 4 + 1], baseEmi[i * 4 + 2], baseEmi[i * 4 + 3]).mul(f);
            verts[i * 8 + 7] = shade.toFloatBits();
        }

        mesh.setVertices(verts, 0, verts.length);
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
