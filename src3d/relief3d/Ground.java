package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.graphics.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import java.nio.*;

import static mindustry.Vars.*;

/** 바닥 재질 번호표, 현실의 바닥을 본떠 구운 높이와 색, 그 높이로 솟은 땅, 풀잎. */
public class Ground{
    static final int sand = 1, grass = 2, stone = 3, snow = 4, ice = 5, dirt = 6, mud = 7, salt = 8, moss = 9, hot = 10, metal = 11, crater = 13;
    static final int stride = 7, chunk = 16;
    Texture mat; private boolean dirty = true; private int w, h, cw, ch; private byte[] kinds = {}; private IntSeq[] lawns = {}; private boolean[] stir = {}; //stir: 게임이 움직이는 무늬를 입히는 바닥이 있는 네모
    Shader shader; private final int[] patch = new int[2], count = new int[2]; private final int stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 12);
    private final FloatSeq near = new FloatSeq(), far = new FloatSeq();

    public Ground(String vert, String frag, String quad, String lay){
        layer = Gpu.shader(quad, lay); pal.setFilter(Texture.TextureFilter.nearest); form.getTexture().setFilter(Texture.TextureFilter.nearest); for(FrameBuffer b : new FrameBuffer[]{relief, tint}){ Scene.Plot.smooth(b.getTexture()); b.getTexture().setWrap(Texture.TextureWrap.repeat); } weave();
        Twins.now.add(vert, frag, s -> shader = s); Rand r = new Rand(7);
        for(int l = 0; l < 2; l++){ //0 가까운 곳(촘촘), 1 먼 곳(성기고 넓게)
            int n = l == 0 ? 110 : 40; float wide = l == 0 ? 0.10f : 0.19f; FloatBuffer b = Buffers.newFloatBuffer(n * 9 * stride);
            for(int i = 0; i < n; i++){
                float x = r.range(4.3f), y = r.range(4.3f), a = r.random(360f) * Mathf.degRad, len = r.random(0.9f, 2.1f), ph = r.random(6.28f); float[][] v = {{-1, 0}, {1, 0}, {.72f, .5f}, {-1, 0}, {.72f, .5f}, {-.72f, .5f}, {-.72f, .5f}, {.72f, .5f}, {0, 1}};
                for(float[] q : v) b.put(x).put(y).put(q[0] * wide).put(q[1]).put(a).put(len).put(ph);
            }
            Gpu.flip(b); count[l] = n * 9; patch[l] = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, patch[l]); Gl.bufferData(Gl.arrayBuffer, count[l] * stride * 4, b, Gl.staticDraw);
        }
        stream = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, 0); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }

    public static int kindOf(Floor f){
        if(f == null || f.isLiquid && !(f == Blocks.mud) || f == Blocks.empty || f == Blocks.space || f.cacheLayer == CacheLayer.space) return 0; String n = f.name; int d = n.lastIndexOf('/'); if(d >= 0) n = n.substring(d + 1);
        if(n.contains("metal") || n.contains("panel") || n.contains("core-zone") || n.contains("plating") || n.startsWith("colored-")) return metal;
        if(n.contains("crater")) return crater; if(n.contains("hotrock") || n.contains("magma")) return hot; if(n.contains("snow")) return snow; if(n.contains("ice")) return ice; if(n.contains("salt") && !n.contains("basalt")) return salt; if(n.contains("moss") || n.endsWith("mat")) return moss;
        if(n.contains("grass")) return grass; if(n.contains("mud")) return mud; if(n.contains("dirt")) return dirt; if(n.contains("sand") || n.contains("regolith") || f.itemDrop == Items.sand && f.playerUnmineable) return sand;
        return stone;
    }

    public void reset(){ dirty = true; }
    /** 새 맵 */
    public void renew(){ dirty = true; forget(); }

    private void scan(){
        dirty = false; w = world.width(); h = world.height(); kinds = new byte[w * h]; cw = w / chunk + 1; ch = h / chunk + 1; lawns = new IntSeq[cw * ch]; stir = new boolean[cw * ch]; Pixmap p = new Pixmap(w, h); boolean more = false;
        for(int i = 0; i < w * h; i++){ Floor f = world.tiles.geti(i).floor(); if(f instanceof SteamVent v && v.parent instanceof Floor p_) f = p_; /* 분출구 둘레는 그 밑의 돌이다. 분출구 그림은 bake가 얹는다 */ int k = kindOf(f); if(f.cacheLayer != CacheLayer.normal && f.cacheLayer != CacheLayer.walls && (!Pools.liquid(f) || f.cacheLayer == CacheLayer.mud)) stir[i / w / chunk * cw + i % w / chunk] = true; kinds[i] = (byte)k; int id = tone.get(f.id, -1); if(id < 0 && k != 0){ tone.put(f.id, id = tone.size < 254 ? tone.size + 1 : 0); if(id > 0){ learn(f, id); more = true; } } p.setRaw(i % w, i / w, k << 24 | Math.max(id, 0) << 16 | ((k == 0 ? Pools.liquid(f) : world.tiles.geti(i).overlay() instanceof OreBlock) ? 0xff00 : 0) | 255); if(k == grass){ int c = i / w / chunk * cw + i % w / chunk; if(lawns[c] == null) lawns[c] = new IntSeq(); lawns[c].add(i); } }
        if(mat != null) mat.dispose(); mat = new Texture(p); mat.setFilter(Texture.TextureFilter.nearest); p.dispose(); if(more) pal.draw(tones);
    }

    /** 이 네모 안에 게임이 움직이는 무늬를 입히는 바닥(진흙, 우주 등)이 있는지. 유체는 따로 그리므로 치지 않는다. */
    public boolean stirs(float x, float y, float size){
        for(int cy = Math.max((int)(y / 8f / chunk), 0); cy <= Math.min((int)((y + size) / 8f / chunk), ch - 1); cy++) for(int cx = Math.max((int)(x / 8f / chunk), 0); cx <= Math.min((int)((x + size) / 8f / chunk), cw - 1); cx++) if(stir[cy * cw + cx]) return true; return false;
    }

    public void prepare(){ if(dirty || w != world.width() || h != world.height()) scan(); }

    /** 화면 한 점의 크기를 얼마로 볼지. 표본을 여러 번 재지 않는 방식에서는 조금 작게 보아 잔무늬를 남긴다. */
    float sharp = 1f;
    /** 재질표와 구운 바닥을 묶는다. */
    void lay(Shader s, int unit, boolean fine){ relief.getTexture().bind(12); tint.getTexture().bind(15); s.setUniformi("u_relief", 12); s.setUniformi("u_tint", 15); s.setUniformf("u_span", 1f / span); s.setUniformf("u_ready", ready.x, ready.y, ready.x + ready.width, ready.y + ready.height); bind(s, unit, fine); }
    void bind(Shader s, int unit, boolean fine){ mat.bind(unit); Gl.activeTexture(Gl.texture0); s.setUniformi("u_mat", unit); s.setUniformf("u_tile", 1f / w, 1f / h); s.setUniformf("u_fine", fine ? sharp : 0f); }

    // ---- 굽기: 월드를 조각으로 나누어 되풀이되는 그림 한 장에 담는다. 카메라가 움직이면 새로 들어온 조각만 굽는다

    private static final int side = 8, part = Scene.fineness / side, pad = 4, cell = 32, looks = 8; //side: 그림 한 변의 조각 수, part: 조각 한 변의 점 수, pad: 기울기를 재려고 조각 둘레까지 굽는 폭
    final FrameBuffer relief = new FrameBuffer(Scene.fineness, Scene.fineness), tint = new FrameBuffer(Scene.fineness, Scene.fineness); private final FrameBuffer form = new FrameBuffer(part + pad * 2, part + pad * 2), bare = new FrameBuffer(part + pad * 2, part + pad * 2), mark = new FrameBuffer(part + pad * 2, part + pad * 2); private static final Blending over = new Blending(Gl.srcAlpha, Gl.oneMinusSrcAlpha, Gl.one, Gl.oneMinusSrcAlpha); private final Shader layer;
    float span = 1024f; final Rect ready = new Rect(); private final long[] who = new long[side * side]; private final boolean[] stale = new boolean[side * side]; //span: 그림 한 장이 덮는 폭, ready: 빠짐없이 구운 네모, who: 자리마다 담긴 조각, stale: 바닥이 바뀌어 다시 구울 조각
    private final IntIntMap tone = new IntIntMap(); private final Pixmap tones = new Pixmap(256, 4); private final Texture pal = new Texture(tones); private FrameBuffer desk; //tone: 바닥마다의 번호, pal: 번호마다의 바탕색, 밝은 얼룩색, 어두운 얼룩색

    /** 바닥 그림의 바탕색과 얼룩색을 알아낸다. 다른 모드의 바닥도 되도록 그림을 작은 화면에 그려 읽는다. */
    private void learn(Floor f, int id){
        TextureRegion[] v = f.variantRegions != null && f.variantRegions.length > 0 ? f.variantRegions : new TextureRegion[]{f.region}; int n = Math.min(v.length, looks); if(desk == null) desk = new FrameBuffer(cell * looks, cell);
        Mat keep = new Mat(Draw.proj()), eye = new Mat(Draw.trans()); Draw.flush(); desk.begin(Color.clear); Draw.proj(0f, 0f, cell * looks, cell); Draw.trans(new Mat()); Draw.reset(); Blending.normal.apply(); for(int i = 0; i < n; i++) if(v[i] != null) Draw.rect(v[i], (i + 0.5f) * cell, cell / 2f, cell, cell); Draw.flush();
        ByteBuffer b = Buffers.newByteBuffer(cell * looks * cell * 4); Gl.pixelStorei(Gl.packAlignment, 1); Gl.readPixels(0, 0, cell * looks, cell, Gl.rgba, Gl.unsignedByte, b); desk.end(); Draw.proj(keep); Draw.trans(eye);
        int[] all = new int[n * cell * cell]; int c = 0; for(int y = 0; y < cell; y++) for(int x = 0; x < n * cell; x++){ int o = (y * cell * looks + x) * 4; if((b.get(o + 3) & 255) > 250) all[c++] = (b.get(o) & 255) << 16 | (b.get(o + 1) & 255) << 8 | b.get(o + 2) & 255; }
        if(kindOf(f) == hot){ ember(all, c, id); return; } int base = most(all, c, 0, 0); if(base < 0) return; tones.setRaw(id, 3, kindOf(f) << 24 | style(f.name) << 16 | 255); int up = most(all, c, base, 1), down = most(all, c, base, -1); tones.setRaw(id, 0, base << 8 | 255); tones.setRaw(id, 1, up < 0 ? 0 : up << 8 | share(all, c, base, 1)); tones.setRaw(id, 2, down < 0 ? 0 : down << 8 | share(all, c, base, -1));
    }
    /** 돌의 생김새: 0 갈라진 암반, 1 기둥, 2 얇은 판, 3 자갈밭, 4 띠무늬 */
    private static int style(String n){ return n.contains("basalt") ? 1 : n.contains("shale") || n.contains("carbon") ? 2 : n.contains("dacite") || n.contains("crystalline") ? 3 : n.contains("rhyolite") || n.contains("arkyic") || n.contains("beryllic") ? 4 : 0; }
    /** 달아오른 돌: 붉게 빛나는 점들의 평균색과 비율을 밝은 얼룩색으로, 나머지에서 가장 많은 색을 바탕색으로 삼는다 */
    private void ember(int[] all, int n, int id){
        int[] rest = new int[n]; int k = 0, hot_ = 0; long r = 0, g = 0, b = 0; for(int i = 0; i < n; i++){ int c = all[i]; if((c >> 16 & 255) - (c & 255) > 64){ hot_++; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; }else rest[k++] = c; }
        tones.setRaw(id, 0, most(k == 0 ? all : rest, k == 0 ? n : k, 0, 0) << 8 | 255); tones.setRaw(id, 1, hot_ == 0 ? 0 : (int)(r / hot_) << 24 | (int)(g / hot_) << 16 | (int)(b / hot_) << 8 | Mathf.clamp(Math.round(hot_ * 255f / n), 1, 255)); tones.setRaw(id, 2, 0); tones.setRaw(id, 3, hot << 24 | 255);
    }
    /** 바탕보다 밝은(어두운) 점의 비율(1~255) */
    private static int share(int[] all, int n, int base, int side){ int k = 0; for(int i = 0; i < n; i++) if((light(all[i]) - light(base)) * side > 4f) k++; return Mathf.clamp(Math.round(k * 255f / n), 1, 255); }
    private static float light(int c){ return (c >> 16 & 255) * 0.3f + (c >> 8 & 255) * 0.59f + (c & 255) * 0.11f; }
    /** 가장 많이 쓴 색. 얼룩색은 바탕에서 멀수록 더 쳐준다. side가 1이면 base보다 밝은 것, -1이면 어두운 것 가운데에서 찾으며, 너무 적으면 -1 */
    private static int most(int[] all, int n, int base, int side){
        IntIntMap m = new IntIntMap(); int best = -1, top = 0; for(int i = 0; i < n; i++){ int c = all[i]; if(side != 0 && ((light(c) - light(base)) * side <= 0f || Math.abs((c >> 16 & 255) - (base >> 16 & 255)) + Math.abs((c >> 8 & 255) - (base >> 8 & 255)) + Math.abs((c & 255) - (base & 255)) < 9)) continue; int k = m.increment(c, 0, 1) + 1; if(k < (side == 0 ? 1 : Math.max(n / 50, 1))) continue; if(side != 0) k *= Math.abs((c >> 16 & 255) - (base >> 16 & 255)) + Math.abs((c >> 8 & 255) - (base >> 8 & 255)) + Math.abs((c & 255) - (base & 255)); if(k > top){ top = k; best = c; } } return best;
    }

    private static long name(int x, int y){ return (long)x << 32 | y & 0xffffffffL; }
    private static int slot(int x, int y){ return Math.floorMod(y, side) * side + Math.floorMod(x, side); }
    /** 이 칸의 바닥이나 광석이 바뀌었다. 재질은 이웃 칸까지 스미므로 둘레도 다시 굽는다 */
    void spoil(Tile t){ float b = span / side; for(int i = 0; i < 4; i++){ int x = Mathf.floor((t.x * 8f + (i % 2 == 0 ? -14f : 14f)) / b), y = Mathf.floor((t.y * 8f + (i < 2 ? -14f : 14f)) / b), k = slot(x, y); if(who[k] == name(x, y)) stale[k] = true; } }
    void forget(){ java.util.Arrays.fill(who, Long.MIN_VALUE); java.util.Arrays.fill(stale, false); ready.set(0f, 0f, 0f, 0f); }

    /** 카메라 둘레의 조각을 가까운 것부터 굽는다. 처음에는 가까운 것을 한꺼번에, 그 뒤로는 한 프레임에 하나씩(바로 앞이 비었으면 넷까지). flat: 위에서 내려다보는 카메라 */
    void tend(Cam3D cam, float dot, Mesh quad, Camera flat){
        float seen = dot * cam.eye.z, want = span; while(want < 4096f && seen > want / 1900f) want *= 2f; while(want > 1024f && seen < want / 4600f) want /= 2f; if(want != span){ span = want; forget(); } //화면의 한 점보다 잘게 구울 까닭이 없다
        float b = span / side, l = Math.max(Mathf.len(cam.dir.x, cam.dir.y), 0.001f), d = Math.min(l / Math.max(-cam.dir.z, 0.2f) * cam.eye.z, span * 0.3f), cx = cam.eye.x + cam.dir.x / l * d, cy = cam.eye.y + cam.dir.y / l * d; int x0 = Mathf.floor(cx / b) - side / 2 + 1, y0 = Mathf.floor(cy / b) - side / 2 + 1; boolean first = ready.width <= 0f || !has(Mathf.floor(cx / b), Mathf.floor(cy / b)), any = false;
        for(int n = 0; ; n++){
            int bx = 0, by = 0; float best = first ? span * 0.52f : Float.MAX_VALUE; for(int y = y0; y < y0 + side - 1; y++) for(int x = x0; x < x0 + side - 1; x++){ int k = slot(x, y); boolean old = who[k] == name(x, y) && stale[k]; if(who[k] == name(x, y) && !old || (x + 1) * b < -8f || (y + 1) * b < -8f || x * b > w * 8f || y * b > h * 8f) continue; float r = Mathf.dst((x + 0.5f) * b, (y + 0.5f) * b, cx, cy); if(old && (Core.graphics.getFrameId() & 1) == 0) r -= span; if(r < best){ best = r; bx = x; by = y; } }
            if(best == (first ? span * 0.52f : Float.MAX_VALUE)) break; if(!first && n > 0 && (n > 3 || best < 0f || best > span * 0.33f)) break; bake(bx, by, b, quad, flat); any = true;
        }
        if(any) for(FrameBuffer f : new FrameBuffer[]{relief, tint}){ f.getTexture().bind(0); Gl.generateMipmap(Gl.texture2d); }
        int ax = Mathf.floor(cx / b), ay = Mathf.floor(cy / b), zx = ax, zy = ay; if(!has(ax, ay)){ ready.set(0f, 0f, 0f, 0f); return; } boolean grown = true; //한가운데에서 빠짐없는 줄을 하나씩 넓혀 간다
        while(grown){ grown = false; if(zx - ax < side - 2){ if(ax > x0 && row(ax - 1, ay, 0, zy - ay)){ ax--; grown = true; } if(zx < x0 + side - 2 && row(zx + 1, ay, 0, zy - ay)){ zx++; grown = true; } } if(zy - ay < side - 2){ if(ay > y0 && row(ax, ay - 1, zx - ax, 0)){ ay--; grown = true; } if(zy < y0 + side - 2 && row(ax, zy + 1, zx - ax, 0)){ zy++; grown = true; } } }
        ready.set(ax * b, ay * b, (zx - ax + 1) * b, (zy - ay + 1) * b);
    }
    private boolean has(int x, int y){ float b = span / side; return who[slot(x, y)] == name(x, y) || (x + 1) * b < -8f || (y + 1) * b < -8f || x * b > w * 8f || y * b > h * 8f; } //맵 밖은 구울 것이 없다
    private boolean row(int x, int y, int dx, int dy){ for(int i = 0; i <= dx + dy; i++) if(!has(x + (dx > 0 ? i : 0), y + (dy > 0 ? i : 0))) return false; return true; }

    private void bake(int x, int y, float b, Mesh quad, Camera flat){
        float dot = b / part, m = pad * dot; int k = slot(x, y), px = Math.floorMod(x, side) * part, py = Math.floorMod(y, side) * part; who[k] = name(x, y); stale[k] = false;
        flat.position.set((x + 0.5f) * b, (y + 0.5f) * b); flat.resize(b + m * 2f, b + m * 2f); flat.update(); int x0 = Math.max((int)((x * b - m) / 8f) - 2, 0), y0 = Math.max((int)((y * b - m) / 8f) - 2, 0), x1 = Math.min((int)(((x + 1) * b + m) / 8f) + 2, w - 1), y1 = Math.min((int)(((y + 1) * b + m) / 8f) + 2, h - 1);
        for(int i = 0; i < 2; i++){ //원본 그림이 필요한 것만 그린다: 금속판, 그리고 바닥에 얹힌 광석과 분출구 따위
            FrameBuffer to = i == 0 ? bare : mark; to.begin(i == 0 ? Color.black : Color.clear); Draw.proj(flat); Draw.reset(); Draw.blend(i == 0 ? Blending.normal : over);
            for(int ty = y0; ty <= y1; ty++) for(int tx = x0; tx <= x1; tx++){ Tile t = world.rawTile(tx, ty); int kind = kinds[ty * w + tx]; if(i == 0){ if(kind == metal) t.floor().drawBase(t); }else if(kind != 0 && kind != metal){ if(t.floor() instanceof SteamVent v && v.checkAdjacent(t)) Draw.rect(v.variantRegions[Mathf.randomSeed(t.pos(), 0, Math.max(0, v.variantRegions.length - 1))], t.worldx() - 8f, t.worldy() - 8f); if(t.overlay() != Blocks.air && t.overlay() != t.floor()) t.overlay().drawBase(t); } }
            Draw.flush(); Draw.blend(); Draw.reset(); to.end();
        }
        Gl.disable(Gl.blend); Gl.disable(Gl.depthTest);
        Shader s = layer; s.bind(); s.setUniformi("u_tex", 0); s.setUniformi("u_mat", 1); s.setUniformi("u_pal", 2); s.setUniformi("u_was", 3); s.setUniformi("u_mark", 4); mark.getTexture().bind(4); pal.bind(3); s.setUniformf("u_tile", 1f / w, 1f / h); s.setUniformf("u_org", x * b - m, y * b - m); s.setUniformf("u_dot", dot); s.setUniformf("u_inv", 1f / (part + pad * 2)); s.setUniformf("u_off", 0f, 0f); s.setUniformf("u_pass", 0f);
        mat.bind(1); pal.bind(2); bare.getTexture().bind(0); form.begin(); quad.render(s, Gl.triangles, 0, 6); form.end(); form.getTexture().bind(3); Gl.activeTexture(Gl.texture0); s.setUniformf("u_off", pad - px, pad - py);
        for(int i = 1; i < 3; i++){ FrameBuffer to = i == 1 ? tint : relief; s.setUniformf("u_pass", i); to.begin(); Gl.viewport(px, py, part, part); quad.render(s, Gl.triangles, 0, 6); to.end(); }
    }

    // ---- 솟은 땅

    static final float patchSize = 40f, wide = 140f; private static final int fold = 80; private static final float[] slack = {0f, 0.05f, 0.12f}; private final int[] knots = new int[slack.length + 1]; private Mesh weave; final Vec2 lift = new Vec2(), aim = new Vec2(); float raised; //wide: 솟게 그리는 네모의 반폭, aim: 그 가운데, slack: 격자를 1, 2, 4칸씩 건너뛸 때 어긋나는 높이, knots: 건너뛰는 단계마다 색인이 시작되는 곳, lift: 조각에 맞춘 가운데. 높이는 aim에서 멀어지는 대로 옅어지므로 조각이 바뀌어도 튀지 않는다
    private void weave(){
        int n = fold + 1; float[] v = new float[n * n * 3]; ShortSeq e = new ShortSeq(); for(int i = 0; i < n * n; i++){ v[i * 3] = i % n / (float)fold; v[i * 3 + 1] = i / n / (float)fold; }
        for(int l = 0; l < slack.length; l++){
            int k = 1 << l; for(int y = 0; y < fold; y += k) for(int x = 0; x < fold; x += k){
                int a = y * n + x; if(k == 1 || x > 0 && y > 0 && x + k < fold && y + k < fold){ knot(e, a, a + k, a + k * n + k); knot(e, a, a + k * n + k, a + k * n); continue; }
                int m = a + k / 2 * n + k / 2; //조각의 가장자리는 이웃 조각의 단계와 상관없이 틈이 없도록 언제나 촘촘하게 잇는다
                for(int q = 0, w; q < k; q += w){ w = y == 0 ? 1 : k; knot(e, m, a + q, a + q + w); } for(int q = 0, w; q < k; q += w){ w = y + k == fold ? 1 : k; knot(e, m, a + k * n + q, a + k * n + q + w); }
                for(int q = 0, w; q < k; q += w){ w = x == 0 ? 1 : k; knot(e, m, a + q * n, a + (q + w) * n); } for(int q = 0, w; q < k; q += w){ w = x + k == fold ? 1 : k; knot(e, m, a + k + q * n, a + k + (q + w) * n); }
            }
            knots[l + 1] = e.size;
        }
        weave = new Mesh(true, n * n, e.size, VertexAttribute.position3); weave.setVertices(v); weave.setIndices(e.toArray());
    }
    private static void knot(ShortSeq e, int a, int b, int c){ e.add((short)a, (short)b, (short)c); }
    /** 이번 프레임에 솟게 그릴 네모를 정한다. 높이 올라가 얼룩이 점처럼 작아지면 그리지 않는다. */
    boolean raise(Cam3D cam, boolean fine){
        raised = !fine ? 0f : 1f - Mathf.clamp((cam.eye.z - 150f) / 60f); if(raised <= 0f) return false; float d = Math.min(cam.eye.z, wide * 0.6f), l = Math.max(Mathf.len(cam.dir.x, cam.dir.y), 0.001f); aim.set(cam.eye.x + cam.dir.x / l * d * Math.min(l * 1.4f, 1f), cam.eye.y + cam.dir.y / l * d * Math.min(l * 1.4f, 1f));
        if(!ready.contains(aim.x - wide, aim.y - wide) || !ready.contains(aim.x + wide, aim.y + wide)){ raised = 0f; return false; } //아직 굽는 중이다
        lift.x = Mathf.round(aim.x / patchSize) * patchSize; lift.y = Mathf.round(aim.y / patchSize) * patchSize; return true;
    }
    static final float half = Mathf.ceil(wide / patchSize) * patchSize;
    /** 이 조각이나 그 둘레에 물이나 맵의 끝이 있는지. 있을 때만 정점마다 물가까지의 거리를 잰다 */
    private boolean rim(float x, float y){
        int x0 = Mathf.floor(x / 8f) - 3, y0 = Mathf.floor(y / 8f) - 3, n = (int)(patchSize / 8f) + 6; if(x0 < 0 || y0 < 0 || x0 + n >= w || y0 + n >= h) return true; for(int j = y0; j <= y0 + n; j++) for(int i = x0; i <= x0 + n; i++) if(kinds[j * w + i] == 0) return true; return false;
    }
    /** 이 조각을 몇 단계로 성기게 그릴지. 어긋난 높이가 화면 한 점의 0.7배보다 작아지는 단계를 고른다. pixel: 거리 1에서 그 크기 */
    private int sparse(Cam3D cam, float x, float y, float pixel){
        float dx = Math.max(Math.abs(cam.eye.x - x - patchSize / 2f) - patchSize / 2f, 0f), dy = Math.max(Math.abs(cam.eye.y - y - patchSize / 2f) - patchSize / 2f, 0f), far = Mathf.len(dx, dy) + patchSize * 1.42f, d = Mathf.sqrt(dx * dx + dy * dy + cam.eye.z * cam.eye.z);
        float out = Math.max(Math.abs(aim.x - x - patchSize / 2f), Math.abs(aim.y - y - patchSize / 2f)) - patchSize / 2f, k = raised * (1f - Interp.smooth.apply(Mathf.clamp((out / wide - 0.65f) / 0.31f))) * Math.min(far / d, 1f); int l = 0; while(l < slack.length - 1 && slack[l + 1] * k < pixel * d) l++; return l; //내려다볼수록, 가장자리에서 높이가 옅어질수록 덜 어긋나 보인다
    }
    int raised(Cam3D cam, Shader s, float pixel){
        int tris = 0; for(float y = lift.y - half; y < lift.y + half; y += patchSize) for(float x = lift.x - half; x < lift.x + half; x += patchSize){ if(!cam.cam.frustum.containsSphere(x + patchSize / 2f, y + patchSize / 2f, 0f, patchSize * 0.72f)) continue; s.setUniformf("u_rect", x, y, patchSize, patchSize); s.setUniformf("u_rim", rim(x, y) ? 1f : 0f); int l = sparse(cam, x, y, pixel), c = knots[l + 1] - knots[l]; weave.render(s, Gl.triangles, knots[l], c); tris += c / 3; } return tris;
    }

    public void gather(Cam3D cam, int tx0, int ty0, int tx1, int ty1, float reach){
        near.clear(); far.clear(); if(cam.eye.z > reach) return;
        for(int cy = Math.max(ty0 / chunk, 0); cy <= Math.min(ty1 / chunk, ch - 1); cy++) for(int cx = Math.max(tx0 / chunk, 0); cx <= Math.min(tx1 / chunk, cw - 1); cx++){
            IntSeq l = lawns[cy * cw + cx]; if(l == null || !cam.cam.frustum.containsSphere((cx + 0.5f) * chunk * 8f, (cy + 0.5f) * chunk * 8f, 0f, 96f)) continue;
            for(int q = 0; q < l.size; q++){
                int i = l.items[q], x = i % w, y = i / w; float px = x * 8f, py = y * 8f, d = Mathf.sqrt(Mathf.sqr(px - cam.eye.x) + Mathf.sqr(py - cam.eye.y) + Mathf.sqr(cam.eye.z)); if(d > reach || !cam.cam.frustum.containsSphere(px, py, 0f, 7f)) continue;
                Tile t = world.tiles.geti(i); if(t.build != null || t.block() instanceof StaticWall || t.block() instanceof Cliff || t.overlay() instanceof OreBlock) continue;
                (d < reach * 0.45f ? near : far).add(px, py, Mathf.randomSeed(i * 7L + 3, 0f, 1f), d);
            }
        }
    }

    public boolean lawn(){ return !near.isEmpty() || !far.isEmpty(); }

    /** 셰이더는 이미 묶여 있어야 한다. */
    public int draw(){
        int tris = 0, a = shader.getAttributeLocation("a_root"), b = shader.getAttributeLocation("a_blade"), t = shader.getAttributeLocation("i_t"); Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        for(int i = 0; i < 2; i++){
            FloatSeq l = i == 0 ? near : far; if(l.isEmpty()) continue; if(buf.capacity() < l.size) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(l.size)); Gpu.clear(buf); buf.put(l.items, 0, l.size); Gpu.flip(buf); int st = stride * 4;
            Gl.bindBuffer(Gl.arrayBuffer, patch[i]); Gl.enableVertexAttribArray(a); Gl.enableVertexAttribArray(b); Core.gl30.glVertexAttribDivisor(a, 0); Core.gl30.glVertexAttribDivisor(b, 0); Gl.vertexAttribPointer(a, 4, Gl.floatV, false, st, 0); Gl.vertexAttribPointer(b, 3, Gl.floatV, false, st, 16);
            Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, l.size * 4, buf, Gl.streamDraw); Gl.enableVertexAttribArray(t); Core.gl30.glVertexAttribDivisor(t, 1); Gl.vertexAttribPointer(t, 4, Gl.floatV, false, 16, 0);
            Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, count[i], l.size / 4); tris += count[i] / 3 * (l.size / 4);
        }
        Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); return tris;
    }
}
