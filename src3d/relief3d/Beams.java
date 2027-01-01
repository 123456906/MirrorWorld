package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.type.weapons.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.power.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.units.*;

import java.nio.*;

/** 광석을 캐는 광선, 전력선, 수리 광선을 입체로 그린다. 게임은 양 끝의 둥근 그림과 그 사이의 띠를 한 평면에 눕혀 그린다. 그 그림들에서 두 끝의 자리, 굵기, 색, 깜박임을 되찾아 두 끝을 잇는 둥근 기둥 모양의 빛으로 바꾼다.
 *  굵기와 색은 원본 그림의 띠(흰 심, 색 띠, 옅은 테두리)를 그대로 재어 쓴다. 높이는 원본에 없으므로 새로 정했다. */
public class Beams{
    static final int inst = 15, line = 0, dig = 128, strong = 255; //광선당 float: 시작점3+색 띠의 반지름, 끝점3+흰 심의 반지름, 테두리의 반지름+투명도+끝 공의 반지름+씨앗, 띠 색, 심 색, 광석 색(투명도 자리는 종류: 0 전력선과 수리 광선, 128 채광, 255 강화된 채광)
    /** 원본 그림에서 잰 띠. 가운데에서 잰 폭(픽셀): 심, 색 띠, 옅은 테두리, 끝의 공. 색과 테두리의 투명도도 그림에서 읽으므로 다른 모드의 그림도 제 색으로 나온다 */
    static class Look{ float core, band, rim, haze, ball, tall = 48f; final Color hue = new Color(), heart = new Color(); }
    private final ObjectMap<TextureRegion, Look> looks = new ObjectMap<>(); private final java.nio.ByteBuffer pix = Buffers.newByteBuffer(256 * 4);
    private int read(TextureRegion r, int x, int y, int w, int h){ //그림 묶음에서 한 줄을 읽는다
        Gpu.read(r.texture, r.getX() + x, r.getY() + y, w, h, pix); return Math.max(w, h);
    }
    private int argb(int i){ return (pix.get(i * 4 + 3) & 255) << 24 | (pix.get(i * 4) & 255) << 16 | (pix.get(i * 4 + 1) & 255) << 8 | pix.get(i * 4 + 2) & 255; }
    private static boolean near(int a, int b){ return Math.abs((a >>> 24) - (b >>> 24)) < 40 && Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)) < 36; }
    /** 띠 그림을 가운데에서 바깥으로 훑어 폭과 색을 잰다 */
    Look look(TextureRegion line, TextureRegion end){
        Look l = looks.get(line); if(l != null) return l; looks.put(line, l = new Look()); int h = Math.min(line.height, 256), n = read(line, line.width / 2, 0, 1, h), m = n / 2, c = argb(m), i = m; l.tall = line.height;
        while(i < n && near(argb(i), c)) i++; float first = i - n / 2f; int next = i < n ? argb(i) : 0;
        if(next >>> 24 > 200){ l.core = first; l.heart.argb8888(c); l.hue.argb8888(next); while(i < n && near(argb(i), next)) i++; l.band = i - n / 2f; }else{ l.band = first; l.hue.argb8888(c); l.heart.argb8888(c); }
        l.rim = l.band + 3f; int edge = i < n ? argb(i) : 0; if(edge >>> 24 > 8){ l.haze = (edge >>> 24) / 255f; while(i < n && argb(i) >>> 24 > 8) i++; l.rim = i - n / 2f; }
        n = read(end, 0, end.height / 2, Math.min(end.width, 256), 1); i = n / 2; while(i < n && argb(i) >>> 24 > 200) i++; l.ball = Math.max(i - n / 2f, l.band); l.hue.a = l.heart.a = 1f; return l;
    }
    /** 게임에 있는 광선 그림을 미리 재어 둔다 */
    void learn(){
        held.clear();
        for(var u : mindustry.Vars.content.units()) if(u.mineTier >= 0 && u.mineLaserRegion.found()) look(u.mineLaserRegion, u.mineLaserEndRegion);
        for(var b : mindustry.Vars.content.blocks()){ if(b instanceof BeamDrill d){ look(d.laser, d.laserEnd); look(d.laserBoost, d.laserEndBoost); } if(b instanceof PowerNode d) look(d.laser, d.laserEnd); if(b instanceof BeamNode d) look(d.laser, d.laserEnd); if(b instanceof RepairTurret d){ look(d.laser, d.laserEnd); look(d.laserTop, d.laserTopEnd); } }
    }
    final Scene sc; final Cam3D cam; final Sparks sparks; Shader shader; private final int cube, stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 9);
    private float[] a = new float[inst * 32]; private long[] order = new long[32]; private int n; public boolean on, full; //full: 입체로 그릴지. 아니면 원본 그림을 두 끝의 높이에 맞춰 세운다

    public Beams(Scene sc, Cam3D cam, String vert, String frag, Sparks sparks){
        this.sparks = sparks;
        this.sc = sc; this.cam = cam; Twins.now.add(vert, frag, s -> shader = s); cube = Waves.cube(); stream = Gl.genBuffer(); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }

    public void clear(){ last.clear(); last.addAll(dug); dug.clear(); n = live = 0; sparks.clear(); on = !sc.sprites.on; full = Core.settings.getBool("r3d-fx", true); }
    public boolean isEmpty(){ return n == 0; }
    int size(){ return n; }

    private static boolean is(Cmd c, TextureRegion r){
        if(r == null || !c.rect || c.tex != r.texture) return false; float u = (c.u + c.u2) / 2f, v = (c.v + c.v2) / 2f;
        return u >= Math.min(r.u, r.u2) && u <= Math.max(r.u, r.u2) && v >= Math.min(r.v, r.v2) && v <= Math.max(r.v, r.v2);
    }
    private float x1, y1, x2, y2, px; private Cmd strip, knob; //방금 찾은 광선의 두 끝과 원본 그림 한 픽셀의 크기, 띠와 끝의 원본 그림
    /** at번째부터 이어지는 광선 하나(끝 그림 둘과 띠)를 찾고 쓴 그림의 수를 준다. 아니면 0 */
    private int find(Seq<Cmd> cs, int at, TextureRegion line, TextureRegion end){
        int k = at; while(k < cs.size && k < at + 2 && is(cs.items[k], end)) k++; if(k >= cs.size || !is(cs.items[k], line)) return 0;
        Cmd c = strip = cs.items[k]; knob = k > at ? cs.items[at] : null; px = Math.abs(c.h) / line.height; float l = c.w / 2f + px * 8f; x1 = c.x - c.m00 * l; y1 = c.y - c.m10 * l; x2 = c.x + c.m00 * l; y2 = c.y + c.m10 * l; return k - at + 1; //띠의 그림은 가로가 길이, 세로가 굵기다. 두 끝에서 8픽셀씩 안쪽으로 들여 그려져 있다
    }

    /** 유닛이 광석을 캐는 광선. alt: 유닛의 높이 */
    int mine(Unit u, Seq<Cmd> cs, int at, float alt){
        if(!on) return 0; int k = find(cs, at, u.type.mineLaserRegion, u.type.mineLaserEndRegion); if(k == 0) return 0; Tile t = u.mineTile; float color = cs.items[at + k - 1].color;
        float s = sc.under(x1, y1), z1 = Float.isNaN(s) ? alt + 2f : Mathf.lerp(alt, s, 0.45f), z2 = 0.35f, top = 0.12f; boolean wall = t.block() instanceof StaticWall;
        if(wall){ //벽에 박힌 광석: 광선이 벽의 겉면과 만나는 자리를 찾는다
            top = tall(t.worldx(), t.worldy()); z2 = Math.min(top * 0.5f, z1); top += 0.3f; float len = Mathf.dst(x1, y1, x2, y2), f = 1f, step = 2f / Math.max(len, 2f);
            for(float i = 0f; i < 1f; i += step) if(tall(Mathf.lerp(x1, x2, i), Mathf.lerp(y1, y2, i)) > Mathf.lerp(z1, z2, i)){ float lo = Math.max(i - step, 0f), hi = i; for(int j = 0; j < 5; j++){ float m = (lo + hi) / 2f; if(tall(Mathf.lerp(x1, x2, m), Mathf.lerp(y1, y2, m)) > Mathf.lerp(z1, z2, m)) hi = m; else lo = m; } f = hi; break; }
            x2 = Mathf.lerp(x1, x2, f); y2 = Mathf.lerp(y1, y2, f); z2 = Mathf.lerp(z1, z2, f); dug.add(t.worldx(), t.worldy()); dug.add(x2, y2, z2);
        }
        Item item = u.getMineResult(t); Look l = look(u.type.mineLaserRegion, u.type.mineLaserEndRegion); add(x1, y1, z1, x2, y2, z2, l, color, color, item == null ? l.hue : item.color, dig, u.id);
        while(at + k < cs.size){ //캐는 칸을 알려 주는 네모(내 유닛). 유닛 높이가 아니라 광석 위에 눕힌다
            Cmd c = cs.items[at + k]; if(c.rect || !Scene.plain(c) || Mathf.dst(c.x, c.y, t.worldx(), t.worldy()) > 8f) break; sc.level(c, top); k++;
        }
        return k;
    }
    private final FloatSeq dug = new FloatSeq(); private FloatSeq last = new FloatSeq(); float shiftX, shiftY; //벽의 광석을 캐는 자리: 칸의 가운데2, 광선이 닿는 점3. last는 앞 프레임의 것
    /** 벽 속 광석에서 이는 먼지 등은 게임이 칸의 가운데에 만든다. 벽 위가 아니라 광선이 닿는 겉면에서 일도록 옮길 만큼을 정하고 그 높이를 준다. 해당이 없으면 NaN */
    float face(float x, float y){ for(int i = 0; i < last.size; i += 5) if(Math.abs(last.items[i] - x) < 4.6f && Math.abs(last.items[i + 1] - y) < 4.6f){ shiftX = last.items[i + 2] - last.items[i]; shiftY = last.items[i + 3] - last.items[i + 1]; return last.items[i + 4]; } return Float.NaN; }
    private float tall(float x, float y){ return sc.cliffy ? Cliffs.height(x, y) * sc.hs * sc.wallH / Scene.tall : sc.pickHeight(x, y); }

    /** 벽의 광석을 캐는 채광기의 광선. z: 광선이 지나는 높이 */
    int bore(BeamDrill.BeamDrillBuild b, Seq<Cmd> cs, int at, float z){
        if(!on) return 0; BeamDrill d = (BeamDrill)b.block; Cmd c = cs.items[at]; boolean boost = is(c, d.laserEndBoost) || is(c, d.laserBoost) || is(c, d.laserCenterBoost); Tile t = null; int k;
        float ex = Mathf.cosDeg(b.rotdeg()), ey = Mathf.sinDeg(b.rotdeg());
        if(is(c, d.laserCenter) || is(c, d.laserCenterBoost)){ k = 1; x1 = c.x - ex; y1 = c.y - ey; x2 = c.x; y2 = c.y; px = Math.abs(c.w) / 72f; strip = null; knob = c; }else{ k = find(cs, at, boost ? d.laserBoost : d.laser, boost ? d.laserEndBoost : d.laserEnd); if(k == 0) return 0; }
        Cmd l = cs.items[at + k - 1]; if(px < 0.004f) return k; t = mindustry.Vars.world.tileWorld(x2 + ex * 2f, y2 + ey * 2f); Item item = t == null ? null : t.wallDrop();
        if(spotOf != b.id){ spotOf = b.id; spots.clear(); } spots.add(x2, y2, z); Look o = look(boost ? d.laserBoost : d.laser, boost ? d.laserEndBoost : d.laserEnd); add(x1, y1, z, x2 + ex * 1.5f, y2 + ey * 1.5f, z, o, l.color, l.color, item == null ? o.hue : item.color, boost ? strong : dig, b.id + (int)(x2 + y2)); return k;
    }
    private final FloatSeq spots = new FloatSeq(); private int spotOf = -1; //방금 그린 채광기의 광선이 벽에 닿는 자리들
    /** 채광기가 벽에 튀기는 불꽃 선. 게임은 벽 쪽으로 퍼지는 부채꼴로 바닥에 눕혀 그린다. 입체에서는 광선이 닿은 자리의 불티가 대신하고, 납작하게 그릴 때는 벽 속에 묻히지 않게 벽 앞으로 돌린다. */
    boolean spray(BeamDrill.BeamDrillBuild b, Cmd c){
        if(!on || spotOf != b.id || spots.isEmpty()) return false; if(full) return true;
        float ex = Mathf.cosDeg(b.rotdeg()), ey = Mathf.sinDeg(b.rotdeg()), best = 1e9f; int at = 0; for(int i = 0; i < spots.size; i += 3){ float d = Math.abs((c.x - spots.items[i]) * -ey + (c.y - spots.items[i + 1]) * ex); if(d < best){ best = d; at = i; } }
        float sx = spots.items[at], sy = spots.items[at + 1], sz = spots.items[at + 2]; float[] q = sc.corners(c); int o0 = Mathf.dst(q[0], q[1], q[2], q[3]) <= Mathf.dst(q[2], q[3], q[4], q[5]) ? 0 : 2; float w = Mathf.dst(q[o0], q[o0 + 1], q[o0 + 2], q[o0 + 3]) / 2f; float[] p = {(q[o0] + q[o0 + 2]) / 2f - sx, (q[o0 + 1] + q[o0 + 3]) / 2f - sy, (q[(o0 + 4) % 8] + q[(o0 + 6) % 8]) / 2f - sx, (q[(o0 + 5) % 8] + q[(o0 + 7) % 8]) / 2f - sy}, o = new float[4];
        for(int i = 0; i < 2; i++){ float al = Math.abs(p[i * 2] * ex + p[i * 2 + 1] * ey), la = p[i * 2 + 1] * ex - p[i * 2] * ey; o[i * 2] = sx - ex * al * 0.8f - ey * la; o[i * 2 + 1] = sy - ey * al * 0.8f + ex * la; }
        sc.streak(c, o[0], o[1], sz, o[2], o[3], sz, w); return true;
    }

    /** 전력선. 게임은 두 건물 위에 겹쳐 평평하게 긋는다. 이 건물과 저쪽 건물에서 선이 닿는 자리의 윗면을 이어 둥근 줄로 만든다. top: 이 건물의 높이 */
    int wire(Building b, Seq<Cmd> cs, int at, float top){
        if(!on) return 0; TextureRegion line, end; boolean level = b.block instanceof BeamNode; if(level){ line = ((BeamNode)b.block).laser; end = ((BeamNode)b.block).laserEnd; }else if(b.block instanceof PowerNode q){ line = q.laser; end = q.laserEnd; }else return 0;
        int k = find(cs, at, line, end); if(k == 0) return 0; float l = Math.max(Mathf.dst(x1, y1, x2, y2), 0.01f), ex = (x2 - x1) / l, ey = (y2 - y1) / l, z1, z2; Building o = mindustry.Vars.world.buildWorld(x2 + ex * 1.5f, y2 + ey * 1.5f); Cmd c = cs.items[at + k - 1];
        if(level){ z1 = Math.max(top, 2f) * 0.6f; z2 = o == null ? z1 : Math.min(z1, sc.tops.get(o.block.id, 4f * sc.hs) * 0.6f); }else{ z1 = sc.rim(b, x1, y1, top) + 0.35f; z2 = o == null ? z1 : sc.rim(o, x2, y2, sc.tops.get(o.block.id, 4f * sc.hs)) + 0.35f; }
        add(x1, y1, z1, x2, y2, z2, look(line, end), c.color, c.color, Color.clear, Beams.line, b.id); return k;
    }

    private final IntFloatMap held = new IntFloatMap(); //수리 광선이 마지막으로 닿은 높이. 대상이 사라진 뒤 광선이 가늘어지는 동안에 쓴다
    private float reach(int id, Object target){ float z = target instanceof Unit u ? sc.belly(u) : target instanceof Building b ? sc.rim(b, x2, y2, sc.surface(b.x, b.y)) : held.get(id, sc.surface(x2, y2)); if(target != null) held.put(id, z); return z; }
    /** 수리기와 수리 광선을 쏘는 유닛. 대상을 두르는 파동도 함께 옮긴다. from: 쏘는 자리의 높이 */
    int mend(Object owner, Seq<Cmd> cs, int at, float from){
        if(!on) return 0; Cmd c = cs.items[at];
        if(owner instanceof RepairTurret.RepairPointBuild b){
            var d = (RepairTurret)b.block; if(!c.rect){ float z = reach(b.id, b.target, b.lastEnd.x, b.lastEnd.y); return sc.waves.pulse(cs, at, b.lastEnd, z, sc.surface(b.lastEnd.x, b.lastEnd.y)); }
            return mend(b.id, cs, at, from, b.target, d.laser, d.laserEnd, d.laserTop, d.laserTopEnd);
        }
        if(owner instanceof Unit u) for(int i = 0; i < u.mounts.length; i++) if(u.mounts[i] instanceof RepairBeamWeapon.HealBeamMount h && h.weapon instanceof RepairBeamWeapon w){
            int id = u.id * 31 + i; if(!c.rect){ int k = sc.waves.pulse(cs, at, h.lastEnd, reach(id, h.target, h.lastEnd.x, h.lastEnd.y), sc.surface(h.lastEnd.x, h.lastEnd.y)); if(k > 0) return k; continue; }
            if(find(cs, at, w.laser, w.laserEnd) > 0 && Mathf.dst(x2, y2, h.lastEnd.x, h.lastEnd.y) < 0.2f) return mend(id, cs, at, from, h.target, w.laser, w.laserEnd, w.laserTop, w.laserTopEnd);
        }
        return 0;
    }
    private float reach(int id, Object target, float x, float y){ x2 = x; y2 = y; return reach(id, target); }
    /** 색 띠와 흰 심을 따로 두 번 그린 것을 하나로 묶는다 */
    private int mend(int id, Seq<Cmd> cs, int at, float from, Object target, TextureRegion line, TextureRegion end, TextureRegion top, TextureRegion topEnd){
        int k = find(cs, at, line, end); if(k == 0) return 0; float ax = x1, ay = y1, bx = x2, by = y2, p = px, to = reach(id, target), band = cs.items[at + k - 1].color, core = band; Look l = look(line, end);
        if(!full){ add(ax, ay, from, bx, by, to, l, band, core, Color.clear, Beams.line, id); int i = at + k; if(i < cs.size && (is(cs.items[i], top) || is(cs.items[i], topEnd))){ int m = find(cs, i, top, topEnd); if(m > 0){ add(ax, ay, from, bx, by, to, l, band, core, Color.clear, Beams.line, id); k += m; } } return k; }
        for(int i = at + k; i < cs.size && i < at + k + 3; i++) if(is(cs.items[i], top) || is(cs.items[i], topEnd)){
            int m = find(cs, i, top, topEnd); if(m > 0){ core = cs.items[i + m - 1].color; Look o = look(top, topEnd); both.band = l.band; both.rim = l.rim; both.haze = l.haze; both.ball = l.ball; both.hue.set(l.hue); both.core = o.band; both.heart.set(o.hue); l = both; k = i + m - at; } break;
        }
        px = p; add(ax, ay, from, bx, by, to, l, band, core, Color.clear, Beams.line, id); return k;
    }
    private final Look both = new Look();
    /** 총알이 쏘는 광선(흡수 광선, 점 레이저). from, to: 두 끝의 높이. hit: 닿은 자리가 달아오르는지 */
    boolean fire(Bullet b, Seq<Cmd> cs, TextureRegion line, TextureRegion end, float from, float to, boolean hit){
        if(!on || !full) return false; for(int i = 0; i < cs.size; i++){ int k = find(cs, i, line, end); if(k == 0) continue; float c = cs.items[i + k - 1].color; Look l = look(line, end); add(x1, y1, from, x2, y2, to, l, c, c, Tmp.c3.abgr8888(c), hit ? dig : Beams.line, b.id); return true; } return false;
    }

    /** kind: 광선의 종류. 광석을 캐는 광선은 닿는 자리가 달아오르고 둘레의 바닥까지 비춘다 */
    private void add(float x1, float y1, float z1, float x2, float y2, float z2, Look p, float tint, float heart, Color ore, int kind, int seed){
        float mx = (x1 + x2) / 2f, my = (y1 + y2) / 2f, mz = (z1 + z2) / 2f, r = (float)Math.sqrt(Mathf.dst2(x1, y1, x2, y2) + (z1 - z2) * (z1 - z2)) / 2f + (kind > line ? 14f : 3f); float dim = sc.see.thin(mx, my);
        if(!full){ if(strip != null) sc.ribbon(strip, x1, y1, z1, x2, y2, z2, Math.abs(strip.h) / 2f, dim); if(knob != null){ if(strip != null) sc.disc(knob, x1, y1, z1, dim); sc.disc(knob, x2, y2, z2, dim); } return; }
        if(!saving && !cam.cam.frustum.containsSphere(mx, my, mz, r)) return; int i = room() * inst; Color c = Tmp.c1.abgr8888(tint); if(kind > line) live++;
        a[i] = x1; a[i + 1] = y1; a[i + 2] = z1; a[i + 3] = p.band * px; a[i + 4] = x2; a[i + 5] = y2; a[i + 6] = z2; a[i + 7] = p.core * px; a[i + 8] = p.rim * px; a[i + 9] = p.haze; a[i + 10] = p.ball * px; a[i + 11] = (seed * 0.6180339f) % 1f;
        a[i + 12] = Tmp.c2.set(p.hue).mul(c.r, c.g, c.b, 1f).a(c.a * dim).toFloatBits(); c.abgr8888(heart); a[i + 13] = Tmp.c2.set(p.heart).mul(c.r, c.g, c.b, 1f).a(1f).toFloatBits(); a[i + 14] = Tmp.c2.set(ore).a(kind / 255f).toFloatBits(); line(i);
        if(kind > line){ float l = Math.max((float)Math.sqrt(Mathf.dst2(x1, y1, x2, y2) + (z1 - z2) * (z1 - z2)), 0.01f), vis = Tmp.c1.abgr8888(tint).a * dim; sparks.burst(seed, x2, y2, z2, (x1 - x2) / l, (y1 - y2) / l, (z1 - z2) / l, ore, vis, kind == strong); if(kind == strong) sparks.rise(seed, x1, y1, z1, x2, y2, z2, p.band * px, ore, vis); }
    }
    private int room(){ if((n + 1) * inst > a.length) a = java.util.Arrays.copyOf(a, a.length * 2); if(n >= order.length) order = java.util.Arrays.copyOf(order, order.length * 2); return n; }
    private void line(int i){ float mx = (a[i] + a[i + 4]) / 2f, my = (a[i + 1] + a[i + 5]) / 2f, mz = (a[i + 2] + a[i + 6]) / 2f; order[n++] = (long)Float.floatToIntBits(Mathf.dst2(mx, my, cam.eye.x, cam.eye.y) + (mz - cam.eye.z) * (mz - cam.eye.z)) << 32 | i; }
    /** live: 캐는 광선의 수. 먼 건물을 모아 둘 때 이것이 늘면 프레임마다 새로 만들어야 하는 건물이다. 전력선은 그대로 적어 둘 수 있다 */
    int live; boolean saving;
    void save(FloatSeq to, int from){ to.clear(); if(n > from) to.addAll(a, from * inst, (n - from) * inst); }
    void load(FloatSeq from){
        for(int k = 0; k < from.size; k += inst){ float[] s = from.items; float r = (float)Math.sqrt(Mathf.dst2(s[k], s[k + 1], s[k + 4], s[k + 5])) / 2f + 5f; if(!cam.cam.frustum.containsSphere((s[k] + s[k + 4]) / 2f, (s[k + 1] + s[k + 5]) / 2f, (s[k + 2] + s[k + 6]) / 2f, r)) continue; int i = room() * inst; System.arraycopy(s, k, a, i, inst); line(i); }
    }

    void upload(){
        sparks.upload(); if(n == 0) return; java.util.Arrays.sort(order, 0, n); if(buf.capacity() < n * inst) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(n * inst)); Gpu.clear(buf); for(int k = n - 1; k >= 0; k--) buf.put(a, (int)order[k], inst); Gpu.flip(buf);
        Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, n * inst * 4, buf, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }

    /** w h: 지금 그리는 화면의 크기. glow: 번짐 화면에 빛만 더한다 */
    void draw(int w, int h, boolean glow){
        if(n == 0) return; boolean bend = !glow && live > 0; if(bend) sc.behind(); Shader s = shader; s.bind(); sc.common(s); s.setUniformi("u_zbuf", 7); s.setUniformi("u_back", 6); s.setUniformf("u_bend", bend ? 1f : 0f); s.setUniformi("u_noise", 12); Gl.activeTexture(Gl.texture0 + 12); Gl.bindTexture(Puffs.tex3d, sc.puffs.noise); Gl.activeTexture(Gl.texture0);
        s.setUniformf("u_lens", cam.cam.near, cam.cam.far, 1f / w, 1f / h); s.setUniformf("u_front", cam.dir.x, cam.dir.y, cam.dir.z); s.setUniformf("u_glow", glow ? 1f : 0f); s.setUniformf("u_pix", 2f * 0.41421f / Scene.lines()); s.setUniformf("u_dark", sc.airVeil); s.setUniformf("u_clock", (Time.time / 60f) % 4096f); 
        Gl.depthMask(false); Gl.disable(Gl.depthTest); Puffs.over.apply(); Gl.enable(Gl.cullFace); Gl.cullFace(Gl.front); Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        int p = s.getAttributeLocation("a_pos"); Gl.bindBuffer(Gl.arrayBuffer, cube); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 3, Gl.floatV, false, 12, 0);
        Gl.bindBuffer(Gl.arrayBuffer, stream); String[] names = {"i_a", "i_b", "i_c", "i_col", "i_core", "i_ore"}; for(int k = 0; k < 6; k++){ int l = s.getAttributeLocation(names[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); if(k > 2) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, 48 + (k - 3) * 4); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, k * 16); }
        Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, 36, n); /* 첫 번은 열로 흔들리는 풍경, 다음은 광선 */ if(bend){ s.setUniformf("u_bend", 0f); Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, 36, n); } Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Gl.cullFace(Gl.back); Gl.disable(Gl.cullFace); Gl.enable(Gl.depthTest); Blending.normal.apply(); sparks.draw(glow);
    }
}
