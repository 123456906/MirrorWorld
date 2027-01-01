package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.Gl;
import arc.graphics.Mesh;
import arc.graphics.VertexAttribute;
import arc.graphics.g2d.Draw;
import arc.graphics.gl.Shader;
import arc.math.Mathf;
import arc.util.Log;
import arc.util.Tmp;
import mindustry.game.EventType.Trigger;
import mindustry.gen.Groups;
import mindustry.world.Block;
import mindustry.world.Tile;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

import static mindustry.Vars.*;

/**
 * 真3D引擎 v3（v2 从未上机验证即中断，本次全面审查后重写）。
 *
 * == 前两版的教训 ==
 * v1 崩溃根因（crash_1798784115557.txt）：
 *   arc.math.Mat 是 3x3（float[9]），v1 按列主序 4x4 写 val[12..15] 越界；
 *   且 setUniformMatrix4(String, Mat) 内部只拷 3x3 仿射，z 轴丢失。
 *   ⇒ 改用 float[16] 手工构造 + setUniformMatrix4(String, float[]) 直传。
 * v2 未经编译验证就中断，审查发现：
 *   a) mesh 声明了却从未 new —— 第一帧 NPE 被 catch 静默禁用，引擎白写；
 *   b) registerDraw() 无调用方，且 Draw.draw(layer, run) 是"一次性排队"不是持久
 *      钩子（SortedSpriteBatch.draw(Runnable) 仅入队一次），必须每帧重挂；
 *   c) v1 崩溃栈显示 Draw.draw 的 Runnable 在 ClientLoadEvent 期间被立即执行
 *      （batch 未开排序/正在 flush 时同步 run），因此 render 必须有"世界已就绪"
 *      守卫，且绝不能在 ClientLoad 里触发绘制；
 *   d) shader 文件路径：mod.root.child("shaders") 在本 jar 布局里不存在
 *      （shader 在 assets/shaders/），而 tree 注册键也是 "assets/shaders/..."，
 *      Shaders.getShaderFi("shaders/x") 的 internal fallback 在安卓端必挂。
 *      ⇒ MrShaders.fi 改为依次尝试 mod.root/assets/shaders 与 tree 的
 *        assets/shaders 键，并把 shader 同时打进 jar 根 shaders/ 兜底。
 *
 * == 渲染架构（顶面精灵不动，侧壁自绘）==
 *  1. 顶面精灵：完全原版渲染，一个像素不动（不碰主相机，输入拾取零错位）；
 *  2. 侧壁：本引擎自己的正交投影下绘制：
 *       screenY = worldY - z·k（k = tan(pitch)），越高越向下延伸，
 *       产生相机从南侧俯视的真实观感；深度 z/zRange 供深度测试排序；
 *  3. 画家算法：Tile 行优先遍历（y 从低到高），南排先画北排后画；
 *     同列内南面→东西面→北面的写入顺序保证自遮挡正确（深度测试兜底）；
 *  4. 挂接点（v3.1 修正，第一轮实机反馈"全是平面"的根因）：
 *     Trigger.draw 事件在 Renderer.draw() 第 330 行 fire，而地板/方块精灵是
 *     之后入队、第 438 行 Draw.flush() 时按 z 升序统一执行的——直接在事件里
 *     画 3D 会画在所有层之前，被地板和方块整个盖住（这正是实机看不到 3D 的原因）。
 *     ⇒ 正确做法：事件回调里调 Draw.draw(Layer.block + 0.005f, this::render)
 *       把渲染入队到方块精灵之后、光照/暗角(Layer.light/darkness)之前，
 *       flush 的 z 排序保证侧壁盖在方块顶面上。
 *
 * 顶点布局（7 floats）：x, y, z, rgba(打包), nx, ny, nz
 */
public final class Mr3DEngine {
    public static final String SETTING_3D = "mirrorworld-3d-engine";
    /** 俯仰角（度），10~20，默认 15 */
    public static final String SETTING_PITCH = "mirrorworld-3d-pitch";
    /** 镜面反射强度 0~1，默认 0.55 */
    public static final String SETTING_SPECULAR = "mirrorworld-3d-specular";

    private static final int MAX_QUADS = 16384;
    private static final int FLOATS_PER_VERT = 7;
    private static final int VERTS_PER_QUAD = 4;
    private static final int IDX_PER_QUAD = 6;
    private static final int MAX_FLOATS = MAX_QUADS * VERTS_PER_QUAD * FLOATS_PER_VERT;
    private static final int MAX_SHORTS = MAX_QUADS * IDX_PER_QUAD;
    /** z 归一化范围：深度测试用（最高侧壁 25 世界单位） */
    private static final float ZRANGE = 512f;

    private static Mesh mesh;
    private static Mr3DShader shader;
    private static boolean hooked, failed, shaderFailed;
    private static boolean enabled;
    private static float pitch = 15f;
    private static float specular = 0.55f;

    private static int vCount, iCount, quadCount;
    private static final float[] verts = new float[MAX_FLOATS];
    private static final short[] idxs = new short[MAX_SHORTS];
    /** 16 元素列主序投影矩阵（避开 arc Mat 3x3 的坑） */
    private static final float[] proj = new float[16];

    /** 俯仰的屏幕投影系数 k = tan(pitch)：每 1 世界单位高度向下偏移 k 单位 */
    private static float k;

    /** 光照方向（指向光源）：西北上方 */
    private static final float LX = -0.45f, LY = 0.35f, LZ = 0.82f;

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
        if(hooked || headless) return;

        enabled = Core.settings.getBool(SETTING_3D, false);
        pitch = Core.settings.getFloat(SETTING_PITCH, 15f);
        specular = Core.settings.getFloat(SETTING_SPECULAR, 0.55f);

        // 画质档位联动：灵动视效/光追档自动开启，简约/经典档自动关闭
        MrGraphicsEvents.listen((mode, profile, degraded) -> {
            if(mode == GraphicsQuality.Mode.vibrant || mode == GraphicsQuality.Mode.raytraced){
                setEnabled(true);
                if(profile.specular > 0) setSpecular(profile.specular);
            }else{
                setEnabled(false);
            }
        });

        hooked = true;
        Log.info("[MirrorWorld] 3D engine v3 ready, enabled=" + enabled + ", pitch=" + pitch);
    }

    /**
     * 渲染循环挂接：由主类在 WorldLoadEvent 后调用一次。
     *
     * v3.1 关键修正（实机反馈"全是平面"的根因）：
     * Trigger.draw 在 Renderer.draw() 开头 fire，此时地板/方块还没画。
     * 事件里直接画 3D = 画在最底层，随后被 floor/block 精灵整个盖住。
     * ⇒ 事件回调里改用 Draw.draw(Layer.block + 0.005f, ...) 把真正的渲染
     *   入队到方块精灵之后。Renderer.draw() 末尾统一 Draw.flush() 时，
     *   SortedSpriteBatch 按 z 升序执行队列：floor → 块精灵 → 我们的侧壁
     *   → light/darkness → bullet/effect。顺序正确，侧壁可见。
     */
    public static void registerDrawHook(){
        if(!hooked || headless || hooked_draw) return;
        hooked_draw = true;
        Events.run(Trigger.draw, Mr3DEngine::enqueueRender);
        Log.info("[MirrorWorld] 3D engine draw hook registered (queued at Layer.block+0.005)");
    }

    private static boolean hooked_draw;

    /** 每帧把渲染命令入队到方块层之后（Trigger.draw 回调，队列注册阶段）。 */
    private static void enqueueRender(){
        if(!enabled || failed || shaderFailed) return;
        if(!(state.isPlaying() || state.isEditor())) return;
        // 3D 侧壁要盖在方块顶面精灵之上、原版光照/暗角之前
        Draw.draw(mindustry.graphics.Layer.block + 0.005f, Mr3DEngine::renderScheduled);
    }

    /** 每帧入口（flush 时执行）：所有失败模式只降级自身，绝不向上抛。 */
    private static void renderScheduled(){
        if(!enabled || failed || shaderFailed) return;
        try{
            render();
        }catch(Throwable t){
            failed = true;
            Log.err("[MirrorWorld] 3D engine render failed, disabled: " + t);
        }
    }

    /* ================= 投影矩阵 ================= */

    /**
     * 构造侧壁投影矩阵（列主序 float[16]）：
     *   clip.x = (x - cx) / (w/2)
     *   clip.y = ((y - z·k) - cy) / (h/2)      ← 高度 z 拉着顶点向下移 z·k
     *   clip.z = z / ZRANGE - 0.5              ← 深度测试用（不改变 NDC 裁剪）
     * 相当于正交相机绕 X 轴俯仰 pitch 后看向 -Y 方向的地面。
     */
    private static void buildMatrix(){
        // arc 没有“单参正切”（Mathf.tan 是 sin(a/b)/cos(a/b)*c 的动画变体），
        // 自行换算：弧度 = 角度 * π/180
        float rad = pitch * Mathf.degreesToRadians;   // degreesToRadians = π/180
        k = Mathf.sin(rad) / Mathf.cos(rad);

        float w = Core.camera.width, h = Core.camera.height;
        float cx = Core.camera.position.x, cy = Core.camera.position.y;

        float sx = 2f / w;
        float sy = 2f / h;

        // 列主序：val[col*4 + row]
        proj[0]  = sx;   proj[4] = 0;    proj[8]  = 0;      proj[12] = -cx * sx;
        proj[1]  = 0;    proj[5] = sy;   proj[9]  = -k*sy;  proj[13] = -cy * sy;
        proj[2]  = 0;    proj[6] = 0;    proj[10] = 1f/ZRANGE; proj[14] = -0.5f;
        proj[3]  = 0;    proj[7] = 0;    proj[11] = 0;      proj[15] = 1;
    }

    /* ================= 帧渲染 ================= */

    private static void render(){
        if(Core.batch == null || Core.camera == null || renderer == null) return;

        buildMatrix();
        vCount = iCount = quadCount = 0;

        collectTiles();
        collectUnits();

        if(quadCount == 0) return;

        Draw.flush();       // 清空 2D batch，避免纹理/着色器状态交叉

        if(mesh == null){
            // v2 的雷：mesh 必须真正分配。isStatic=false（每帧更新），
            // 顶点/索引容量按上限一次性分配，indices 必须给容量否则 drawElements 无效。
            mesh = new Mesh(true, MAX_QUADS * VERTS_PER_QUAD, MAX_QUADS * IDX_PER_QUAD,
                VertexAttribute.position3, VertexAttribute.normal, VertexAttribute.color);
        }

        if(shader == null){
            try{
                shader = new Mr3DShader();
                if(!shader.isCompiled()){
                    shaderFailed = true;
                    Log.err("[MirrorWorld] 3D shader compile failed: " + shader.getLog());
                    return;
                }
            }catch(Throwable t){
                shaderFailed = true;
                Log.err("[MirrorWorld] 3D shader create failed: " + t);
                return;
            }
        }

        // 上传顶点/索引：用 set/update 走 arc 的 dirty 标记路径（buffer() 直写
        // 不触发重上传标记，在部分驱动上会画不出东西）
        mesh.setVertices(verts, 0, vCount);
        mesh.setIndices(idxs);

        shader.bind();
        shader.setUniformMatrix4("u_projView", proj);
        shader.setUniformf("u_lightdir", LX, LY, LZ);
        shader.setUniformf("u_viewdir", 0f, -Mathf.sin(Mathf.degreesToRadians * pitch), -Mathf.cos(Mathf.degreesToRadians * pitch));
        shader.setUniformf("u_skycolor", 0.55f, 0.62f, 0.75f);
        shader.setUniformf("u_specular", specular);
        shader.setUniformf("u_shininess", 24f);
        shader.setUniformf("u_fresnel", 0.35f);
        shader.setUniformf("u_ao", 1f);

        Gl.enable(Gl.depthTest);
        Gl.depthFunc(Gl.lequal);
        Gl.depthMask(true);

        mesh.render(shader, Gl.triangles, 0, iCount);

        Gl.disable(Gl.depthTest);
    }

    /* ================= 几何收集 ================= */

    private static void collectTiles(){
        Core.camera.bounds(Tmp.r1);
        float pad = 64f;
        int minx = Math.max(0, (int)((Tmp.r1.x - pad) / tilesize));
        int miny = Math.max(0, (int)((Tmp.r1.y - pad) / tilesize));
        int maxx = Math.min(world.width() - 1, (int)((Tmp.r1.x + Tmp.r1.width + pad) / tilesize));
        int maxy = Math.min(world.height() - 1, (int)((Tmp.r1.y + Tmp.r1.height + pad) / tilesize));

        for(int y = miny; y <= maxy; y++){
            for(int x = minx; x <= maxx; x++){
                Tile tile = world.tile(x, y);
                if(tile == null || tile.block() == null || tile.block().isAir()) continue;
                Block block = tile.block();

                float wx = tile.worldx(), wy = tile.worldy();
                float half = block.size * tilesize / 2f;

                // 墙体判定：直接 instanceof Wall（Block.subclass 指向最近子类，
                // 但层级判断不如直接类型检查稳），或退化为"实心小方块"
                boolean isWall = block instanceof mindustry.world.blocks.defense.Wall
                    || (block.size == 1 && block.solid && block.update);
                float depth = isWall ? 25f : 16f;     // 墙高50px 建筑32px（2x素材，单位=像素）

                // 顶面色：小地图色调
                int col = block.mapColor.rgba8888();
                float r = ((col >> 24) & 0xff) / 255f;
                float g = ((col >> 16) & 0xff) / 255f;
                float b = ((col >> 8) & 0xff) / 255f;

                // 四面侧壁，底 z=0 顶 z=depth；行优先遍历保证画家算法正确
                quad(wx - half, wy - half, wx + half, wy - half, depth, r*0.60f, g*0.60f, b*0.60f,  0, -1, 0); // 南（朝屏幕下）
                quad(wx + half, wy - half, wx + half, wy + half, depth, r*0.72f, g*0.72f, b*0.72f,  1,  0, 0); // 东
                quad(wx - half, wy - half, wx - half, wy + half, depth, r*0.72f, g*0.72f, b*0.72f, -1,  0, 0); // 西
                quad(wx - half, wy + half, wx + half, wy + half, depth, r*0.85f, g*0.85f, b*0.85f,  0,  1, 0); // 北
            }
        }
    }

    private static void collectUnits(){
        Core.camera.bounds(Tmp.r1).grow(32f);
        for(var unit : Groups.unit){
            if(unit.isFlying()) continue;
            if(!Tmp.r1.contains(unit.x, unit.y)) continue;

            var type = unit.type;
            if(type == null) continue;

            float half = type.hitSize / 2f;
            float depth = 5f;       // 本体厚 10px

            int col = type.outlineColor.rgba8888();
            float r = ((col >> 24) & 0xff) / 255f;
            float g = ((col >> 16) & 0xff) / 255f;
            float b = ((col >> 8) & 0xff) / 255f;

            quad(unit.x - half, unit.y - half, unit.x + half, unit.y - half, depth, r*0.70f, g*0.70f, b*0.70f, 0, -1, 0);
            quad(unit.x - half, unit.y - half, unit.x - half, unit.y + half, depth, r*0.80f, g*0.80f, b*0.80f, -1, 0, 0);
            quad(unit.x + half, unit.y - half, unit.x + half, unit.y + half, depth, r*0.80f, g*0.80f, b*0.80f, 1, 0, 0);
            quad(unit.x - half, unit.y + half, unit.x + half, unit.y + half, depth, r, g, b, 0, 1, 0);
        }
    }

    /** 写入一个垂直侧壁 quad：底边 (x1,y1)-(x2,y2)，沿 z 向上挤 depth。 */
    private static void quad(float x1, float y1, float x2, float y2,
                             float depth, float r, float g, float b,
                             float nx, float ny, float nz){
        if(quadCount >= MAX_QUADS) return;
        int vi = vCount / FLOATS_PER_VERT;
        if(vi + VERTS_PER_QUAD > 65535) return;

        float packed = arc.graphics.Color.toFloatBits(r, g, b, 1f);

        int o = vCount;
        verts[o]    = x1; verts[o+1]  = y1; verts[o+2]  = 0f;     verts[o+3]  = packed;
        verts[o+4]  = nx; verts[o+5]  = ny; verts[o+6]  = nz;
        verts[o+7]  = x1; verts[o+8]  = y1; verts[o+9]  = depth;  verts[o+10] = packed;
        verts[o+11] = nx; verts[o+12] = ny; verts[o+13] = nz;
        verts[o+14] = x2; verts[o+15] = y2; verts[o+16] = depth;  verts[o+17] = packed;
        verts[o+18] = nx; verts[o+19] = ny; verts[o+20] = nz;
        verts[o+21] = x2; verts[o+22] = y2; verts[o+23] = 0f;     verts[o+24] = packed;
        verts[o+25] = nx; verts[o+26] = ny; verts[o+27] = nz;
        vCount += 28;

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
            // uniform 在 render() 里手动设置；此处留空
        }
    }
}
