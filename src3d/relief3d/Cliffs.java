package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.TextureRegion;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import java.nio.*;

import static mindustry.Vars.*;

/** 지형 벽을 칸 구분 없이 이어진 바위 절벽으로 만든다. 벽이 있는 자리를 부드럽게 번지게 한 뒤 그 윤곽을 따라 절벽을 세운다. */
public class Cliffs{
    static final int stride = 8, chunk = Scene.chunk; static final float iso = 0.62f; //윗면의 윤곽. 밑동(0.5)보다 안쪽이라 절벽이 뒤로 물러나며 올라간다
    private int per = 4, rows = 9; private float cell = 2f; //한 칸을 나누는 수, 절벽면의 가로 줄 수
    /** 16칸 네모의 절벽. buffer: 원래 모양, rough: 화면 한 점보다 잔 굴곡을 뺀 먼 곳용 */
    private static class Piece{ float x, y, off; int buffer, count, rough, few; boolean dirty = true, stale = true, far; }
    static long spent; static int made; //점검용: 절벽을 만드는 데 든 시간과 개수
    private Piece[] pieces = {}; private int cw, ch; private final int vao; private final Seq<Piece> seen = new Seq<>();
    Shader shader; final Shader depth;

    public Cliffs(String vert, String frag, String depthFrag){
        Twins.now.add(vert, frag, s -> shader = s); depth = Gpu.shader(vert, depthFrag); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }

    /** 자연 벽만 잇는다. 금속 벽, 나무, 덤불, 결정은 원래 모양을 지킨다. */
    public static boolean natural(Block b){
        if(!(b instanceof StaticWall) || b instanceof StaticTree) return false; String n = b.name;
        return !(n.contains("metal") || n.contains("shrub") || n.contains("diamond") || n.contains("graphitic") || n.contains("pine") || n.startsWith("colored-"));
    }
    static int kindOf(Block b){ String n = b.name; return n.contains("ice") ? 3 : n.contains("snow") ? 2 : n.contains("salt") ? 5 : n.contains("spore") || n.contains("arkyic") ? 4 : n.contains("sand") || n.contains("dune") || n.contains("dirt") || n.contains("regolith") ? 1 : 0; }

    static boolean joined = true; //자연 벽을 절벽으로 잇는지. 끄면 벽은 원래 모양이고 여기서는 박힌 광석만 만든다
    void join(boolean on, float rel){ if(joined != on || Math.abs(rel - this.rel) > 0.001f){ joined = on; this.rel = rel; if(cw > 0) reset(); } } //rel: 윗면 굴곡의 몫. 원래 모양 벽의 높이가 바뀐다
    private float rel; Scene sc;
    public void reset(){ for(Piece p : pieces) if(p != null){ if(p.buffer != 0) Gl.deleteBuffer(p.buffer); if(p.rough != 0) Gl.deleteBuffer(p.rough); } cw = world.width() / chunk + 1; ch = world.height() / chunk + 1; pieces = new Piece[cw * ch]; scan(); }
    public void dirty(int tx, int ty){
        if(rock.length != world.width() * world.height()) return; boolean n = joined && natural(world.rawTile(tx, ty).block()); if(rock[tx + ty * world.width()] == n && !(world.rawTile(tx, ty).block() instanceof StaticWall)) return; rock[tx + ty * world.width()] = n; summed = false;
        for(int dx = -4; dx <= 4; dx += 4) for(int dy = -4; dy <= 4; dy += 4){ int x = Math.floorDiv(tx + dx, chunk), y = Math.floorDiv(ty + dy, chunk); if(x >= 0 && y >= 0 && x < cw && y < ch && pieces[y * cw + x] != null) pieces[y * cw + x].dirty = pieces[y * cw + x].stale = true; }
    }

    // ---- 모양

    private static float hash(int x, int y){ int h = x * 374761393 + y * 668265263; h = (h ^ h >>> 13) * 1274126177; return ((h ^ h >>> 16) & 0xffff) / 65535f; }
    private static float noise(float x, float y){ int i = Mathf.floor(x), j = Mathf.floor(y); float f = x - i, g = y - j; f = f * f * (3 - 2 * f); g = g * g * (3 - 2 * g); return Mathf.lerp(Mathf.lerp(hash(i, j), hash(i + 1, j), f), Mathf.lerp(hash(i, j + 1), hash(i + 1, j + 1), f), g); }
    private static float erf(float x){ float t = 1f / (1f + 0.47047f * Math.abs(x)), y = 1f - t * (0.3480242f + t * (-0.0958798f + t * 0.7478556f)) * (float)Math.exp(-x * x); return x < 0 ? -y : y; }
    private static boolean solid(int x, int y){ if(x < 0 || y < 0 || x >= world.width() || y >= world.height()){ x = Mathf.clamp(x, 0, world.width() - 1); y = Mathf.clamp(y, 0, world.height() - 1); } return rock[x + y * world.width()]; }
    private static boolean[] rock = {}; private static int[] sum = {}; private static boolean summed; //sum: 왼쪽 아래부터 이 칸까지의 벽 칸 수
    /** 이 칸을 가운데로 한 네모(한 변 2r + 1칸) 안의 벽 칸 수. 맵 밖은 가장자리 칸이 이어진 것으로 본다. 밖에 걸치면 -1(하나씩 세어야 한다) */
    private static int count(int cx, int cy, int r){
        int w = world.width() + 1, x0 = cx - r, y0 = cy - r, x1 = cx + r + 1, y1 = cy + r + 1; if(x0 < 0 || y0 < 0 || x1 >= w || y1 > world.height()) return -1;
        if(!summed){ summed = true; int h = world.height() + 1; if(sum.length != w * h) sum = new int[w * h]; for(int y = 1; y < h; y++) for(int x = 1, n = 0; x < w; x++){ if(rock[x - 1 + (y - 1) * (w - 1)]) n++; sum[x + y * w] = sum[x + (y - 1) * w] + n; } }
        return sum[x1 + y1 * w] - sum[x0 + y1 * w] - sum[x1 + y0 * w] + sum[x0 + y0 * w];
    }
    private static void scan(){ summed = false; int w = world.width(), h = world.height(); rock = new boolean[w * h]; ObjectMap<Block, Boolean> known = new ObjectMap<>(); for(int i = 0; i < rock.length; i++) rock[i] = known.get(world.tiles.geti(i).block(), () -> false) || check(known, world.tiles.geti(i).block()); }
    private static boolean check(ObjectMap<Block, Boolean> known, Block b){ boolean n = joined && natural(b); known.put(b, n); return n; }
    private static final float[] ex = new float[10], ey = new float[10];
    /** 벽이 덮은 정도(0..1). s: 번지는 폭(칸) */
    private static float cover(float tx, float ty, float s, int r){
        int cx = Mathf.round(tx), cy = Mathf.round(ty), all = count(cx, cy, r); if(all == 0) return 0f; if(all == (r * 2 + 1) * (r * 2 + 1)) return 1f; //둘레가 모두 비었거나 모두 벽이면 셀 것이 없다
        float m = 0f, k = 1f / (s * 1.41421f); float[] ex = Cliffs.ex, ey = Cliffs.ey;
        for(int i = 0; i < r * 2 + 2; i++){ ex[i] = erf((cx - r - 0.5f + i - tx) * k); ey[i] = erf((cy - r - 0.5f + i - ty) * k); }
        for(int i = 0; i <= r * 2; i++){ ex[i] = ex[i + 1] - ex[i]; ey[i] = (ey[i + 1] - ey[i]) * 0.25f; }
        for(int j = 0; j <= r * 2; j++){
            float row = 0f; if(all < 0){ for(int i = 0; i <= r * 2; i++) if(solid(cx - r + i, cy - r + j)) row += ex[i]; }else for(int i = 0, o = (cy - r + j) * world.width() + cx - r; i <= r * 2; i++) if(rock[o + i]) row += ex[i];
            m += row * ey[j];
        }
        return m;
    }
    /** 절벽의 윤곽. 모서리는 둥글리되, 빈 칸을 파고들거나 벽 칸이 통째로 사라지지 않게 칸 안쪽 값을 묶는다 */
    private static float mask(float x, float y){
        return edge(cover(x / 8f, y / 8f, 0.42f, 2), x, y);
    }
    private static float edge(float m, float x, float y){
        if(m <= 0.001f) return 0f; m += (noise(x * 0.17f, y * 0.17f) - 0.5f) * 0.16f + (noise(x * 0.42f + 9f, y * 0.42f) - 0.5f) * 0.07f;
        float tx = x / 8f, ty = y / 8f; int cx = Mathf.round(tx), cy = Mathf.round(ty); float e = 0.5f - Math.max(Math.abs(tx - cx), Math.abs(ty - cy)); return solid(cx, cy) ? Math.max(m, e * 1.6f) : Math.min(m, 0.62f - e * 1.28f);
    }
    /** 윗면 높이. 안쪽으로 갈수록 턱을 지으며 높아지고, 빈 칸 가까이는 낮게 두어 좁은 길의 건물을 가리지 않는다 */
    private static float top(float x, float y){
        return rise(cover(x / 8f, y / 8f, 1.5f, 4), cover(x / 8f, y / 8f, 0.7f, 2), x, y);
    }
    private static float rise(float wide, float tight, float x, float y){
        float d = Mathf.clamp((wide - 0.50f) / 0.46f) * Mathf.clamp((tight - 0.55f) / 0.40f), n = noise(x * 0.07f, y * 0.07f), k = Mathf.clamp(d + (n - 0.5f) * 0.35f * Mathf.clamp(d * 4f)) * 3f; int f = (int)k; float g = k - f; g = Mathf.clamp(g / 0.42f); g = g * g * (3 - 2 * g);
return 12.0f + (f + g) * 3.1f + (noise(x * 0.14f + 3f, y * 0.14f) - 0.5f) * 3.4f + (0.5f - Math.abs(noise(x * 0.24f + 7f, y * 0.24f) - 0.5f) * 2f) * 1.6f + (noise(x * 0.5f, y * 0.5f + 5f) - 0.5f) * 0.9f; //높이 배율 3배 기준
    }

    /** 이 자리에 그려진 절벽의 윗면 높이(높이 배율 3배 기준). 절벽이 뒤로 물러나 비어 있는 자리면 0 */
    static float height(float x, float y){ return rock.length == world.width() * world.height() && mask(x, y) >= iso ? top(x, y) : 0f; }

    private float[] across = {}; private final float[][] veils = {{}, {}, {}};
    /** 격자점마다의 cover(s, r). 가로와 세로로 나눠 더하므로 점마다 따로 구하는 것보다 훨씬 가볍다. */
    private float[] blur(int slot, float s, int r){
        int w = nx + 3, h = ny + 3, ty0 = Mathf.round((oy - cell) / 8f) - r, rowsN = Mathf.round((oy + (ny + 1) * cell) / 8f) + r - ty0 + 1, span = r * 2 + 1; if(across.length < w * rowsN) across = new float[w * rowsN]; float[] v = veils[slot]; if(v.length < w * h) v = veils[slot] = new float[w * h]; float k = 1f / (s * 1.41421f);
        for(int i = 0; i < w; i++){
            float tx = (ox + (i - 1) * cell) / 8f; int c = Mathf.round(tx); for(int q = 0; q <= span; q++) ex[q] = erf((c - r - 0.5f + q - tx) * k); for(int q = 0; q < span; q++) ex[q] = ex[q + 1] - ex[q];
            for(int j = 0; j < rowsN; j++){ float m = 0f; for(int q = 0; q < span; q++) if(solid(c - r + q, ty0 + j)) m += ex[q]; across[i + j * w] = m; }
        }
        for(int j = 0; j < h; j++){
            float ty = (oy + (j - 1) * cell) / 8f; int c = Mathf.round(ty), from = c - r - ty0; for(int q = 0; q <= span; q++) ey[q] = erf((c - r - 0.5f + q - ty) * k); for(int q = 0; q < span; q++) ey[q] = (ey[q + 1] - ey[q]) * 0.25f;
            for(int i = 0; i < w; i++){ float m = 0f; for(int q = 0; q < span; q++) m += across[i + (from + q) * w] * ey[q]; v[i + j * w] = m; }
        }
        return v;
    }
    private final FloatSeq out = new FloatSeq(); private float[] M, Z, hue = {}, sort = {}, tilt = {}; private boolean[] tilted = {}; private int nx, ny; //M Z: 격자점마다 벽이 덮은 정도와 높이, hue sort tilt: 격자점의 색과 종류, 가장자리에서의 방향(한 번만 구한다)
    private float ox, oy;
    private float m(int i, int j){ return M[(j + 1) * (nx + 3) + i + 1]; }
    private float z(int i, int j){ return Z[(j + 1) * (nx + 3) + i + 1]; }
    private float color, kind; private final Color tmp = new Color();
    /** 가까운 벽 칸들의 색을 섞는다 */
    private void paint(float x, float y){
        float jx = x + (noise(x * 0.3f, y * 0.3f) - 0.5f) * 5f, jy = y + (noise(x * 0.3f + 4f, y * 0.3f) - 0.5f) * 5f, r = 0, g = 0, b = 0, s = 0, best = 0; int cx = Mathf.round(jx / 8f), cy = Mathf.round(jy / 8f);
        for(int j = -1; j <= 1; j++) for(int i = -1; i <= 1; i++){ int tx = cx + i, ty = cy + j; if(tx < 0 || ty < 0 || tx >= world.width() || ty >= world.height()) continue; Block w = world.rawTile(tx, ty).block(); if(!solid(tx, ty)) continue; float d = Mathf.dst2(jx, jy, tx * 8f, ty * 8f), q = 1f / (d * d * 0.02f + 4f); Color c = w.mapColor; r += c.r * q; g += c.g * q; b += c.b * q; s += q; if(q > best){ best = q; kind = kindOf(w); } }
        color = s == 0 ? Color.gray.toFloatBits() : tmp.set(r / s, g / s, b / s, 1f).toFloatBits();
    }
    private static float pack(float x, float y, float z){ return Float.intBitsToFloat(((int)(x * 127f) & 0xff) | ((int)(y * 127f) & 0xff) << 8 | ((int)(z * 127f) & 0xff) << 16); }
    private final float[] g2 = new float[2];
    private void grad(float x, float y){ float e = 0.9f; g2[0] = (mask(x + e, y) - mask(x - e, y)); g2[1] = (mask(x, y + e) - mask(x, y - e)); float l = Math.max(Mathf.len(g2[0], g2[1]), 1e-5f); g2[0] /= -l; g2[1] /= -l; }
    /** 윗면 가장자리의 방향 */
    private static float crown(float x, float y){ float e = 1.1f, a = (top(x - e, y) - top(x + e, y)) / (2 * e), b = (top(x, y - e) - top(x, y + e)) / (2 * e), l = 1f / Mathf.sqrt(a * a + b * b + 1f); return pack(a * l, b * l, l); }

    private void build(Piece p, int cx, int cy, boolean far){
        long t = Time.nanos(); if(far) p.stale = false; else p.dirty = false; per = far ? 2 : 4; cell = 8f / per; rows = far ? 3 : 9; int x0 = cx * chunk, y0 = cy * chunk, x1 = Math.min(x0 + chunk, world.width()), y1 = Math.min(y0 + chunk, world.height()); boolean any = false;
        for(int y = Math.max(y0 - 1, 0); y < Math.min(y1 + 1, world.height()) && !any; y++) for(int x = Math.max(x0 - 1, 0); x < Math.min(x1 + 1, world.width()); x++) if(solid(x, y) || gems(x, y)){ any = true; break; }
        out.clear(); if(any){
            nx = (x1 - x0) * per; ny = (y1 - y0) * per; ox = x0 * 8f - 4f; oy = y0 * 8f - 4f; M = new float[(nx + 3) * (ny + 3)]; Z = new float[M.length]; if(hue.length < M.length){ hue = new float[M.length]; sort = new float[M.length]; tilt = new float[M.length]; tilted = new boolean[M.length]; } java.util.Arrays.fill(sort, -1f); java.util.Arrays.fill(tilted, false);
            float[] A = blur(0, 0.42f, 2), B = blur(1, 1.5f, 4), C = blur(2, 0.7f, 2);
            for(int j = -1; j <= ny + 1; j++) for(int i = -1; i <= nx + 1; i++){ float x = ox + i * cell, y = oy + j * cell; int k = (j + 1) * (nx + 3) + i + 1; float m = edge(A[k], x, y); M[k] = m; Z[k] = m > iso - 0.3f ? rise(B[k], C[k], x, y) : 0f; }
            //한 장으로 크게 그리는 칸의 변은 이웃 칸에서도 곧은 선이어야 틈이 생기지 않는다
            for(int ty = -1; ty <= y1 - y0; ty++) for(int tx = -1; tx <= x1 - x0; tx++) if(whole(x0 + tx, y0 + ty)){ int i = tx * per, j = ty * per; straight(i, j, 1, 0); straight(i, j + per, 1, 0); straight(i, j, 0, 1); straight(i + per, j, 0, 1); }
            for(int ty = 0; ty < y1 - y0; ty++) for(int tx = 0; tx < x1 - x0; tx++){
                boolean full = whole(x0 + tx, y0 + ty);
                if(full){ quad(tx * per, ty * per, per); continue; }
                for(int j = 0; j < per; j++) for(int i = 0; i < per; i++) square(tx * per + i, ty * per + j);
            }
            rows = 9; for(int y = y0; y < y1; y++) for(int x = x0; x < x1; x++) if(gems(x, y)) stud(world.rawTile(x, y));
        }
        int n = out.size / stride, id = far ? p.rough : p.buffer; if(far) p.few = n; else p.count = n; spent += Time.nanos() - t; made++; if(n == 0) return; if(id == 0){ id = Gl.genBuffer(); if(far) p.rough = id; else p.buffer = id; }
        FloatBuffer b = Buffers.newFloatBuffer(out.size); b.put(out.items, 0, out.size); Gpu.flip(b); Gl.bindBuffer(Gl.arrayBuffer, id); Gl.bufferData(Gl.arrayBuffer, out.size * 4, b, Gl.staticDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }
    /** 완전히 어둠에 묻힌 벽 속 칸 */
    private static boolean whole(int x, int y){ if(x < 1 || y < 1 || x >= world.width() - 1 || y >= world.height() - 1 || world.getDarkness(x, y) <= 3.4f) return false; for(int i = -1; i <= 1; i++) for(int j = -1; j <= 1; j++) if(!solid(x + i, y + j)) return false; return true; }
    private void straight(int i, int j, int dx, int dy){
        int i1 = i + dx * per, j1 = j + dy * per; if(i < -1 || j < -1 || i1 > nx + 1 || j1 > ny + 1) return; float a = z(i, j), b = z(i1, j1);
        for(int k = 1; k < per; k++) Z[(j + dy * k + 1) * (nx + 3) + i + dx * k + 1] = Mathf.lerp(a, b, k / (float)per);
    }
    private void quad(int i, int j, int s){ node(i, j); node(i + s, j); node(i + s, j + s); node(i, j); node(i + s, j + s); node(i, j + s); }
    private float zz(int i, int j, float d){ float v = z(i, j); return v == 0f ? d : v; }
    private void node(int i, int j){
        float v = z(i, j), x = ox + i * cell, y = oy + j * cell, a = (zz(i - 1, j, v) - zz(i + 1, j, v)) / (2 * cell), b = (zz(i, j - 1, v) - zz(i, j + 1, v)) / (2 * cell), l = 1f / Mathf.sqrt(a * a + b * b + 1f); int k = (j + 1) * (nx + 3) + i + 1;
        if(sort[k] < 0f){ paint(x, y); hue[k] = color; sort[k] = kind; } out.add(x, y, v, pack(a * l, b * l, l)); out.add(hue[k], sort[k], 0f, 0f);
    }

    private final float[] px = new float[8], py = new float[8], pz = new float[8]; private final float[] pn = new float[8], pc = new float[8], pk = new float[8]; private final boolean[] cut = new boolean[8];
    private void square(int i, int j){
        int[][] c = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}}; int n = 0, in = 0; for(int[] q : c) if(m(q[0], q[1]) >= iso) in++; if(in == 0) return; if(in == 4){ quad(i, j, 1); return; }
        for(int k = 0; k < 4; k++){
            int[] a = c[k], b = c[(k + 1) % 4]; float ma = m(a[0], a[1]), mb = m(b[0], b[1]), ax = ox + a[0] * cell, ay = oy + a[1] * cell, bx = ox + b[0] * cell, by = oy + b[1] * cell;
            if(ma >= iso){ int o = (a[1] + 1) * (nx + 3) + a[0] + 1; if(!tilted[o]){ tilted[o] = true; tilt[o] = crown(ax, ay); if(sort[o] < 0f){ paint(ax, ay); hue[o] = color; sort[o] = kind; } } px[n] = ax; py[n] = ay; pz[n] = z(a[0], a[1]); pn[n] = tilt[o]; pc[n] = hue[o]; pk[n] = sort[o]; cut[n++] = false; }
            if(ma >= iso != mb >= iso){ float t = (iso - ma) / (mb - ma); px[n] = ax + (bx - ax) * t; py[n] = ay + (by - ay) * t; pz[n] = top(px[n], py[n]) - 0.25f; pn[n] = crown(px[n], py[n]); paint(px[n], py[n]); pc[n] = color; pk[n] = kind; cut[n++] = true; }
        }
        for(int k = 1; k < n - 1; k++) for(int e = 0; e < 3; e++){ int q = e == 0 ? 0 : k + e - 1; out.add(px[q], py[q], pz[q], pn[q]); out.add(pc[q], pk[q], 0f, 0f); }
        for(int k = 0; k < n; k++){ int q = (k + 1) % n; if(cut[k] && cut[q] && !(n == 6 && false)) face(px[k], py[k], pz[k], px[q], py[q], pz[q]); }
    }
    /** 윤곽선 한 토막에서 바닥까지 내려오는 절벽면. 중간에 턱과 굴곡을 준다 */
    private void face(float ax, float ay, float az, float bx, float by, float bz){
        float[][] a = column(ax, ay, az), b = column(bx, by, bz); int[] at = strip;
        for(int r = 0; r < rows; r++) for(int q : at){ float[] v = (q & 1) == 0 ? a[r + (q >> 1)] : b[r + (q >> 1)]; out.add(v[0], v[1], v[2], v[3]); out.add(v[4], v[5], 1f, 0f); }
    }
    private static final int[] strip = {0, 2, 1, 1, 2, 3};
    /** 위에서 아래로 내려오는 한 줄. 가파른 면과 좁은 턱이 번갈아 나온다. 점마다 자리, 방향, 색, 종류 */
    private float[][] column(float x, float y, float z){
        grad(x, y); float gx = g2[0], gy = g2[1], shift = (noise(x * 0.09f, y * 0.09f + 3f) - 0.5f) * 0.9f; float[][] c = new float[rows + 1][6]; float[] o = new float[rows + 1];
        for(int r = 0; r <= rows; r++){
            float t = r / (float)rows, k = t * 3f + shift * Mathf.sin(t * 3.14f), f = Mathf.floor(k), g = Mathf.clamp((k - f - 0.66f) / 0.34f), stair = (f + g * g * (3 - 2 * g)) / 3f, n = noise(x * 0.30f + r * 4.3f, y * 0.30f), n2 = noise(x * 0.75f, y * 0.75f + r * 2.3f), in = Mathf.sin(t * 3.0f);
            o[r] = stair * 1.7f + t * t * 0.55f + (n - 0.5f) * 1.5f * in + (n2 - 0.5f) * 0.5f * in; c[r][0] = x + gx * o[r]; c[r][1] = y + gy * o[r]; c[r][2] = Mathf.lerp(z, -0.15f, t);
        }
        for(int r = 0; r <= rows; r++){ int u = Math.max(r - 1, 0), d = Math.min(r + 1, rows); float v = r == 0 ? 0.7f : Mathf.clamp((o[d] - o[u]) / Math.max(c[u][2] - c[d][2], 0.1f), -0.5f, 1.2f), l = 1f / Math.max(Mathf.sqrt(gx * gx + gy * gy + v * v), 1e-5f); paint(c[r][0], c[r][1]); c[r][3] = pack(gx * l, gy * l, v * l); c[r][4] = color; c[r][5] = kind; }
        return c;
    }

    // ---- 벽 속 광석

    private static boolean gems(int x, int y){ Tile t = world.rawTile(x, y); return t.overlay().wallOre && t.block() instanceof StaticWall && !(t.block() instanceof StaticTree) && !whole(x, y); }
    /** 칸에 놓인 광석 그림의 알갱이를 윗면의 제자리와, 트인 쪽의 옆면에 하나씩 박는다 */
    private void stud(Tile t){
        TextureRegion[] looks = t.overlay().variantRegions; if(looks == null || looks.length == 0) return; boolean cliff = solid(t.x, t.y); float x = t.worldx(), y = t.worldy(); if(!cliff && !sc.crest(t)) return;
        ore = Ores.kind(t.overlay().itemDrop);
        for(Ores.Gem g : Ores.of(looks[Mathf.randomSeed(t.pos(), 0, Math.max(0, looks.length - 1))], ore)){
            float px = x + g.x, py = y + g.y, nx = 0f, ny = 0f, nz = 1f, z = 0f;
            if(cliff){ if(mask(px, py) >= iso){ grad(px, py); for(int i = 0; i < 12 && mask(px + g2[0] * 0.8f, py + g2[1] * 0.8f) < iso; i++){ px -= g2[0] * 0.2f; py -= g2[1] * 0.2f; } z = top(px, py) + 0.35f; int n = Float.floatToRawIntBits(crown(px, py)); nx = (byte)n / 127f * 0.6f; ny = (byte)(n >> 8) / 127f * 0.6f; nz = (byte)(n >> 16) / 127f; }else z = Float.NaN; }else z = sc.crest(px, py); //가장자리에 걸친 것은 안쪽으로 조금 물린다
            if(!Float.isNaN(z)) set(g, px, py, z, 1f, 0f, -nx / nz, 0f, 1f, -ny / nz, nx, ny, nz);
            for(int d = 0; d < 4; d++){
                int dx = Geometry.d4x(d), dy = Geometry.d4y(d); Tile o = world.tile(t.x + dx, t.y + dy); if(o == null || o.block() instanceof StaticWall) continue;
                float ax = x - dy * g.x, ay = y + dx * g.x, gx = dx, gy = dy, k; if(!cliff){ set(g, ax + dx * 4f, ay + dy * 4f, 6f + g.y * 1.05f, -dy, dx, 0f, 0f, 0f, 1f, dx, dy, 0f); continue; }
                k = 0f; while(k < 9f && mask(ax + dx * k, ay + dy * k) >= iso) k += 0.2f; if(k == 0f || k >= 9f) continue; ax += dx * k; ay += dy * k; z = top(ax, ay); float[][] c = column(ax, ay, z); gx = g2[0]; gy = g2[1];
                float at = Mathf.clamp(0.52f - g.y / 9.5f, 0.1f, 0.9f) * rows; int r = Math.min((int)at, rows - 1); float[] a = c[r], b = c[r + 1]; k = at - r; int n = Float.floatToRawIntBits(b[3]); nx = (byte)n / 127f; ny = (byte)(n >> 8) / 127f; nz = (byte)(n >> 16) / 127f;
                set(g, Mathf.lerp(a[0], b[0], k), Mathf.lerp(a[1], b[1], k), Mathf.lerp(a[2], b[2], k), -gy, gx, 0f, -gx * nz, -gy * nz, Mathf.len(nx, ny), nx, ny, nz);
            }
        }
    }
    private int ore; private final float[] at = new float[9];
    /** 알갱이를 (x, y, z)에 놓는다. u: 그림의 오른쪽, v: 그림의 위쪽, n: 벽에서 나오는 쪽 */
    private void set(Ores.Gem g, float x, float y, float z, float ux, float uy, float uz, float vx, float vy, float vz, float nx, float ny, float nz){
        for(int t = 0; t < (per < 4 ? g.main : g.tones.length); t++){
            for(int k = 0; k < 3; k++){ float a = g.points[t * 9 + k * 3], b = g.points[t * 9 + k * 3 + 1], c = g.points[t * 9 + k * 3 + 2]; at[k * 3] = x + ux * a + vx * b + nx * c; at[k * 3 + 1] = y + uy * a + vy * b + ny * c; at[k * 3 + 2] = Math.max(z + uz * a + vz * b + nz * c, 0f); }
            float ax = at[3] - at[0], ay = at[4] - at[1], az = at[5] - at[2], bx = at[6] - at[0], by = at[7] - at[1], bz = at[8] - at[2], qx = ay * bz - az * by, qy = az * bx - ax * bz, qz = ax * by - ay * bx, l = 1f / Math.max(Mathf.sqrt(qx * qx + qy * qy + qz * qz), 1e-6f); qx *= l; qy *= l; qz *= l;
            float bend = 0.42f, along = 0f; if(g.axes != null){ //결정축을 두 값으로 접어 한 자리에 담는다(팔면체 펼치기). 줄무늬가 이 축을 따라간다
                float a = g.axes[t * 3], b = g.axes[t * 3 + 1], c = g.axes[t * 3 + 2], wx = ux * a + vx * b + nx * c, wy = uy * a + vy * b + ny * c, wz = uz * a + vz * b + nz * c, m = 1f / Math.max(Math.abs(wx) + Math.abs(wy) + Math.abs(wz), 1e-6f); if(wz < 0f) m = -m; along = Math.round((wx * m * 0.5f + 0.5f) * 255f) * 256f + Math.round((wy * m * 0.5f + 0.5f) * 255f); bend = 0.13f;
            }
            for(int k = 0; k < 3; k++){ //점마다 알갱이 가운데에서 바깥을 보는 쪽으로 조금 휘어, 한 면 안에서도 비치는 것이 달라진다
                float a = g.points[t * 9 + k * 3], b = g.points[t * 9 + k * 3 + 1], c = g.points[t * 9 + k * 3 + 2], s = bend / Math.max(Mathf.sqrt(a * a + b * b + c * c), 0.2f), wx = qx * 0.72f + (ux * a + vx * b + nx * c) * s, wy = qy * 0.72f + (uy * a + vy * b + ny * c) * s, wz = qz * 0.72f + (uz * a + vz * b + nz * c) * s, m = 1f / Math.max(Mathf.sqrt(wx * wx + wy * wy + wz * wz), 1e-6f);
                out.add(at[k * 3], at[k * 3 + 1], at[k * 3 + 2], pack(wx * m, wy * m, wz * m)); out.add(g.tones[t], 6f + ore, along, c);
            }
        }
    }

    // ---- 그리기

    private Cam3D cam;
    /** reach: 이보다 먼 곳은 그리지 않는다. 바뀐 절벽은 프레임마다 조금씩 다시 만들고, 처음 보는 먼 곳의 절벽도 나눠 만든다. */
    public void gather(Cam3D cam, int tx0, int ty0, int tx1, int ty1, float reach){
        this.cam = cam; seen.clear(); long begun = Time.nanos(); float dot = 2f * 0.41421f / Scene.lines(); //dot: 거리 1에서 화면 한 점의 크기
        for(int cy = Math.max(ty0 / chunk, 0); cy <= Math.min(ty1 / chunk, ch - 1); cy++) for(int cx = Math.max(tx0 / chunk, 0); cx <= Math.min(tx1 / chunk, cw - 1); cx++){
            float x = (cx + 0.5f) * chunk * 8f - 4f, y = (cy + 0.5f) * chunk * 8f - 4f, off = Mathf.sqrt(Mathf.sqr(x - cam.eye.x) + Mathf.sqr(y - cam.eye.y) + cam.eye.z * cam.eye.z); if(off > reach + 96f + cam.eye.z || !cam.cam.frustum.containsSphere(x, y, 4f, 98f)) continue;
            Piece p = pieces[cy * cw + cx]; if(p == null) p = pieces[cy * cw + cx] = new Piece(); p.x = x; p.y = y; p.off = off; p.far = (off - 90f) * dot > 0.9f; boolean late = Time.nanos() - begun > 4000000L;
            if(p.far){ if(p.stale && !late) build(p, cx, cy, true); if(p.few > 0) seen.add(p); }
            else{ if(p.dirty && (!late || p.buffer == 0 && off < 900f && p.stale)) build(p, cx, cy, false); if(p.dirty && p.buffer == 0 && !p.stale) p.far = true; if((p.far ? p.few : p.count) > 0) seen.add(p); } //아직 못 만들었으면 성긴 것으로 버틴다
        }
        seen.sort((p, q) -> Float.compare(p.off, q.off)); //가까운 것부터 그려야 가려진 점을 계산하지 않고 넘어간다
        if((tick++ & 1) == 0 && Time.nanos() - begun < 600000L) for(int i = 0; i < 64 && pieces.length > 0; i++){ //할 일이 없는 프레임에는 둘레의 절벽을 하나씩 미리 만들어 시점을 돌리거나 움직일 때 멈칫거리지 않게 한다
            int k = turn = (turn + 1) % pieces.length, cx = k % cw, cy = k / cw; float off = Mathf.sqrt(Mathf.sqr((cx + 0.5f) * chunk * 8f - 4f - cam.eye.x) + Mathf.sqr((cy + 0.5f) * chunk * 8f - 4f - cam.eye.y) + cam.eye.z * cam.eye.z); if(off > reach + 200f + cam.eye.z) continue;
            Piece p = pieces[k]; if(p == null) p = pieces[k] = new Piece(); boolean far = (off - 90f) * dot > 0.9f; if(far ? p.stale : p.dirty){ build(p, cx, cy, far); break; }
        }
    }
    private int turn, tick;
    public boolean isEmpty(){ return seen.isEmpty(); }

    /** 셰이더는 이미 묶여 있어야 한다. */
    public int draw(Shader s){ return draw(s, null, 0f); }
    /** sun: 그림자 지도에 그릴 때의 변환. 지도에서 pad 넘게 벗어난 것은 그리지 않는다 */
    public int draw(Shader s, Mat3D sun, float pad){
        boolean in = false; if(cam.eye.z < 40f) for(int i = -1; i <= 1; i++) for(int j = -1; j <= 1; j++) in |= solid(Mathf.round(cam.eye.x / 8f) + i, Mathf.round(cam.eye.y / 8f) + j);
        if(!in && (Scene.skip & 1) == 0){ Gl.enable(Gl.cullFace); Gl.frontFace(Gl.ccw); } //바위 속에 들어가 있지 않으면 뒤를 보는 면은 그릴 필요가 없다
        int n = 0, a = s.getAttributeLocation("a_pos"), b = s.getAttributeLocation("a_nrm"), c = s.getAttributeLocation("a_col"), d = s.getAttributeLocation("a_info"); Core.gl30.glBindVertexArray(vao);
        for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i); for(int l : new int[]{a, b, c, d}) if(l >= 0){ Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 0); }
        for(Piece p : seen){
            if(sun != null){ float[] m = sun.val; if(Math.abs(m[Mat3D.M00] * p.x + m[Mat3D.M01] * p.y + m[Mat3D.M03]) > 1f + pad || Math.abs(m[Mat3D.M10] * p.x + m[Mat3D.M11] * p.y + m[Mat3D.M13]) > 1f + pad) continue; }
            int cnt = p.far ? p.few : p.count; Gl.bindBuffer(Gl.arrayBuffer, p.far ? p.rough : p.buffer); int st = stride * 4; if(a >= 0) Gl.vertexAttribPointer(a, 3, Gl.floatV, false, st, 0); if(b >= 0) Gl.vertexAttribPointer(b, 3, 0x1400, true, st, 12); if(c >= 0) Gl.vertexAttribPointer(c, 4, Gl.unsignedByte, true, st, 16); if(d >= 0) Gl.vertexAttribPointer(d, 3, Gl.floatV, false, st, 20);
            Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, cnt, 1); n += cnt / 3;
        }
        Gl.disable(Gl.cullFace); Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); return n;
    }
}
