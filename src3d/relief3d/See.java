package relief3d;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.core.World;
import mindustry.gen.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.environment.*;
import relief3d.Scene.*;

import static mindustry.Vars.*;

/** 높은 건물에 가려진 곳을 보는 방법(설정 r3d-see). 0이면 아무것도 바꾸지 않는다.
 *  1: 마우스가 가리키는 곳을 막는 건물만 비쳐 보인다. 2: 가려진 것의 윤곽을 앞 건물 위로 비춘다. */
public class See{
    static final int none = 0, fade = 1, trace = 2;
    static final float reach = 14f;     //가리킨 바닥에서 이 거리 안에 있는 가려진 것을 함께 드러낸다(8이 한 칸)
    static final float open = 30f;      //지형 벽에 뚫리는 자리의 반지름

    final Scene sc; final Cam3D cam;
    public int mode; Building picked;
    float cut, hole; final Vec3 at = new Vec3(); //cut: 표본 나눠 그리기를 못 쓸 때의 망점 비율, hole: 지형 벽에 난 구멍의 크기

    /** 한 단계 옅은 건물들의 묶음. 0은 윤곽을 그릴 것들, 1..3은 75%, 50%, 25%로 남는 건물 */
    static class Pack{ final Seq<Group> opaque = new Seq<>(), drapes = new Seq<>(), clear = new Seq<>(); final ObjectMap<Group, Group> twin = new ObjectMap<>(); boolean isEmpty(){ return opaque.isEmpty() && drapes.isEmpty() && clear.isEmpty(); } }
    final Pack[] packs = {new Pack(), new Pack(), new Pack(), new Pack()};
    final Seq<Seq<Group>> lists = new Seq<>();

    private final IntFloatMap ghost = new IntFloatMap(), hid = new IntFloatMap(); private final IntSet want = new IntSet(), keep = new IntSet(); private final IntSeq keys = new IntSeq();
    private final Seq<Building> wall = new Seq<>(), path = new Seq<>(), near = new Seq<>(); private boolean rock; private int tick; private final Vec3 o = new Vec3(), d = new Vec3(), v = new Vec3();
    private final Rect box = new Rect(); private final Seq<Unit> found = new Seq<>();

    public See(Scene sc, Cam3D cam){ this.sc = sc; this.cam = cam; for(Pack p : packs){ lists.add(p.opaque); lists.add(p.drapes); lists.add(p.clear); } }

    // ------------------------------------------------------------ 무엇이 가려졌는지

    boolean placing(){ return control.input.isPlacing() || !control.input.selectPlans.isEmpty(); }

    /** 이 점에서 눈까지 가는 길을 막는 것이 있는지. 막는 건물은 wall에 모으고, 지형 벽이면 rock을 세운다. */
    private boolean blocked(float x, float y, float z, Building self, boolean all){
        v.set(cam.eye).sub(x, y, z); float len = v.len(); v.scl(1f / len); boolean hit = false;
        for(float t = 2f; t < len; t += 2f){
            float px = x + v.x * t, py = y + v.y * t, pz = z + v.z * t; if(pz > cam.ceiling) break;
            Tile q = world.tileWorld(px, py); if(q == null || q.build == self && self != null || q.build == null && !(q.block() instanceof StaticWall) || pz >= sc.pickHeight(px, py)) continue;
            hit = true; if(!all) return true; if(q.build == null) rock = true; else wall.addUnique(q.build);
        }
        return hit;
    }

    /** 건물 윗면의 절반 넘게 가려졌는지. all이면 막는 것들을 모두 모은다. */
    private boolean hidden(Building b, boolean all){
        wall.clear(); rock = false; float z = sc.pickHeight(b.x, b.y) + 0.2f, h = b.block.size * 2.4f; int n = blocked(b.x, b.y, z, b, all) ? 1 : 0;
        if(b.block.size == 1) return n > 0;
        for(int i = 0; i < 4; i++) if(blocked(b.x + (i % 2 == 0 ? -h : h), b.y + (i < 2 ? -h : h), z, b, all)) n++;
        return n >= 3;
    }

    /** 드러낼 대상으로 받아들이고 앞을 막는 건물을 비치게 한다. 이미 드러낸 건물을 비치게 해야 한다면 포기한다. */
    private boolean reveal(Building b){ for(Building w : wall) if(keep.contains(w.pos())) return false; if(b != null) keep.add(b.pos()); for(Building w : wall) want.add(w.pos()); if(rock) hole = 1f; return true; }

    /** 스프라이트 보기: 바닥에 누운 그림에서 가리킨 자리와 가장 가까운 곳이 지형 벽 뒤에 있으면 벽에 구멍을 낸다. */
    private void lying(float gx, float gy, float x, float y, float half){ if(blocked(Mathf.clamp(gx, x - half, x + half), Mathf.clamp(gy, y - half, y + half), 0.3f, null, false)) hole = 1f; }

    public float mx, my; public boolean fixed; //fixed: 점검용으로 마우스 자리를 정해 줄 때
    /** 마우스가 가리키는 바닥이 가려져 있을 때만, 그 둘레의 가려진 것을 막는 건물을 고른다. */
    private void aim(){
        want.clear(); keep.clear(); hole = 0f; if(!fixed){ mx = Core.input.mouseX(); my = Core.input.mouseY(); if(Core.scene.hasMouse()) return; }
        float nx = 2f * mx / Core.graphics.getWidth() - 1f, ny = 2f * my / Core.graphics.getHeight() - 1f;
        Mat3D.prj(o.set(nx, ny, -1f), cam.cam.invProjectionView); Mat3D.prj(d.set(nx, ny, 0.5f), cam.cam.invProjectionView); d.sub(o).nor(); if(d.z > -0.0005f) return;
        float t = -o.z / d.z, gx = o.x + d.x * t, gy = o.y + d.y * t; if(t > sc.fog) return;
        Tile g = world.tileWorld(gx, gy); if(g == null) return; at.set(gx, gy, 0f);
        Building own = g.build, front = null; boolean cliff = false; path.clear();
        for(float k = Math.max((cam.ceiling - o.z) / d.z, 0f); k < t; k += 1.2f){
            float x = o.x + d.x * k, y = o.y + d.y * k; Tile q = world.tileWorld(x, y); if(q == null || q.build == null && !(q.block() instanceof StaticWall) || o.z + d.z * k >= sc.pickHeight(x, y)) continue;
            if(q.build == null){ if(front == null) cliff = true; }else if(front == null && !cliff) front = q.build; else if(q.build != front) path.addUnique(q.build);
        }
        if(placing()){ //놓을 자리의 바닥이 보여야 한다
            Block b = control.input.block; float off = b == null ? 0f : b.offset, h = (b == null ? 1 : b.size) * 3.2f, x = World.toTile(gx - off) * 8f + off, y = World.toTile(gy - off) * 8f + off; wall.clear(); rock = false;
            blocked(gx, gy, 0.3f, null, true); for(int i = 0; i < 4; i++) blocked(x + (i % 2 == 0 ? -h : h), y + (i < 2 ? -h : h), 0.3f, null, true);
            if(own != null) wall.remove(own); reveal(own); return;
        }
        if(front == null && !cliff || front != null && front == own || g.block() instanceof StaticWall) return; //똑바로 보이는 것을 가리키고 있다
        for(Building b : path) if(hidden(b, true)) reveal(b);
        near.clear(); int r = Mathf.ceil(reach / 8f) + 1; for(int dx = -r; dx <= r; dx++) for(int dy = -r; dy <= r; dy++){ Tile q = world.tile(g.x + dx, g.y + dy); if(q != null && q.build != null && q.build != front && Mathf.dst(gx, gy, q.worldx(), q.worldy()) < reach + 4f) near.addUnique(q.build); }
        found.clear(); Groups.unit.intersect(gx - reach, gy - reach, reach * 2f, reach * 2f, (Unit u) -> { found.add(u); });
        if(sc.sprites.on){ for(Building b : near) lying(gx, gy, b.x, b.y, b.block.size * 4f); for(Unit u : found) lying(gx, gy, u.x, u.y, u.hitSize / 2f); return; }
        near.sort(b -> b.dst2(gx, gy)); for(Building b : near) if(!keep.contains(b.pos()) && !want.contains(b.pos()) && hidden(b, true)) reveal(b);
        for(Unit u : found) if(!u.isFlying()){ wall.clear(); rock = false; if(blocked(u.x, u.y, sc.hs * 1.5f, null, true)) reveal(null); }
    }

    /** 매 프레임 그리기 전에 부른다. */
    void update(){
        mode = Core.settings.getInt("r3d-see", 0); tick++;
        float was = hole; if(mode == fade) aim(); else{ want.clear(); hole = 0f; } hole = Mathf.approachDelta(was, hole, 0.09f);
        for(var i = want.iterator(); i.hasNext; ){ int k = i.next(); if(!ghost.containsKey(k)) ghost.put(k, 0f); }
        if(ghost.size > 0){ keys.clear(); for(var e : ghost) keys.add(e.key); for(int i = 0; i < keys.size; i++){ int k = keys.items[i]; boolean w = want.contains(k); float a = Mathf.approachDelta(ghost.get(k, 0f), w ? 1f : 0f, w ? 0.09f : 0.05f); if(a <= 0f) ghost.remove(k, 0f); else ghost.put(k, a); } }
        if(mode != trace && hid.size > 0) hid.clear(); picked = null;
        if(mode == trace && (fixed || !Core.scene.hasMouse())){ Vec2 p = fixed ? Core.input.mouseWorld(mx, my) : Core.input.mouseWorld(); picked = world.buildWorld(p.x, p.y); }
    }
    /** 점검용: 마우스가 여기 있다고 치고 변화가 끝난 상태로 만든다. */
    public void probe(float x, float y){ fixed = true; mx = x; my = y; if(mode != fade) return; aim(); ghost.clear(); for(var i = want.iterator(); i.hasNext; ) ghost.put(i.next(), 1f); }
    public void free(){ fixed = false; }

    /** 건물이 비친 단계(0 그대로, 3 가장 옅음). */
    private int level(Building b){ return ghost.size == 0 ? 0 : Math.min(Mathf.ceil(ghost.get(b.pos(), 0f) * 3f - 0.001f), 3); }

    /** 비친 건물에서 나는 연기도 함께 옅어지는 정도(1이면 그대로). */
    float thin(float x, float y){ if(mode != fade || ghost.size == 0) return 1f; Building b = world.buildWorld(x, y); return b == null ? 1f : 1f - level(b) * 0.25f; }

    // ------------------------------------------------------------ 집기

    /** 화면에서 이 자리의 앞 건물을 지나쳐 그 뒤를 집을지. */
    boolean through(float x, float y){
        if(mode != fade && mode != trace) return false; if(placing()) return true; if(mode == trace && sc.sprites.on) return false; //스프라이트 보기에는 윤곽이 없다
        Tile t = world.tileWorld(x, y); Building b = t == null ? null : t.build;
        if(mode == fade) return b == null ? hole > 0.5f : ghost.size > 0 && ghost.get(b.pos(), 0f) > 0.5f;
        return b == null || hid.get(b.pos(), 0f) <= 0f;
    }
    /** 비친 건물 너머 바닥에 닿았을 때 그 바닥을 집을지. 아무것도 없는 땅이면 비친 건물을 집는다. */
    boolean ground(float x, float y){
        if(placing()) return true; if(mode == fade && world.buildWorld(x, y) != null) return true;
        found.clear(); Groups.unit.intersect(x - 12f, y - 12f, 24f, 24f, (Unit u) -> { found.add(u); }); for(Unit u : found) if(u.within(x, y, u.hitSize * 0.7f + 3f) && (sc.sprites.on || !u.isFlying() && blocked(u.x, u.y, sc.hs * 1.5f, null, false))) return true;
        return false;
    }

    // ------------------------------------------------------------ 모은 인스턴스 옮기기

    /** 방금 넣은 인스턴스가 어느 묶음의 어디인지 적어 둔다. kind: 0 불투명, 1 덧그림, 2 반투명, 3 유리 */
    private Group[] ng = new Group[64]; private int[] nf = new int[64], nk = new int[64]; private int notes, sheetFrom, lv; private boolean on; private float id, tint;
    void note(Group g, int kind){ if(!on) return; if(notes == ng.length){ ng = java.util.Arrays.copyOf(ng, notes * 2); nf = java.util.Arrays.copyOf(nf, notes * 2); nk = java.util.Arrays.copyOf(nk, notes * 2); } ng[notes] = g; nf[notes] = g.data.size; nk[notes++] = kind; }

    void clear(){ for(Pack p : packs){ for(Seq<Group> l : new Seq[]{p.opaque, p.drapes, p.clear}){ for(Group g : l) g.data.clear(); l.clear(); } } }

    void begin(Building b){
        on = false; lv = 0; if(mode == none || b == null) return;
        if(mode == fade){ lv = level(b); on = lv > 0; if(on){ sc.fluids.mark(); sc.puffs.mark(); } }
        else{ //가려졌는지는 여섯 프레임에 나눠 다시 잰다
            int k = b.pos(); if(!hid.containsKey(k) || (k + tick) % 6 == 0) hid.put(k, b.dst(cam.eye.x, cam.eye.y) < sc.lodDist && hidden(b, false) ? 1f : 0f);
            on = hid.get(k, 0f) > 0f; Tile t = b.tile; id = (Scene.low(b.block) || b.block instanceof Wall ? 1 + b.block.id * 37 % 90 : 91 + Mathf.mod(t.x * 7 + t.y * 29, 100)) / 255f; if(b == picked) id = 250 / 255f; tint = 0f;
        }
        notes = 0; sheetFrom = sc.sheets.size;
    }
    void begin(Unit u, float alt){
        on = mode == trace && alt < 2f && u.dst(cam.eye.x, cam.eye.y) < sc.lodDist * 1.5f && blocked(u.x, u.y, sc.hs * 1.5f, null, false); lv = 0; notes = 0; sheetFrom = sc.sheets.size; id = (200 + u.id % 49) / 255f; tint = u.team.color.toFloatBits();
    }
    void end(){
        if(!on) return; on = false; Pack p = packs[lv]; int n = Scene.inst; Group lg = null; int lf = -1;
        for(int i = notes - 1; i >= 0; i--){
            Group g = ng[i]; int f = nf[i], k = nk[i]; if(g.data.size < f + n || g == lg && f == lf) continue; lg = g; lf = f; float[] a = g.data.items;
            if(lv == 0){ if(k != 0 && k != 2) continue; Group t = twin(p, p.opaque, g); t.data.addAll(a, f, n); float[] q = t.data.items; int e = t.data.size; q[e - 1] = id; if(tint != 0f) q[e - 3] = tint; continue; }
            if(k == 3){ a[f + 10] = Scene.fade(a[f + 10], 1f - lv * 0.25f); continue; }
            twin(p, k == 0 ? p.opaque : k == 1 ? p.drapes : p.clear, g).data.addAll(a, f, n); g.data.size = f; if(f == 0) (k == 0 ? sc.opaque : k == 1 ? sc.drapes : sc.clear).remove(g, true);
        }
        if(lv > 0){ float m = 1f - lv * 0.25f; sc.fluids.thin(m); sc.puffs.thin(m); for(int i = sheetFrom; i < sc.sheets.size; i++){ float[] q = sc.sheets.get(i).v; for(int k = 3; k < 28; k += 7) q[k] = Scene.fade(q[k], m); } }
    }
    private static Group twin(Pack p, Seq<Group> l, Group g){
        Group t = p.twin.get(g); if(t == null){ t = new Group(); t.r = g.r; t.level = g.level; t.face = g.face; t.drape = g.drape; t.blend = g.blend; t.glow = g.glow; t.clip = g.clip; p.twin.put(g, t); } t.tex = g.tex; if(t.data.isEmpty()) l.add(t); return t;
    }

    // ------------------------------------------------------------ 그리기

    Shader mask, edge; private int fbo, color, depth, w, h;
    void load(String meshVert, String quadVert, Fi s){ mask = Gpu.shader(meshVert, s.child("mask.frag").readString()); edge = Gpu.shader(quadVert, s.child("edge.frag").readString()); }

    void uniforms(Shader s){ s.setUniformf("u_ghost", cut); s.setUniformf("u_sift", sc.ms ? 0f : 1f); s.setUniformf("u_see", at.x, at.y, at.z, hole * open); }
    /** 비친 건물도 그림자는 그대로 드리운다. */
    void shade(Shader s){ for(int l = 1; l < 4; l++) sc.draw(s, packs[l].opaque, 0); }
    void cover(boolean start){ if(hole > 0f && sc.ms) if(start) Gl.enable(Gl.sampleAlphaToCoverage); else Gl.disable(Gl.sampleAlphaToCoverage); }

    void draw(int sw, int sh){
        //비친 건물: 한 점의 네 표본 가운데 일부에만 그린다. 순서를 가릴 필요가 없고 깊이도 그대로 쓴다. 표본이 하나뿐이면 망점으로 대신한다
        for(int l = 1; l < 4; l++){
            Pack p = packs[l]; if(p.isEmpty()) continue; sc.back2.fresh = false; float a = 1f - l * 0.25f; if(sc.ms){ Gl.enable(Gl.sampleCoverage); Gl.sampleCoverage(1f - a, true); }else cut = a;
            Gl.disable(Gl.blend); Gl.depthMask(true); sc.mesh.bind(); sc.common(sc.mesh); sc.mesh.setUniformf("u_mode", 0f); sc.draw(sc.mesh, p.opaque, 1); sc.fineOn(0f); sc.draw(sc.fine, p.opaque, 2);
            Gl.enable(Gl.blend); Gl.depthMask(false); Blending.normal.apply(); sc.mesh.bind(); sc.mesh.setUniformf("u_mode", 1f); sc.draw(sc.mesh, p.drapes, 1); sc.fineOn(1f); sc.draw(sc.fine, p.drapes, 2);
            if(!p.clear.isEmpty()){ Gl.depthMask(true); Blending.normal.apply(); sc.mesh.bind(); sc.mesh.setUniformf("u_mode", 2f); sc.draw(sc.mesh, p.clear, 1); sc.fineOn(2f); sc.draw(sc.fine, p.clear, 2); Gl.depthMask(false); }
            if(sc.ms) Gl.disable(Gl.sampleCoverage); if(cut > 0f){ cut = 0f; sc.mesh.bind(); sc.mesh.setUniformf("u_ghost", 0f); sc.fine.bind(); sc.fine.setUniformf("u_ghost", 0f); }
        }
        if(!packs[0].opaque.isEmpty()) outline(sw, sh);
    }

    /** 가려진 것만 따로 그려 두고, 앞에 다른 것이 있는 점에 옅은 그림과 테두리를 얹는다. */
    private void outline(int sw, int sh){
        sc.behind(); int nw = Math.round(Core.graphics.getWidth() * Scene.lines() / Core.graphics.getHeight()), nh = Math.round(Scene.lines());
        if(nw != w || nh != h){
            if(fbo != 0){ Gl.deleteFramebuffer(fbo); Gl.deleteTexture(color); Gl.deleteRenderbuffer(depth); } w = nw; h = nh; color = Gl.genTexture(); Gl.bindTexture(Gl.texture2d, color); Gl.texImage2D(Gl.texture2d, 0, 0x8058, w, h, 0, Gl.rgba, Gl.unsignedByte, null);
            for(int k : new int[]{Gl.textureMinFilter, Gl.textureMagFilter}) Gl.texParameteri(Gl.texture2d, k, Gl.nearest); for(int k : new int[]{Gl.textureWrapS, Gl.textureWrapT}) Gl.texParameteri(Gl.texture2d, k, Gl.clampToEdge);
            depth = Gl.genRenderbuffer(); Gl.bindRenderbuffer(Gl.renderbuffer, depth); Gl.renderbufferStorage(Gl.renderbuffer, 0x81A6, w, h); Gl.bindRenderbuffer(Gl.renderbuffer, 0); fbo = Gl.genFramebuffer(); Gl.bindFramebuffer(Gl.framebuffer, fbo);
            Gl.framebufferTexture2D(Gl.framebuffer, Gl.colorAttachment0, Gl.texture2d, color, 0); Gl.framebufferRenderbuffer(Gl.framebuffer, Gl.depthAttachment, Gl.renderbuffer, depth);
        }
        Gl.bindFramebuffer(Gl.framebuffer, fbo); Gl.viewport(0, 0, w, h); Gl.disable(Gl.blend); Gl.depthMask(true); Gl.clearColor(0f, 0f, 0f, 0f); Gl.clear(Gl.colorBufferBit | Gl.depthBufferBit);
        mask.bind(); mask.setUniformMatrix4("u_proj", cam.cam.combined.val); mask.setUniformMatrix4("u_sun", sc.sun.val); mask.setUniformi("u_tex", 0); mask.setUniformi("u_nrm", 1); mask.setUniformi("u_zbuf", 7); mask.setUniformf("u_px", 1f / w, 1f / h); mask.setUniformf("u_near", cam.cam.near, cam.cam.far); mask.setUniformf("u_mode", 0f);
        mask.setUniformf("u_fine", 0f); sc.draw(mask, packs[0].opaque, 1); mask.setUniformf("u_fine", 1f); sc.draw(mask, packs[0].opaque, 2);
        if(sc.ms) sc.canvas.bind(); else sc.scene.bind(); Gl.viewport(0, 0, sw, sh); Gl.disable(Gl.depthTest); Gl.depthMask(false); Gl.enable(Gl.blend); Blending.normal.apply();
        edge.bind(); Gl.activeTexture(Gl.texture0); Gl.bindTexture(Gl.texture2d, color); edge.setUniformi("u_tex", 0); float s = Math.max(h / 1080f, 0.75f) * 1.6f; edge.setUniformf("u_px", s / w, s / h); sc.ground.render(edge, Gl.triangles, 0, 6); Gl.enable(Gl.depthTest);
    }
}
