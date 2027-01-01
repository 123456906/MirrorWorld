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
import mindustry.gen.*;

import java.nio.*;

/** 고리 모양 효과(충격파, 회복 파동 등)를 입체로 그린다. 게임이 이어 그린 선 조각에서 고리의 가운데, 반지름, 굵기, 색을 되찾아 덩어리 하나로 만든다. 자리, 크기, 굵기, 색, 투명도, 시간은 게임이 준 그대로다. */
public class Waves{
    static final int inst = 13, wall = 2, dome = 3; //고리당 float: 중심3+바깥 반지름, 안쪽 반지름+높이+모양+변의 수, 첫 꼭짓점의 각도+공중에 떠 있는지+빈칸2, 색
    final Scene sc; final Cam3D cam; Shader shader; private final int cube, stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 10);
    private float[] a = new float[inst * 64]; private long[] order = new long[64]; private int n; public boolean on;

    public Waves(Scene sc, Cam3D cam, String vert, String frag){
        this.sc = sc; this.cam = cam; Twins.now.add(vert, frag, s -> shader = s);
        cube = cube(); stream = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, 0); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }

    /** 한 변이 2인 상자. 고리와 보호막을 이 상자로 감싸 그린다. */
    static int cube(){
        float[] v = new float[108]; int k = 0;
        for(int ax = 0; ax < 3; ax++) for(int s = -1; s <= 1; s += 2) for(int i : new int[]{0, 1, 2, 2, 3, 0}){ float u = i == 0 || i == 3 ? -1f : 1f, w = i < 2 ? -1f : 1f; if(s < 0) u = -u; v[k + ax] = s; v[k + (ax + 1) % 3] = u; v[k + (ax + 2) % 3] = w; k += 3; }
        FloatBuffer b = Buffers.newFloatBuffer(108); b.put(v); Gpu.flip(b); int id = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, id); Gl.bufferData(Gl.arrayBuffer, 432, b, Gl.staticDraw); return id;
    }

    public void clear(){ n = 0; on = Core.settings.getBool("r3d-fx", true) && !sc.sprites.on; }
    public boolean isEmpty(){ return n == 0; }
    int size(){ return n; }

    private static final ObjectSet<Effect> marks = new ObjectSet<>(), rises = new ObjectSet<>(); //marks: 조작을 알려 주는 표시와 물결. 땅과 물에 그린 그대로 둔다, rises: 빛의 벽으로 세우는 것(회복, 과부하, 착륙, 발사, 순간 이동)
    private static void put(ObjectSet<Effect> to, String names){ for(String n : names.split("\\s+")) try{ to.add((Effect)Fx.class.getField(n).get(null)); }catch(ReflectiveOperationException e){ Log.debug("Relief 3D: 이펙트 @ 없음", n); } }
    static{
        put(marks, "moveCommand attackCommand commandSend tapBlock select unitControl ripple bubble");
        put(rises, "healWave healWaveDynamic healWaveMend heal overdriveWave dynamicWave shieldWave shieldApply coreBuildShockwave launchAccelerator launch launchPod teleport teleportOut teleportActivate spawn padlaunch unitPickup");
    }
    private static boolean near(float ax, float ay, float bx, float by){ return Math.abs(ax - bx) < 0.02f && Math.abs(ay - by) < 0.02f; }

    private float x, y, r, R, angle; private int sides; //방금 찾은 고리
    /** at번째 그림부터 이어지는 닫힌 고리를 찾고 쓴 그림의 수를 준다. 고리가 아니면 0 */
    private int ring(Seq<Cmd> cs, int at){
        Cmd c = cs.items[at]; if(c.rect || !Scene.plain(c)) return 0; int m = at; float sx = 0f, sy = 0f; float[] q = c.q;
        while(true){
            sx += q[0]; sy += q[1]; m++; if(m - at >= 3 && near(q[6], q[7], c.q[0], c.q[1]) && near(q[12], q[13], c.q[18], c.q[19])) break; if(m >= cs.size) return 0;
            Cmd d = cs.items[m]; if(d.rect || d.tex != c.tex || d.layer != c.layer || !near(d.q[0], d.q[1], q[6], q[7]) || !near(d.q[18], d.q[19], q[12], q[13])) return 0; q = d.q;
        }
        int k = m - at; x = sx / k; y = sy / k; float ix = c.q[0] - x, iy = c.q[1] - y, ox = c.q[18] - x, oy = c.q[19] - y; r = Mathf.len(ix, iy); R = Mathf.len(ox, oy); if(ix * ox + iy * oy < 0f) r = 0f; if(R < r){ float t = r; r = R; R = t; } sides = k > 10 ? 0 : k; angle = (float)Math.atan2(oy, ox); return k;
    }
    /** 고리 모양 효과면 덩어리로 바꾸고 쓴 그림의 수를, 아니면 0을 준다. z: 효과의 높이, low: 그 자리의 바닥(또는 건물 윗면) 높이 */
    int take(Object owner, Seq<Cmd> cs, int at, float z, float low){
        if(!on || !(owner instanceof EffectState s) || marks.contains(s.effect)) return 0; int k = ring(cs, at); if(k == 0) return 0; float color = cs.items[at].q[2];
        if(sc.shields.breaking(s.effect)){ sc.shields.add(x, y, 0f, R, sides, angle, false, 0f, Shields.flow, 0.09f, 1f, Mathf.clamp(s.time / s.lifetime), 0f, color); return k; } //깨지는 보호막
        if(R - r < 0.01f || R < 0.2f) return k; add(x, y, z, sides > 0 || rises.contains(s.effect) ? wall : dome, z > low + 2f, color, sc.see.thin(x, y)); return k;
    }
    /** 수리 광선이 닿은 곳을 두르는 파동. at: 광선이 닿은 자리 */
    int pulse(Seq<Cmd> cs, int from, Vec2 at, float z, float low){ int k = ring(cs, from); if(k == 0 || Mathf.dst(x, y, at.x, at.y) > 0.2f) return 0; if(!on){ for(int i = from; i < from + k; i++) sc.level(cs.items[i], z); return k; } if(R - r > 0.01f) add(x, y, z, wall, z > low + 2f, cs.items[from].q[2], sc.see.thin(x, y)); return k; }
    /** 보호막: 게임은 옅게 채운 다각형 위에 테두리를 그린다. 그 다각형을 밑면으로 하는 막을 세운다. air: 공중에 떠 있으면 그 높이, 땅에 있으면 0, low: 막이 덮어야 할 높이 */
    int shield(Object owner, Seq<Cmd> cs, int at, float air, float low){
        if(!sc.shields.on) return 0; Cmd c = cs.items[at]; int j = at, k = 0; Shields t = sc.shields;
        if(owner instanceof Unit u) for(var a : u.abilities) if(a instanceof mindustry.entities.abilities.ShieldArcAbility arc){ //이어진 선 조각 하나의 폭이 펼쳐진 정도를 알려 준다
            if(ring(cs, at) > 0) continue; while(j < cs.size && cs.items[j].layer == c.layer && !cs.items[j].rect && Scene.plain(cs.items[j])) j++; t.arc(u, arc, air, Mathf.clamp(Mathf.dst(c.q[0], c.q[1], c.q[6], c.q[7]) / arc.width), 0f); return j - at;
        }
        while(j < cs.size && j < at + 14 && cs.items[j].layer == c.layer && (k = ring(cs, j)) == 0) j++; if(k == 0) return 0;
        if(owner instanceof mindustry.world.blocks.defense.ShieldWall.ShieldWallBuild w){ t.box(w.x, w.y, w.block.size * 4f, low - 4f, Mathf.clamp(w.shieldRadius), Mathf.clamp((Scene.alpha(c.q[2]) - 0.09f) / 0.08f), w.team.color.toFloatBits()); return j + k - at; }
        float face = j > at ? Scene.alpha(c.rect ? c.color : c.q[2]) : 0.09f, grow = 1f, flash = Mathf.clamp((face - 0.09f) / 0.08f), color = cs.items[j].q[2]; int look = Shields.flow;
        if(owner instanceof Building b){ //맞으면 게임은 막 전체를 하얗게 칠한다. 여기서는 맞은 자리만 밝히므로 본래 색을 쓴다
            color = b.team.color.toFloatBits(); if(b instanceof mindustry.world.blocks.defense.ForceProjector.ForceBuild f){ grow = Mathf.clamp(f.radscl * f.warmup); flash = Mathf.clamp(f.hit); }else look = Shields.cells;
            if(b instanceof mindustry.world.blocks.defense.BaseShield.BaseShieldBuild f){ var s = (mindustry.world.blocks.defense.BaseShield)f.block; if(s.shieldColor != null) color = s.shieldColor.toFloatBits(); grow = Mathf.clamp(f.smoothRadius / s.radius); }
        }else if(owner instanceof Unit u) color = u.type.shieldColor(u).toFloatBits();
        Shields.Film f = t.add(x, y, air, R, sides, angle, air > 0f, low, look, 0.09f, grow, 0f, flash, color); if(owner instanceof mindustry.world.blocks.defense.BaseShield.BaseShieldBuild b) t.guard(f, b); return j + k - at;
    }

    private void add(float x, float y, float z, int form, boolean air, float color, float dim){
        float mid = (R + r) / 2f, h = form == wall ? Math.max(Math.min(mid * 0.45f, 14f), R - r) : R < 40f ? R : 40f + (R - 40f) * 0.25f; if(form == wall && !air) z = 0f; //h: 벽이나 반구의 높이. 아주 큰 충격파는 눌러 화면을 덮지 않게 한다
        if(!cam.cam.frustum.containsSphere(x, y, z, Math.max(R, h) * 1.05f)) return; if((n + 1) * inst > a.length) a = java.util.Arrays.copyOf(a, a.length * 2); if(n >= order.length) order = java.util.Arrays.copyOf(order, order.length * 2); int i = n * inst;
        a[i] = x; a[i + 1] = y; a[i + 2] = z; a[i + 3] = R; a[i + 4] = r; a[i + 5] = h; a[i + 6] = form; a[i + 7] = sides; a[i + 8] = angle; a[i + 9] = air ? 1f : 0f; a[i + 10] = a[i + 11] = 0f; a[i + 12] = dim < 1f ? Scene.fade(color, dim) : color;
        order[n++] = (long)Float.floatToIntBits(Mathf.dst2(x, y, cam.eye.x, cam.eye.y) + z * z) << 32 | i;
    }

    void upload(){
        if(n == 0) return; java.util.Arrays.sort(order, 0, n); if(buf.capacity() < n * inst) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(n * inst)); Gpu.clear(buf); for(int k = n - 1; k >= 0; k--) buf.put(a, (int)order[k], inst); Gpu.flip(buf);
        Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, n * inst * 4, buf, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }

    /** w h: 지금 그리는 화면의 크기. glow: 번짐 화면에 빛만 더한다 */
    void draw(int w, int h, boolean glow){
        if(n == 0) return; Shader s = shader; s.bind(); sc.common(s); s.setUniformi("u_zbuf", 7); s.setUniformf("u_lens", cam.cam.near, cam.cam.far, 1f / w, 1f / h); s.setUniformf("u_front", cam.dir.x, cam.dir.y, cam.dir.z); s.setUniformf("u_glow", glow ? 1f : 0f); s.setUniformf("u_pix", 2f * 0.41421f / Scene.lines()); s.setUniformf("u_dark", sc.airVeil);
        Gl.depthMask(false); Gl.disable(Gl.depthTest); Puffs.over.apply(); Gl.enable(Gl.cullFace); Gl.cullFace(Gl.front); //상자의 뒤쪽 면만 칠해 눈이 고리 안에 들어가도 보이게 한다. 앞뒤는 셰이더가 깊이를 읽어 가린다
        Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        int p = s.getAttributeLocation("a_pos"); Gl.bindBuffer(Gl.arrayBuffer, cube); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 3, Gl.floatV, false, 12, 0);
        Gl.bindBuffer(Gl.arrayBuffer, stream); String[] names = {"i_a", "i_b", "i_c", "i_col"}; for(int k = 0; k < 4; k++){ int l = s.getAttributeLocation(names[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); if(k == 3) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, 48); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, k * 16); }
        Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, 36, n); Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Gl.cullFace(Gl.back); Gl.disable(Gl.cullFace); Gl.enable(Gl.depthTest); Blending.normal.apply();
    }
}
