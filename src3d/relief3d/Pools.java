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
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import java.nio.*;

import static mindustry.Vars.*;

/** 지형 유체(물, 타르, 용융, 냉각수 등): 파인 바닥, 경사진 물가, 물결치는 표면. */
public class Pools{
    static final int water = 0, tar = 1, molten = 2, cold = 3, arkycite = 4, chunk = 16;
    static final int[] cells = {8, 4, 2, 1};
    static final Blending erase = new Blending(Gl.zero, Gl.oneMinusSrcAlpha, Gl.zero, Gl.oneMinusSrcAlpha);

    /** 위에서 본 유체 그림과 물가 */
    static class Basin{ final FrameBuffer pool = new FrameBuffer(Scene.fineness / 2, Scene.fineness / 2), shore, half; Basin(int n){ shore = new FrameBuffer(n, n); half = new FrameBuffer(n, n); } void dispose(){ pool.dispose(); shore.dispose(); half.dispose(); } }
    Shader surface, plain, bed; final Shader spread; //plain: 물 전용
    private final int[] grid = new int[4], count = new int[4]; private final int stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 14);
    private final FloatSeq[] top = new FloatSeq[8], thick = new FloatSeq[8], low = new FloatSeq[8]; //top: 물, thick: 그 밖의 유체. 앞의 넷은 카메라 둘레, 뒤의 넷은 그 너머
    private int w, h; private byte[] kind = {}; private float[] depth = {}, shine = {}; private IntSeq[] chunks = {}; private boolean[] whole = {}; private int cw, ch; //whole: 네모 전체가 한 가지 유체인지
    Texture tone; boolean dirty; public boolean any, glowing;

    public Pools(String vert, String surf, String bedf, String quad, String shoref){
        Twins.now.add(vert, surf, s -> surface = s); Twins.now.add(vert, "#define WATER\n" + surf, s -> plain = s); Twins.now.add(vert, bedf, s -> bed = s); spread = Gpu.shader(quad, shoref);
        for(int i = 0; i < 8; i++){ top[i] = new FloatSeq(); thick[i] = new FloatSeq(); low[i] = new FloatSeq(); }
        for(int i = 0; i < 4; i++){
            int n = cells[i]; count[i] = n * n * 6; FloatBuffer b = Buffers.newFloatBuffer(count[i] * 2);
            for(int y = 0; y < n; y++) for(int x = 0; x < n; x++) for(int k : new int[]{0, 1, 3, 3, 2, 0}) b.put((x + k % 2) / (float)n).put((y + k / 2) / (float)n);
            Gpu.flip(b); grid[i] = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, grid[i]); Gl.bufferData(Gl.arrayBuffer, count[i] * 8, b, Gl.staticDraw);
        }
        stream = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, 0); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }

    static boolean liquid(Floor f){ return f.isLiquid && f.cacheLayer != CacheLayer.space; }
    static int kindOf(Floor f){
        Liquid l = f.liquidDrop; if(l == null || l == Liquids.water) return f.cacheLayer == CacheLayer.slag ? molten : f.cacheLayer == CacheLayer.tar ? tar : water;
        if(l == Liquids.oil) return tar; if(l == Liquids.slag) return molten; if(l == Liquids.cryofluid) return cold; if(l == Liquids.arkycite) return arkycite;
        return l.temperature > 0.7f && l.lightColor.a > 0.1f ? molten : l.viscosity > 0.55f ? tar : water;
    }
    /** 게임에는 깊이 값이 없다. 빠지는 유체는 깊게, 걸어 다니는 얕은 물은 얕게 정했다. */
    static float depthOf(Floor f){ return f instanceof ShallowLiquid ? 1.3f : f.isDeep() ? 4.6f : 2.2f; }

    /** 이 칸의 바닥 깊이(유체가 아니면 0). */
    public float depthAt(Tile t){ return t != null && t.x < w && t.y < h && t.x + t.y * w < kind.length && kind[t.x + t.y * w] > 0 ? depth[t.x + t.y * w] : 0f; }

    public void reset(){ dirty = true; }

    private void scan(){
        dirty = false; w = world.width(); h = world.height(); int n = w * h; kind = new byte[n]; depth = new float[n]; shine = new float[n]; cw = w / chunk + 1; ch = h / chunk + 1; chunks = new IntSeq[cw * ch]; whole = new boolean[cw * ch]; any = false;
        Pixmap pix = new Pixmap(w, h); float[] c = new float[3];
        for(int i = 0; i < n; i++){ Floor f = world.tiles.geti(i).floor(); if(liquid(f)){ kind[i] = (byte)(kindOf(f) + 1); depth[i] = depthOf(f); shine[i] = f.liquidDrop == null ? 0f : Math.min(f.liquidDrop.lightColor.a * 2f, 0.85f); any = true; } }
        if(any) for(int y = 0; y < h; y++) for(int x = 0; x < w; x++){
            int i = x + y * w; float r = 0, g = 0, b = 0, d = 0; int m = 0;
            if(kind[i] > 0){ Color q = color(world.tiles.geti(i).floor()); r = q.r; g = q.g; b = q.b; d = depth[i]; m = 1; }
            else{ //물가 땅 칸: 이웃 유체의 색과 깊이를 이어받는다
                for(Point2 p : Geometry.d8){ int nx = x + p.x, ny = y + p.y; if(nx < 0 || ny < 0 || nx >= w || ny >= h) continue; int j = nx + ny * w; if(kind[j] <= 0) continue; Color q = color(world.tiles.geti(j).floor()); r += q.r; g += q.g; b += q.b; d += depth[j]; if(m++ == 0){ kind[i] = (byte)-kind[j]; shine[i] = shine[j]; } }
                if(m == 0) continue;
            }
            pix.setRaw(x, y, Color.rgba8888(r / m, g / m, b / m, d / m / 8f)); int k = y / chunk * cw + x / chunk; if(chunks[k] == null) chunks[k] = new IntSeq(); chunks[k].add(i);
        }
        for(int k = 0; k < chunks.length; k++){ IntSeq l = chunks[k]; if(l == null || l.size < chunk * chunk) continue; boolean one = true; int f = l.first(); for(int q = 0; q < l.size && one; q++){ int i = l.items[q]; one = kind[i] == kind[f] && kind[i] > 0 && depth[i] == depth[f] && shine[i] == shine[f] && even(i % w, i / w); } whole[k] = one; }
        if(tone != null) tone.dispose(); tone = new Texture(pix); tone.setFilter(Texture.TextureFilter.linear); pix.dispose();
    }

    static Color color(Floor f){ return f instanceof ShallowLiquid s && s.liquidBase != null ? s.liquidBase.mapColor : f.mapColor; }

    /** 유체 층만 따로 그려 물가 모양을 얻는다. 위에서 본 카메라 상태에서 부른다. */
    public void capture(Mesh quad, Basin b, float size){
        if(dirty || w != world.width() || h != world.height()) scan(); if(!any) return;
        boolean anim = renderer.animateWater; renderer.animateWater = false; b.pool.begin(Color.clear); var fr = renderer.blocks.floor;
        try{
            Blending.normal.apply(); fr.beginDraw();
            for(CacheLayer l : CacheLayer.all) if(l.liquid && l != CacheLayer.mud) fr.drawLayer(l);
            erase.apply(); for(CacheLayer l : CacheLayer.all) if((!l.liquid || l == CacheLayer.mud) && l != CacheLayer.walls) fr.drawLayer(l);
        }finally{ renderer.animateWater = anim; Blending.normal.apply(); Draw.flush(); b.pool.end(); }
        float st = 1.3f / 2.6f / size; Gl.disable(Gl.blend); Gl.disable(Gl.depthTest); spread.bind(); spread.setUniformi("u_tex", 0);
        b.half.begin(); b.pool.getTexture().bind(0); spread.setUniformf("u_first", 1f); spread.setUniformf("u_step", st, 0f); quad.render(spread, Gl.triangles, 0, 6); b.half.end();
        b.shore.begin(); b.half.getTexture().bind(0); spread.setUniformf("u_first", 0f); spread.setUniformf("u_step", 0f, st); quad.render(spread, Gl.triangles, 0, 6); b.shore.end();
        Gl.enable(Gl.blend); Blending.normal.apply();
    }

    /** reach: 이보다 먼 곳은 그리지 않는다. near: 카메라 둘레의 촘촘한 땅 그림이 덮는 네모. 여기를 벗어나는 것은 맵 전체 그림으로 그린다(null이면 모두 안에 있다) */
    public void gather(Cam3D cam, int tx0, int ty0, int tx1, int ty1, float lod, float reach, Scene.Plot near){
        for(FloatSeq s : top) s.clear(); for(FloatSeq s : thick) s.clear(); for(FloatSeq s : low) s.clear(); glowing = false; if(!any) return;
        for(int cy = Math.max(ty0 / chunk, 0); cy <= Math.min(ty1 / chunk, ch - 1); cy++) for(int cx = Math.max(tx0 / chunk, 0); cx <= Math.min(tx1 / chunk, cw - 1); cx++){
            IntSeq l = chunks[cy * cw + cx]; float mx = (cx + 0.5f) * chunk * 8f - 4f, my = (cy + 0.5f) * chunk * 8f - 4f, off = dst(mx - cam.eye.x, my - cam.eye.y, cam.eye.z); if(l == null || off > reach + 96f + cam.eye.z || !cam.cam.frustum.containsSphere(mx, my, 0f, 92f)) continue;
            float e = chunk * 4f; int out = near != null && (mx - e < near.ax || my - e < near.ay || mx + e > near.ax + near.size || my + e > near.ay + near.size) ? 4 : 0;
            if(whole[cy * cw + cx] && off - 92f > lod * 1.6f){ int i = l.first(), k = kind[i] - 1; if(k == molten || k == cold || shine[i] > 0.01f) glowing = true; push(low[out + 3], mx, my, k + 8 * chunk, shine[i]); push((k == water ? top : thick)[out + 3], mx, my, k + 8 * chunk, shine[i]); continue; } //멀리 있는 넓은 수면은 한 장으로
            for(int q = 0; q < l.size; q++){
                int i = l.items[q], x = i % w, y = i / w; float px = x * 8f, py = y * 8f; if(!cam.cam.frustum.containsSphere(px, py, -2f, 8f)) continue;
                float d = dst(px - cam.eye.x, py - cam.eye.y, cam.eye.z); int g = d < lod * 0.7f ? 0 : d < lod * 1.6f ? 1 : 2; int k = Math.abs(kind[i]) - 1; boolean flat = kind[i] > 0 && even(x, y); if(k == molten || k == cold || shine[i] > 0.01f) glowing = true;
                push(low[out + (flat ? 3 : g)], px, py, k, shine[i]); push((k == water ? top : thick)[out + g], px, py, k, shine[i]);
            }
        }
    }
    private static float dst(float a, float b, float c){ return Mathf.sqrt(a * a + b * b + c * c); }
    private boolean even(int x, int y){ int i = x + y * w; for(Point2 p : Geometry.d8){ int nx = x + p.x, ny = y + p.y; if(nx < 0 || ny < 0 || nx >= w || ny >= h) continue; int j = nx + ny * w; if(kind[j] != kind[i] || depth[j] != depth[i]) return false; } return true; }
    private static void push(FloatSeq s, float a, float b, float c, float d){ s.add(a, b, c, d); }

    public boolean isEmpty(){ for(FloatSeq s : top) if(!s.isEmpty()) return false; for(FloatSeq s : thick) if(!s.isEmpty()) return false; return true; }

    /** 이 판(0 카메라 둘레, 1 그 너머)으로 그릴 유체가 없는지 */
    public boolean none(int part){ for(int i = part * 4; i < part * 4 + 4; i++) if(!top[i].isEmpty() || !thick[i].isEmpty()) return false; return true; }

    /** 셰이더는 이미 묶여 있어야 한다. */
    public int draw(Shader s, boolean floor, int part){
        FloatSeq[] l = floor ? low : s == plain ? top : thick; int tris = 0; int p = s.getAttributeLocation("a_pos"), t = s.getAttributeLocation("i_t"); s.setUniformf("u_bed", floor ? 1f : 0f);
        Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        for(int i = 0; i < 4; i++){
            FloatSeq d = l[part * 4 + i]; if(d.isEmpty()) continue; if(buf.capacity() < d.size) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(d.size)); Gpu.clear(buf); buf.put(d.items, 0, d.size); Gpu.flip(buf);
            Gl.bindBuffer(Gl.arrayBuffer, grid[i]); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 2, Gl.floatV, false, 8, 0);
            Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, d.size * 4, buf, Gl.streamDraw); Gl.enableVertexAttribArray(t); Core.gl30.glVertexAttribDivisor(t, 1); Gl.vertexAttribPointer(t, 4, Gl.floatV, false, 16, 0);
            Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, count[i], d.size / 4); tris += count[i] / 3 * (d.size / 4);
        }
        Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); return tris;
    }
}
