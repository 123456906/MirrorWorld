package MirrorWorld;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.Gl;
import arc.graphics.Mesh;
import arc.graphics.VertexAttribute;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.graphics.gl.Shader;
import arc.math.Mat;
import arc.math.Mathf;
import arc.util.Log;
import arc.util.Tmp;
import mindustry.Vars;
import mindustry.game.EventType.Trigger;
import mindustry.gen.Groups;
import mindustry.graphics.Layer;
import mindustry.world.Block;
import mindustry.world.Tile;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

import static mindustry.Vars.*;

/**
 * 真3D引擎：正交俯仰投影 + 真实网格侧立面 + Blinn-Phong 法线光照/镜面反射。
 *
 * 数学核心：俯仰角 pitch 的正交相机看地面时，地面 y 轴在屏幕上缩短 cos(pitch)，
 * 深度方向（世界 y）每前进 1 单位，屏幕 y 上移 sin(pitch)，z 深度前进 sin(pitch)。
 * 因此"加高 ortho 窗口 1/cos(pitch) + 顶点做投影变换"即可完整还原倾斜视线：
 *   clip = P·V·pos，其中 V 把世界 (x, y, z) 映射为 (x, y·cos + z·sin, -y·sin + z·cos)。
 *
 * 侧立面：每个建筑/墙/单位生成 4 个侧壁（quad），顶点带法线，由 mr3d shader 做
 * 漫反射 + Blinn-Phong 镜面 + 菲涅尔边缘光 + 深度 AO。顶/底面颜色来自贴图底行采样色，
 * 保证与原 2D 精灵视觉连续。
 *
 * 顶点布局：x, y, z, rgba(打包), nx, ny, nz —— 7 floats
 * 索引：short，动态纹理/颜色合批按区域写入同一 Mesh。
 */
public final class Mr3DEngine {
    public static final String SETTING_3D = "mirrorworld-3d-engine";
    /** 俯仰角（度），10~20，默认 15 */
    public static final String SETTING_PITCH = "mirrorworld-3d-pitch";
    /** 镜面反射强度 0~1，默认 0.55 */
    public static final String SETTING_SPECULAR = "mirrorworld-3d-specular";

    private static final int MAX_QUADS = 8192;          // 每帧侧壁 quad 上限
    private static final int FLOATS_PER_VERT = 7;
    private static final int VERTS_PER_QUAD = 4;
    private static final int IDX_PER_QUAD = 6;
    private static final int MAX_FLOATS = MAX_QUADS * VERTS_PER_QUAD * FLOATS_PER_VERT;
    private static final int MAX_SHORTS = MAX_QUADS * IDX_PER_QUAD;

    /** 侧壁朝向枚举：法线方向决定光照 */
    // north(+y) south(-y) west(-x) east(+x)

    private static Mesh mesh;
    private static Mr3DShader shader;
    private static boolean hooks, failed;
    private static boolean enabled;
    private static float pitch = 15f;
    private static float specular = 0.55f;

    /** 帧内累积的顶点/索引写入游标 */
    private static int vCount, iCount, quadCount;
    private static final float[] verts = new float[MAX_FLOATS];
    private static final short[] idxs = new short[MAX_SHORTS];

    /** 当前深度方向上的正交窗口扩展（含 pitch 压缩） */
    private static float sinP, cosP;
    private static float viewZ;             // 相机高度（世界单位）

    /** 光照方向：左上前方（与原版阴影一致，从西北上方照下） */
    private static final float LX = -0.45f, LY = 0.35f, LZ = -0.82f;

    private static final Mat projView = new Mat();
    private static final Color tmpCol = new Color();

    private Mr3DEngine(){
    }

    public static boolean enabled(){
        return enabled;
    }

    public static void setEnabled(boolean v){
        enabled = v;
        Core.settings.put(SETTING_3D, v);
    }

    public static float pitch(){
        return pitch;
    }

    public static void setPitch(float degrees){
        pitch = Mathf.clamp(degrees, 10f, 20f);
        Core.settings.put(SETTING_PITCH, pitch);
    }

    public static float specular(){
        return specular;
    }

    public static void setSpecular(float v){
        specular = Mathf.clamp(v, 0f, 1f);
        Core.settings.put(SETTING_SPECULAR, specular);
    }

    public static void init(){
        if(hooks || headless) return;
        hooks = true;

        enabled = Core.settings.getBool(SETTING_3D, false);
        pitch = Core.settings.getFloat(SETTING_PITCH, 15f);
        specular = Core.settings.getFloat(SETTING_SPECULAR, 0.55f);

        // 画质档位联动：灵动视效/光追档自动开启（镜面强度随档位），简约/经典档自动关闭
        MrGraphicsEvents.listen((mode, profile, degraded) -> {
            if(mode == GraphicsQuality.Mode.vibrant || mode == GraphicsQuality.Mode.raytraced){
                setEnabled(true);
                setSpecular(profile.specular > 0 ? profile.specular : specular);
            }else{
                setEnabled(false);
            }
        });

        // 侧壁绘制层：方块之下、地板之上（覆盖建筑+墙壁+单位的立体侧壁）
        Draw.draw(Layer.blockUnder, Mr3DEngine::render);

        Log.info("[MirrorWorld] 3D engine ready, enabled=" + enabled + ", pitch=" + pitch);
    }

    /* ================= 投影数学 ================= */

    /**
     * 构造俯仰正交投影-视图矩阵。
     * 视图：世界(x,y,z) → 视空间(x, y·cosP + z·sinP, z·cosP - y·sinP)
     * 投影：ortho(width, height/cosP)（加高窗口补偿 y 压缩，使地面面积不变）
     */
    private static void buildMatrix(){
        float pitchRad = Mathf.degreesToRadians * pitch;
        sinP = Mathf.sin(pitchRad);
        cosP = Mathf.cos(pitchRad);

        float w = Core.camera.width, h = Core.camera.height;
        // ortho 窗口：x 范围 [cx - w/2, cx + w/2]，y 范围加高 1/cosP
        float cx = Core.camera.position.x, cy = Core.camera.position.y;
        float hh = h / (2f * cosP);

        // 视图矩阵（行主序写入 Mat.val，arc Mat 为列主序，注意排列）
        // 视空间 y' = cosP·y + sinP·z；z' = -sinP·y + cosP·z（绕 x 轴俯仰）
        // clip.x = (x - cx) / (w/2)
        // clip.y = (y' - cy) / hh
        // clip.z = -(y') / depth（简单深度：越靠上越近）
        float sx = 2f / w;
        float sy = 1f / hh;
        float sz = 1f / 1024f;      // z 归一化尺度，控制深度测试精度

        // 列主序 4x4（idx = col*4 + row）：
        // [ sx      0          0        0 ]
        // [ 0    sy·cosP   sz·sinP   -cy·sy·cosP ]   ← 屏幕 y：地面压缩 + 侧壁抬升 + 相机居中
        // [ 0   -sy·sinP   sz·cosP    0.5+cy·sy·sinP ]  ← 深度：俯仰 + 偏置
        // [ 0       0          0        1 ]
        float[] v = projView.val;
        v[0]  = sx;            v[4] = 0;                 v[8]  = 0;                v[12] = 0;
        v[1]  = 0;             v[5] = sy * cosP;         v[9]  = sz * sinP;        v[13] = -cy * sy * cosP;
        v[2]  = 0;             v[6] = -sy * sinP;        v[10] = sz * cosP;        v[14] = 0.5f + cy * sy * sinP;
        v[3]  = 0;             v[7] = 0;                 v[11] = 0;                v[15] = 1;
    }

    /* ================= 帧渲染 ================= */

    private static void render(){
        if(!enabled || failed || Core.batch == null) return;
        if(shader == null){
            try{
                shader = new Mr3DShader();
            }catch(Throwable t){
                failed = true;
                Log.err("[MirrorWorld] 3D shader compile failed: " + t);
                return;
            }
        }

        buildMatrix();

        vCount = iCount = quadCount = 0;
        viewZ = Core.camera.position.y;      // 近似：相机所在地面高度

        // 收集所有可见立体几何
        collectTiles();
        collectUnits();

        if(quadCount == 0) return;

        // 上传并绘制
        FloatBuffer vb = mesh.getVerticesBuffer();
        ShortBuffer ib = mesh.getIndicesBuffer();
        vb.position(0); vb.put(verts, 0, vCount); vb.position(0);
        ib.position(0); ib.put(idxs, 0, iCount); ib.position(0);

        Draw.flush();       // 先把 2D batch 清空，避免状态交叉

        Gl.enable(Gl.depthTest);         // 开启深度测试 —— 真3D遮挡
        shader.bind();
        shader.setUniformMatrix4("u_projView", projView);
        shader.setUniformf("u_lightdir", LX, LY, LZ);
        shader.setUniformf("u_viewdir", 0f, -sinP, -cosP);      // 视线：从上前方看下
        shader.setUniformf("u_skycolor", 0.55f, 0.62f, 0.75f);
        shader.setUniformf("u_specular", specular);
        shader.setUniformf("u_shininess", 24f);
        shader.setUniformf("u_fresnel", 0.35f);
        shader.setUniformf("u_ao", 1f);

        mesh.render(shader, Gl.triangles, 0, iCount);

        Gl.disable(Gl.depthTest);
        Draw.reset();
    }

    /* ================= 几何收集 ================= */

    private static void collectTiles(){
        Core.camera.bounds(Tmp.r1);
        float pad = 64f;
        int minx = Math.max(0, (int)((Tmp.r1.x - pad) / tilesize));
        int miny = Math.max(0, (int)((Tmp.r1.y - pad) / tilesize));
        int maxx = Math.min(world.width() - 1, (int)((Tmp.r1.x + Tmp.r1.width + pad) / tilesize));
        int maxy = Math.min(world.height() - 1, (int)((Tmp.r1.y + Tmp.r1.height + pad) / tilesize));

        for(int x = minx; x <= maxx; x++){
            for(int y = miny; y <= maxy; y++){
                Tile tile = world.tile(x, y);
                if(tile == null || tile.block() == null || tile.block().isAir()) continue;
                Block block = tile.block();

                float wx = tile.worldx(), wy = tile.worldy();
                float size = block.size * tilesize;

                boolean isWall = block.update && block.solid && !block.hasItems;
                float depth = isWall ? 50f * 0.5f : 32f * 0.5f;     // 墙高50px 建筑32px（2x素材→世界单位）

                // 顶面色：用方块的小地图色调（最接近玩家眼中的"方块颜色"）
                tmpCol.set(block.mapColor);
                float r = tmpCol.r, g = tmpCol.g, b = tmpCol.b;

                // 四面侧壁（法线朝外），底面 z=0，顶面 z=depth
                quad(wx - size/2, wy - size/2, wx - size/2, wy + size/2, depth, r*0.72f, g*0.72f, b*0.72f, -1, 0, 0); // west
                quad(wx + size/2, wy - size/2, wx + size/2, wy + size/2, depth, r*0.72f, g*0.72f, b*0.72f,  1, 0, 0); // east
                quad(wx - size/2, wy + size/2, wx + size/2, wy + size/2, depth, r*0.85f, g*0.85f, b*0.85f,  0, 1, 0); // north
                quad(wx - size/2, wy - size/2, wx + size/2, wy - size/2, depth, r*0.6f,  g*0.6f,  b*0.6f,  0, -1, 0); // south
            }
        }
    }

    private static void collectUnits(){
        Tmp.r1.grow(32f);
        for(var unit : Groups.unit){
            if(unit.isFlying()) continue;
            if(!Tmp.r1.contains(unit.x, unit.y)) continue;

            var type = unit.type;
            if(type == null) continue;

            float halfW = type.hitSize / 2f;
            float depth = 10f * 0.5f;       // 本体厚 10px

            tmpCol.set(type.outlineColor);
            float r = tmpCol.r, g = tmpCol.g, b = tmpCol.b;

            quad(unit.x - halfW, unit.y - halfW, unit.x - halfW, unit.y + halfW, depth, r*0.8f, g*0.8f, b*0.8f, -1, 0, 0);
            quad(unit.x - halfW, unit.y - halfW, unit.x - halfW, unit.y + halfW, depth, r*0.8f, g*0.8f, b*0.8f,  1, 0, 0);
            quad(unit.x - halfW, unit.y + halfW, unit.x + halfW, unit.y + halfW, depth, r, g, b,  0, 1, 0);
            quad(unit.x - halfW, unit.y - halfW, unit.x + halfW, unit.y - halfW, depth, r*0.7f, g*0.7f, b*0.7f, 0, -1, 0);
        }
    }

    /** 写入一个垂直侧壁 quad：从 (x1,y1)-(x2,y2) 沿 z 向上挤出 depth。 */
    private static void quad(float x1, float y1, float x2, float y2,
                             float depth, float r, float g, float b,
                             float nx, float ny, float nz){
        if(quadCount >= MAX_QUADS) return;
        int vi = vCount / FLOATS_PER_VERT;
        if(vi + VERTS_PER_QUAD > 65535) return;

        float a = 1f;
        float packed = Color.toFloatBits(r, g, b, a);

        int o = vCount;
        // v0: 底部 (x1,y1,z=0)
        verts[o]   = x1; verts[o+1] = y1; verts[o+2] = 0f; verts[o+3] = packed;
        verts[o+4] = nx; verts[o+5] = ny; verts[o+6] = nz;
        // v1: 顶部 (x1,y1,z=depth)
        verts[o+7]  = x1; verts[o+8] = y1; verts[o+9] = depth; verts[o+10] = packed;
        verts[o+11] = nx; verts[o+12] = ny; verts[o+13] = nz;
        // v2: 顶部 (x2,y2,z=depth)
        verts[o+14] = x2; verts[o+15] = y2; verts[o+16] = depth; verts[o+17] = packed;
        verts[o+18] = nx; verts[o+19] = ny; verts[o+20] = nz;
        // v3: 底部 (x2,y2,z=0)
        verts[o+21] = x2; verts[o+22] = y2; verts[o+23] = 0f; verts[o+24] = packed;
        verts[o+25] = nx; verts[o+26] = ny; verts[o+27] = nz;
        vCount += 28;

        // 索引：两个三角 v0-v1-v2, v0-v2-v3
        idxs[iCount++] = (short)vi;
        idxs[iCount++] = (short)(vi + 1);
        idxs[iCount++] = (short)(vi + 2);
        idxs[iCount++] = (short)vi;
        idxs[iCount++] = (short)(vi + 2);
        idxs[iCount++] = (short)(vi + 3);
        quadCount++;
    }

    /* ================= 着色器 ================= */

    public static class Mr3DShader extends Shader{
        public Mr3DShader(){
            super(MrShaders.fi("mr3d.vert"), MrShaders.fi("mr3d.frag"));
        }

        @Override
        public void apply(){
            setUniformMatrix4("u_projView", projView);
        }
    }
}
