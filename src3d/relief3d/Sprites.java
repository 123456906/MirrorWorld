package relief3d;

import arc.*;
import arc.files.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.power.*;

import java.lang.reflect.*;

import static mindustry.Vars.*;

/** 스프라이트 보기(키를 누르고 있는 동안). 건물과 유닛을 입체로 바꾸지 않고, 게임이 2D로 그리는 그림을 그 차례 그대로 바닥(높이 0)에 눕혀 그린다.
 *  게임의 묶음 그리기(SpriteBatch)를 물려받아 투영만 3D 카메라로 바꾸므로 그림, 색, 섞는 방식, 층 순서, 게임의 셰이더(짓는 중, 조립 중)가 2D 화면과 같다.
 *  땅, 물, 지형 벽, 어둠은 Scene이 그린 것을 그대로 쓴다. 그림을 가리는 것은 지형 벽뿐이다. */
public class Sprites extends SpriteBatch{
    static final int span = 1024; //그림자 그림이 덮는 칸 수. 게임의 가장 큰 맵(800칸)보다 넓다
    final Scene sc; final Cam3D cam;
    public boolean on, hold; //on: 이번 프레임은 스프라이트로 그린다, hold: 점검용으로 키를 누르고 있는 것으로 친다
    public int count; //눕혀 그린 그림 수
    private final Shader aura; private final FrameBuffer shade = new FrameBuffer(span, span); private final Target target = new Target();
    private boolean open, pin, bare, bright, shield, beam, making; private int w, h; //bare: 모으는 것이 화면 표시인지, 뒤의 넷: 번질 것, 보호막, 건설 광선, 짓는 중인 건물이 있는지
    private Scene.Plot over; private float veil, far, sx, sy; private final float[] view = new float[16];

    public Sprites(Scene sc, Cam3D cam, Fi s){
        super(4096, painter(s.child("sprite.vert").readString(), s.child("cover.glsl").readString() + s.child("sprite.frag").readString())); this.sc = sc; this.cam = cam;
        aura = Gpu.shader(s.child("aura.vert").readString(), s.child("cover.glsl").readString() + s.child("aura.frag").readString());
    }
    /** 가장자리 다듬기(MSAA)가 켜져 있으면 표본마다 그림을 따로 읽는다(sample). 멀거나 비스듬해서 한 점에 그림의 여러 점이 들어갈 때 자글거리지 않는다. 그래픽카드가 모르는 말이면 점마다 한 번만 읽는다(centroid). */
    private static Shader painter(String v, String f){
        if(Gpu.es) return Gpu.shader(v.replace("EACH", "centroid"), f.replace("EACH", "centroid"));
        try{ return new Shader(v.replace("EACH", "sample"), f.replace("EACH", "sample")){ @Override protected String preprocess(String c, boolean fragment){ return super.preprocess(c, fragment).replaceFirst("\n", "\n#extension GL_ARB_gpu_shader5 : enable\n"); } };
        }catch(RuntimeException e){ Log.info("Relief 3D: 표본마다 읽기를 쓸 수 없어 점마다 한 번만 읽습니다."); return new Shader(v.replace("EACH", "centroid"), f.replace("EACH", "centroid")); }
    }

    // ------------------------------------------------------------ 모으기

    /** 그릴 것을 모은다. 로직 디스플레이처럼 한 프레임에 한 번만 그려지는 것이 있어 게임보다 먼저 부른다. 부르는 차례는 게임의 Renderer.draw()와 같다. 땅, 지형 벽, 어둠, 조명, 안개, 날씨는 부르지 않는다. */
    void gather(){
        cam.place(); sc.bounds(); far = sc.fog; Camera prev = Core.camera, flat = sc.flatCam(); Batch van = Core.batch;
        numRequests = count = 0; bright = shield = beam = making = false; Core.camera = flat; Core.batch = this;
        try{
            setSort(true); Draw.proj(flat); transformMatrix.idt(); Draw.blend(); Draw.reset();
            Draw.drawRange(Layer.blockBuilding, () -> { if(making && sc.airVeil > 0f) aside(); Draw.shader(Shaders.blockbuild, true); }, () -> { Draw.shader(); if(making && sc.airVeil > 0f) lay(2f); });
            Draw.draw(Layer.light, () -> cover(state.rules.fog ? 1f : 0f)); Draw.draw(Layer.darkness, () -> cover(sc.airVeil)); Draw.draw(Layer.fogOfWar, () -> cover(0f)); //게임은 이 층에서 아래의 그림을 모두 어둡게 한다. 땅은 이미 어두우므로 그림마다 따로 어둡게 한다
            if(renderer.bloom != null){ Draw.draw(Layer.bullet - 0.02f, this::bloom); Draw.draw(Layer.effect + 0.02f, this::bloomed); }
            bare = true; control.input.drawCommanded(); Draw.draw(Layer.plans, renderer.overlays::drawBottom); bare = false;
            if(renderer.animateShields && Shaders.shield != null){ Draw.drawRange(Layer.shields, 1f, () -> { if(shield) aside(); }, () -> { if(shield) lay(0f); }); Draw.drawRange(Layer.buildBeam, 1f, () -> { if(beam) aside(); }, () -> { if(beam) lay(1f); }); }
            Draw.reset(); bare = true; Draw.draw(Layer.overlayUI, renderer.overlays::drawTop); bare = false;
            Draw.z(Layer.space); blocks(); shadow(); Groups.draw.draw(d -> { if(!(d instanceof WeatherState || d instanceof Player) && sees(d.x(), d.y(), d.clipSize())) if(d instanceof Bullet b && b.type.underwater) torpedo(b); else d.draw(); }); Draw.reset();
        }finally{ Core.batch = van; Core.camera = prev; }
    }
    /** 물속의 탄(어뢰). 게임은 이것을 땅과 물을 그리는 차례에 따로 그리므로, 여기서는 다른 모든 그림의 아래에 둔다. */
    private void torpedo(Bullet b){ Draw.z(Layer.floor); b.type.draw(b); b.type.drawLight(b); Draw.reset(); }
    private boolean sees(float x, float y, float clip){ return cam.cam.frustum.containsSphere(x, y, 0f, clip * 0.75f + 8f) && Mathf.dst(x, y, cam.eye.x, cam.eye.y) < far + clip; }

    private final Seq<Tile> still = new Seq<>(false, 256, Tile.class), live = new Seq<>(false, 1024, Tile.class); private final Seq<Building> seen = new Seq<>(false, 1024, Building.class), ends = new Seq<>(); private final IntSet linked = new IntSet(); private final FloatSeq rects = new FloatSeq(); private final Rect area = new Rect();
    /** 게임의 BlockRenderer.drawBlocks()와 같은 차례: 부서진 자리 > 움직이지 않는 부분(게임이 미리 구워 두는 것) > 나머지 > 금 간 자국 > 상태 표시 */
    private void blocks(){
        Team team = player.team(); boolean lights = renderer.lights.enabled(); renderer.blocks.drawDestroyed(); still.clear(); live.clear(); seen.clear(); linked.clear(); rects.clear();
        each(t -> {
            Block b = t.block(); Building q = t.build; if(!sees(t.drawx(), t.drawy(), b.clipSize) || q != null && q.inFogTo(team) && !q.wasVisible) return;
            if(b.displayShadow(t)) rects.add(t.x + b.sizeOffset, t.y + b.sizeOffset, b.size); if(q != null) seen.add(q); if(b.drawCached) still.add(t); if(!b.drawDynamic) return;
            if(q == null || linked.add(q.id)) live.add(t); if(q != null && q.power != null && q.power.links.size > 0) for(Building o : q.getPowerConnections(ends)) if(o.block instanceof PowerNode && linked.add(o.id)) live.add(o.tile); //화면 밖의 노드가 그리는 전선
        });
        //지형 벽(StaticWall 등 cacheLayer != normal)은 게임의 blockTree에 없어 위 훓기에서 빠진다: 3D에서 벽 그림자가 사라진다. 보이는 범위를 직접 훓어 그림자를 채운다
        Core.camera.bounds(area).grow(16f);
        int wx0 = Math.max(0, (int)(area.x / 8f) - 1), wy0 = Math.max(0, (int)(area.y / 8f) - 1);
        int wx1 = Math.min(world.width() - 1, (int)((area.x + area.width) / 8f) + 1), wy1 = Math.min(world.height() - 1, (int)((area.y + area.height) / 8f) + 1);
        for(int y = wy0; y <= wy1; y++) for(int x = wx0; x <= wx1; x++){
            Block b = world.rawTile(x, y).block();
            if(b instanceof mindustry.world.blocks.environment.StaticWall && b.hasShadow) rects.add(x + b.sizeOffset, y + b.sizeOffset, b.size);
        }
        for(Tile t : still){ Block b = t.block(); Draw.z(b.buildingCacheLayer.layer); pin = true; b.drawBaseCached(t); Draw.reset(); if(t.build != null && t.build.team != team && b.drawTeamOverlay){ t.build.drawTeam(); Draw.reset(); } pin = false; }
        for(Tile t : live){
            Block b = t.block(); Building q = t.build; Draw.z(Layer.block); b.drawBase(t); Draw.reset(); if(b.customShadow){ Draw.z(Layer.block - 1); b.drawShadow(t); }
            if(q != null){ if(q.damaged()){ Draw.z(Layer.blockCracks); q.drawCracks(); } if(q.team != team && b.drawTeamOverlay){ Draw.z(Layer.block); q.drawTeam(); } } Draw.reset();
        }
        for(Building q : seen){ if(!q.block.drawDynamic && q.damaged()){ Draw.z(Layer.blockCracks); q.drawCracks(); } if(lights) q.drawLight(); }
        if(renderer.drawStatus && Lod.l2) for(Building q : seen) if(q.block.hasConsumers && q.team == team) q.drawStatus(); Draw.reset();
    }
    /** 지형 벽이 아닌 블록을 게임이 그리는 차례(게임의 사분면 나무)로 훑는다. 나무를 읽을 수 없으면 아래 줄부터 훑는다. */
    private static Field tree; private static boolean lost;
    private void each(Cons<Tile> run){
        Core.camera.bounds(area).grow(16f);
        if(!lost) try{ if(tree == null){ tree = BlockRenderer.class.getDeclaredField("blockTree"); tree.setAccessible(true); } @SuppressWarnings("unchecked") QuadTree<Tile> q = (QuadTree<Tile>)tree.get(renderer.blocks); q.intersect(area, run); return; }catch(ReflectiveOperationException e){ lost = true; }
        for(int y = sc.ty0; y <= sc.ty1; y++) for(int x = sc.tx0; x <= sc.tx1; x++){ Tile t = world.rawTile(x, y); if(t.block() != Blocks.air && t.isCenter() && t.block().cacheLayer == CacheLayer.normal) run.get(t); }
    }

    /** 입체일 때와 똑같이 남는 것: 물에 들어간 유닛 둘레의 물결, 화면을 향해 서는 이름표와 지도 표식. Scene.gather()에서 건물과 유닛 대신 부른다. */
    void rest(){
        for(Unit u : Groups.unit) if(!u.type.flying && u.elevation <= 0.01f && !(u instanceof Legsc) && !u.inFogTo(player.team()) && cam.cam.frustum.containsSphere(u.x, u.y, 0f, u.hitSize * 2f + 12f) && sc.pools.depthAt(world.tileWorld(u.x, u.y)) > 0f) sc.rings.add(u.x, u.y, u.hitSize * 0.42f, Mathf.clamp(0.35f + u.vel.len() * 0.6f, 0.35f, 1f));
        for(Player p : Groups.player){ sc.cap.begin(); p.draw(); Draw.reset(); sc.resolve(Scene.effect, null, p, p.x, p.y, 0f, 1f, -1); }
        float k = 4f / renderer.getDisplayScale(); for(var m : state.markers.worldMarkers) sc.marker(m, k); state.rules.objectives.eachRunning(o -> { for(var m : o.markers) if(m.world != -1) sc.marker(m, k); });
    }

    // ------------------------------------------------------------ 그리기

    /** 물까지 그린 장면 위에 모아 둔 그림을 그린다. w, h: 장면 화면의 크기. 장면 화면이 묶인 채로 부르고, 끝나면 그대로 묶여 있다. */
    void draw(int w, int h){
        this.w = w; this.h = h; Camera prev = Core.camera; Batch van = Core.batch; shade(); target.beginBind(); target.setFrameBufferViewport(); walls();
        over = sc.split ? sc.vast : sc.near; over.veil.getTexture().bind(3); Gl.activeTexture(Gl.texture0); common(shader); veil = 1f; Core.batch = this; Core.camera = sc.flatCam(); open = true;
        try{ flush(); }finally{ open = false; Core.batch = van; Core.camera = prev; target.endBind(); } sc.near.veil.getTexture().bind(3); Gl.activeTexture(Gl.texture0);
        target.bind(); target.setFrameBufferViewport(); Gl.activeTexture(Gl.texture0); Gl.enable(Gl.blend); Blending.normal.apply(); Gl.depthMask(false);
    }
    private void common(Shader s){ s.bind(); s.setUniformi("u_texture", 0); s.setUniformi("u_veil", 3); s.setUniformf("u_area", over.ax, over.ay, 1f / over.size); s.setUniformf("u_from", cam.eye.x, cam.eye.y, far); }

    /** 건물 밑의 흐린 그림자: 게임과 같이 한 칸을 한 점으로 칠하고(shade) 부드럽게 늘려 건물이 있는 범위에 깐다(shadow). 게임의 그림에는 지형 벽의 그림자도 섞여 있어, 벽을 뺀 것을 따로 만든다. */
    private void shadow(){
        if(rects.isEmpty()) return; float x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f; float[] a = rects.items; for(int i = 0; i < rects.size; i += 3){ x0 = Math.min(x0, a[i]); y0 = Math.min(y0, a[i + 1]); x1 = Math.max(x1, a[i] + a[i + 2]); y1 = Math.max(y1, a[i + 1] + a[i + 2]); }
        sx = x0 - 1f; sy = y0 - 1f; float n = Math.min(x1 - sx + 1f, span), m = Math.min(y1 - sy + 1f, span); Tmp.tr1.set(shade.getTexture()); Tmp.tr1.set(0f, m / span, n / span, 0f); Draw.z(Layer.block - 1); Draw.rect(Tmp.tr1, (sx + n / 2f) * 8f - 4f, (sy + m / 2f) * 8f - 4f, n * 8f, m * 8f);
    }
    private void shade(){
        if(rects.isEmpty()) return; shade.begin(Color.clear); Draw.proj().setOrtho(0f, 0f, span, span); Draw.blend(Blending.disabled); Draw.color(0f, 0f, 0f, BlockRenderer.shadowColor.a); float[] a = rects.items; for(int i = 0; i < rects.size; i += 3) Fill.crect(a[i] - sx, a[i + 1] - sy, a[i + 2], a[i + 2]); Draw.flush(); Draw.blend(); Draw.reset(); shade.end();
    }

    /** 깊이를 지우고 지형 벽만 다시 새긴다. 그림이 땅, 풀, 물에 묻히거나 땅과 겹쳐 깜박이지 않으면서 벽에는 정확히 가려진다. 색은 이미 칠해져 있으므로 건드리지 않는다. */
    private void walls(){
        sc.back2.fresh = false; Gl.enable(Gl.depthTest); Gl.depthFunc(Gl.lequal); Gl.depthMask(true); Gl.clearDepthf(1f); Gl.clear(Gl.depthBufferBit); Gl.disable(Gl.blend); Gl.colorMask(false, false, false, false); boolean cliffs = !sc.cliffs.isEmpty();
        if(sc.see.hole > 0f){ //가려진 곳 보기가 벽에 구멍을 내고 있으면 색을 칠할 때와 같은 셰이더로 새겨야 구멍도 같다
            sc.see.cover(true); sc.mesh.bind(); sc.mesh.setUniformf("u_mode", 0f); sc.draw(sc.mesh, sc.opaque, 1); sc.fineOn(0f); sc.draw(sc.fine, sc.opaque, 2); if(cliffs){ sc.cliffs.shader.bind(); sc.cliffs.draw(sc.cliffs.shader); } sc.see.cover(false);
        }else{
            Shader d = sc.depth; d.bind(); d.setUniformMatrix4("u_proj", cam.cam.combined.val); d.setUniformi("u_tex", 0); d.setUniformf("u_mode", 0f); sc.draw(d, sc.opaque, 0);
            if(cliffs){ d = sc.cliffs.depth; d.bind(); d.setUniformMatrix4("u_proj", cam.cam.combined.val); d.setUniformMatrix4("u_sun", sc.sun.val); d.setUniformf("u_high", sc.hs * sc.wallH / Scene.tall); sc.cliffs.draw(d); }
        }
        Gl.colorMask(true, true, true, true); Gl.depthMask(false);
    }

    /** 게임이 제 화면(번짐, 보호막, 로직 디스플레이)에 그렸다가 돌아올 때 우리가 그리던 화면으로 돌아오게 하는 껍데기 */
    private class Target extends FrameBuffer{
        @Override public void bind(){ if(sc.ms) sc.canvas.bind(); else sc.scene.bind(); }
        @Override protected void setFrameBufferViewport(){ Gl.viewport(0, 0, w, h); }
    }

    private void cover(float v){ flush(); veil = v; }

    /** 총알과 효과의 번짐: 게임 설정에서 켜져 있으면 게임이 쓰는 것을 그대로 쓴다. 벽 뒤의 것이 비치지 않도록 벽의 깊이를 옮겨 둔다. 조명과 안개는 번진 뒤에 덮어야 하므로 그때는 한 번 더 거친다. */
    private int zbuf, zw, zh;
    private void bloom(){
        flush(); if(!bright) return; if(sc.airVeil > 0f){ aside(); veil = 0f; } Bloom b = renderer.bloom; b.capture(); int fb = b.buffer().getFramebufferHandle(), bw = b.buffer().getWidth(), bh = b.buffer().getHeight();
        if(bw != zw || bh != zh){ if(zbuf != 0) Gl.deleteRenderbuffer(zbuf); zw = bw; zh = bh; zbuf = Gl.genRenderbuffer(); Gl.bindRenderbuffer(Gl.renderbuffer, zbuf); Gl.renderbufferStorage(Gl.renderbuffer, Behind.depth24, zw, zh); Gl.bindRenderbuffer(Gl.renderbuffer, 0); }
        Gl.framebufferRenderbuffer(Gl.framebuffer, Gl.depthAttachment, Gl.renderbuffer, zbuf); target.bind(); Gl.bindFramebuffer(Behind.drawFbo, fb); Core.gl30.glBlitFramebuffer(0, 0, w, h, 0, 0, zw, zh, Gl.depthBufferBit, Gl.nearest); Gl.bindFramebuffer(Gl.framebuffer, fb);
    }
    private void bloomed(){ flush(); if(!bright) return; Gl.framebufferRenderbuffer(Gl.framebuffer, Gl.depthAttachment, Gl.renderbuffer, 0); renderer.bloom.render(); Gl.depthMask(false); if(sc.airVeil > 0f){ veil = sc.airVeil; lay(3f); } Gl.enable(Gl.depthTest); }

    /** 다른 화면에 모아 그리기 시작한다: 보호막과 건설 광선은 게임도 이렇게 모은 뒤 테두리와 무늬를 입힌다. */
    private void aside(){ flush(); FrameBuffer b = renderer.effectBuffer; b.resize(Core.graphics.getWidth(), Core.graphics.getHeight()); b.begin(Color.clear); }
    /** 모은 것을 바닥에 얹는다. kind: aura.frag의 종류 */
    private void lay(float kind){
        renderer.effectBuffer.end(); common(aura); renderer.effectBuffer.getTexture().bind(0); aura.setUniformMatrix4("u_projTrans", cam.cam.combined.val); aura.setUniformf("u_cover", veil, 1f); aura.setUniformf("u_time", Time.time / Scl.scl(1f)); aura.setUniformf("u_dp", Scl.scl(1f)); aura.setUniformf("u_kind", kind);
        Blending.normal.apply(); sc.ground.render(aura, Gl.triangles, 0, 6);
    }

    // ------------------------------------------------------------ 게임의 묶음 그리기에서 바꾸는 것

    /** 모으는 동안에는 그리지 않는다. */
    @Override protected void flush(){ if(open) super.flush(); }
    /** 게임이 미리 구워 두는 그림은 정해진 한 층에 모두 그려진다. */
    @Override protected void z(float z){ if(!pin) super.z(z); }
    @Override protected void draw(Texture tex, float[] v, int off, int n){ if(!flushing){ count += n / SPRITE_SIZE; note(); } super.draw(tex, v, off, n); }
    /** 건설 예정, 선택 상자 같은 표시(bare)는 지형 벽에도 가려지지 않는다(입체일 때와 같다). */
    @Override protected void draw(Runnable r){ if(!flushing) note(); super.draw(flushing || !bare ? r : () -> { flush(); Gl.disable(Gl.depthTest); r.run(); flush(); Gl.enable(Gl.depthTest); }); }
    private void note(){ if(bare) return; if(z > Layer.bullet - 0.02f && z < Layer.effect + 0.02f) bright = true; else if(Math.abs(z - Layer.shields) < 1f) shield = true; else if(Math.abs(z - Layer.buildBeam) < 1f) beam = true; else if(z == Layer.blockBuilding) making = true; }

    /** 투영이 게임의 2D 카메라면 바닥을 보는 3D 카메라로 바꾼다. 로직 디스플레이의 속처럼 다른 곳에 그리는 중이면 그대로 둔다. */
    @Override protected void setupMatrices(){
        Shader s = getShader(); boolean floor = java.util.Arrays.equals(projectionMatrix.val, sc.flat.mat.val);
        if(floor){ float[] p = cam.cam.combined.val, t = transformMatrix.val; for(int i = 0; i < 4; i++){ view[i] = p[i] * t[Mat.M00] + p[i + 4] * t[Mat.M10]; view[i + 4] = p[i] * t[Mat.M01] + p[i + 4] * t[Mat.M11]; view[i + 8] = p[i + 8]; view[i + 12] = p[i] * t[Mat.M02] + p[i + 4] * t[Mat.M12] + p[i + 12]; } s.setUniformMatrix4("u_projTrans", view); }else super.setupMatrices();
        if(s == shader) s.setUniformf("u_cover", floor ? veil : -1f, blending.dst == Gl.one ? 0f : 1f);
    }
}
