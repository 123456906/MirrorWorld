package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.entities.*;
import mindustry.entities.bullet.*;
import mindustry.gen.*;
import mindustry.graphics.*;

import java.nio.*;

/** 총알, 포탄, 미사일, 레이저탄, 액체탄, 꼬리, 번개를 입체로 그린다. 자리, 크기, 각도, 색은 게임이 그리는 그림에서 되찾는다. 게임의 그림은 바탕과 앞의 두 겹짜리 윤곽이므로, 그 윤곽을 부풀려 몸통을 만든다. 바로 위에서 보면 윤곽이 원본과 같고, 다른 모드의 총알도 같은 길로 입체가 된다. */
public class Bolts{
    static final int inst = 22, body = 0, drop = 1, spike = 2, rod = 3, flame = 4; //하나당 float: 중심3+두께의 절반, 앞뒤 축3(반길이만큼)+폭의 절반, 그림 자리2+종류+씨앗, 달아오름+비추는 거리+혼자인 방울이거나 포탄인지+재질, 전기+충격+알갱이+신호, 바탕색, 앞색
    static final int lamps = 150; //둘레를 비추는 총알의 수. 가까운 것부터다
    static final int cell = 64, side = 8; //부풀린 윤곽 한 장의 크기, 한 줄에 담는 수
    static class Mould{ int at = -1; float fx, fy, half; } //fx fy: 가장 두꺼운 곳의 두께를 그림의 폭과 길이에 견준 것, half: 가장 넓은 줄의 반폭
    final Scene sc; final Cam3D cam; Shader shader, lamp, tape; private final int cube, stream, vao, strip, tapeVao; private int sheet; private final ObjectMap<Texture, LongMap<Mould>> moulds = new ObjectMap<>(); private int made;
    private FloatBuffer buf = Buffers.newFloatBuffer(1 << 10), tapes = Buffers.newFloatBuffer(1 << 12); private float[] a = new float[inst * 64]; private long[] order = new long[64]; private int n; private final FloatSeq t = new FloatSeq(); private boolean on;

    Bolts(Scene sc, Cam3D cam, String vert, String frag, String tapeVert, String tapeFrag){
        this.sc = sc; this.cam = cam; Twins.now.add(vert, frag, s -> shader = s); Twins.now.add("#define LAMP\n" + vert, "#define LAMP\n" + frag, s -> lamp = s); Twins.now.add(tapeVert, tapeFrag, s -> tape = s); cube = Waves.cube(); stream = Gl.genBuffer(); strip = Gl.genBuffer(); IntBuffer i = Buffers.newIntBuffer(2); Core.gl30.glGenVertexArrays(2, i); vao = i.get(0); tapeVao = i.get(1);
    }
    void clear(){ n = 0; t.clear(); on = !sc.sprites.on && Core.settings.getBool("r3d-fx", true); }
    boolean isEmpty(){ return n == 0 && t.isEmpty(); }
    int size(){ return n; }

    // ------------------------------------------------------------ 윤곽 부풀리기

    /** 두 겹의 윤곽을 부풀려 둔 것. 새로 만들 자리가 없으면 null */
    private Mould mould(Cmd back, Cmd front){
        LongMap<Mould> m = moulds.get(back.tex, LongMap::new); long k = Reliefs.key(back.tex, back.u, back.v, back.u2, back.v2) * 31 + Reliefs.key(front.tex, front.u, front.v, front.u2, front.v2); Mould o = m.get(k); if(o != null) return o.at < 0 ? null : o;
        m.put(k, o = new Mould()); if(made >= side * side) return null; float[] b = shape(back), f = back == front ? b : shape(front); if(b == null || f == null) return null; //shortcut: 64가지까지 담는다. 넘친 총알은 예전처럼 납작하다
        int w = cell, all = w * w; for(int i = 0; i < all; i++) b[i] = i % w == 0 || i % w == w - 1 || i / w == 0 || i / w == w - 1 ? 0f : Math.max(b[i], f[i]); /* 네모를 꽉 채운 그림도 가장자리가 있게 한다 */ float[] u = new float[all], far = away(b, w, false), deep = away(b, w, true); float most = 0f, thick = 0f; float pw = Math.abs(back.u2 - back.u) * back.tex.width, ph = Math.abs(back.v2 - back.v) * back.tex.height;
        for(int r = 0; r < 260; r++) for(int c = 0; c < 2; c++) for(int y = 1; y < w - 1; y++) for(int x = 1 + (y + c & 1); x < w - 1; x += 2){ int i = y * w + x; if(b[i] > 0.5f) u[i] += 1.9f * ((u[i - 1] + u[i + 1] + u[i - w] + u[i + w] + 4f) / 4f - u[i]); } //넓이의 휨이 고른 막(∇²u = -4): 둥근 윤곽은 공이 되고, 십자와 고리도 매끈하게 부푼다
        for(int i = 0; i < all; i++){ most = Math.max(most, u[i]); thick = Math.max(thick, deep[i]); } if(most <= 0f) return null;
        float[] fin = away(f, w, true), fout = away(f, w, false); for(int i = 0; i < all; i++){ u[i] = b[i] > 0.5f ? 0.25f + 0.75f * u[i] / most : 0.25f - far[i] * 0.03f; f[i] = 0.5f + (fin[i] - fout[i]) / 24f; } //앞 그림은 경계까지의 거리로 담아, 셰이더가 번지는 정도를 고르게 한다
        ByteBuffer p = Buffers.newByteBuffer(all * 4); for(int i = 0; i < all; i++){ p.put(i * 4, (byte)(int)Mathf.clamp(soft(u, i, w) * 255f, 0f, 255f)); p.put(i * 4 + 1, (byte)(int)Mathf.clamp(soft(f, i, w) * 255f, 0f, 255f)); p.put(i * 4 + 3, (byte)255); }
        for(int y = 0; y < w; y++){ int c = 0; for(int x = 0; x < w; x++) if(b[y * w + x] > 0.5f) c++; o.half = Math.max(o.half, c / 2f / w); } o.at = made++; o.fx = thick / w * pw / Math.max(pw, 1f); o.fy = thick / w * ph / Math.max(ph, 1f); Gl.activeTexture(Gl.texture0);
        if(sheet == 0){ sheet = Gl.genTexture(); Gl.bindTexture(Gl.texture2d, sheet); Gl.texImage2D(Gl.texture2d, 0, Gl.rgba, cell * side, cell * side, 0, Gl.rgba, Gl.unsignedByte, null); for(int q : new int[]{Gl.textureMinFilter, Gl.textureMagFilter}) Gl.texParameteri(Gl.texture2d, q, Gl.linear); for(int q : new int[]{Gl.textureWrapS, Gl.textureWrapT}) Gl.texParameteri(Gl.texture2d, q, Gl.clampToEdge); }
        Gl.bindTexture(Gl.texture2d, sheet); Gl.pixelStorei(Gl.unpackAlignment, 1); Gl.texSubImage2D(Gl.texture2d, 0, o.at % side * cell, o.at / side * cell, cell, cell, Gl.rgba, Gl.unsignedByte, p); return o;
    }
    /** 둘레 아홉 칸을 섞어 계단을 편다 */
    private static float soft(float[] v, int i, int w){ int x = i % w, y = i / w, l = x > 0 ? -1 : 0, r = x < w - 1 ? 1 : 0, d = y > 0 ? -w : 0, u = y < w - 1 ? w : 0; return v[i] * 0.25f + (v[i + l] + v[i + r] + v[i + d] + v[i + u]) * 0.125f + (v[i + d + l] + v[i + d + r] + v[i + u + l] + v[i + u + r]) * 0.0625f; }
    /** 그림의 불투명도를 64x64로 옮긴다. 첫 줄이 뒤쪽(그림의 아래)이다 */
    private static float[] shape(Cmd c){
        Texture g = c.tex; int x = Math.round(Math.min(c.u, c.u2) * g.width), y = Math.round(Math.min(c.v, c.v2) * g.height), w = Math.round(Math.abs(c.u2 - c.u) * g.width), h = Math.round(Math.abs(c.v2 - c.v) * g.height); if(w < 2 || h < 2 || w > 256 || h > 256) return null;
        ByteBuffer p = Buffers.newByteBuffer(w * h * 4); Gpu.read(g, x, y, w, h, p); float[] o = new float[cell * cell];
        for(int j = 0; j < cell; j++) for(int i = 0; i < cell; i++){ float s = Mathf.clamp((i + 0.5f) / cell * w - 0.5f, 0f, w - 1f), t = Mathf.clamp((1f - (j + 0.5f) / cell) * h - 0.5f, 0f, h - 1f); int a = (int)s, b = (int)t, d = Math.min(a + 1, w - 1), e = Math.min(b + 1, h - 1); o[j * cell + i] = Mathf.lerp(Mathf.lerp(al(p, b * w + a), al(p, b * w + d), s - a), Mathf.lerp(al(p, e * w + a), al(p, e * w + d), s - a), t - b); }
        return o;
    }
    private static float al(ByteBuffer p, int i){ return (p.get(i * 4 + 3) & 255) / 255f; }
    /** 윤곽 안(in)이나 밖의 점에서 경계까지의 거리 */
    private static float[] away(float[] b, int w, boolean in){
        float[] d = new float[w * w]; for(int i = 0; i < d.length; i++) d[i] = b[i] > 0.5f == in ? 1e3f : 0f;
        for(int pass = 0; pass < 2; pass++) for(int q = 0; q < d.length; q++){ int i = pass == 0 ? q : d.length - 1 - q, s = pass == 0 ? -1 : 1, x = i % w, y = i / w; boolean h = x + s >= 0 && x + s < w, v = y + s >= 0 && y + s < w; if(h) d[i] = Math.min(d[i], d[i + s] + 1f); if(v) d[i] = Math.min(d[i], d[i + s * w] + 1f); if(h && v) d[i] = Math.min(d[i], d[i + s * w + s] + 1.414f); if(v && x - s >= 0 && x - s < w) d[i] = Math.min(d[i], d[i + s * w - s] + 1.414f); }
        return d;
    }

    // ------------------------------------------------------------ 모으기

    private static final int glow = 0, fire = 1, mist = 2, volt = 3; private Kit kit; private float from, to, reach = 1f, life, grow, hx, hy, pitch, dim, far; private boolean lob, laser; private int id; //지금 다루는 총알: 두 끝의 높이, 닿는 때(수명에 대한 비율), 수명, 나아가는 방향, 오르내리는 기울기, 뒤에 남는 것의 길이
    private float alt(float time){ float f = Mathf.clamp(time / life); return Mathf.lerp(from, to, Math.min(f / reach, 1f)) + (lob ? Mathf.slope(f) * 8f : 0f); }

    /** 총알 하나의 그림을 입체로 바꾸고, 다루지 못한 것만 남긴다. 남은 것이 없으면 true */
    boolean take(Bullet b, Seq<Cmd> cs, Scene.Path path, float z){
        if(!on || b.type instanceof FireBulletType) return false; //불덩이는 Puffs가 맡는다
        from = path.from; to = path.to; reach = path.at; life = Math.max(b.lifetime, 0.01f); lob = b.type.scaleLife; laser = b.type instanceof LaserBoltBulletType; id = b.id; float r = b.rotation(), v = b.vel.len(); hx = Mathf.cosDeg(r); hy = Mathf.sinDeg(r); pitch = v < 0.2f ? 0f : Mathf.clamp((alt(b.time + 1f) - alt(b.time - 1f)) / 2f / v, -0.9f, 0.9f); dim = sc.see.thin(b.x, b.y); kit = Kit.of(b.type); far = kit.smoke + kit.flame + kit.tracer > 0f ? Math.min(v * 7f + 10f, 60f) : 0f;
        if(b.type instanceof LiquidBulletType){
            for(int i = 0; i < cs.size; i++){ Cmd c = cs.items[i]; c.e = c.rect ? sc.lib.find(c) : null; if(c.e == null || !c.e.name.equals("circle")) continue; float q = Math.abs(c.w) / 2f, l = q * (1.05f + Math.min(v * 0.08f, 0.45f)); if(kit.smoke > 0f) wake(b, v, l * 2.6f, q * 0.95f, mist, tint(c.color, 0.55f, kit.smoke)); add(c.x, c.y, z, q * 0.92f, hx, hy, pitch, l, q * 0.92f, 0f, 0f, drop, c.color, c.color, false); cs.remove(i--); }
        }
        int had = n; sweep(cs, b.x, b.y, z, v, b.trail == null ? -1f : b.time); if(n > had && v > 0.6f && b.time > 0.5f && !(b.type instanceof LiquidBulletType)) tail(b, had * inst, v); return cs.isEmpty();
    }
    /** 재료와 쓰임에 따라 뒤에 남는 것: 불을 머금은 탄은 불꼬리, 미사일은 분사 불꽃, 포탄은 연기, 빠른 탄은 예광 꼬리 */
    private void tail(Bullet b, int i, float v){
        float hh = Mathf.sqrt(a[i + 4] * a[i + 4] + a[i + 5] * a[i + 5] + a[i + 6] * a[i + 6]), w = a[i + 7], th = Math.min(w, a[i + 3]), back = a[i + 20];
        if(kit.smoke > 0f && b.trail == null) wake(b, v, hh * 1.2f + v * 7f, th * 0.75f, mist, kit.mat == Kit.oxide ? tint(back, 0.35f, 0.5f) : Tmp.c1.set(0.62f, 0.60f, 0.58f, 0.34f * kit.smoke).toFloatBits());
        if(kit.flame > 0f){ if(kit.mat == Kit.pyratite) wake(b, v, hh * 1.3f + v * 3.2f, th * 0.95f, fire, Tmp.c1.set(1f, 0.50f, 0.14f, 0.95f).toFloatBits()); else wake(b, v, hh * 0.9f + v * 1.3f, th * 0.55f, fire, kit.mat == Kit.energy ? tint(back, 0.1f, 0.9f) : kit.mat == Kit.surge ? Tmp.c1.set(1f, 0.86f, 0.42f, 0.9f).toFloatBits() : Tmp.c1.set(1f, 0.62f, 0.28f, 0.9f).toFloatBits()); }
        if(kit.tracer > 0f && b.trail == null) wake(b, v, Math.min(hh * 0.8f + v * 2.2f, 34f), th * 0.42f, glow, tint(back, kit.mat == Kit.graphite ? 0f : 0.15f, 0.62f * kit.tracer));
    }
    private static float tint(float color, float white, float alpha){ Tmp.c1.abgr8888(color); float al = Tmp.c1.a; return Tmp.c1.lerp(Color.white, white).a(al * alpha).toFloatBits(); }
    private void wake(Bullet b, float v, float l, float w, int kind, float color){
        l = Math.min(l, b.time * v); if(l < 0.2f) return; start(kind); for(int k = 0; k < 5; k++){ float f = k / 4f, s = l * (1f - f); point(b.x - hx * s, b.y - hy * s, alt(b.time - s / v), kind == mist ? w * (1.7f - 0.9f * f) : kind == fire ? w * (0.45f + 0.75f * f) : w * (0.2f + 0.8f * f), f, color); } end();
    }
    private final Kit beam = new Kit(Kit.energy, 1f), soot = new Kit(Kit.oxide, 0f), splash = new Kit(Kit.water, 0f);
    /** 게임의 효과 가운데 총알의 일부인 것(번개, 레일건, 사그라지는 꼬리) */
    boolean take(EffectState s, Seq<Cmd> cs, float z){
        if(!on) return false; id = s.id; kit = beam; hx = Mathf.cosDeg(s.rotation); hy = Mathf.sinDeg(s.rotation); pitch = far = 0f; lob = laser = false; from = to = z; reach = life = 1f; dim = sc.see.thin(s.x, s.y);
        if(s.effect == Fx.lightning && s.data instanceof Seq<?> q){ bolt(s, q, z); return true; }
        if(s.effect == Fx.trailFade && s.data instanceof Trail){ if(Kit.dull(s.color, s.rotation)) kit = soot; sweep(cs, s.x, s.y, z, 1f, 0f); return cs.isEmpty(); }
        if(s.effect == Fx.hitLiquid || s.effect == Fx.shootLiquid){ kit = splash; kit.mat = s.color.rgb888() == Liquids.cryofluid.color.rgb888() ? Kit.cryo : Puffs.heat(s.color.toFloatBits()) > 0.6f ? Kit.slag : s.color.sum() < 0.9f ? Kit.oil : Kit.water; kit.glow = kit.mat == Kit.slag ? 1f : 0f; for(int i = 0; i < cs.size; i++){ Cmd c = cs.items[i]; c.e = c.rect ? sc.lib.find(c) : null; if(c.e == null || !c.e.name.equals("circle")) continue; float q = Math.abs(c.w) / 2f, d = Mathf.dst(c.x, c.y, s.x, s.y), up = Mathf.slope(s.fin()) * (1.5f + d * 0.3f); if(q > 0.03f) add(c.x, c.y, Math.max(z + up, q), q, hx, hy, 0f, q, q, 0f, 0f, drop, c.color, c.color, true); cs.remove(i--); } return cs.isEmpty(); } //튀는 물방울: 바닥에서 조금 솟았다 떨어진다
        if(rails.contains(s.effect)){ sweep(cs, s.x, s.y, z, 1f, -1f); return cs.isEmpty(); } return false;
    }
    private static final ObjectSet<Effect> rails = ObjectSet.with(Fx.instTrail, Fx.instShoot, Fx.instHit, Fx.instBomb, Fx.railTrail, Fx.railShoot, Fx.railHit);

    private void sweep(Seq<Cmd> cs, float x, float y, float z, float v, float time){
        int k = 0; 
        for(int i = 0; i < cs.size; i++){
            Cmd c = cs.items[i], d = i + 1 < cs.size ? cs.items[i + 1] : null; if(Scene.alpha(c.color) <= 0.004f) continue; boolean plain = Scene.plain(c); float[] q = c.q;
            if(!c.rect && plain){
                if(q[12] == q[18] && q[13] == q[19]){ if(cone(q, c.color, z)) continue; }
                else if(time >= 0f){ //꼬리(꼬리가 없는 총알이 그린 다각형은 그대로 두고, 레일건 효과의 고리는 Waves에 남긴다): 이어진 네모들의 앞뒤 변 가운데가 지나온 자리다
                    int m = i + 1; while(m < cs.size && !cs.items[m].rect && Scene.plain(cs.items[m]) && cs.items[m].color == c.color && cs.items[m].layer == c.layer && !(cs.items[m].q[12] == cs.items[m].q[18] && cs.items[m].q[13] == cs.items[m].q[19]) && Mathf.dst(cs.items[m].q[0], cs.items[m].q[1], cs.items[m - 1].q[18], cs.items[m - 1].q[19]) < 0.05f) m++; //앞 네모의 끝 변에서 이어지는 것까지
                    trail(cs, i, m, x, y, z, v, time); i = m - 1; continue;
                }
            }else if(c.rect && plain && Math.max(Math.abs(c.w), Math.abs(c.h)) > Math.min(Math.abs(c.w), Math.abs(c.h)) * 1.3f){ //레이저탄의 두 줄
                boolean two = d != null && d.rect && Scene.plain(d) && Math.abs(d.x - c.x) + Math.abs(d.y - c.y) < 0.05f; boolean wide = Math.abs(c.w) >= Math.abs(c.h); float l = Math.max(Math.abs(c.w), Math.abs(c.h)) / 2f, w = Math.min(Math.abs(c.w), Math.abs(c.h)) / 2f; add(c.x, c.y, z, w, wide ? c.m00 : c.m01, wide ? c.m10 : c.m11, pitch, l, w, 0f, 0f, rod, c.color, two ? d.color : c.color, true); if(two) i++; continue;
            }else if(c.rect && !plain && laser) continue; //레이저탄 밑에 깔리는 작은 총알 그림은 두 줄에 덮인다
            else if(c.rect && !plain && c.blend != Blending.additive && c.tex != null){
                boolean two = d != null && d.rect && !Scene.plain(d) && d.tex == c.tex && Math.abs(d.x - c.x) + Math.abs(d.y - c.y) < 0.01f && Math.abs(d.w - c.w) + Math.abs(d.h - c.h) < 0.01f && d.m00 == c.m00 && d.m10 == c.m10; Mould o = mould(c, two ? d : c);
                if(o != null){ float w = Math.abs(c.w), h = Math.abs(c.h), th = kit.shell && kit.mat != Kit.blast ? o.half * w : Math.min(o.fx * w, o.fy * h); add(c.x, c.y, z, th, c.m01, c.m11, pitch, h / 2f, w / 2f, o.at % side, o.at / side, body, paint(c), paint(two ? d : c), kit.shell); if(two) i++; continue; }
            }
            cs.items[k++] = c;
        }
        cs.truncate(k);
    }
    /** 게임이 덧입힌 색까지 더한 색 */
    private static float paint(Cmd c){ float m = Scene.alpha(c.mix); if(m < 0.01f) return c.color; Tmp.c1.abgr8888(c.color); Tmp.c2.abgr8888(c.mix); float a = Tmp.c1.a; Tmp.c2.a = 1f; return Tmp.c1.lerp(Tmp.c2, m).a(a).toFloatBits(); }
    
    /** 밑변에서 끝으로 뾰족한 세모: 빛의 뿔 */
    private boolean cone(float[] q, float color, float z){
        for(int v = 0; v < 3; v++){
            int i = (v + 1) % 3 * 6, j = (v + 2) % 3 * 6, p = v * 6; float la = Mathf.dst(q[p], q[p + 1], q[i], q[i + 1]), lb = Mathf.dst(q[p], q[p + 1], q[j], q[j + 1]), w = Mathf.dst(q[i], q[i + 1], q[j], q[j + 1]) / 2f; if(Math.abs(la - lb) > 0.02f + la * 0.01f || w > la * 1.1f) continue;
            float mx = (q[i] + q[j]) / 2f, my = (q[i + 1] + q[j + 1]) / 2f, l = Mathf.dst(mx, my, q[p], q[p + 1]); if(l < 0.02f) return true; add((mx + q[p]) / 2f, (my + q[p + 1]) / 2f, z, w, (q[p] - mx) / l, (q[p + 1] - my) / l, 0f, l / 2f, w, 0f, 0f, spike, color, Tmp.c1.abgr8888(color).lerp(Color.white, 0.8f).toFloatBits(), true); return true;
        }
        return false;
    }
    /** 이어지는 불길(서블리메이트). 게임이 겹쳐 그리는 불꽃 여러 겹의 길이, 굵기, 색을 그대로 쌓고, 뿜어 나오는 자리에 게임과 같은 네 갈래 섬광을 놓는다. up: 앞으로 가며 오르내리는 기울기 */
    void jet(Bullet b, ContinuousFlameBulletType t, float z, float up, float real, float in){
        if(!on) return; kit = beam; id = b.id; hx = Mathf.cosDeg(b.rotation()); hy = Mathf.sinDeg(b.rotation()); far = 0f; dim = sc.see.thin(b.x, b.y); float sin = Mathf.sin(Time.time, t.oscScl, t.oscMag), blink = 0.9f * (1f + Mathf.absin(Time.time, 1f, 0.1f)); long key = 0L; float[] p = t.lengthWidthPans;
        for(int k = 0; k < t.colors.length && k * 3 + 2 < p.length; k++){
            float l = real * p[k * 3] * (1f - sin) / 2f, w = t.width * p[k * 3 + 1] * in * (1f + sin); int had = n; float color = Tmp.c1.set(t.colors[k]).mul(blink, blink, blink, 1f).clamp().toFloatBits(); if(l < 0.05f || w < 0.02f) continue;
            add(b.x + hx * l, b.y + hy * l, z + up * l, w, hx, hy, up, l, w, p[k * 3 + 2], k, flame, color, color, true); if(n == had) continue; if(k > 0) a[(int)order[had] + 13] = 0f; if(key == 0L) key = order[had] >>> 32; order[had] = key - k << 32 | (int)order[had]; //바깥 겹부터 차례로 그린다
        }
        if(!t.drawFlare) return; float turn = Time.time * t.flareRotSpeed + (t.rotateFlare ? b.rotation() : 0f); hx = hy = 0f;
        for(int k = 0; k < 8; k++){ boolean inner = k > 3; float an = k * 90f + 45f + turn, l = t.flareLength * (in + sin) * (inner ? t.flareInnerLenScl : 1f) / 2f, w = t.flareWidth * (inner ? t.flareInnerScl : 1f) / 2f, co = Mathf.cosDeg(an), si = Mathf.sinDeg(an); if(l > 0.05f) add(b.x + co * l, b.y + si * l, z, w, co, si, 0f, l, w, 0f, 0f, spike, inner ? Color.whiteFloatBits : t.flareColor.toFloatBits(), Color.whiteFloatBits, true); }
    }
    private final FloatSeq way = new FloatSeq();
    private void trail(Seq<Cmd> cs, int i, int m, float x, float y, float z, float v, float time){
        way.clear(); for(int k = i; k < m; k++){ float[] q = cs.items[k].q; float ax = (q[0] + q[6]) / 2f, ay = (q[1] + q[7]) / 2f, bx = (q[12] + q[18]) / 2f, by = (q[13] + q[19]) / 2f; if(k == i) way.add(ax, ay, Mathf.dst(q[0], q[1], q[6], q[7]) / 2f); way.add(bx, by, Mathf.dst(q[12], q[13], q[18], q[19]) / 2f); }
        int c = way.size / 3; float[] p = way.items; float back = 0f, color = cs.items[i].color; for(int k = 1; k < c; k++) back += Mathf.dst(p[k * 3], p[k * 3 + 1], p[k * 3 - 3], p[k * 3 - 2]); float all = Math.max(back, 0.01f); start(kit.mat == Kit.oxide || kit.mat == Kit.graphite ? mist : glow); //뒤쪽 끝부터 온다. 총알이 그 자리를 지나던 때의 높이에 둔다
        for(int k = 0; k < c; k++){ if(k > 0) back -= Mathf.dst(p[k * 3], p[k * 3 + 1], p[k * 3 - 3], p[k * 3 - 2]); point(p[k * 3], p[k * 3 + 1], time > 0f ? alt(time - back / Math.max(v, 0.3f)) : z, p[k * 3 + 2], 1f - back / all, color); } end();
    }
    /** 번개. 게임은 꺾인 선을 바닥에 눕혀 긋는다. 마디마다 높이를 흩고 가지를 친다 */
    private void bolt(EffectState s, Seq<?> q, float z){
        float out = 1f - s.fin(), w = 1.5f * out, color = Tmp.c1.set(s.color).lerp(Color.white, s.fin()).a(1f).toFloatBits(); if(w < 0.02f || q.size < 2) return; start(volt); float px = 0f, py = 0f, pz = 0f;
        for(int i = 0; i < q.size; i++){ if(!(q.get(i) instanceof Position p)) continue; float f = i / (q.size - 1f), h = Math.max(z * (1f - 0.55f * f) + (hash(s.id * 31 + i) - 0.5f) * 5.5f * Mathf.clamp(i / 2f), 0.6f); point(p.getX(), p.getY(), h, w * (1f - 0.35f * f) * (i == 0 || i == q.size - 1 ? 0.15f : 1f), f, color); px = p.getX(); py = p.getY(); pz = h; } end();
        for(int i = 1; i < q.size - 1; i++) if(hash(s.id * 17 + i * 5) < 0.45f && q.get(i) instanceof Position p && q.get(i - 1) instanceof Position o){ float an = Mathf.atan2(p.getX() - o.getX(), p.getY() - o.getY()) + (hash(s.id + i * 7) - 0.5f) * 2.4f, l = 4f + 7f * hash(s.id * 3 + i), h = Math.max(z * (1f - 0.55f * i / (q.size - 1f)) + (hash(s.id * 31 + i) - 0.5f) * 5.5f * Mathf.clamp(i / 2f), 0.6f), up = (hash(s.id * 5 + i) - 0.35f) * 8f; start(volt); for(int k = 0; k < 4; k++){ float f = k / 3f, j = (hash(s.id * 7 + i * 13 + k) - 0.5f) * 3f * (k > 0 ? 1f : 0f); point(p.getX() + Mathf.cos(an) * l * f - Mathf.sin(an) * j, p.getY() + Mathf.sin(an) * l * f + Mathf.cos(an) * j, Math.max(h + up * f, 0.4f), w * 0.55f * (1f - 0.8f * f), f, color); } end(); }
    }
    private static float hash(int s){ s = (s ^ s >>> 16) * 0x45d9f3b; s = (s ^ s >>> 16) * 0x45d9f3b; s ^= s >>> 16; return (s & 0xffffff) / 16777216f; }

    // 띠: 폭이 눈을 향하는 좁은 네모를 잇는다. 점마다 자리3, 가로 자리+세로 자리, 폭, 색, 씨앗
    private final FloatSeq line = new FloatSeq(); static final int vert = 9; private int kind;
    private void start(int k){ line.clear(); kind = k; }
    private void point(float x, float y, float z, float w, float along, float color){ line.add(x, y, z, w); line.add(along, color); }
    private void end(){
        int c = line.size / 6; float[] p = line.items; if(c < 2) return; float px = 2f * 0.41421f / Scene.lines(), lx = 0f, ly = 0f, lz = 0f; float seed = id * 0.6180339f % 1f; int first = t.size;
        for(int k = 0; k < c; k++){
            int i = k * 6, o = Math.max(k - 1, 0) * 6, e = Math.min(k + 1, c - 1) * 6; float ax = p[e] - p[o], ay = p[e + 1] - p[o + 1], az = p[e + 2] - p[o + 2], ex = cam.eye.x - p[i], ey = cam.eye.y - p[i + 1], ez = cam.eye.z - p[i + 2], sx = ay * ez - az * ey, sy = az * ex - ax * ez, sz = ax * ey - ay * ex, l = (float)Math.sqrt(sx * sx + sy * sy + sz * sz), far = (float)Math.sqrt(ex * ex + ey * ey + ez * ez);
            if(l > 1e-5f){ sx /= l; sy /= l; sz /= l; if(k > 0 && sx * lx + sy * ly + sz * lz < 0f){ sx = -sx; sy = -sy; sz = -sz; } lx = sx; ly = sy; lz = sz; }else{ sx = lx; sy = ly; sz = lz; }
            float w = Math.max(p[i + 3], px * far * 0.5f), thin = Math.min(p[i + 3] / w, 1f), m = w * 3f, color = Scene.fade(p[i + 5], thin * dim); for(int s = -1; s <= 1; s += 2){ t.add(p[i] + sx * m * s, p[i + 1] + sy * m * s, p[i + 2] + sz * m * s, s * 3f); t.add(p[i + 4], color, seed, w); t.add(kind); }
        }
        spans.add(first / vert, c);
    }
    private final IntSeq spans = new IntSeq(); private int drawn;

    /** nx ny: 앞을 보는 수평 방향, up: 기울기, hh hw: 반길이와 반폭, lone: 뒤따르는 방울이 없거나, 몸통이면 포탄인지 */
    private void add(float x, float y, float z, float th, float nx, float ny, float up, float hh, float hw, float u, float v, int form, float back, float front, boolean lone){
        float hot = kit.glow, reach = form == spike || hot < 0.12f ? 0f : Math.min(5f + th * 3.2f, 16f) * Mathf.clamp(hot * 2f, 0.4f, 1f), k = 1f / Mathf.sqrt(1f + up * up), al = nx * hx + ny * hy, rise = up * al * k, flat = Mathf.sqrt(Math.max(1f - rise * rise, 0.01f));
        if(!cam.cam.frustum.containsSphere(x, y, z, hh + hw * 2f + reach + far) || hh < 0.01f) return; if((n + 1) * inst > a.length) a = java.util.Arrays.copyOf(a, a.length * 2); if(n >= order.length) order = java.util.Arrays.copyOf(order, order.length * 2); int i = n * inst;
        a[i] = x; a[i + 1] = y; a[i + 2] = z; a[i + 3] = th; a[i + 4] = nx * flat * hh; a[i + 5] = ny * flat * hh; a[i + 6] = rise * hh; a[i + 7] = hw; a[i + 8] = u; a[i + 9] = v; a[i + 10] = form; a[i + 11] = (id * 0.6180339f + n * 0.1f) % 1f; a[i + 12] = hot; a[i + 13] = reach; a[i + 14] = lone ? 1f : 0f; a[i + 15] = kit.mat; a[i + 16] = kit.arc; a[i + 17] = al < 0.7f ? 0f : kit.shock; a[i + 18] = kit.motes; a[i + 19] = al < 0.7f && kit.mat == Kit.silicon ? 0f : kit.beacon; a[i + 20] = Scene.fade(back, dim); a[i + 21] = front;
        order[n++] = (long)Float.floatToIntBits(Mathf.dst2(x, y, cam.eye.x, cam.eye.y) + (z - cam.eye.z) * (z - cam.eye.z)) << 32 | i;
    }

    // ------------------------------------------------------------ 그리기

    void upload(){
        if(n > 0){ java.util.Arrays.sort(order, 0, n); for(int k = lamps; k < n; k++) a[(int)order[k] + 13] = 0f; if(buf.capacity() < n * inst) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(n * inst)); Gpu.clear(buf); for(int k = n - 1; k >= 0; k--) buf.put(a, (int)order[k], inst); Gpu.flip(buf); Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, n * inst * 4, buf, Gl.streamDraw); }
        drawn = 0; if(!t.isEmpty()){ int need = 0; for(int i = 1; i < spans.size; i += 2) need += (spans.items[i] - 1) * 6 * vert; if(tapes.capacity() < need) tapes = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(need)); Gpu.clear(tapes);
            for(int i = 0; i < spans.size; i += 2) for(int k = 0; k < spans.items[i + 1] - 1; k++){ int o = (spans.items[i] + k * 2) * vert; for(int q : corners) tapes.put(t.items, o + q * vert, vert); } Gpu.flip(tapes); drawn = need / vert; Gl.bindBuffer(Gl.arrayBuffer, strip); Gl.bufferData(Gl.arrayBuffer, need * 4, tapes, Gl.streamDraw); }
        spans.clear(); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }
    private static final int[] corners = {0, 1, 3, 3, 2, 0};
    private static final String[] names = {"i_a", "i_b", "i_c", "i_d", "i_e", "i_out", "i_core"}, bits = {"a_pos", "a_at", "a_col", "a_more"};

    void draw(int w, int h, boolean glow){
        if(isEmpty()) return; Gl.activeTexture(Gl.texture0 + 12); Gl.bindTexture(Puffs.tex3d, sc.puffs.noise); Gl.activeTexture(Gl.texture0); Gl.depthMask(false); Gl.disable(Gl.depthTest); Puffs.over.apply();
        if(drawn > 0){
            Shader s = tape; begin(s, w, h, glow); Core.gl30.glBindVertexArray(tapeVao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i); Gl.bindBuffer(Gl.arrayBuffer, strip);
            for(int k = 0; k < 4; k++){ int l = s.getAttributeLocation(bits[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 0); if(k == 2) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, vert * 4, 20); else Gl.vertexAttribPointer(l, k == 1 ? 2 : 3, Gl.floatV, false, vert * 4, k == 0 ? 0 : k == 1 ? 12 : 24); } Gl.drawArrays(Gl.triangles, 0, drawn);
        }
        if(n > 0 && !glow){ Gl.enable(Gl.depthTest); Gl.depthFunc(Gl.gequal); boxes(lamp, w, h, false, Math.max(n - lamps, 0)); Gl.depthFunc(Gl.lequal); Gl.disable(Gl.depthTest); } //둘레의 표면에 비치는 빛을 먼저. 가까운 것이 뒤쪽에 놓여 있다
        if(n > 0) boxes(shader, w, h, glow, 0);
        Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Gl.enable(Gl.depthTest); Blending.normal.apply();
    }
    /** 총알마다 상자 하나의 뒷면을 칠한다. from: 건너뛸 수 */
    private void boxes(Shader s, int w, int h, boolean glow, int from){
        begin(s, w, h, glow); Gl.bindTexture(Gl.texture2d, sheet); s.setUniformi("u_mould", 0); s.setUniformf("u_toSun", sc.toSun.x, sc.toSun.y, sc.toSun.z); Gl.enable(Gl.cullFace); Gl.cullFace(Gl.front); Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        int p = s.getAttributeLocation("a_pos"), o = from * inst * 4; Gl.bindBuffer(Gl.arrayBuffer, cube); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 3, Gl.floatV, false, 12, 0); Gl.bindBuffer(Gl.arrayBuffer, stream);
        for(int k = 0; k < 7; k++){ int l = s.getAttributeLocation(names[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); if(k > 4) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, o + 80 + (k - 5) * 4); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, o + k * 16); }
        Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, 36, n - from); Gl.cullFace(Gl.back); Gl.disable(Gl.cullFace);
    }
    private void begin(Shader s, int w, int h, boolean glow){
        s.bind(); sc.common(s); s.setUniformi("u_zbuf", 7); s.setUniformi("u_noise", 12); s.setUniformf("u_lens", cam.cam.near, cam.cam.far, 1f / w, 1f / h); s.setUniformf("u_front", cam.dir.x, cam.dir.y, cam.dir.z); s.setUniformf("u_glow", glow ? 1f : 0f); s.setUniformf("u_pix", 2f * 0.41421f / Scene.lines()); s.setUniformf("u_dark", sc.airVeil); s.setUniformf("u_clock", (Time.time / 60f) % 4096f);
    }
}
