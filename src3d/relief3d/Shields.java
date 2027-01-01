package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.entities.*;
import mindustry.entities.abilities.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.*;

import java.nio.*;

/** 보호막을 입체 에너지막으로 그린다. 밑면의 모양, 자리, 크기, 색, 켜지고 꺼지는 정도는 게임이 준 그대로이고, 높이와 막의 무늬, 맞은 자리의 물결, 깨지는 연출은 새로 더한 것이다.
 *  무늬는 게임 규칙을 따른다. 적 유닛이 지나갈 수 있는 막(방호 프로젝터, 유닛의 보호막)은 흐르는 에너지, 지나갈 수 없는 막(장벽 프로젝터, 보호된 벽, 유닛의 부채꼴 방패)은 육각 칸이다. */
public class Shields{
    static final int most = 8; static final float ripple = 34f; //막 하나에 그릴 물결의 수, 물결이 사라지는 데 걸리는 시간
    static class Film{ float x, y, z, r, h, turn, face, grow, gone, flash, color, far, from, span; int sides, look, guard; boolean air, box; final Film[] other = new Film[lap]; } //box: 벽 한 칸을 상자처럼 감싸는 막, from span: 부채꼴 막의 가운데 방향과 펼친 각도의 절반(0이면 한 바퀴), guard: 장벽 프로젝터의 막이면 그 팀의 번호
    static class Hit{ float x, y, z, born; int id; }
    final Scene sc; final Cam3D cam; Shader shader; private final int cube, vao; private final Seq<Film> films = new Seq<>(), pool = new Seq<>(); private final Seq<Hit> hits = new Seq<>(); private final IntSet known = new IntSet(); private int used, guards; private final float[] hv = new float[most * 4];
    public boolean on; static final int flow = 1, cells = 2; //막의 무늬

    public Shields(Scene sc, Cam3D cam, String vert, String frag){
        this.sc = sc; this.cam = cam; Twins.now.add(vert, frag, s -> shader = s); cube = Waves.cube(); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
        for(Block b : mindustry.Vars.content.blocks()) if(b instanceof ForceProjector f){ absorbs.add(f.absorbEffect); breaks.add(f.shieldBreakEffect); }
    }
    private static final ObjectSet<Effect> absorbs = ObjectSet.with(Fx.absorb), breaks = ObjectSet.with(Fx.shieldBreak);

    public void clear(){ films.clear(); used = guards = 0; on = Core.settings.getBool("r3d-fx", true) && !sc.sprites.on; float t = Time.time; hits.removeAll(h -> t - h.born > ripple || t < h.born - 1f); if(known.size > 400) known.clear(); }
    public boolean isEmpty(){ return films.isEmpty(); }
    int size(){ return films.size; }

    /** 총알이 막에 먹힌 자리. 게임이 그 자리에 만드는 효과에서 읽는다. */
    boolean hit(EffectState s, float alt){
        if(!on || !absorbs.contains(s.effect)) return false; if(known.add(s.id)){ Hit h = new Hit(); h.x = s.x; h.y = s.y; h.z = alt; h.born = Time.time - s.time; h.id = s.id; hits.add(h); } return true;
    }
    boolean breaking(Effect e){ return breaks.contains(e); }
    void guard(Film f, Building b){ if(f != null){ f.guard = b.team.id; guards++; } }
    /** 장벽 프로젝터에 먹히는 총알. 게임이 그 자리에 아무 효과도 남기지 않으므로, 곧 막을 넘을 총알을 직접 찾아 물결을 낸다. */
    void struck(Bullet b, float alt){
        if(guards == 0 || !b.type.absorbable || known.contains(-b.id - 2)) return;
        for(Film f : films){
            if(f.guard < 0 || f.guard == b.team.id) continue; float d = Mathf.dst(b.x, b.y, f.x, f.y), next = Time.delta * 1.8f; if(d <= f.r || Mathf.dst(b.x + b.vel.x * next, b.y + b.vel.y * next, f.x, f.y) > f.r) continue;
            known.add(-b.id - 2); Hit h = new Hit(); h.x = f.x + (b.x - f.x) / d * f.r; h.y = f.y + (b.y - f.y) / d * f.r; h.z = alt; h.born = Time.time; hits.add(h); return;
        }
    }
    /** 깨지는 부채꼴 방패 */
    boolean split(EffectState s){
        if(!on || s.effect != Fx.arcShieldBreak || !(s.data instanceof Unit u)) return false; for(var a : u.abilities) if(a instanceof ShieldArcAbility k) arc(u, k, u.elevation * sc.flyZ, 1f, Mathf.clamp(s.time / s.lifetime)); return true;
    }

    /** x y: 가운데, z: 놓인 높이, r: 꼭짓점까지의 거리, low: 막이 반드시 덮어야 할 높이, look: 무늬, face: 게임이 면에 칠한 투명도, grow: 켜진 정도, gone: 깨지고 지난 비율, flash: 맞은 정도 */
    Film add(float x, float y, float z, float r, int sides, float turn, boolean air, float low, int look, float face, float grow, float gone, float flash, float color){
        float h = Math.max(r < 110f ? r * 0.55f : 60.5f + (r - 110f) * 0.2f, low); if(!cam.cam.frustum.containsSphere(x, y, z, Math.max(r, h) * 1.05f + 20f)) return null; if(used >= pool.size) pool.add(new Film()); Film f = pool.get(used++); //h: 아주 넓은 막은 눌러 화면을 덮지 않게 한다
        f.x = x; f.y = y; f.z = z; f.r = r; f.h = h; f.sides = sides; f.turn = turn; f.air = air; f.look = look; f.face = face; f.grow = grow; f.gone = gone; f.flash = flash; f.color = color; f.from = f.span = 0f; f.box = false; f.guard = -1; f.far = Mathf.dst2(x, y, cam.eye.x, cam.eye.y) + (z - cam.eye.z) * (z - cam.eye.z); films.add(f); return f;
    }

    /** 보호된 벽: 막이 벽 한 칸과 같은 크기라 벽을 상자처럼 살짝 띄워 감싼다. half: 한 변의 절반, on: 켜진 정도 */
    void box(float x, float y, float half, float top, float on, float flash, float color){ Film f = add(x, y, 0f, half + 0.12f, 0, 0f, false, 0f, cells, 0.09f, 1f, 0f, flash, Scene.fade(color, on)); if(f != null){ f.box = true; f.h = top + 0.5f; } }

    /** 유닛 앞에 부채꼴로 펼치는 방패. scale: 펼쳐진 정도 */
    void arc(Unit u, ShieldArcAbility a, float alt, float scale, float gone){
        float c = Mathf.cosDeg(u.rotation - 90f), s = Mathf.sinDeg(u.rotation - 90f), x = u.x + a.x * c - a.y * s, y = u.y + a.x * s + a.y * c; Film f = add(x, y, alt, a.radius + a.width / 2f, 0, 0f, false, 20f, a.pushUnits ? cells : flow, 0.09f, scale, gone, 0f, (a.color == null ? u.type.shieldColor(u) : a.color).toFloatBits());
        if(f != null){ f.h = 22f; f.from = (u.rotation + a.angleOffset) * Mathf.degRad; f.span = a.angle / 2f * scale * Mathf.degRad; }
    }

    static final int lap = 16; private final float[] ov = new float[lap * 4], qv = new float[lap * 4], near = new float[lap];
    /** 이 막과 겹치는 같은 색의 막을 가까운 것부터 고른다. */
    private void crowd(Film f){
        java.util.Arrays.fill(f.other, null); int n = 0; if(f.box || f.span > 0f || f.gone > 0f) return;
        for(Film g : films){
            if(g == f || g.box || g.span > 0f || g.gone > 0f || g.grow < 0.6f || g.air != f.air || g.look != f.look || ((Float.floatToRawIntBits(g.color) ^ Float.floatToRawIntBits(f.color)) & 0xffffff) != 0) continue;
            float d = Mathf.dst(g.x, g.y, f.x, f.y); if(d > f.r + g.r || d < 0.01f && g.r <= f.r) continue; int i = n; if(n == lap){ if(d >= near[lap - 1]) continue; i = lap - 1; }else n++;
            while(i > 0 && near[i - 1] > d){ near[i] = near[i - 1]; f.other[i] = f.other[i - 1]; i--; } near[i] = d; f.other[i] = g;
        }
    }

    /** w h: 지금 그리는 화면의 크기. glow: 번짐 화면에 빛만 더한다 */
    void draw(int w, int h, boolean glow){
        if(films.isEmpty()) return; if(!glow) films.sort((a, b) -> Float.compare(b.far, a.far)); Shader s = shader; int k = 0; for(Film f : films) if(f.r > 40f) k++;
        if(!glow) for(Film f : films) crowd(f);
        for(Film f : films){
            if(glow && f.r < Mathf.sqrt(f.far) * sc.dot * 24f) continue; //멀리 있는 작은 막은 번지게 해도 티가 나지 않는다
            boolean bend = !glow && f.r > 40f && k-- <= 3; if(bend) sc.behind(); s.bind(); sc.common(s); s.setUniformi("u_zbuf", 7); s.setUniformi("u_back", 6); s.setUniformi("u_noise", 12); Gl.activeTexture(Gl.texture0 + 12); Gl.bindTexture(Puffs.tex3d, sc.puffs.noise); Gl.activeTexture(Gl.texture0);
            s.setUniformf("u_lens", cam.cam.near, cam.cam.far, 1f / w, 1f / h); s.setUniformf("u_front", cam.dir.x, cam.dir.y, cam.dir.z); s.setUniformf("u_glow", glow ? 1f : 0f); s.setUniformf("u_pix", 2f * 0.41421f / Scene.lines()); s.setUniformf("u_dark", sc.airVeil); s.setUniformf("u_clock", (Time.time / 60f) % 4096f); s.setUniformf("u_look", f.look == flow ? 1f : 0f, f.look == cells ? 1f : 0f); s.setUniformf("u_arc", f.from, f.span); s.setUniformf("u_box", f.box ? 1f : 0f); s.setUniformf("u_bend", bend ? 1f : 0f);
            s.setUniformf("u_c", f.x, f.y, f.z); s.setUniformf("u_r", f.r, f.h, f.sides, f.turn); s.setUniformf("u_k", f.air ? 1f : 0f, f.face, f.grow, f.gone); Color c = Tmp.c1.abgr8888(f.color); s.setUniformf("u_col", c.r, c.g, c.b, c.a); s.setUniformf("u_flash", f.flash);
            int n = 0; for(int i = hits.size - 1; i >= 0 && n < most; i--){ Hit q = hits.get(i); float d = Mathf.dst(q.x, q.y, f.x, f.y); if(Math.abs(d - f.r) > f.r * 0.16f + 14f) continue; hv[n * 4] = q.x - f.x; hv[n * 4 + 1] = q.y - f.y; hv[n * 4 + 2] = q.z - f.z; hv[n * 4 + 3] = Mathf.clamp((Time.time - q.born) / ripple); n++; }
            s.setUniformf("u_n", n); if(n > 0) s.setUniform4fv("u_hit[0]", hv, 0, most * 4);
            int m = 0; if(!f.box && f.span == 0f && f.gone <= 0f) for(Film g : f.other){ if(g == null) break; ov[m * 4] = g.x - f.x; ov[m * 4 + 1] = g.y - f.y; ov[m * 4 + 2] = g.r; ov[m * 4 + 3] = g.h; qv[m * 4] = g.sides; qv[m * 4 + 1] = g.turn; m++; }
            s.setUniformf("u_m", m); if(m > 0){ s.setUniform4fv("u_o[0]", ov, 0, lap * 4); s.setUniform4fv("u_q[0]", qv, 0, lap * 4); }
            Gl.depthMask(false); Gl.disable(Gl.depthTest); Puffs.over.apply(); Gl.enable(Gl.cullFace); Gl.cullFace(Gl.front); //상자의 뒤쪽 면만 칠해 눈이 막 안에 있어도 보이게 한다
            Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i); int p = s.getAttributeLocation("a_pos"); Gl.bindBuffer(Gl.arrayBuffer, cube); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 3, Gl.floatV, false, 12, 0);
            Gl.drawArrays(Gl.triangles, 0, 36); Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Gl.cullFace(Gl.back); Gl.disable(Gl.cullFace);
        }
        Gl.enable(Gl.depthTest); Blending.normal.apply();
    }
}
