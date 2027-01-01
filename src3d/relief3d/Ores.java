package relief3d;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.Items;
import mindustry.type.Item;

import java.nio.*;

/** 벽 속 광석의 입체 결정. 자리, 크기, 방향, 색은 게임의 광석 그림에서 알갱이마다 읽고, 모양은 그 원소를 캐는 실제 광물의 결정을 따른다. 대응하는 광물을 모르는 광석은 그림의 윤곽을 옆면으로, 밝은 면을 앞면으로 세운다. */
class Ores{
    /** 알갱이 하나. x y: 칸 가운데에서 떨어진 거리, points: 세모마다 점 셋의 (가로, 세로, 벽에서 나온 높이), tones: 세모마다의 색 */
    static class Gem{ float x, y; float[] points; float[] tones; float[] axes; int main; } //axes: 세모마다 결정축(가로, 세로, 높이). 없으면 null, main: 멀리서 그릴 세모 수(큰 결정만)
    static final int plain = 0, beryl = 1, wolframite = 2, thorite = 3, graphite = 4;
    static int kind(Item i){ return i == Items.beryllium ? beryl : i == Items.tungsten ? wolframite : i == Items.thorium ? thorite : i == Items.graphite ? graphite : plain; }
    private static final ObjectMap<TextureRegion, Gem[]> known = new ObjectMap<>();
    static Gem[] of(TextureRegion r, int kind){ return known.get(r, () -> make(r, kind)); }

    private static int w, h; private static float[] ink;
    private static Gem[] make(TextureRegion r, int kind){
        ByteBuffer pix = Buffers.newByteBuffer(r.width * r.height * 4); Gpu.read(r.texture, r.getX(), r.getY(), r.width, r.height, pix); return make(pix, r.width, r.height, kind);
    }
    static Gem[] make(ByteBuffer pix, int wide, int high, int kind){
        w = wide; h = high; boolean[] on = new boolean[w * h]; float[][] c = new float[w * h][3]; ink = new float[w * h];
        for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){ int o = (y * w + x) * 4, i = (h - 1 - y) * w + x; on[i] = (pix.get(o + 3) & 0xff) > 150; for(int q = 0; q < 3; q++) c[i][q] = (pix.get(o + q) & 0xff) / 255f; ink[i] = c[i][0] * 0.3f + c[i][1] * 0.59f + c[i][2] * 0.11f; } //반투명한 것은 그림자라 뺀다
        Seq<Gem> all = new Seq<>(); for(IntSeq part : parts(on, w * h / 80)) all.add(gem(part, c, kind)); return all.toArray(Gem.class);
    }
    /** 이어진 점끼리 묶는다 */
    private static Seq<IntSeq> parts(boolean[] on, int least){
        boolean[] left = on.clone(); Seq<IntSeq> out = new Seq<>();
        for(int i = 0; i < left.length; i++) if(left[i]){ IntSeq q = new IntSeq(); q.add(i); left[i] = false; for(int k = 0; k < q.size; k++){ int a = q.get(k), x = a % w, y = a / w; for(int dy = -1; dy <= 1; dy++) for(int dx = -1; dx <= 1; dx++){ int u = x + dx, v = y + dy; if(u >= 0 && v >= 0 && u < w && v < h && left[v * w + u]){ left[v * w + u] = false; q.add(v * w + u); } } } if(q.size >= least) out.add(q); }
        return out;
    }

    private static final int turns = 48;
    /** 묶음의 부드러운 윤곽. 가운데에서 둘레를 돌며 가장 먼 가장자리를 찾는다(반시계) */
    private static float[][] outline(IntSeq part, float grow){
        float[] f = new float[w * h]; float cx = 0, cy = 0; for(int k = 0; k < part.size; k++){ int a = part.get(k), x = a % w, y = a / w; cx += x; cy += y; for(int dy = -1; dy <= 1; dy++) for(int dx = -1; dx <= 1; dx++) if(x + dx >= 0 && y + dy >= 0 && x + dx < w && y + dy < h) f[(y + dy) * w + x + dx] += (2 - Math.abs(dx)) * (2 - Math.abs(dy)) / 16f; } cx /= part.size; cy /= part.size;
        float[][] out = new float[turns][]; for(int i = 0; i < turns; i++){ float c = Mathf.cosDeg(i * 360f / turns), s = Mathf.sinDeg(i * 360f / turns), d = w; while(d > 0.5f && at(f, cx + c * d, cy + s * d) < 0.5f) d -= 0.2f; d += grow; out[i] = new float[]{cx + c * d, cy + s * d}; } return out;
    }
    private static float at(float[] f, float x, float y){ int i = Mathf.floor(x), j = Mathf.floor(y); return Mathf.lerp(Mathf.lerp(cell(f, i, j), cell(f, i + 1, j), x - i), Mathf.lerp(cell(f, i, j + 1), cell(f, i + 1, j + 1), x - i), y - j); }
    private static float cell(float[] f, int x, int y){ return x < 0 || y < 0 || x >= w || y >= h ? 0f : f[y * w + x]; }
    /** 모서리만 남긴다. keep: 꼭 남길 점 */
    private static Seq<float[]> corners(float[][] p, boolean[] keep, float slack){
        int far = 0; for(int i = 1; i < p.length; i++) if(Mathf.dst2(p[i][0], p[i][1], p[0][0], p[0][1]) > Mathf.dst2(p[far][0], p[far][1], p[0][0], p[0][1])) far = i; keep[0] = keep[far] = true; thin(p, keep, 0, far, slack); thin(p, keep, far, p.length, slack);
        Seq<float[]> out = new Seq<>(); for(int i = 0; i < p.length; i++) if(keep[i]) out.add(p[i]); return out;
    }
    private static void thin(float[][] p, boolean[] keep, int a, int b, float slack){ int m = -1; float most = slack; float[] q = p[b % p.length]; for(int i = a + 1; i < b; i++){ float d = off(p[i][0], p[i][1], p[a], q); if(keep[i]) d += 99f; if(d > most){ most = d; m = i; } } if(m >= 0){ keep[m] = true; thin(p, keep, a, m, slack); thin(p, keep, m, b, slack); } }
    private static float off(float x, float y, float[] a, float[] b){ float dx = b[0] - a[0], dy = b[1] - a[1], t = Mathf.clamp(((x - a[0]) * dx + (y - a[1]) * dy) / Math.max(dx * dx + dy * dy, 1e-6f)); return Mathf.dst(x, y, a[0] + dx * t, a[1] + dy * t); }
    private static float rim(float[][] p, float x, float y){ float d = 1e9f; for(int i = 0; i < p.length; i++) d = Math.min(d, off(x, y, p[i], p[(i + 1) % p.length])); return d; }
    private static boolean inside(Seq<float[]> p, float x, float y){ boolean in = false; for(int i = 0, j = p.size - 1; i < p.size; j = i++){ float[] a = p.get(i), b = p.get(j); if(a[1] > y != b[1] > y && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) in = !in; } return in; }

    /** 다른 점이 너무 가까운 변을 나눈다 */
    private static boolean crowd(float[][] edge, boolean[] keep, Seq<float[]> top){
        boolean more = false; for(int i = 0; i < turns; i++) if(keep[i]){
            int n = 1; while(!keep[(i + n) % turns]) n++; float[] a = edge[i], b = edge[(i + n) % turns]; float x = (a[0] + b[0]) / 2f, y = (a[1] + b[1]) / 2f, r = Mathf.dst2(a[0], a[1], x, y) * 1.02f; boolean hit = false; float cx = x, cy = y, cr = r; if(n < 2){ top.removeAll(q -> Mathf.dst2(q[0], q[1], cx, cy) < cr); continue; }
            for(float[] q : top) hit |= Mathf.dst2(q[0], q[1], x, y) < r; for(int k = 0; k < turns; k++) hit |= keep[k] && edge[k] != a && edge[k] != b && Mathf.dst2(edge[k][0], edge[k][1], x, y) < r; if(hit) more = keep[(i + n / 2) % turns] = true;
        }
        return more;
    }

    private static Gem gem(IntSeq part, float[][] c, int kind){
        FloatSeq tones = new FloatSeq(); for(int k = 0; k < part.size; k++) tones.add(ink[part.get(k)]); tones.sort(); float dim = tones.get(part.size / 10), lit = tones.get(part.size * 9 / 10), mid = (dim + lit) / 2f; boolean[] bright = new boolean[w * h]; float[][] sum = new float[2][4];
        for(int k = 0; k < part.size; k++){ int a = part.get(k); boolean b = lit - dim > 0.05f && ink[a] > mid; bright[a] = b; float[] s = sum[b ? 1 : 0]; for(int q = 0; q < 3; q++) s[q] += c[a][q]; s[3]++; }
        float[] hue = new float[2]; for(int i = 0; i < 2; i++){ float[] s = sum[i][3] > 0f ? sum[i] : sum[1 - i]; hue[i] = Tmp.c1.set(s[0] / s[3], s[1] / s[3], s[2] / s[3], 1f).toFloatBits(); }
        float[][] edge = outline(part, 0.4f); float deep = 0f; int core = part.first(); for(int k = 0; k < part.size; k++){ int a = part.get(k); float d = rim(edge, a % w, a / w); if(d > deep){ deep = d; core = a; } } float tall = deep * 1.35f + 0.8f; //튀어나온 높이는 굵기를 따른다
        if(kind != plain) return crystal(part, bright, tall, kind);
        boolean[] keep = new boolean[turns], high = new boolean[turns]; Seq<float[]> top = new Seq<>();
        for(IntSeq face : parts(bright, Math.max(part.size / 16, 4))){ //밝은 면의 경계가 가장 높은 모서리가 된다. 윤곽에 닿는 쪽은 윤곽의 점을 함께 쓴다
            float[][] l = outline(face, 0f); boolean[] near = new boolean[turns], hold = new boolean[turns]; for(int i = 0; i < turns; i++) near[i] = rim(edge, l[i][0], l[i][1]) < 1.2f;
            for(int i = 0; i < turns; i++) if(near[i] != near[(i + 1) % turns]){ float[] q = near[i] ? l[i] : l[(i + 1) % turns]; int best = 0; for(int k = 1; k < turns; k++) if(Mathf.dst2(edge[k][0], edge[k][1], q[0], q[1]) < Mathf.dst2(edge[best][0], edge[best][1], q[0], q[1])) best = k; keep[best] = high[best] = true; }
            for(int i = 0; i < turns; i++) if(near[i] && !near[(i + 1) % turns]){ int n = 1; while(!near[(i + n) % turns]) n++; hold[(i + n / 2) % turns] = true; } //곧은 능선은 모서리가 없으니 가운데를 남긴다
            for(float[] q : corners(l, hold, 0.6f)){ float d = rim(edge, q[0], q[1]); if(d >= 1.2f) top.add(new float[]{q[0], q[1], tall * (0.6f + 0.4f * Mathf.clamp(d / deep))}); }
        }
        if(top.isEmpty()) top.add(new float[]{core % w, core / w, tall});
        corners(edge, keep, 0.45f); while(crowd(edge, keep, top)); //윤곽의 변마다 삼각형이 붙어야 구멍이 없다
        Seq<float[]> side = corners(edge, keep, 99f), p = new Seq<>(); float foot = tall * 0.34f; for(int i = 0; i < turns; i++) if(keep[i]) p.add(new float[]{edge[i][0], edge[i][1], high[i] ? tall * 0.7f : foot}); //능선의 두 끝은 윤곽에서도 높다 p.addAll(top);
        float x0 = 0, y0 = 0; for(int k = 0; k < part.size; k++){ x0 += part.get(k) % w; y0 += part.get(k) / w; } x0 /= part.size; y0 /= part.size; float unit = 8f / w; FloatSeq out = new FloatSeq(), tone = new FloatSeq();
        for(int i = 0; i < p.size; i++) for(int j = i + 1; j < p.size; j++) for(int k = j + 1; k < p.size; k++){ //점이 몇 안 되므로 들로네 삼각형을 하나씩 확인해 찾는다
            float[] a = p.get(i), b = p.get(j), q = p.get(k); float turn = (b[0] - a[0]) * (q[1] - a[1]) - (b[1] - a[1]) * (q[0] - a[0]); if(Math.abs(turn) < 0.01f) continue; if(turn < 0f){ float[] t = b; b = q; q = t; } if(!alone(p, a, b, q)) continue;
            float mx = (a[0] + b[0] + q[0]) / 3f, my = (a[1] + b[1] + q[1]) / 3f; if(!inside(side, mx, my)) continue; int votes = 0; for(float[] v : new float[][]{a, b, q}) if(at(bright, Mathf.lerp(mx, v[0], 0.4f), Mathf.lerp(my, v[1], 0.4f))) votes++; if(at(bright, mx, my)) votes += 2;
            for(float[] v : new float[][]{a, b, q}) out.add((v[0] - x0) * unit, (v[1] - y0) * unit, v[2] * unit); tone.add(hue[votes >= 3 ? 1 : 0]);
        }
        for(int i = 0; i < side.size; i++){ //벽 속까지 내려가는 옆면
            float[] a = side.get(i), b = side.get((i + 1) % side.size); float ax = (a[0] - x0) * unit, ay = (a[1] - y0) * unit, bx = (b[0] - x0) * unit, by = (b[1] - y0) * unit, up = p.get(i)[2] * unit, down = p.get((i + 1) % side.size)[2] * unit, low = -0.9f, mx = (a[0] + b[0]) / 2f, my = (a[1] + b[1]) / 2f, l = Math.max(Mathf.dst(mx, my, x0, y0), 0.01f); float t = hue[at(bright, mx - (mx - x0) / l * 1.6f, my - (my - y0) / l * 1.6f) ? 1 : 0];
            out.add(ax, ay, low); out.add(bx, by, low); out.add(bx, by, down); out.add(ax, ay, low); out.add(bx, by, down); out.add(ax, ay, up); tone.add(t, t);
        }
        Gem g = new Gem(); g.x = (x0 + 0.5f) * unit - 4f; g.y = (y0 + 0.5f) * unit - 4f; g.points = out.toArray(); g.tones = tone.toArray(); g.main = g.tones.length; return g;
    }
    // ---- 실제 광물의 결정

    private static final FloatSeq pts = new FloatSeq(), hues = new FloatSeq(), axes = new FloatSeq(); private static final Color low = new Color(), high = new Color(); private static float dx, dy; //dx dy: 그림에서 어두운 쪽에서 밝은 쪽으로
    private static final Color[][] real = {{Color.valueOf("1d6b49"), Color.valueOf("7fbf93")}, {Color.valueOf("1b1817"), Color.valueOf("4a4340")}, {Color.valueOf("4a2415"), Color.valueOf("a85f30")}, {Color.valueOf("3f4144"), Color.valueOf("a3a5a8")}}; //실물의 색. 어두운 쪽과 밝은 쪽: 녹주석, 볼프라마이트, 토라이트, 흑연
    private static Gem crystal(IntSeq part, boolean[] bright, float tall, int kind){
        float x0 = 0, y0 = 0, lx = 0, ly = 0, xx = 0, xy = 0, yy = 0; int n = part.size, lit = 0; for(int k = 0; k < n; k++){ int a = part.get(k), x = a % w, y = a / w; x0 += x; y0 += y; if(bright[a]){ lx += x; ly += y; lit++; } } x0 /= n; y0 /= n;
        for(int k = 0; k < n; k++){ int a = part.get(k); float x = a % w - x0, y = a / w - y0; xx += x * x; xy += x * y; yy += y * y; } //알갱이가 긴 쪽
        float turn = 0.5f * Mathf.atan2(xx - yy, 2f * xy) , c = Mathf.cos(turn), s = Mathf.sin(turn), l = 0, r = 0, unit = 8f / w; for(int k = 0; k < n; k++){ int a = part.get(k); float x = a % w - x0, y = a / w - y0; l = Math.max(l, Math.abs(x * c + y * s)); r = Math.max(r, Math.abs(y * c - x * s)); }
        l = (l + 0.5f) * unit; r = (r + 0.5f) * unit; float h = tall * unit; if(lit > 0 && (lx / lit - x0) * c + (ly / lit - y0) * s < 0f){ c = -c; s = -s; } //밝은 쪽이 결정의 끝이다
        dx = lit == 0 ? c : lx / lit - x0; dy = lit == 0 ? s : ly / lit - y0; float m = Math.max(Mathf.len(dx, dy), 0.001f); dx /= m; dy /= m; low.set(real[kind - 1][0]); high.set(real[kind - 1][1]);
        pts.clear(); hues.clear(); axes.clear(); Rand rnd = new Rand(part.first() * 31L + n); float run = Math.max(l - r, 0f) + r * 0.30f, bx = -c * run, by = -s * run; int main = 0; //run: 결정이 눕는 거리의 절반
        if(kind == beryl){ //녹주석: 끝이 평평한 육각기둥 하나와 곁에 돋은 작은 기둥들
            float q = r * 0.74f, up = h - q * 0.35f; rod(bx, by, 0f, c * run * 2f, s * run * 2f, up, -s, c, 6, q, q, new float[][]{{1f, 1f, -1f}, {1f, 1f, -0.14f * q}, {0.86f, 0.86f, 0f}}); main = hues.size;
            for(int i = 0; i < 2; i++){ float side = i == 0 ? 1f : -1f, f = 0.42f + rnd.random(0.18f), ox = -s * side * r * 0.62f + c * rnd.range(r * 0.4f), oy = c * side * r * 0.62f + s * rnd.range(r * 0.4f); rod(ox * 0.7f, oy * 0.7f, 0f, ox * 0.5f + c * run * 0.5f, oy * 0.5f + s * run * 0.5f, up * f, c, s, 6, q * 0.46f, q * 0.46f, new float[][]{{1f, 1f, -1f}, {1f, 1f, -0.08f * q}, {0.84f, 0.84f, 0f}}); }
        }else if(kind == wolframite){ //볼프라마이트: 납작하고 끝이 쐐기 같은 칼날이 나란히 묶인 것
            for(int i = 0; i < 3; i++){ float side = i == 0 ? 0f : i == 1 ? 1f : -1f, f = i == 0 ? 1f : 0.62f + rnd.random(0.22f), a = side * 0.20f + rnd.range(0.05f), cc = c * Mathf.cos(a) - s * Mathf.sin(a), ss = s * Mathf.cos(a) + c * Mathf.sin(a), ox = -s * side * r * 0.52f, oy = c * side * r * 0.52f, q = r * (i == 0 ? 0.96f : 0.78f);
                rod(bx * 0.9f + ox, by * 0.9f + oy, 0f, cc * run * 1.9f * f, ss * run * 1.9f * f, (h - r * 0.10f) * f, cc, ss, 4, q * 1.05f, q * 0.52f, new float[][]{{1f, 1f, -1f}, {1f, 1f, -q * 0.55f}, {0.62f, 0.20f, 0f}}); if(i == 0) main = hues.size; }
        }else if(kind == thorite){ //토라이트: 짤막한 네모기둥과 낮은 피라미드
            float q = r * 0.98f; rod(bx, by, 0f, c * run * 2f, s * run * 2f, h, -s, c, 4, q, q, new float[][]{{1f, 1f, -1f}, {1f, 1f, -q * 0.62f}, {0.10f, 0.10f, 0f}}); main = hues.size;
            float side = rnd.chance(0.5f) ? 1f : -1f, ox = -s * side * r * 0.66f - c * run * 0.4f, oy = c * side * r * 0.66f - s * run * 0.4f; rod(ox, oy, 0f, ox * 0.35f, oy * 0.35f, h * 0.50f, c + s * 0.5f, s - c * 0.5f, 4, q * 0.48f, q * 0.48f, new float[][]{{1f, 1f, -1f}, {1f, 1f, -q * 0.30f}, {0.10f, 0.10f, 0f}});
        }else{ //흑연: 얇은 육각 판이 겹겹이 쌓인 것. 긴 알갱이는 여러 무더기로
            int heaps = Mathf.clamp(Mathf.round(l / r), 1, 3); for(int i = 0; i < heaps; i++){
                float t = heaps == 1 ? 0f : (i / (heaps - 1f) * 2f - 1f) * (l - r * 0.9f), lean = rnd.range(0.30f), lean2 = rnd.range(0.30f) , top = h * (i == heaps / 2 ? 1f : 0.80f + rnd.random(0.14f)), z = -0.35f, a = rnd.random(1f); int sheets = 7; float thick = (top + 0.35f) / sheets;
                for(int k = 0; k < sheets; k++){ float f = 1.04f - k * 0.035f - rnd.random(0.26f), o = r * 0.17f, len = Mathf.sqrt(1f + lean * lean + lean2 * lean2); a += rnd.range(0.30f); rod(c * t + lean * z + rnd.range(o), s * t + lean2 * z + rnd.range(o), z, lean / len * thick, lean2 / len * thick, thick / len, Mathf.cos(a), Mathf.sin(a), 6, r * f * (1f + rnd.range(0.12f)), r * f * (1f + rnd.range(0.12f)), new float[][]{{1f, 1f, 0f}, {0.97f, 0.97f, 0f}}); z += thick; }
            } main = hues.size;
        }
        Gem g = new Gem(); g.x = (x0 + 0.5f) * unit - 4f; g.y = (y0 + 0.5f) * unit - 4f; g.points = pts.toArray(); g.tones = hues.toArray(); g.axes = axes.toArray(); g.main = main; return g;
    }
    /** (x, y, z)에서 (ax, ay, az)만큼 뻗는 모난 기둥. sx sy: 단면의 첫 방향, rx ry: 단면의 반지름, rings: 고리마다 단면의 두 배율과 끝에서 물러난 거리(첫 고리는 뿌리라 벽 속으로 그만큼 들어간다) */
    private static void rod(float x, float y, float z, float ax, float ay, float az, float sx, float sy, int n, float rx, float ry, float[][] rings){
        float l = Mathf.sqrt(ax * ax + ay * ay + az * az); ax /= l; ay /= l; az /= l; float d = sx * ax + sy * ay, ux = sx - ax * d, uy = sy - ay * d, uz = -az * d, k = 1f / Math.max(Mathf.sqrt(ux * ux + uy * uy + uz * uz), 1e-4f); ux *= k; uy *= k; uz *= k; float vx = ay * uz - az * uy, vy = az * ux - ax * uz, vz = ax * uy - ay * ux;
        float[][] was = null; for(int i = 0; i < rings.length; i++){
            float t = i == 0 ? rings[0][2] : l + rings[i][2]; float[][] now = new float[n][]; for(int j = 0; j < n; j++){ float a = (j + 0.5f) * Mathf.PI2 / n, p = Mathf.cos(a) * rx * rings[i][0], q = Mathf.sin(a) * ry * rings[i][1]; now[j] = new float[]{x + ax * t + ux * p + vx * q, y + ay * t + uy * p + vy * q, z + az * t + uz * p + vz * q}; }
            if(was != null) for(int j = 0; j < n; j++){ int o = (j + 1) % n; face(was[j], was[o], now[o], ax, ay, az); face(was[j], now[o], now[j], ax, ay, az); } was = now;
        }
        for(int j = 1; j < n - 1; j++) face(was[0], was[j], was[j + 1], ax, ay, az);
    }
    /** 세모 하나. 색은 그림의 어두운 쪽과 밝은 쪽 사이에서, 면이 밝은 쪽을 볼수록 밝게 */
    private static void face(float[] a, float[] b, float[] c, float ax, float ay, float az){
        float px = b[0] - a[0], py = b[1] - a[1], pz = b[2] - a[2], qx = c[0] - a[0], qy = c[1] - a[1], qz = c[2] - a[2], nx = py * qz - pz * qy, ny = pz * qx - px * qz, nz = px * qy - py * qx, l = Mathf.sqrt(nx * nx + ny * ny + nz * nz); if(l < 1e-6f) return;
        for(float[] v : new float[][]{a, b, c}) pts.add(v[0], v[1], v[2]); axes.add(ax, ay, az); hues.add(Tmp.c1.set(low).lerp(high, Mathf.clamp(0.30f + 0.75f * (nx * dx + ny * dy) / l + 0.30f * nz / l)).toFloatBits());
    }

    private static boolean at(boolean[] f, float x, float y){ int i = Mathf.round(x), j = Mathf.round(y); return i >= 0 && j >= 0 && i < w && j < h && f[j * w + i]; }
    /** 세 점을 지나는 원 안에 다른 점이 없는지 */
    private static boolean alone(Seq<float[]> p, float[] a, float[] b, float[] c){
        for(float[] d : p){ if(d == a || d == b || d == c) continue; double ax = a[0] - d[0], ay = a[1] - d[1], bx = b[0] - d[0], by = b[1] - d[1], cx = c[0] - d[0], cy = c[1] - d[1]; if((ax * ax + ay * ay) * (bx * cy - cx * by) - (bx * bx + by * by) * (ax * cy - cx * ay) + (cx * cx + cy * cy) * (ax * by - bx * ay) > 1e-3) return false; } return true;
    }
}
