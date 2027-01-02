package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.*;
import mindustry.world.blocks.production.*;

import java.nio.*;

/** 연기, 먼지, 불, 불똥을 부피가 있는 덩어리로 그린다. 게임이 그린 원이나 네모 하나가 덩어리 하나이고, 개수와 자리, 크기, 색, 투명도, 시간은 게임이 준 그대로다. 속은 셰이더(puff.frag)가 입체 잡음을 따라가며 채운다. */
public class Puffs{
    static final int inst = 17, cells = 64, tex3d = 0x806F; //덩어리당 float: 중심3+반지름, 축3+반길이, 무늬 자리3+무늬 크기(불꽃은 흐름), 모양+달아오름+짙기+걸음, 색
    static final int smoke = 0, flame = 1, spark = 2, ring = 3; static final float ball = 1.5f, wide = 1.22f; //셰이더의 BALL, FIRE와 같아야 한다
    static final Blending over = new Blending(Gl.one, Gl.oneMinusSrcAlpha, Gl.one, Gl.oneMinusSrcAlpha);

    final Scene sc; final Cam3D cam; Shader shader; final Shader mix; private final FrameBuffer low = new FrameBuffer(2, 2); private float work; private boolean halved; //work: 채워야 할 점과 걸음 수의 합
    final int noise; private final int corners, stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 14);
    private float[] a = new float[inst * 256]; private long[] order = new long[256]; private int n, hot, from; public boolean on;
    private PuffKind kind; private float cx, cy, t, fin; private int id; private Object owner; private Block block; private boolean ringed; private float dim = 1f; //지금 그리는 대상, dim: 비친 건물 위라서 옅게 그릴 때의 투명도
    private static java.lang.reflect.Field anim; static{ try{ anim = Fire.class.getDeclaredField("animation"); anim.setAccessible(true); }catch(ReflectiveOperationException e){ anim = null; } }

    final IntSet cauldron = new IntSet(), misty = new IntSet(); //도가니 불꽃을 그리는 블록, 기체 입자를 그리는 블록
    private void find(Block b, Object d){ if(d instanceof mindustry.world.draw.DrawCrucibleFlame) cauldron.add(b.id); if(d instanceof mindustry.world.draw.DrawParticles) misty.add(b.id); if(d instanceof mindustry.world.draw.DrawMulti m) for(var x : m.drawers) find(b, x); }

    public Puffs(Scene sc, Cam3D cam, String vert, String frag, String quad, String mixf){
        for(Block k : mindustry.Vars.content.blocks()) try{ find(k, k.getClass().getField("drawer").get(k)); }catch(ReflectiveOperationException ignored){}
        this.sc = sc; this.cam = cam; Twins.now.add(vert, frag, s -> shader = s); mix = Gpu.shader(quad, mixf); low.getTexture().setFilter(Texture.TextureFilter.nearest); noise = volume();
        FloatBuffer b = Buffers.newFloatBuffer(12); b.put(new float[]{-1, -1, 1, -1, 1, 1, 1, 1, -1, 1, -1, -1}); Gpu.flip(b); corners = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, corners); Gl.bufferData(Gl.arrayBuffer, 48, b, Gl.staticDraw);
        stream = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, 0); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }

    // ------------------------------------------------------------ 입체 잡음

    private static float hash(int x, int y, int z, int s){ int h = x * 374761393 + y * 668265263 + z * 1274126177 + s * 1103515245; h = (h ^ h >>> 13) * 1274126177; return ((h ^ h >>> 16) & 0xffffff) / 16777216f; }
    /** 흩어 둔 점들까지의 거리로 만든 둥글둥글한 무늬(1이 봉우리). 가까운 점일수록 크게 치되 매끈하게 섞어 덩어리 사이의 골이 칼로 그은 금처럼 보이지 않게 한다. 한 변에 g칸이고 끝과 끝이 이어진다. d: 칸마다 하나씩 흩어 둔 점의 자리 */
    private static float lumps(float x, float y, float z, int g, float[] d){
        x = (x - Mathf.floor(x)) * g; y = (y - Mathf.floor(y)) * g; z = (z - Mathf.floor(z)) * g; int ix = (int)x, iy = (int)y, iz = (int)z; float sum = 0f;
        for(int k = -1; k <= 1; k++) for(int j = -1; j <= 1; j++) for(int i = -1; i <= 1; i++){
            int q = (((iz + k + g) % g * g + (iy + j + g) % g) * g + (ix + i + g) % g) * 3; float dx = ix + i + d[q] - x, dy = iy + j + d[q + 1] - y, dz = iz + k + d[q + 2] - z, w = 1f / (dx * dx + dy * dy + dz * dz + 0.05f); w *= w; sum += w * w;
        }
        return 1.05f - 1f / (float)Math.sqrt(Math.sqrt(sum));
    }
    private static float[] dots(int g, int s){ float[] d = new float[g * g * g * 3]; for(int z = 0, q = 0; z < g; z++) for(int y = 0; y < g; y++) for(int x = 0; x < g; x++) for(int k = 0; k < 3; k++) d[q++] = hash(x, y, z, s + k); return d; }
    private static float smooth(float x, float y, float z, int g, int s){
        x *= g; y *= g; z *= g; int ix = (int)x, iy = (int)y, iz = (int)z, jx = (ix + 1) % g, jy = (iy + 1) % g, jz = (iz + 1) % g; float fx = x - ix, fy = y - iy, fz = z - iz; fx = fx * fx * (3f - 2f * fx); fy = fy * fy * (3f - 2f * fy); fz = fz * fz * (3f - 2f * fz);
        return Mathf.lerp(Mathf.lerp(Mathf.lerp(hash(ix, iy, iz, s), hash(jx, iy, iz, s), fx), Mathf.lerp(hash(ix, jy, iz, s), hash(jx, jy, iz, s), fx), fy), Mathf.lerp(Mathf.lerp(hash(ix, iy, jz, s), hash(jx, iy, jz, s), fx), Mathf.lerp(hash(ix, jy, jz, s), hash(jx, jy, jz, s), fx), fy), fz);
    }
    /** r: 연기의 둥근 요철, g b a: 불꽃을 세 방향으로 미는 부드러운 흐름 */
    private static ByteBuffer mould(){
        int c = cells; float[][] v = new float[4][c * c * c]; float[] d4 = dots(4, 11), d8 = dots(8, 31), d16 = dots(16, 51);
        for(int z = 0, i = 0; z < c; z++) for(int y = 0; y < c; y++) for(int x = 0; x < c; x++, i++){
            float px = (x + 0.5f) / c, py = (y + 0.5f) / c, pz = (z + 0.5f) / c; float wx = px + smooth(px, py, pz, 3, 201) * 0.2f, wy = py + smooth(px, py, pz, 3, 301) * 0.2f, wz = pz + smooth(px, py, pz, 3, 401) * 0.2f; v[0][i] = lumps(wx, wy, wz, 4, d4) * 0.66f + lumps(wx, wy, wz, 8, d8) * 0.25f + lumps(wx, wy, wz, 16, d16) * 0.09f; //자리를 조금씩 휘어 요철의 크기가 제각각이게 한다
            for(int k = 1; k < 4; k++) v[k][i] = smooth(px, py, pz, 5, k * 97) * 0.68f + smooth(px, py, pz, 11, k * 97 + 40) * 0.32f;
        }
        ByteBuffer b = Buffers.newByteBuffer(c * c * c * 4);
        for(int k = 0; k < 4; k++){ double m = 0, s = 0; for(float f : v[k]) m += f; m /= v[k].length; for(float f : v[k]) s += (f - m) * (f - m); s = Math.sqrt(s / v[k].length); for(int i = 0; i < v[k].length; i++) b.put(i * 4 + k, (byte)(int)Mathf.clamp((float)((v[k][i] - m) / s * 0.17 + 0.5) * 255f, 0f, 255f)); } //평균 0.5, 퍼짐 0.17로 맞춘다
        return b;
    }
    /** 잡음을 만드는 데 휴대폰에서는 1초 넘게 걸리므로 게임이 켜지는 동안 옆에서 미리 만든다 */
    private static java.util.concurrent.FutureTask<ByteBuffer> cloud;
    static void prepare(){ if(cloud == null){ cloud = new java.util.concurrent.FutureTask<>(Puffs::mould); Threads.daemon("relief3d-noise", cloud); } }
    private static int volume(){
        ByteBuffer b; int c = cells; prepare(); try{ b = cloud.get(); }catch(Exception e){ throw new RuntimeException(e); }
        int id = Gl.genTexture(); Gl.activeTexture(Gl.texture0 + 12); Gl.bindTexture(tex3d, id); Core.gl30.glTexImage3D(tex3d, 0, 0x8058, c, c, c, 0, Gl.rgba, Gl.unsignedByte, b);
        Gl.texParameteri(tex3d, Gl.textureMinFilter, Gl.linearMipmapNearest); Gl.texParameteri(tex3d, Gl.textureMagFilter, Gl.linear); Gl.texParameteri(tex3d, Gl.textureWrapS, Gl.repeat); Gl.texParameteri(tex3d, Gl.textureWrapT, Gl.repeat); Gl.texParameteri(tex3d, 0x8072, Gl.repeat); Gl.generateMipmap(tex3d); Gl.activeTexture(Gl.texture0); return id;
    }

    // ------------------------------------------------------------ 모으기

    public void clear(){ n = hot = 0; work = 0f; on = Core.settings.getBool("r3d-fx", true) && !sc.sprites.on; FloatSeq f = flown; flown = flying; flying = f; f.clear(); if(on && ++age > 240){ age = 0; IntFloatMap m = kept; kept = born; born = m; m.clear(); } }
    public boolean isEmpty(){ return n == 0; }
    int size(){ return n; }
    public boolean glowing(){ return hot > 0; }
    /** mark 뒤에 넣은 것을 옅게 한다(비친 건물의 불). */
    public void mark(){ from = n; }
    public void thin(float m){ for(int i = from * inst + 16; i < n * inst; i += inst) a[i] = Scene.fade(a[i], m); }

    private FloatSeq flying = new FloatSeq(), flown = new FloatSeq(); private IntFloatMap born = new IntFloatMap(), kept = new IntFloatMap(); private int age; //이번과 지난 프레임에 날던 총알(번호, x, y, 높이, 빠르기, 1 곡사포탄 0 그 밖의 총알 -1 꼬리를 끄는 유닛), 이펙트마다 정해 둔 높이
    void flew(int id, float x, float y, float alt, float speed, float kind){ if(!on) return; flying.add(id, x, y, alt); flying.add(speed, kind); }
    float nearZ; /** 바로 앞 프레임에 이 자리를 날던 총알의 번호와 그 높이(nearZ). 없으면 -1 */
    int near(float x, float y){ int id = -1; float best = 1e9f; for(int i = 0; i < flown.size; i += 6){ float[] f = flown.items; if(f[i + 5] < 0f) continue; float d = Mathf.dst(f[i + 1], f[i + 2], x, y); if(d < best && d < 3f + f[i + 4] * Time.delta * 1.5f){ best = d; id = (int)f[i]; nearZ = f[i + 3]; } } return id; }
    /** 이펙트가 놓일 높이. 게임에는 높이가 없으므로 총알이 남긴 것(꼬리 연기, 맞거나 터진 자리)은 그 총알이 날던 높이, 포구에서 나온 것은 총알이 나오는 높이에 맞춘다. 처음 볼 때 정하고 사라질 때까지 지킨다. */
    float height(EffectState s, float alt){
        if(!on || s.data instanceof Unit || PuffKind.of(s.effect) == null && s.effect != mindustry.content.Fx.trailFade) return alt; float z = born.get(s.id, Float.NaN); if(!Float.isNaN(z)) return z; z = kept.get(s.id, Float.NaN);
        if(Float.isNaN(z)){
            z = alt; float best = 1e9f; if(PuffKind.shot(s.effect)){ float co = Mathf.cosDeg(s.rotation), si = Mathf.sinDeg(s.rotation); for(float k = 0f; k < 40f; k += 4f){ Tile q = mindustry.Vars.world.tileWorld(s.x - co * k, s.y - si * k); if(q != null && q.build instanceof mindustry.world.blocks.defense.turrets.Turret.TurretBuild t){ z = sc.tops.get(t.block.id, 4f * sc.hs) * 0.92f; break; } } }
            else for(FloatSeq l : new FloatSeq[]{flying, flown}) for(int i = 0; i < l.size; i += 6){ float[] f = l.items; if(f[i + 5] < 0f && s.effect != mindustry.content.Fx.trailFade) continue; float d = Mathf.dst(f[i + 1], f[i + 2], s.x, s.y); if(d < best && d < 3f + f[i + 4] * Time.delta * (l == flying ? 0.5f : 1.5f)){ best = d; z = s.effect == mindustry.content.Fx.trailFade ? f[i + 3] : f[i + 5] > 0f && PuffKind.of(s.effect) != PuffKind.trail && f[i + 3] < sc.flyZ ? alt : Math.max(alt, f[i + 3]); } }
        }
        born.put(s.id, z); return z;
    }

    /** 이제부터 들어오는 그림의 주인을 정한다. */
    void begin(int what, Block block, Object owner, float x, float y){
        kind = null; this.owner = owner; this.block = block; cx = x; cy = y; t = fin = 0f; id = 0; ringed = false; dim = 1f; if(!on) return; if(what == Scene.effect) dim = sc.see.thin(x, y);
        if(owner instanceof EffectState s){ kind = PuffKind.of(s.effect); t = s.time; fin = s.lifetime <= 0f ? 0f : Mathf.clamp(s.time / s.lifetime); id = s.id; }else if(owner instanceof Entityc e) id = e.id();
    }

    /** 이 그림이 연기나 불이면 덩어리로 바꾸고 true. z: 평면으로 그렸다면 놓였을 높이 */
    boolean take(int what, Cmd c, float z, boolean hearth){
        Reliefs.Entry e = c.e; boolean circle = c.rect && e != null && e.name.equals("circle"), white = c.rect && e != null && e.name.equals("white");
        if(what == Scene.build){
            if(circle && c.blend != Blending.additive && block != null && misty.contains(block.id)){ float r = Math.abs(c.w) / 2f; if(r > 0.03f) add(c.x, c.y, z + r * 0.6f, r * ball, 0f, 0f, 1f, r * ball, id * 0.377f % 1f + c.order * 0.37f, c.order * 0.23f, -Time.time * 0.0012f % 16f, 0.175f * Mathf.sqrt(r), smoke, 0f, PuffKind.steam.dense, c.color); return true; } //그릇 속을 도는 기체
            if(c.layer >= Layer.power - 0.5f || !hearth && !(block instanceof Incinerator) && !(c.blend == Blending.additive && block != null && (sc.lib.fire.contains(block.id) || cauldron.contains(block.id)))) return false;
            if(circle){ float r = Math.abs(c.w) / 2f; flame(c.x, c.y, z, 0f, 0f, 1f, r * 0.95f, r * 2.7f, c.color, id, r, Time.time, 0.72f); return true; }
            if(c.blend != Blending.additive) return false; float dx = c.x - cx, dy = c.y - cy;
            if(white){ streak(c, dx, dy, z + 0.4f, 0.22f, 0.22f, 0f); return true; } //화구에서 튀는 불똥
            if(e != null && e.name.contains("-plasma-")){ float r = Math.abs(c.w) / 2f; ring(c.x, c.y, z, r * 0.79f, r * 0.17f, Math.max(shaft(r * 0.79f) * 0.8f - z, r * 0.3f), (float)Math.atan2(c.m10, c.m00), id + c.order * 0.31f, c.color); return true; } //그림에서 고리는 안쪽 0.58부터 바깥 끝까지다
            if(!c.rect){ if(!ringed){ float r = Mathf.dst(c.q[0], c.q[1], cx, cy), q = Mathf.dst(c.q[18], c.q[19], cx, cy); float w = Math.abs(q - r); ring(cx, cy, z, (r + q) / 2f, w * 0.75f, w * 1.8f, Time.time * 0.02f, id, c.q[2]); } ringed = true; return true; } //선을 이어 그린 고리는 한 번만
            return false;
        }
        if(what == Scene.unit && circle && owner instanceof Unit u) return engine(c, u); if(what == Scene.bullet && circle && owner instanceof Bullet b && b.type instanceof mindustry.entities.bullet.FireBulletType){ add(c.x, c.y, z, Math.abs(c.w) / 2f * ball, 0f, 0f, 1f, Math.abs(c.w) / 2f * ball, id * 0.377f % 1f, id * 0.619f % 1f, b.time * 0.012f, 0.3f, smoke, heat(c.color), 3.2f, c.color); return true; } //튀는 불덩이
        if(what != Scene.effect) return false;
        int f = Blaze.frame(e); if(f >= 0){ float fr = f; try{ if(owner instanceof Fire q && anim != null) fr = anim.getFloat(q); else if(owner instanceof EffectState s) fr = s.rotation + fin * Blaze.frames; }catch(IllegalAccessException x){ anim = null; } Blaze.add(this, c, fr, z, Scene.alpha(c.color), id); return true; }
        if(kind == null) return false;
        float dx = c.x - cx, dy = c.y - cy, d = Mathf.len(dx, dy), an = d < 0.05f ? 0f : (float)Math.atan2(dy, dx), h = 0.5f + 0.5f * Mathf.sin(an * 7.3f + id * 1.93f), up = kind.rise(t, fin, d, h); //방향은 입자마다 평생 같으므로 무늬와 높이를 여기서 고른다
        if(white && Math.abs(Math.abs(c.w) - Math.abs(c.h)) > 0.01f){ streak(c, dx, dy, z + 0.6f, kind.fan * (0.3f + 1.4f * h), kind.fan * (0.3f + 1.4f * h), kind.rise(t, fin, 0f, h)); return true; } //가운데서 튀는 선은 불똥
        float[] q = c.q; if(!c.rect && q[12] == q[18] && q[13] == q[19]){ //총구 불꽃: 세모의 밑변에서 뾰족한 끝으로 뻗는다
            float bx = (q[0] + q[12]) / 2f, by = (q[1] + q[13]) / 2f, ax = q[6] - bx, ay = q[7] - by, l = Mathf.len(ax, ay), w = Mathf.dst(q[0], q[1], q[12], q[13]) / 2f; if(l < 0.05f || w < 0.05f) return true;
            flame(bx, by, z + w, ax / l, ay / l, 0f, w, l, q[2], id, w, t, 0.6f); return true;
        }
        float r; if(circle) r = Math.abs(c.w) / 2f; else if(white) r = Math.abs(c.w) * 0.564f; else if(!c.rect && square(q)) r = Mathf.dst(q[0], q[1], q[6], q[7]) * 0.564f; else return false; //네모는 넓이가 같은 원으로 친다
        if(r < 0.03f) return true; float w = PuffKind.stray(((EffectState)owner).effect) ? 2f : 16f; //가까운 방향으로 나란히 가는 입자끼리도 무늬가 다르게
        if(kind == PuffKind.fire){ flame(c.x, c.y, z + PuffKind.lick(fin), 0f, 0f, 1f, r * 1.2f, r * 3.2f, c.color, id, 1.5f, Time.time, 1f); return true; }
        add(c.x, c.y, z + r * 0.7f + up, r * ball, 0f, 0f, 1f, r * ball, Mathf.cos(an * w + id * 0.73f) * 1.7f, Mathf.sin(an * w * 1.3f + id * 1.37f) * 1.9f, id * 0.377f % 1f - t * 0.0022f, 0.175f * Mathf.sqrt(Math.min(r, 16f)), smoke, kind.heat < 0f ? heat(c.color) : kind.heat, kind.dense * Mathf.clamp(r / 1.6f, 0.45f, 1f), c.color); //작은 덩어리는 그만큼 얇아 비쳐 보인다
        return true;
    }
    /** 유닛 엔진: 게임은 바깥 원과, 지름이 절반이고 몸 쪽으로 조금 옮긴 흰 원을 잇달아 그린다. 두 원의 중심을 이은 방향으로 불을 뿜는다. */
    private boolean engine(Cmd c, Unit u){
        Seq<Cmd> l = sc.cap.cmds; int i = l.indexOf(c, true); float r = Math.abs(c.w) / 2f; if(r < 0.05f) return false; boolean in = false; Cmd o = i + 1 < l.size ? l.items[i + 1] : null; if(!pair(c, o)){ o = c; c = i > 0 ? l.items[i - 1] : null; in = true; if(!pair(c, o)) return false; }
        float big = Math.abs(c.w) / 2f, dx = (c.x - o.x) / big * 4f, dy = (c.y - o.y) / big * 4f, z = u.elevation * sc.flyZ + 2.2f * sc.hs / Scene.tall;
        //圆形尾焰（像原版）：球状光团贴在喷口，不再拉成长条
        float ex = c.x - dx * big * 1.1f, ey = c.y - dy * big * 1.1f, size = r * (in ? 1.35f : 1.8f);
        add(ex, ey, z, size, 0f, 0f, 1f, size * 0.9f, ex * 0.02f + id * 0.377f % 1f, ey * 0.02f + id * 0.619f % 1f, 0f, Time.time * 0.05f % 64f, flame, 0.3f, 1.6f, in ? o.color : c.color); return true;
    }
    private static boolean pair(Cmd a, Cmd b){ return a != null && b != null && a.rect && b.rect && a.tex == b.tex && a.u == b.u && a.v == b.v && Math.abs(b.w - a.w / 2f) < 0.01f && Math.abs(Mathf.dst(a.x, a.y, b.x, b.y) - Math.abs(a.w) / 8f) < 0.05f + a.w * 0.01f; }

    /** 게임이 준 색이 불빛에 가까운 정도. 회색이면 0 */
    static float heat(float color){ int i = Float.floatToRawIntBits(color); float r = (i & 255) / 255f, g = (i >> 8 & 255) / 255f, b = (i >> 16 & 255) / 255f, m = Math.max(r, Math.max(g, b)); return m <= 0f || b > r ? 0f : Mathf.clamp(((m - Math.min(r, Math.min(g, b))) / m - 0.10f) * 1.8f); }
    static boolean square(float[] q){ float a = Mathf.dst(q[0], q[1], q[6], q[7]), b = Mathf.dst(q[6], q[7], q[12], q[13]), c = Mathf.dst(q[12], q[13], q[18], q[19]); return a > 0.01f && Math.abs(a - b) < a * 0.05f && Math.abs(a - c) < a * 0.05f; }

    /** 불똥: 게임이 그은 선을 따라 가는 줄기를 세운다. 가운데(dx dy만큼 떨어진 곳)에서 멀수록 높다. k0 k1: 기울기, up: 더 올릴 높이 */
    private void streak(Cmd c, float dx, float dy, float z, float k0, float k1, float up){
        float l = Math.abs(c.w) / 2f, w = Math.abs(c.h) / 2f, ax = c.m00 * l, ay = c.m10 * l, z0 = Mathf.len(dx - ax, dy - ay) * k0, z1 = Mathf.len(dx + ax, dy + ay) * k1, k = Mathf.sqrt(ax * ax + ay * ay + (z1 - z0) * (z1 - z0) / 4f);
        if(k > 0.02f && w > 0.02f) add(c.x, c.y, z + up + (z0 + z1) / 2f, w * 1.25f, ax / k, ay / k, (z1 - z0) / 2f / k, k * 1.25f, 0f, 0f, 0f, 0f, spark, 1f, 1f, c.color);
    }
    /** 불 고리. r: 고리 반지름, w: 굵기의 절반, h: 밑바닥 z에서 솟는 높이 */
    private void ring(float x, float y, float z, float r, float w, float h, float turn, float seed, float color){ add(x, y, z + h * 0.5f, r + w * 1.6f, 0f, 0f, 1f, h * 0.78f, seed * 0.377f % 1f, seed * 0.619f % 1f, -Time.time * 0.004f % 16f, turn, ring, 1f, r, color); }
    /** 몸통에 난 고리 모양 구덩이의 깊이: 반지름 r 둘레 안팎에서 낮은 쪽 테두리의 높이 */
    private float shaft(float r){
        Relief h = block == null ? null : sc.lib.byName.get(block.name); if(h == null || !h.solid) return 0f; float in = 0f, out = 0f; for(int i = 0; i < 8; i++) for(float k = 2f; k < 20f; k += 2f){ float co = Mathf.cosDeg(i * 45f + 22f), si = Mathf.sinDeg(i * 45f + 22f), a = r * 4f - k * 2f, b = r * 4f + k * 2f; in = Math.max(in, h.at(h.w / 2f + co * a, h.h / 2f + si * a)); out = Math.max(out, h.at(h.w / 2f + co * b, h.h / 2f + si * b)); } return Math.min(in, out) * sc.hs;
    }
    /** 불꽃 하나. n: 뻗는 방향, r: 밑동 반지름, h: 길이, wave: 일렁이는 무늬의 크기를 정하는 반지름, time: 무늬가 흐르는 시계, rough: 일렁이는 정도(1이면 모닥불, 작으면 곧게 뿜는 불) */
    void flame(float x, float y, float z, float nx, float ny, float nz, float r, float h, float color, float id, float wave, float time, float rough){
        x += nx * h * 0.42f; y += ny * h * 0.42f; z += nz * h * 0.42f; float k = 0.35f / wave; add(x, y, z, r * wide, nx, ny, nz, h * 0.53f, x * k + id * 0.377f % 1f, y * k + id * 0.619f % 1f, z * k, time * 0.022f % 64f, flame, rough, k, color);
    }

    void add(float x, float y, float z, float r, float nx, float ny, float nz, float len, float sx, float sy, float sz, float flow, int form, float heat, float dense, float color){
        float far = Mathf.sqrt(Mathf.dst2(x, y, cam.eye.x, cam.eye.y) + (z - cam.eye.z) * (z - cam.eye.z)); if(!cam.cam.frustum.containsSphere(x, y, z, Math.max(r, len))) return;
        if((n + 1) * inst > a.length) a = java.util.Arrays.copyOf(a, a.length * 2); if(n >= order.length) order = java.util.Arrays.copyOf(order, order.length * 2); float px = r / (far * pix()); int i = n * inst;
        a[i] = x; a[i + 1] = y; a[i + 2] = z; a[i + 3] = r; a[i + 4] = nx; a[i + 5] = ny; a[i + 6] = nz; a[i + 7] = len; a[i + 8] = sx; a[i + 9] = sy; a[i + 10] = sz; a[i + 11] = flow; a[i + 12] = form; a[i + 13] = heat; a[i + 14] = dense; a[i + 15] = (px < 5f ? 4 : px < 24f ? 6 : px < 90f ? 8 : 11) * (form == ring ? 2 : 1); a[i + 16] = dim < 1f ? Scene.fade(color, dim) : color; work += 4f * px * px * Math.max(len / r, 1f) * a[i + 15];
        order[n++] = (long)Float.floatToIntBits(far) << 32 | i; if(heat > 0.02f) hot++;
    }
    private float pix(){ return 2f * 0.41421f / Scene.lines(); }

    // ------------------------------------------------------------ 그리기

    /** 먼 것부터 늘어놓아 올린다. 빛나는 것은 번짐에 한 번 더 쓰도록 뒤에 따로 모은다. */
    void upload(){
        if(n == 0) return; java.util.Arrays.sort(order, 0, n); int need = (n + hot) * inst; if(buf.capacity() < need) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(need)); Gpu.clear(buf);
        for(int k = n - 1; k >= 0; k--) buf.put(a, (int)order[k], inst); if(hot > 0) for(int k = n - 1; k >= 0; k--) if(a[(int)order[k] + 13] > 0.02f) buf.put(a, (int)order[k], inst); Gpu.flip(buf);
        Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, need * 4, buf, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }

    /** 지금까지 그린 장면 위에 얹는다. 큰 덩어리가 화면을 많이 덮으면 절반 크기로 그린 뒤 깊이를 보고 늘려 붙인다. w h: 장면의 크기 */
    void paint(int w, int h){
        if(n == 0) return; float load = work / (w * h); halved = h > Scene.lines() * 1.5f || load > (halved ? 1.8f : 3f);
        sc.back2.depth(); target(); sc.back2.bind(6, 7); if(!halved){ Gl.enable(Gl.depthTest); draw(w, h, false); return; }
        int lw = Math.max(w / 2, 1), lh = Math.max(h / 2, 1); if(low.getWidth() != lw || low.getHeight() != lh){ low.resize(lw, lh); low.getTexture().setFilter(Texture.TextureFilter.nearest); target(); }
        low.bind(); Gl.viewport(0, 0, lw, lh); Gl.clearColor(0f, 0f, 0f, 0f); Gl.clear(Gl.colorBufferBit); Gl.disable(Gl.depthTest); draw(lw, lh, false);
        target(); Gl.viewport(0, 0, w, h); over.apply(); mix.bind(); low.getTexture().bind(0); mix.setUniformi("u_tex", 0); mix.setUniformi("u_zbuf", 7); mix.setUniformf("u_lens", cam.cam.near, cam.cam.far, 0f, 0f); mix.setUniformf("u_low", lw, lh); sc.ground.render(mix, Gl.triangles, 0, 6); Blending.normal.apply(); Gl.enable(Gl.depthTest);
    }
    private void target(){ if(sc.ms) sc.canvas.bind(); else sc.scene.bind(); }

    /** w h: 지금 그리는 화면의 크기. glow: 번짐 화면에 빛나는 것만 더한다 */
    void draw(int w, int h, boolean glow){
        int cnt = glow ? hot : n; if(cnt == 0) return; Shader s = shader; s.bind(); sc.common(s); Gl.activeTexture(Gl.texture0 + 12); Gl.bindTexture(tex3d, noise); Gl.activeTexture(Gl.texture0);
        s.setUniformi("u_noise", 12); s.setUniformi("u_zbuf", 7); s.setUniformf("u_lens", cam.cam.near, cam.cam.far, 1f / w, 1f / h); s.setUniformf("u_front", cam.dir.x, cam.dir.y, cam.dir.z); s.setUniformf("u_toSun", sc.toSun.x, sc.toSun.y, sc.toSun.z); s.setUniformf("u_glow", glow ? 1f : 0f); s.setUniformf("u_pix", pix()); s.setUniformf("u_dark", sc.airVeil);
        Gl.depthMask(false); over.apply();
        Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        int p = s.getAttributeLocation("a_pos"); Gl.bindBuffer(Gl.arrayBuffer, corners); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 2, Gl.floatV, false, 8, 0);
        Gl.bindBuffer(Gl.arrayBuffer, stream); String[] names = {"i_a", "i_b", "i_c", "i_d", "i_col"}; int at = glow ? n * inst * 4 : 0;
        for(int k = 0; k < 5; k++){ int l = s.getAttributeLocation(names[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); if(k == 4) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, at + 64); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, at + k * 16); }
        Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, 6, cnt); Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Blending.normal.apply();
    }
}
