package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.world.*;
import mindustry.world.blocks.distribution.*;
import mindustry.world.blocks.environment.*;

import java.nio.*;

/** 위상 컨베이어와 위상 파이프: 빛의 다리와, 받침에서 떠오르는 네온 고리.
 *  원본은 두 받침의 고리에서 나온 두 줄이 비치는 띠를 끼고 이어지는 그림이다. 위에서 본 자리는 그대로 두고 빛으로만 만든다. 양옆의 빛막과 그 속을 달리는 빛의 문틀은 원본에 없는 것을 더했다.
 *  고리는 전력이 끊기면 받침에 내려앉아 꺼지고, 전력이 오면 이어진 다리가 없어도 켜져서 떠오른다. 사이에 건물이 있으면 다리는 그 위로 넘어간다. 높이는 원본에 없으므로 새로 정했다. */
public class Spans{
    static final int inst = 25, knots = 12; //하나당 float: i_a 4, i_b 4, 높이 12, i_d 4, 색
    static final float half = 2.50f, drop = 0.55f, crest = 0.16f, lift = 1.6f; //고리의 줄이 지나는 네모의 반지름, 고리의 꼭대기에서 다리의 난간과 고리의 줄까지의 깊이, 켜진 고리가 떠오르는 높이
    static final Color warm = Color.valueOf("ffd37f"), cool = Color.valueOf("88a4ff");
    /** 다리가 지나는 높이. a b: 이렇게 정했을 때 두 고리의 높이 */
    static class Path{ int link; float at = -1e9f, a, b; final float[] h = new float[knots]; }
    /** 받침의 상태. x: 0 꺼져서 내려앉음, 1 켜져서 떠오름. at: 마지막으로 잰 때 */
    static class Rise{ float at = -1e9f, x; }
    final Scene sc; final Cam3D cam; Shader shader; private final int span, ring, veil, stream, vao, spanN, veilN; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 10);
    private float[] a = new float[inst * 16], b = new float[inst * 16]; private long[] order = new long[16]; private int n, m; private final IntMap<Path> paths = new IntMap<>(); private final IntMap<Rise> rises = new IntMap<>(); private final float[] mean = new float[knots], need = new float[knots];
    int live; //이번 프레임에 살핀 받침의 수. 움직이므로 먼 곳에서도 프레임마다 새로 만든다

    public Spans(Scene sc, Cam3D cam, String vert, String frag){
        this.sc = sc; this.cam = cam; Twins.now.add(vert, frag, s -> shader = s); stream = Gl.genBuffer(); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
        FloatSeq v = new FloatSeq(); strip(v, 7, 24, false); strip(v, 0, 48, false); for(int p : new int[]{3, 4, 12, 13}) strip(v, p, 32, true); for(int k = 0; k < 11; k++) for(int j = 0; j < 3; j++) quad(v, 0f, -1f, k + j * 100f, 1f, 1f, k + j * 100f, 14);
        strip(v, 1, 48, false); strip(v, 2, 48, false); strip(v, 5, 1, false); strip(v, 6, 1, false); spanN = v.size / 4; span = still(v);
        v.clear(); for(int ax = 0; ax < 3; ax++) for(int k = -1; k <= 1; k += 2) for(int j : new int[]{0, 1, 2, 2, 3, 0}){ float u = j == 0 || j == 3 ? -1f : 1f, w = j < 2 ? -1f : 1f; if(k < 0) u = -u; float[] q = new float[3]; q[ax] = k; q[(ax + 1) % 3] = u; q[(ax + 2) % 3] = w; v.add(q[0], q[1], q[2], 20f); } ring = still(v);
        v.clear(); strip(v, 21, 48, true); veilN = v.size / 4; veil = still(v);
    }
    /** 길이를 따라 이어진 띠. up: 가로 대신 층이 0에서 1로 바뀐다 */
    private static void strip(FloatSeq v, int part, int n, boolean up){ for(int i = 0; i < n; i++){ float x = i / (float)n, y = (i + 1f) / n; if(up) quad(v, x, 0f, 0f, y, 0f, 1f, part); else quad(v, x, -1f, 0f, y, 1f, 0f, part); } }
    private static void quad(FloatSeq v, float u, float a, float w, float u2, float a2, float w2, int part){ boolean up = w != w2; float c = up ? a : a2; v.add(u, a, w, part); v.add(u2, a, w, part); v.add(u2, c, w2, part); v.add(u2, c, w2, part); v.add(u, c, w2, part); v.add(u, a, w, part); }
    private static int still(FloatSeq v){ FloatBuffer f = Buffers.newFloatBuffer(v.size); f.put(v.items, 0, v.size); Gpu.flip(f); int id = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, id); Gl.bufferData(Gl.arrayBuffer, v.size * 4, f, Gl.staticDraw); Gl.bindBuffer(Gl.arrayBuffer, 0); return id; }

    static boolean mine(Block b){ return b == Blocks.phaseConveyor || b == Blocks.phaseConduit; }
    public void clear(){ n = m = live = 0; if(paths.size > 4000) paths.clear(); if(rises.size > 8000) rises.clear(); }
    public boolean isEmpty(){ return n + m == 0; }
    private static Color hue(Block b){ return b == Blocks.phaseConduit ? cool : warm; }

    /** 받침에 들어오는 전력(0~1). 다리를 받는 쪽은 전력이 없어도 작동하므로, 켜진 다리가 닿아 있으면 그 다리를 따른다 */
    private static float power(ItemBridge.ItemBridgeBuild q){
        float p = q.power == null ? 1f : q.enabled ? Mathf.clamp(q.power.status) : 0f; if(q.power != null && q.enabled && !q.shouldConsumePower && q.power.graph.getLastPowerStored() > 0.01f) p = 1f; //쉬는 받침에 게임이 매기는 값에는 축전지에 모아 둔 전력이 빠져 있다
        for(int k = 0; k < q.incoming.size; k++) if(Vars.world.build(q.incoming.items[k]) instanceof ItemBridge.ItemBridgeBuild o && o.link == q.pos()) p = Math.max(p, o.warmup); return p;
    }
    private float rise(ItemBridge.ItemBridgeBuild q){
        Rise s = rises.get(q.pos()); if(s == null) rises.put(q.pos(), s = new Rise()); float d = Time.time - s.at; if(d == 0f) return s.x; boolean on = power(q) > 0.001f;
        s.x = d < 0f || d > 30f ? on ? 1f : 0f : Mathf.clamp(s.x + (on ? d / 48f : -d / 36f)); s.at = Time.time; return s.x; //한동안 안 보이던 것은 움직임 없이 지금 상태로
    }
    /** 고리가 떠오른 높이(형태 단위) */
    float up(ItemBridge.ItemBridgeBuild q){ float x = rise(q); return lift * x * x * x * (x * (x * 6f - 15f) + 10f); }
    /** 네온이 켜진 정도. 켜질 때 잠깐 떨린다 */
    float lit(ItemBridge.ItemBridgeBuild q){ float x = rise(q), g = Mathf.clamp(x * 1.8f - 0.2f); return x <= 0f ? 0f : g * (x < 1f ? 0.86f + 0.14f * Mathf.sin(x * 46f) : 1f); }
    /** 고리의 꼭대기(내려앉았을 때) */
    private float seat(Block b){ Relief r = sc.lib.byName.get(b.name); return r == null || r.ring == null ? 4.6f * sc.hs / 3f : r.ring.peak * sc.hs; }
    private float knob(ItemBridge.ItemBridgeBuild q){ return seat(q.block) + up(q) * sc.hs / 3f - drop; }

    /** 받침의 네온 줄과, 고리 밑의 빛막 */
    void station(ItemBridge.ItemBridgeBuild q){
        live++; float g = lit(q); if(g < 0.01f) return; float z = knob(q), dim = sc.see.thin(q.x, q.y); if(!cam.cam.frustum.containsSphere(q.x, q.y, z, 6f)) return;
        if((m + 1) * inst > b.length) b = java.util.Arrays.copyOf(b, b.length * 2); int i = m++ * inst; java.util.Arrays.fill(b, i, i + inst, 0f);
        b[i] = q.x; b[i + 1] = q.y; b[i + 2] = z + drop - crest; b[i + 3] = half; b[i + 4] = seat(q.block) - 0.95f * sc.hs / 3f; b[i + 5] = 0.66f; b[i + 6] = up(q) / lift; b[i + 7] = (q.pos() * 0.6180339f) % 1f; b[i + 24] = Tmp.c1.set(hue(q.block)).a(g * (0.45f + 0.55f * power(q)) * dim).toFloatBits();
    }

    private static boolean is(Cmd c, TextureRegion r){ return c.rect && r != null && c.tex == r.texture && Math.abs(Math.min(c.u, c.u2) - Math.min(r.u, r.u2)) < 1e-5f && Math.abs(Math.min(c.v, c.v2) - Math.min(r.v, r.v2)) < 1e-5f; }
    /** 게임이 다리로 그리는 그림이면 빛의 다리로 바꾸고 true를 준다 */
    boolean take(ItemBridge.ItemBridgeBuild q, Cmd c){
        ItemBridge d = (ItemBridge)q.block; if(is(c, d.endRegion) || is(c, d.arrowRegion)) return true; if(!is(c, d.bridgeRegion)) return false; if(!(Vars.world.build(q.link) instanceof ItemBridge.ItemBridgeBuild o)) return true;
        Color t = Tmp.c1.abgr8888(c.color); float l = Mathf.dst(q.x, q.y, o.x, o.y), alpha = t.a * sc.see.thin((q.x + o.x) / 2f, (q.y + o.y) / 2f), shade = t.r; if(l < 7f) return true;
        add(q.x, q.y, o.x, o.y, l, path(q, o, l).h, alpha, shade, (q.time / d.arrowTimeScl) % (d.arrowPeriod * Mathf.PI2), d.arrowPeriod, q.power == null ? 1f : q.warmup, (q.pos() * 0.6180339f) % 1f, d); return true;
    }
    /** 지을 자리를 미리 보여 주는 다리: 꺼진 받침 사이에 옅게 놓는다 */
    boolean plan(Cmd c){
        for(int k = 0; k < 2; k++){
            ItemBridge d = (ItemBridge)(k == 0 ? Blocks.phaseConveyor : Blocks.phaseConduit); if(is(c, d.arrowRegion)) return true; if(!is(c, d.bridgeRegion)) continue; float l = Math.abs(c.w) + 8f, z = seat(d) - drop, x = c.m00 * l / 2f, y = c.m10 * l / 2f;
            taut(mean, c.x - x, c.y - y, c.x + x, c.y + y, l, z, z); add(c.x - x, c.y - y, c.x + x, c.y + y, l, mean, Tmp.c1.abgr8888(c.color).a * 0.55f, 1f, (Time.time / d.arrowTimeScl) % (d.arrowPeriod * Mathf.PI2), d.arrowPeriod, 0.8f, 0f, d); return true;
        }
        return false;
    }
    private void add(float x, float y, float x2, float y2, float l, float[] h, float alpha, float shade, float phase, float period, float warm, float seed, Block d){
        float mx = (x + x2) / 2f, my = (y + y2) / 2f, peak = 0f; for(float v : h) peak = Math.max(peak, v); if(!cam.cam.frustum.containsSphere(mx, my, peak / 2f, l / 2f + 8f + peak / 2f)) return;
        if((n + 1) * inst > a.length) a = java.util.Arrays.copyOf(a, a.length * 2); if(n >= order.length) order = java.util.Arrays.copyOf(order, order.length * 2); int i = n * inst;
        a[i] = x; a[i + 1] = y; a[i + 2] = h[0]; a[i + 3] = l; a[i + 4] = (x2 - x) / l; a[i + 5] = (y2 - y) / l; a[i + 6] = 0f; a[i + 7] = seed; System.arraycopy(h, 0, a, i + 8, knots);
        a[i + 20] = phase; a[i + 21] = period; a[i + 22] = warm; a[i + 23] = shade; a[i + 24] = Tmp.c2.set(hue(d)).a(alpha).toFloatBits(); order[n++] = (long)Float.floatToIntBits(Mathf.dst2(mx, my, cam.eye.x, cam.eye.y)) << 32 | i;
    }

    /** 자주 바뀌지 않으므로 반 초마다, 고리가 움직일 때는 그때마다 다시 잰다 */
    private Path path(ItemBridge.ItemBridgeBuild q, ItemBridge.ItemBridgeBuild o, float l){
        Path p = paths.get(q.pos()); if(p == null) paths.put(q.pos(), p = new Path()); float z0 = knob(q), z1 = knob(o); if(p.link == o.pos() && Math.abs(Time.globalTime - p.at) < 30f && Math.abs(p.a - z0) + Math.abs(p.b - z1) < 0.01f) return p;
        p.link = o.pos(); p.at = Time.globalTime + (q.id & 7); p.a = z0; p.b = z1; taut(p.h, q.x, q.y, o.x, o.y, l, z0, z1); return p;
    }
    /** 두 고리를 잇되 사이의 건물과 벽보다 높게, 끈을 팽팽히 걸친 모양으로 정한다 */
    private void taut(float[] h, float x0, float y0, float x1, float y1, float l, float z0, float z1){
        float ex = (x1 - x0) / l, ey = (y1 - y0) / l; for(int k = 0; k < knots; k++) need[k] = Mathf.lerp(z0, z1, k / (knots - 1f)); float step = (l - 5f) / (knots - 1f);
        for(float s = 5f; s <= l - 5f; s += 2f) for(int j = -1; j < 2; j++){
            float x = x0 + ex * s - ey * 2.6f * j, y = y0 + ey * s + ex * 2.6f * j, top = tall(x, y), at = (s - 2.5f) / step; if(top < Mathf.lerp(z0, z1, s / l) - 0.9f) continue;
            for(int k = Math.max((int)at, 1); k <= Math.min((int)at + 1, knots - 2); k++) need[k] = Math.max(need[k], top + 1.7f);
        }
        for(int k = 0; k < knots; k++){ float v = need[k]; for(int i = 0; i < k; i++) for(int j = k + 1; j < knots; j++) v = Math.max(v, Mathf.lerp(need[i], need[j], (k - i) / (float)(j - i))); h[k] = v; }
        for(int t = 0; t < 3; t++) for(int k = 1; k < knots - 1; k++){ float v = (h[k - 1] + 4f * h[k] + h[k + 1]) / 6f; if(v < need[k]) h[k] += (need[k] - v) * 1.2f; } //부드럽게 굽히면서 내려앉은 만큼 되올린다
    }
    private float tall(float x, float y){ Tile t = Vars.world.tileWorld(x, y); if(t == null) return 0f; if(t.build != null) return sc.tops.get(t.build.block.id, 4f * sc.hs); return t.block() instanceof StaticWall ? sc.cliffy ? Cliffs.height(x, y) * sc.hs * sc.wallH / Scene.tall : sc.pickHeight(x, y) : 0f; }

    void upload(){
        if(n + m == 0) return; java.util.Arrays.sort(order, 0, n); if(buf.capacity() < (n + m) * inst) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo((n + m) * inst)); Gpu.clear(buf); for(int k = n - 1; k >= 0; k--) buf.put(a, (int)order[k], inst); buf.put(b, 0, m * inst); Gpu.flip(buf);
        Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, (n + m) * inst * 4, buf, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }
    /** w h: 지금 그리는 화면의 크기. glow: 번짐 화면에 빛만 더한다 */
    void draw(int w, int h, boolean glow){
        if(n + m == 0) return; Shader s = shader; s.bind(); sc.common(s); s.setUniformi("u_zbuf", 7); s.setUniformi("u_noise", 12); Gl.activeTexture(Gl.texture0 + 12); Gl.bindTexture(Puffs.tex3d, sc.puffs.noise); Gl.activeTexture(Gl.texture0);
        s.setUniformf("u_lens", cam.cam.near, cam.cam.far, 1f / w, 1f / h); s.setUniformf("u_front", cam.dir.x, cam.dir.y, cam.dir.z); s.setUniformf("u_glow", glow ? 1f : 0f); s.setUniformf("u_pix", 2f * 0.41421f / Scene.lines()); s.setUniformf("u_dark", sc.airVeil); s.setUniformf("u_clock", (Time.time / 60f) % 4096f);
        Gl.depthMask(false); Gl.disable(Gl.depthTest); Gl.disable(Gl.cullFace); Puffs.over.apply(); Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        if(n > 0) batch(s, span, spanN, 0, n); if(m > 0){ batch(s, veil, veilN, n, m); Gl.enable(Gl.cullFace); Gl.cullFace(Gl.front); batch(s, ring, 36, n, m); Gl.cullFace(Gl.back); Gl.disable(Gl.cullFace); }
        Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Gl.enable(Gl.depthTest); Blending.normal.apply();
    }
    private static final String[] names = {"i_a", "i_b", "i_h0", "i_h1", "i_h2", "i_d", "i_col"};
    private void batch(Shader s, int mesh, int verts, int from, int count){
        int p = s.getAttributeLocation("a_v"); Gl.bindBuffer(Gl.arrayBuffer, mesh); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 4, Gl.floatV, false, 16, 0); Gl.bindBuffer(Gl.arrayBuffer, stream); int base = from * inst * 4;
        for(int k = 0; k < 7; k++){ int l = s.getAttributeLocation(names[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); if(k == 6) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, base + 96); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, base + k * 16); }
        Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, verts, count);
    }
}
