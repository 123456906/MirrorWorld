package relief3d;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.entities.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.Liquid;
import mindustry.world.*;
import mindustry.world.blocks.ConstructBlock.*;
import mindustry.world.blocks.distribution.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.liquid.*;
import mindustry.world.blocks.payloads.*;

import java.nio.*;

import static mindustry.Vars.*;

/** 한 프레임을 3D로 그린다: 바닥 캡처 > 그리기 호출 수집 > 그림자 > 메시 > 평면 그림 > 화면 합성. */
public class Scene{
    static final int build = 0, prop = 1, unit = 2, bullet = 3, effect = 4, overlay = 5, wall = 6;
    static final int inst = 14; //인스턴스당 float: 위치3+높이배율, 행렬4, 기울기2, 색, 혼합색, 바닥, 예비
    static final int chunk = 16, close = 120, endless = 610; static final float tall = 3f; //close: 이 거리(칸)까지는 땅 그림을 촘촘하게 담는다, endless: 표시 거리가 이 값이면 맵 끝까지 그린다, tall: 높이 100%일 때의 배율

    final Cam3D cam;
    public final Reliefs lib = new Reliefs();
    public final Capture cap = new Capture();
    final Camera flat = new Camera(){ //겹침 표시(건설 미리보기 등)가 마우스 위치를 물을 때는 3D 카메라로 답한다
        @Override public Vec2 unproject(Vec2 s, float vx, float vy, float vw, float vh){ return cam.unproject(s, vx, vy, vw, vh); }
        @Override public Vec2 project(Vec2 w, float vx, float vy, float vw, float vh){ return cam.project(w, vx, vy, vw, vh); }
    };
    /** 위에서 본 땅 그림 한 벌(땅, 유체, 어둠과 조명)과 그것이 덮는 네모 */
    static class Plot{
        float ax, ay, size; final FrameBuffer floor, veil; final Pools.Basin basin; boolean dirty = true; int age;
        Plot(int detail, int cover, int liquid){ floor = new FrameBuffer(detail, detail); veil = new FrameBuffer(cover, cover); basin = new Pools.Basin(liquid); smooth(floor.getTexture()); }
        /** 멀거나 비스듬한 땅이 자글거리지 않게, 줄인 그림을 함께 두고 읽는다 */
        static void smooth(Texture t){ if(keen == 0) return; t.setFilter(Texture.TextureFilter.mipMapLinearLinear, Texture.TextureFilter.linear); t.bind(0); if(Core.graphics.supportsExtension("GL_EXT_texture_filter_anisotropic") || Core.graphics.supportsExtension("GL_ARB_texture_filter_anisotropic")) Gl.texParameterf(Gl.texture2d, 0x84FE, keen); Gl.generateMipmap(Gl.texture2d); }
        void dispose(){ floor.dispose(); veil.dispose(); basin.dispose(); }
    }
    static final int keen = Integer.getInteger("r3d.aniso", 4); //비스듬한 땅을 몇 배까지 자세히 읽을지. 0이면 줄인 그림을 만들지 않는다(비교용)
    static final int fineness = Gpu.es ? 2048 : 4096; //땅 그림과 그림자 지도의 한 변. 휴대폰은 메모리와 보이는 거리에 맞춰 반으로 줄인다
    private final Pace pace = new Pace(); private static float share = 1f; /** 그리는 화면의 세로 점 수 */ static float lines(){ return Core.graphics.getHeight() * share; }
    final Plot near = new Plot(fineness, 1024, fineness / 4); Plot vast, plot = near; boolean split; //near: 카메라 둘레, vast: 맵 전체(둘레 너머까지 보일 때만 만든다), plot: 지금 묶어 둔 것
    final SunMap shadow = new SunMap(fineness);
    final FrameBuffer scene = new FrameBuffer(2, 2, true);
    final Mat3D sun = new Mat3D(), tmpM = new Mat3D();
    final Vec3 toSun = new Vec3(0.62f, -0.34f, 0.66f).nor();
    final Color back = new Color(0.035f, 0.037f, 0.05f, 1f);

    /** 같은 메시와 그림을 쓰는 인스턴스 묶음. */
    static final boolean heights = System.getProperty("h.tops") != null; //점검용: 부품 높이를 로그에 적는다
    static class Group{ boolean coat; float[] clip; Color team; int face; float glow; Relief r; TextureRegion tex; int level; boolean drape; Blending blend = Blending.normal; final FloatSeq data = new FloatSeq(); int offset, lit, home, stamp, mark; } //lit: 앞에서부터 그림자 지도에 드는 개수
    static class Sheet{ boolean over, deep; float glow; Texture tex; Blending blend; float layer; int order; boolean depth; final float[] v = new float[28]; }
    static class Placed{ int level; Relief r; float x, y, z0, zs, i00, i01, i10, i11, w, h, m00, m10; float top, foot; boolean yard; final int[] gates = new int[4]; }
    static class Chunk{ final int cx, cy; Chunk(int x, int y){ cx = x; cy = y; } final ObjectMap<Relief, FloatSeq> data = new ObjectMap<>(), lod = new ObjectMap<>(); boolean dirty = true, fresh = true; final IntSeq lots = new IntSeq(), wide = new IntSeq(); float reach, brim = 9f, off, turn; int mark; boolean moved = true, stale, seen, whole; Kept kept; } //lots: 지형 벽이 아닌 블록이 놓인 칸, wide: 그중 제 칸 밖 멀리까지 그리는 것(보호막, 전력선, 다리), reach: 그 블록들이 칸 밖으로 나가는 폭, brim: 블록의 몸만 쳤을 때의 폭, seen: 네모 자체가 화면에 드는지, whole: 네모가 화면과 표시 거리 안에 통째로 드는지(건물을 하나하나 거를 필요가 없다)

    final Seq<Group> panes = new Seq<>(), opaque = new Seq<>(), clear = new Seq<>(), drapes = new Seq<>();
    final ObjectMap<Relief, Group[]> groupOf = new ObjectMap<>();
    final ObjectMap<Relief, LongMap<Group>> drapeOf = new ObjectMap<>(); private final ObjectMap<Relief, Group[]> coatOf = new ObjectMap<>();
    final Seq<Sheet> sheets = new Seq<>(), sheetPool = new Seq<>(true, 1024, Sheet.class); int sheetUsed;
    final Seq<Placed> stack = new Seq<>(true, 32, Placed.class), placedPool = new Seq<>(true, 32, Placed.class); int placedUsed;
    final LongMap<Float> supports = new LongMap<>();
    final FloatSeq samples = new FloatSeq();
    Chunk[] chunks = {}; int cw, ch;

    //그릴 것을 모으는 네모(월드 좌표와 칸)와 완전히 흐려지는 거리
    final Rect area = new Rect(), spread = new Rect(); int tx0, ty0, tx1, ty1; float fog;
    float hs, wallH, flyZ, lodDist, drawDist, rel = 0.55f; //hs: 원본 비율에 대한 높이 배율, rel: 그중 윗면 굴곡에 쓰는 몫(나머지는 몸통을 높인다)
    FloatBuffer stream = Buffers.newFloatBuffer(1 << 18); int streamId, vao;
    final Mesh sheetMesh = new Mesh(false, 6 * 4096, 0, VertexAttribute.position3, VertexAttribute.color, VertexAttribute.texCoords, VertexAttribute.mixColor);
    final float[] sheetV = new float[6 * 4096 * 7];
    final Mesh ground = new Mesh(true, 6, 0, VertexAttribute.position3);
    public int statInst, statTris, statSheets; public float msGather, msTotal;

    public final Pools pools; public final Ground land; public final Cliffs cliffs; boolean cliffy, fineLand; final Behind back2 = new Behind(); final Canvas canvas = new Canvas(); boolean ms; final FloatSeq rings = new FloatSeq(); final float[] ringV = new float[48];
    public final See see; //가려진 곳 보기
    public Camera flatCam(){ look(area); return flat; }
    public final Sprites sprites; //스프라이트 보기
    public final Puffs puffs; public final Waves waves; public final Shields shields; public final Beams beams; private final Rays rays; final Bolts bolts; public final Cones cones; public final Spans spans; //연기와 불을 부피로, 고리 모양 효과와 보호막과 채광 광선을 입체로
    Shader glassS; final Fluids fluids; float fluidTop; final IntFloatMap paneZ = new IntFloatMap();
    Shader mesh, groundS, sheetS, fine, glowS; final Shader depth, blur, smooth; final Twins twins = Twins.now = new Twins();
    final FrameBuffer glow = new FrameBuffer(2, 2), glow2 = new FrameBuffer(2, 2), glow3 = new FrameBuffer(2, 2);

    public Scene(Cam3D cam, Fi root) throws Exception{
        this.cam = cam;
        lib.load(root); lib.index(); lib.flames();
        Flats.generate(lib); lib.index(); //方块体覆盖墙/建筑/单位模型后重建贴图索引
        Fi s = root.child("shaders");
        String common = s.child("common.glsl").readString();
        twins.add(s.child("mesh.vert").readString(), common + s.child("mesh.frag").readString(), x -> mesh = x);
        depth = Gpu.shader(s.child("mesh.vert").readString(), s.child("depth.frag").readString());
        String sky = s.child("surface.glsl").readString(), rock = s.child("rock.glsl").readString(), earth = s.child("ground.glsl").readString(), stream = s.child("flow.glsl").readString();
        twins.add(s.child("ground.vert").readString(), common + sky + s.child("ground.frag").readString().replace("FLOW", stream).replace("GROUND", earth), x -> groundS = x);
        land = new Ground(s.child("grass.vert").readString().replace("FLOW", stream), common + s.child("grass.frag").readString(), s.child("quad.vert").readString(), s.child("lay.frag").readString().replace("FLOW", stream));
        cliffs = new Cliffs(s.child("cliff.vert").readString(), common + sky + s.child("cliff.frag").readString().replace("ROCK", rock), s.child("cliffdepth.frag").readString());
        twins.add(s.child("sheet.vert").readString(), common + s.child("sheet.frag").readString(), x -> sheetS = x);
        twins.add(s.child("mesh.vert").readString(), common + sky + s.child("fine.frag").readString().replace("ROCK", rock), x -> fine = x);
        String flow = s.child("flow.glsl").readString(), surf = s.child("surface.glsl").readString();
        String screen = s.child("screen.glsl").readString(), pool = s.child("pool.glsl").readString();
        twins.add(s.child("mesh.vert").readString(), common + surf + "uniform float u_time;\n" + flow + screen + s.child("glass.frag").readString(), x -> glassS = x);
        pools = new Pools(s.child("pool.vert").readString().replace("POOL", pool), common + surf + screen + s.child("water.frag").readString().replace("POOL", pool).replace("FLOW", flow), common + surf + s.child("bed.frag").readString().replace("POOL", pool).replace("FLOW", flow).replace("GROUND", earth), s.child("quad.vert").readString(), s.child("shore.frag").readString());
        fluids = new Fluids(s.child("fluid.vert").readString().replace("FLOW", flow), common + surf + s.child("fluid.frag").readString().replace("FLOW", flow));
        twins.add(s.child("mesh.vert").readString(), common + s.child("glow.frag").readString(), x -> glowS = x);
        blur = Gpu.shader(s.child("quad.vert").readString(), s.child("blur.frag").readString()); smooth = Gpu.shader(s.child("quad.vert").readString(), s.child("smooth.frag").readString());
        IntBuffer ib = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, ib); vao = ib.get(0); streamId = Gl.genBuffer();
        ground.setVertices(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 1, 1, 0, 0, 1, 0, 0, 0, 0});
        puffs = new Puffs(this, cam, s.child("puff.vert").readString(), common + s.child("puff.frag").readString(), s.child("quad.vert").readString(), s.child("puffmix.frag").readString()); waves = new Waves(this, cam, s.child("wave.vert").readString(), common + s.child("wave.frag").readString()); shields = new Shields(this, cam, s.child("shield.vert").readString(), common + s.child("shield.frag").readString()); beams = new Beams(this, cam, s.child("beam.vert").readString(), common + s.child("beam.frag").readString(), new Sparks(this, cam, s.child("spark.vert").readString(), s.child("spark.frag").readString())); bolts = new Bolts(this, cam, s.child("bolt.vert").readString(), common + s.child("bolt.frag").readString(), s.child("tape.vert").readString(), common + s.child("tape.frag").readString()); rays = new Rays(this, cam, s.child("ray.vert").readString(), common + s.child("ray.frag").readString()); cones = new Cones(this, cam, s.child("cone.vert").readString(), common + s.child("cone.frag").readString()); spans = new Spans(this, cam, s.child("span.vert").readString(), common + s.child("span.frag").readString());
        see = new See(this, cam); see.load(s.child("mesh.vert").readString(), s.child("quad.vert").readString(), s); sprites = new Sprites(this, cam, s);
    }

    public void reset(){
        cw = world.width() / chunk + 1; ch = world.height() / chunk + 1; chunks = new Chunk[cw * ch]; for(int i = 0; i < chunks.length; i++) chunks[i] = new Chunk(i % cw, i / cw); news.clear(); news.addAll(chunks); arms = new float[0]; wings = new float[0]; supports.clear(); rims.clear(); paths.clear(); older.clear(); beams.learn(); pools.reset(); land.renew(); cliffs.reset(); near.size = 0f; paved();
        if(vast != null){ vast.dispose(); vast = null; }
    }
    /** 땅 그림을 새로 그리게 한다. */
    public void paved(){ near.dirty = true; if(vast != null) vast.dirty = true; }

    public void dirty(Tile t){
        if(t == null || chunks.length == 0) return; cliffs.dirty(t.x, t.y);
        for(int cy = Math.max((t.y - 8) / chunk, 0); cy <= Math.min((t.y + 8) / chunk, ch - 1); cy++) for(int cx = Math.max((t.x - 8) / chunk, 0); cx <= Math.min((t.x + 8) / chunk, cw - 1); cx++){ Chunk c = chunks[cy * cw + cx]; if(!c.moved){ c.moved = true; news.add(c); } }
        for(int dx = -2; dx <= 2; dx += 2) for(int dy = -2; dy <= 2; dy += 2){
            int x = (t.x + dx) / chunk, y = (t.y + dy) / chunk;
            if(x >= 0 && y >= 0 && x < cw && y < ch) chunks[y * cw + x].dirty = true;
        }
    }

    /** 마우스가 가리키는 지점 계산용 윗면 높이. */
    public float pickHeight(float x, float y){
        Tile t = world.tileWorld(x, y);
        if(t == null) return 0f;
        if(t.build != null) return sprites.on ? 0f : low(t.build.block) ? 0.9f * hs : tops.get(t.build.block.id, 4f * hs) * 0.8f;
        if(sprites.on && cliffy && Cliffs.natural(t.block())) return Cliffs.height(x, y) * hs * wallH / tall; //절벽 가장자리에 걸친 그림도 보이는 칸 그대로 집는다
        return t.block() instanceof StaticWall ? Flats.WALL_H : 0f; //方块墙：固定高
    }

    static boolean low(Block b){ return b instanceof Conveyor || b instanceof StackConveyor || b instanceof Duct || b instanceof Conduit || b instanceof PayloadConveyor; }

    // ------------------------------------------------------------ 수집

    /** 거리 d에서 쓸 메시: 0 원래 메시, 1~3 단순 메시, 4 상자. 단순하게 만들며 생긴 오차가 화면 한 점의 0.7배보다 작아지는 단계를 고르므로 바뀌는 순간이 보이지 않는다. far: 상세 표시 거리 밖(조금 더 너그럽게) */
    int level(Relief r, float d, boolean far){
        if(!r.steps || (skip & 2) != 0) return far ? 4 : 0;
        int l = 0; d *= far ? pixel * 1.6f : pixel; while(l < 3 && d > Relief.ERR[l]) l++; return l;
    }
    float dot, speck; //dot: 거리 1에서 화면 한 점의 크기, speck: 지금 다루는 건물에서 화면 한 점보다 작은 크기
    float pixel; int least; //pixel: 거리 1에서 화면 한 점의 0.7배 크기, least: 이 패스에서 쓸 가장 고운 단계(그림자는 1)

    /** face: 뒤를 보는 면을 거르는 방법. 0 거르지 않음, 1 거름, 2 거름(거울처럼 뒤집힌 그림) */
    Group group(Relief r, boolean lod, boolean trans){ return group(r, lod ? 4 : 0, trans, 0); }
    Group group(Relief r, int level, boolean trans, int face){
        Group[] g = groupOf.get(r); if(g == null) groupOf.put(r, g = new Group[30]);
        int i = level + (trans ? 5 : 0) + face * 10;
        if(g[i] == null){ g[i] = new Group(); g[i].r = r; g[i].level = level; g[i].face = face; g[i].tex = r.region; g[i].home = trans ? 2 : 0; }
        if(g[i].data.isEmpty()) (trans ? clear : opaque).add(g[i]); touch(g[i]);
        see.note(g[i], trans ? 2 : 0); return g[i];
    }

    /** 팀마다 미리 칠해 둔 그림(블록-team-팀이름)이면 그 팀의 바탕색, 흰 그림이면 흰색(칠은 그리기 호출의 색으로 한다). */
    static Color teamTint(String name){
        int i = name.indexOf("-team-"); if(i >= 0) for(Team t : Team.baseTeams) if(t.name.equals(name.substring(i + 6))) return t.palette[1]; return Color.white;
    }
    Group drape(Relief r, int level, Cmd c, Reliefs.Entry e){
        LongMap<Group> m = drapeOf.get(r); if(m == null) drapeOf.put(r, m = new LongMap<>());
        long k = Reliefs.key(c.tex, c.u, c.v, c.u2, c.v2) * 2 + (c.blend == Blending.additive ? 1 : 0); k = k * 5 + level; Group g = m.get(k);
        if(g == null){ g = new Group(); g.r = r; g.level = level; g.drape = true; g.team = r.asm && e != null && e.name.contains("-team") ? teamTint(e.name) : null; g.blend = c.blend; g.tex = r.fine() && e != null && e.decal != null ? e.decal : new TextureRegion(c.tex, c.u, c.v, c.u2, c.v2); g.glow = c.blend == Blending.additive ? 1f : e == null ? 0f : e.flat ? 1f : e.glow; m.put(k, g); }
        g.home = 1; if(g.data.isEmpty()) drapes.add(g); touch(g);
        see.note(g, 1); return g;
    }

    // ------------------------------------------------------------ 한 색으로 덮는 효과

    /** 건물이나 유닛을 한 색으로 덮었다가 지우는 효과(수리, 본진 강화, 조종 시작). 게임은 위에서 본 그림을 덮지만, 입체에서는 그 모델의 모든 면에 같은 색을 입힌다. used: 이번 프레임에 모델에 입혔는지 */
    static class Coat{ float color, mix; boolean used; }
    private final IntMap<Coat> coats = new IntMap<>(); private final Seq<Group> films = new Seq<>(); static final int nobody = Integer.MIN_VALUE;
    /** 이 효과가 덮는 것의 번호. 건물은 놓인 칸, 유닛은 음수 */
    static int target(EffectState s){
        if(s.data instanceof Block b){ Building q = world.buildWorld(s.x, s.y); return q != null && q.block == b && Math.abs(q.x - s.x) + Math.abs(q.y - s.y) < 1f ? q.pos() : nobody; }
        if(s.data instanceof BlockUnitc u) return u.tile() == null ? nobody : u.tile().pos();
        return s.data instanceof Unit u && u.isAdded() ? -1 - u.id : nobody;
    }
    /** 이 효과가 통째로 그리는 건물이나 유닛의 그림(위에서 본 모습). 없으면 null */
    static TextureRegion portrait(EffectState s){
        return s.data instanceof Block b ? b.fullIcon : s.data instanceof BlockUnitc u ? u.tile() == null ? null : u.tile().block.fullIcon : s.data instanceof Unit u ? u.type.fullIcon : s.data instanceof mindustry.type.UnitType t ? t.fullIcon : s.data instanceof mindustry.world.blocks.units.UnitAssembler.YeetData y ? y.item.fullIcon : null;
    }
    static boolean shows(Cmd c, TextureRegion r){ return c.rect && c.tex == r.texture && Math.abs(Math.min(c.u, c.u2) - Math.min(r.u, r.u2)) < 1e-5f && Math.abs(Math.min(c.v, c.v2) - Math.min(r.v, r.v2)) < 1e-5f && Math.abs(Math.abs(c.u2 - c.u) - Math.abs(r.u2 - r.u)) < 1e-5f; }
    /** 건물과 유닛을 입체로 바꾸기 전에, 지금 색으로 덮이는 것을 모은다. */
    private void coats(){
        coats.clear(); films.clear();
        for(Drawc d : Groups.draw){
            if(!(d instanceof EffectState s) || s.data == null) continue; int k = target(s); TextureRegion r = k == nobody ? null : portrait(s); if(r == null) continue;
            cap.begin(); s.draw(); Draw.reset();
            for(int i = 0; i < cap.cmds.size; i++){ Cmd c = cap.cmds.items[i]; if(alpha(c.mix) < 0.97f || !shows(c, r)) continue; Coat o = coats.get(k); if(o == null) coats.put(k, o = new Coat()); if(alpha(c.color) > alpha(o.color)){ o.color = c.color; o.mix = c.mix; } }
        }
    }
    private void coat(Coat o, Relief r, int level, float x, float y, float z, float zs, float m00, float m01, float m10, float m11, float sx, float sy, float foot, boolean air){
        o.used = true; if(alpha(o.color) <= 0.01f) return; int l = level == 4 ? 0 : level; Group[] a = coatOf.get(r); if(a == null) coatOf.put(r, a = new Group[4]); Group g = a[l];
        if(g == null){ TextureRegion w = Core.atlas.white(); float u = (w.u + w.u2) / 2f, v = (w.v + w.v2) / 2f; g = a[l] = new Group(); g.r = r; g.level = l; g.drape = g.coat = true; g.tex = new TextureRegion(w.texture, u, v, u, v); g.glow = 0.6f; }
        g.home = 1; if(g.data.isEmpty()) films.add(g); touch(g); see.note(g, 1); push(g.data, x, y, z, zs, m00, m01, m10, m11, sx, sy, o.color, o.mix, foot); if(air) g.data.items[g.data.size - 1] = airVeil;
    }

    /** 덧그림이 이 부품과 같은 자리, 같은 크기, 같은 방향(대칭이면 90도 돌린 것도)인지 */
    static boolean same(Placed p, Cmd c, Reliefs.Entry e){
        return Math.abs(p.x - c.x) < 0.4f && Math.abs(p.y - c.y) < 0.4f && (e != null && e.decal != null && p.r.fine() && c.w < p.w + 0.6f && c.h < p.h + 0.6f || Math.abs(Math.abs(p.w) - Math.abs(c.w)) < 0.6f && Math.abs(Math.abs(p.h) - Math.abs(c.h)) < 0.6f)
            && (Math.abs(p.m00 - c.m00) < 0.03f && Math.abs(p.m10 - c.m10) < 0.03f || p.r.fine() && p.r.w == p.r.h && Math.abs(Math.abs(p.m00 * c.m00 + p.m10 * c.m10) - 0.5f) > 0.47f);
    }

    /** 발열처럼 머리와 크기가 다른 덧그림을 머리 표면에 입힌다. 그림 밖은 잘라 낸다. */
    boolean glowOn(Cmd c, Reliefs.Entry e){ return glowOn(c, e, false); }
    /** turn: 90도 돌려도 같은 모양인 본체에 돌려 그린 그림도 입힐지 */
    boolean glowOn(Cmd c, Reliefs.Entry e, boolean turn){
        boolean any = false;
        for(int i = stack.size - 1; i >= 0; i--){
            Placed p = stack.items[i]; if(!p.r.head && !p.r.asm || p.r.bottom || p.w * c.w <= 0f || Math.abs(p.x - c.x) > 0.4f || Math.abs(p.y - c.y) > 0.4f || !(turn && p.r.w == p.r.h) && (Math.abs(p.m00 - c.m00) > 0.03f || Math.abs(p.m10 - c.m10) > 0.03f)) continue;
            Group g = drape(p.r, p.level == 4 ? 0 : p.level, c, e); if(g.clip == null){ float u = (c.u + c.u2) / 2f, v = (c.v + c.v2) / 2f, du = (c.u2 - c.u) / 2f * p.w / c.w, dv = (c.v2 - c.v) / 2f * p.h / c.h; g.clip = new float[]{Math.min(c.u, c.u2), Math.min(c.v, c.v2), Math.max(c.u, c.u2), Math.max(c.v, c.v2)}; g.tex = new TextureRegion(c.tex, u - du, v - dv, u + du, v + dv); }
            float kx = p.w / (p.r.w * 0.25f), ky = p.h / (p.r.h * 0.25f); push(g.data, c.x, c.y, p.z0, p.zs, c.m00 * kx, c.m01 * ky, c.m10 * kx, c.m11 * ky, 0f, 0f, c.color, c.mix, p.foot); if(aloft) g.data.items[g.data.size - 1] = airVeil; any = true; if(e != null && p.r.unit && e.name.endsWith("-cell")) tail(c, p); if(!p.r.asm || e != null && e.name.endsWith("-cell")) break; //팀 색 칸은 맨 위의 몸체에만
        }
        return any;
    }

    static void push(FloatSeq d, float x, float y, float z, float zs, float m00, float m01, float m10, float m11, float sx, float sy, float color, float mix, float base){
        d.ensureCapacity(inst); float[] a = d.items; int i = d.size;
        a[i] = x; a[i + 1] = y; a[i + 2] = z; a[i + 3] = zs; a[i + 4] = m00; a[i + 5] = m01; a[i + 6] = m10; a[i + 7] = m11; a[i + 8] = sx; a[i + 9] = sy; a[i + 10] = color; a[i + 11] = mix; a[i + 12] = base; a[i + 13] = 1f;
        d.size = i + inst;
    }

    Placed placed(){ if(placedUsed >= placedPool.size) placedPool.add(new Placed()); return placedPool.items[placedUsed++]; }

    /** 혼합색 자리에 빛나는 정도만 담는다(알파가 0이라 색은 섞이지 않는다) */
    static float glow(float g){ int k = (int)(Mathf.clamp(g) * 255f); return Float.intBitsToFloat(k | k << 8 | k << 16); }
    static float alpha(float packed){ return ((Float.floatToRawIntBits(packed) >>> 24) & 0xfe) / 254f; }
    static float fade(float packed, float m){ int i = Float.floatToRawIntBits(packed); return Float.intBitsToFloat(i & 0xffffff | ((int)((i >>> 24) * m) & 0xfe) << 24); }
    static float al(Cmd c){ return alpha(c.color); }
    static boolean black(float packed){ return (Float.floatToRawIntBits(packed) & 0xffffff) == 0; }

    /** 이 그림이 얹힐 자리의 높이(아래에 깔린 메시 윗면). 아무것도 없으면 NaN. */
    float support(Cmd c, Relief r, float pick){
        if(stack.isEmpty()) return Float.NaN;
        samples.clear();
        int step = Math.max((int)Math.sqrt(r.gw * r.gh / 24f), 1); float kx = c.w / r.w, ky = c.h / r.h; int total = 0;
        for(int gy = step / 2; gy < r.gh; gy += step) for(int gx = step / 2; gx < r.gw; gx += step){
            if(r.grid[gy * r.gw + gx] == 0) continue;
            total++;
            float lx = (gx * 4 + 2 - r.w / 2f) * kx, ly = (r.h / 2f - gy * 4 - 2) * ky;
            float z = under(c.x + c.m00 * lx + c.m01 * ly, c.y + c.m10 * lx + c.m11 * ly);
            if(!Float.isNaN(z)) samples.add(z);
        }
        if(samples.size == 0 || samples.size < total * 0.15f) return Float.NaN;
        samples.sort();
        return samples.items[Math.min((int)(samples.size * pick), samples.size - 1)];
    }

    /** 머리에 난 창의 바닥: 맨 위에 놓인 머리에서 이 그림이 덮는 자리 가운데 가장 낮은 곳. 그림의 네모가 머리 밖으로 나가도 받침을 바닥으로 잡지 않는다. */
    float floor(Cmd c){
        Placed p = stack.peek(); float low = 1e6f;
        for(int i = 0; i < 81; i++){
            float lx = (i % 9 / 8f - 0.5f) * c.w * 0.9f, ly = (i / 9 / 8f - 0.5f) * c.h * 0.9f, dx = c.x + c.m00 * lx + c.m01 * ly - p.x, dy = c.y + c.m10 * lx + c.m11 * ly - p.y;
            float v = p.r.at((p.i00 * dx + p.i01 * dy) * 4f + p.r.w / 2f, p.r.h / 2f - (p.i10 * dx + p.i11 * dy) * 4f); if(v > 0f) low = Math.min(low, p.z0 + v * p.zs);
        }
        return low > 1e5f ? 0.5f : low;
    }

    float under(float x, float y){
        float best = Float.NaN;
        for(int i = 0; i < stack.size; i++){
            Placed p = stack.items[i]; float dx = x - p.x, dy = y - p.y, lx = p.i00 * dx + p.i01 * dy, ly = p.i10 * dx + p.i11 * dy;
            float v = p.r.at(lx * 4f + p.r.w / 2f, p.r.h / 2f - ly * 4f);
            if(p.yard && v > 0f && p.gates[Relief.quarter(lx, ly)] != 0) v = p.r.floor; //문이 난 쪽은 벽이 없다
            if(v > 0f){ v = p.z0 + v * p.zs; if(Float.isNaN(best) || v > best) best = v; }
        }
        return best;
    }

    /** 착륙장의 물은 네 귀퉁이 구멍으로만 보인다. 나머지는 본체 그림이 덮으므로, 첫 칸을 그릴 때 구멍 자리에만 놓는다 */
    private void wells(Cmd c, Block block, Object owner, float cx, float cy, float al, float k, Relief hull){
        if(c.x - cx > -8f || c.y - cy > -8f) return; shell = hull; c.w = c.h = 7f; //fluid가 몸통 안쪽으로 줄여 놓으므로 그만큼 크고 멀게 잡는다
        for(int i = 0; i < 4; i++){ c.x = cx + Geometry.d8edge[i].x * 13.6f; c.y = cy + Geometry.d8edge[i].y * 13.6f; fluid(c, false, false, block, owner, cx, cy, al, k); }
    }
    /** 본체 그림에 덮이거나 본체 표면에 입힌 것이라 따로 놓지 않는 호출 */
    private boolean hidden(Block block, Relief hull, Cmd c){
        if(hull != null && (block instanceof mindustry.world.blocks.campaign.LaunchPad || block instanceof mindustry.world.blocks.campaign.LandingPad) && plain(c)) return true; //발사대 밑에 까는 색판: 입체에는 구덩이 바닥이 있다
        if(c.e == null || stack.isEmpty()) return false; Placed p = stack.peek();
        if(block instanceof Duct && c.e.name.startsWith(block.name + "-top-") && Mathf.dst(c.x, c.y, cam.eye.x, cam.eye.y) < lodDist){ print(c, p.top + 0.05f); return false; } //방향 화살표: 관 바닥에 눕힌다. 테두리는 벽 속에 묻힌다
        if(!(block instanceof OverflowDuct d && d.invert) || !c.e.name.equals(block.name + "-top") || !glowOn(c, c.e, true)) return false; //홈에 칠한 주황 표시는 떠 있는 부품이 아니다
        Relief arrow = lib.byName.get("overflow-duct-top"); if(arrow != null){ float kx = c.w / (arrow.w * 0.25f), z = under(c.x, c.y); push(group(arrow, false, false).data, c.x, c.y, z + 0.42f * hs - arrow.seat * hs * rel, hs * rel, c.m00 * kx, c.m01 * kx, c.m10 * kx, c.m11 * kx, 0f, 0f, c.color, c.mix, z - 0.25f); } //가운데 화살표는 짝이 되는 건물의 것과 같다
        return true;
    }
    /** 총알과 효과가 나아가는 방향 */
    private static float heading(Object o){ return o instanceof Bullet b ? b.rotation() : o instanceof EffectState s ? s.rotation : 0f; }
    /** 게임은 다각형 하나를 첫 꼭짓점을 함께 쓰는 사각형 여럿으로 나눠 그린다. 조각마다 따로 세우면 찢어지므로 묶어서 어떻게 세울지 정한다. */
    private static void fans(Seq<Cmd> cs, Object owner){
        float a = heading(owner), co = Mathf.cosDeg(a), si = Mathf.sinDeg(a);
        for(int n = 0; n < cs.size; ){
            Cmd c = cs.items[n]; c.fan = 0; int m = n + 1; if(c.rect){ n = m; continue; }
            while(m < cs.size && !cs.items[m].rect && cs.items[m].color == c.color && cs.items[m].q[0] == c.q[0] && cs.items[m].q[1] == c.q[1]) m++;
            if(m > n + 1){
                float l0 = 0f, l1 = 0f, s0 = 0f, s1 = 0f, far = 0f;
                for(int i = n; i < m; i++) for(int k = 0; k < 24; k += 6){ float dx = cs.items[i].q[k] - c.q[0], dy = cs.items[i].q[k + 1] - c.q[1], l = dx * co + dy * si, t = dy * co - dx * si; l0 = Math.min(l0, l); l1 = Math.max(l1, l); s0 = Math.min(s0, t); s1 = Math.max(s1, t); far = Math.max(far, Mathf.len(dx, dy)); }
                int how = l1 - l0 > (s1 - s0) * 1.3f ? Cmd.along : far < 14f ? Cmd.round : Cmd.flat; for(int i = n; i < m; i++) cs.items[i].fan = how;
            }
            n = m;
        }
    }
    /** 층 순서로 안정 정렬 */
    private static void sort(Seq<Cmd> cs){
        for(int i = 1; i < cs.size; i++){ Cmd c = cs.items[i]; int j = i - 1; while(j >= 0 && cs.items[j].layer > c.layer){ cs.items[j + 1] = cs.items[j]; j--; } cs.items[j + 1] = c; }
    }
    private Object dressed; //지금 놓는 것의 주인
    private int hullLast; //몸통을 그리는 호출의 번호
    /** 몸통까지 들어 있는 재해석 형태를 찾는다. 그보다 먼저 그리는 것은 속에 들어앉는다 */
    private Relief hull(int kind, Block block, Object owner, Seq<Cmd> cs){
        Relief hull = null; boolean own = false; hullLast = cargoEnd = -1; if(kind == bullet || kind == effect) fans(cs, owner);
        for(int n = 0; n < cs.size; n++){
            Cmd c = cs.items[n]; c.e = c.rect ? lib.find(c) : null; if(c.e != null && block != null) c.e = c.e.of(block.name); else if(c.e != null && owner instanceof Unit u) c.e = c.e.of(u.type.name); if(kind == unit && !own && c.e != null && c.e.name.startsWith(((Unit)owner).type.name) && !black(c.color)) own = true; //제 몸부터는 실은 유닛의 그림이 아니다
            if(c.e != null && c.e.twins != null && (kind == unit && !own || kind == build)){ Unit q = carried(owner); if(q != null) c.e = c.e.of(q.type.name); } Relief r = c.e == null || c.e.flat ? null : c.e.relief;
            if(kind == build && block != null && r != null && r.solid && !r.hang && c.w > block.size * 6.4f && c.h > block.size * 6.4f && al(c) > 0.97f && (hull == null || hull == r || r.name.equals(block.name) || r.name.endsWith("-top"))){ hull = r; hullLast = n; }
        }
        stirred = false; if(hull != null && hull.asm){ boolean wet = false; for(int n = 0; n < hullLast; n++){ Cmd c = cs.items[n]; if(c.e != null && c.e.fluid || c.rect && c.blend != Blending.additive && (c.e == null || c.e.name.startsWith("fluid-")) && lib.fluid(c) > 0) wet = true; else if(wet && c.e != null && c.e.relief != null && !c.e.flat && c.blend != Blending.additive) stirred = true; } }
        return hull;
    }
    /** 문이 달린 화물 건물의 둘레: 벽이 있는 변은 벽을, 문이 난 변은 바닥과 문기둥을 그린다 */
    private void fence(Placed yard, Cmd yardCmd, Coat film){
        for(int side = 0; side < 4; side++){
            Relief r = yard.r; int gate = yard.gates[side], turn = gate == 0 ? 0 : gate == 1 ? side + 2 & 3 : side; Relief q = gate == 0 ? r.side[side] : gate == 1 ? r.gateIn : r.gateOut; if(q == null) q = r.side[turn = side]; if(q == null) continue; if(q == r.side[side]) turn = 0;
            float kx = yardCmd.w / (r.w * 0.25f), ky = yardCmd.h / (r.h * 0.25f), a = yardCmd.m00 * kx, b = yardCmd.m01 * ky, d = yardCmd.m10 * kx, f = yardCmd.m11 * ky, co = Geometry.d4x(turn), si = Geometry.d4y(turn);
            push(group(q, false, false).data, yardCmd.x, yardCmd.y, yard.z0, yard.zs, a * co + b * si, b * co - a * si, d * co + f * si, f * co - d * si, 0f, 0f, yardCmd.color, yardCmd.mix, yard.foot); if(film != null) coat(film, q, 0, yardCmd.x, yardCmd.y, yard.z0, yard.zs, a * co + b * si, b * co - a * si, d * co + f * si, f * co - d * si, 0f, 0f, yard.foot, false);
        }
    }
    /** 전력선이 닿을 테두리의 높이를 적어 둔다 */
    private void rim(int id, Block block, float cx, float cy){
        float[] r = new float[16]; float q = block.size * 4f - 1.5f; for(int i = 0; i < 16; i++) r[i] = under(cx + Mathf.cosDeg(i * 22.5f) * q, cy + Mathf.sinDeg(i * 22.5f) * q); rims.put(id, r);
    }

    //JVM은 바이트코드가 8000을 넘는 메서드를 컴파일하지 않아 열 배쯤 느려진다. 늘릴 때는 따로 떼어 낸다(local/game.ts build가 크기를 살핀다)
    /** 모은 호출을 메시와 평면으로 나눠 배치한다. alt = 바닥 높이, zs = 높이 배율. */
    void resolve(int kind, Block block, Object owner, float cx, float cy, float alt, float zs, int id){
        Seq<Cmd> cs = cap.cmds; if(cs.isEmpty()) return; puffs.begin(kind, block, owner, cx, cy);
        sort(cs);
        dressed = owner; stack.clear(); placedUsed = 0; hoopEnd = 0; fluidTop = Float.NaN; tankDone = false; float pane = Float.NaN;
        boolean isLow = block != null && low(block), solid = kind <= unit; float dist = Mathf.dst(cx, cy, cam.eye.x, cam.eye.y); boolean lod = dist > lodDist; float topZ = alt;
        boolean legs = owner instanceof Legsc; boolean placed = false; Placed yard = null; Cmd yardCmd = null; //yard: 문이 달린 화물 건물의 몸통
        Unit digger = kind == unit && owner instanceof Unit u && u.mineTile != null ? u : null; var borer = kind == build && owner instanceof mindustry.world.blocks.production.BeamDrill.BeamDrillBuild b ? b : null; //광석을 캐는 유닛과 채광기
        boolean wired = kind == build && id >= 0 && (block instanceof mindustry.world.blocks.power.PowerNode || block instanceof mindustry.world.blocks.power.BeamNode); Object mender = kind == build && owner instanceof mindustry.world.blocks.units.RepairTurret.RepairPointBuild || kind == unit && owner instanceof Unit m && nurse(m.type) ? owner : null; //전력선을 잇는 건물, 수리기와 수리하는 유닛
        var bridge = kind == build && id >= 0 && !sprites.on && owner instanceof mindustry.world.blocks.distribution.ItemBridge.ItemBridgeBuild q && Spans.mine(block) ? q : null; if(bridge != null) spans.station(bridge); //빛의 다리를 놓는 받침
        Coat film = coats.isEmpty() ? null : kind == build && id >= 0 && owner instanceof Building q ? coats.get(q.pos()) : kind == unit && owner instanceof Unit q ? coats.get(-1 - q.id) : null; //이 모델을 덮는 색
        TextureRegion icon = kind == effect && owner instanceof EffectState s && s.data != null ? portrait(s) : null; Coat done = icon == null || coats.isEmpty() ? null : coats.get(target((EffectState)owner));
        boolean turning = block instanceof mindustry.world.blocks.defense.turrets.Turret; //포탑 머리는 받침 위에 얹힌 두께만 보인다
        float T = zs, k = kind == effect || kind == bullet ? zs : zs * rel; //T: 전체 배율, k: 굴곡 배율. 몸통은 r.top * (T - k)만큼 들어 올린다
        float away = Mathf.sqrt(dist * dist + (cam.eye.z - alt) * (cam.eye.z - alt)); speck = kind <= prop ? away * dot * 0.6f : 0f; //눈까지의 거리
        Relief hull = hull(kind, block, owner, cs); int hullLast = this.hullLast;
        Relief whole = hull; hull = lib.capped(block, hull); //머리가 덮는 받침은 꼭지를 자른 것으로 바꾼다
        for(int n = 0; n < cs.size; n++){
            Cmd c = cs.items[n]; float al = alpha(c.color);
            if(Math.abs(c.layer - Layer.buildBeam) < 0.6f){ int used = cones.take(owner, cs, n, kind == unit ? alt : flyZ); if(used > 0) n += used - 1; else beam(c, cx, cy, alt); continue; }
            if(al <= 0.004f) continue;
            if(bridge != null && Math.abs(c.layer - Layer.power) < 0.05f && spans.take(bridge, c) || kind == overlay && !sprites.on && spans.plan(c)) continue;
            if(icon != null && shows(c, icon)){ if(done != null && done.used) continue; laid = true; sheet(kind, c, Math.max(alt, surface(c.x, c.y)) + 0.2f, topZ, cx, cy); laid = false; continue; } //위에서 본 그림은 세우지 않고, 덮을 모델이 없으면 그 높이에 눕힌다
            if(digger != null && Math.abs(c.layer - Layer.flyingUnit - 0.1f) < 0.05f){ int used = beams.mine(digger, cs, n, alt); if(used > 0){ n += used - 1; continue; } }
            if(borer != null && Math.abs(c.layer - Layer.power + 1f) < 0.05f){ int used = beams.bore(borer, cs, n, Math.max(topZ, 2f) * 0.6f); if(used > 0){ n += used - 1; continue; } }
            if(borer != null && c.layer == Layer.effect && beams.spray(borer, c)) continue;
            if(wired && Math.abs(c.layer - Layer.power) < 0.05f){ int used = beams.wire((Building)owner, cs, n, topZ); if(used > 0){ n += used - 1; continue; } }
            if(mender != null && Math.abs(c.layer - Layer.flyingUnit - 1f) < 0.05f){ int used = beams.mend(mender, cs, n, kind == unit ? alt + 0.6f * hs : topZ * 0.85f); if(used > 0){ n += used - 1; continue; } }
            Reliefs.Entry e = c.e;
            if(kind == build && c.layer < Layer.block - 0.1f && block instanceof Conduit) continue; //이웃 칸 밑에 덧그리는 이음 조각은 입체에서는 필요 없다
            if(c.rect && kind == build && c.blend != Blending.additive){ //유체
                int f = e != null && e.fluid ? 1 : e == null || e.name.startsWith("fluid-") ? lib.fluid(c) : 0;
                if(f > 0){ if(block instanceof mindustry.world.blocks.campaign.LandingPad){ wells(c, block, owner, cx, cy, al, k, hull); continue; } shell = !placed && n < hullLast ? hull : null; fluid(c, f == 2, e != null && e.fluid, block, owner, cx, cy, al, k); continue; }
            }
            if(c.blend != Blending.additive && (e != null && e.shadow || black(c.color) && al < 0.95f) || kind == build && hidden(block, hull, c)) continue; //2D용 가짜 그림자, 본체가 덮는 것
            if(yard != null && e != null && (e.name.startsWith("factory-") && !e.name.startsWith("factory-top") || e.name.endsWith("-side1") || e.name.endsWith("-side2"))){ boolean in = e.name.startsWith("factory-in"); yard.gates[Relief.quarter(in ? -c.m00 : c.m00, in ? -c.m10 : c.m10)] = in ? 1 : 2; continue; } //그쪽 벽을 걷어 낸다
            aloft = kind == unit && alt > 2f; if(solid && e != null && e.hush) continue; //조립한 부품에는 2D용 외곽선이 필요 없다
            if(e != null && e.loop != null && kind == unit){ boolean in = n < cargoEnd; tread(c, e.loop, owner, in ? cargoZ : alt, in ? T * cargoFit : T); continue; }
            if(e != null && !stack.isEmpty() && e.name.equals("tile-logic-display-back")) continue;
            Relief r = e == null || e.flat ? null : e.relief; if(crowned && r != null && r.crown != null) r = r.crown;
            if(r != null && r == whole) r = hull;
            if(kind == build && block != null && r != null && lib.partTop(block, r) == 0f) continue; //새 머리가 대신하는 2D용 외곽선과 유리 반사 줄
            if(hull != null){
                if(r == hull && n < hullLast) continue; //같은 몸통을 두 번 그리는 건물은 마지막 것만
                if(al < 0.97f && n > 0 && r != null){ Cmd p = cs.items[n - 1]; if(p.e == e && Math.abs(p.x - c.x) + Math.abs(p.y - c.y) < 0.01f && Math.abs(p.w - c.w) < 0.01f && alpha(p.color) > 0.97f) continue; } //회전 부품의 명암을 섞으려고 90도 돌려 겹쳐 그린 것
            }
            boolean inside = hull != null && !placed && n < hullLast;
            if(inside && r != null && r.solid && hull.name.endsWith("-top")) continue; //겉껍질에 덮여 보이지 않는 속 몸통
            if(hull != null && e != null && (hull.glass != null && (e.name.equals("spore-press-top") || e.name.equals("slag-incinerator-top")) || yard == null && e.name.contains("canvas-side"))) continue; //유리 반사 줄은 실제 유리로, 테두리는 몸통으로 이미 그렸다
            if(e != null && e.quadrant >= 0){ //지형 벽 2x2
                if(e.quadrant != 2) continue;
                r = e.large; c.x += 4f; c.y += 4f; c.w *= 2f; c.h *= 2f;
            }
            if(solid && r == null && stack.isEmpty() && c.rect && kind != unit && al > 0.95f && c.w >= 7.5f && c.h >= 7.5f && c.blend != Blending.additive){
                if(plain(c)){ if(block instanceof Sorter || block instanceof mindustry.world.blocks.sandbox.ItemSource){ e = lib.plate(); r = e.relief; } } //단색 네모는 색판을 쓰는 두 건물에서만 상자로 세운다
                else if(c.tex != Core.atlas.white().texture | (e != null || Math.abs(c.u2 - c.u) * c.tex.width > 20)){ e = lib.box(c, e); r = e.relief; if(heights) arc.util.Log.info("BOX @ @ @ @", block == null ? "?" : block.name, e.name, c.w, c.h); }
            }
            if(r != null && r.region != null && c.blend != Blending.additive && (solid || kind == wall || (kind == overlay && !e.item && (e.ghost || r.baked && c.w >= 7.5f)) || (kind == bullet && r.baked && !e.item && e.name.contains("missile")))){
                float z0, z = k, sx = 0f, sy = 0f, foot = 1e6f; boolean outline = r.outline; //foot: 옆면이 내려오는 높이
                float part = Mathf.clamp(Math.min(c.w, c.h) / 8f, 0.35f, 1f), inset = 1f; //작은 부품은 얇게
                if(e.item){
                    z = 0.32f * zs; float s = support(c, r, 0.8f); z0 = (Float.isNaN(s) ? topZ : s) - 0.1f; if(block instanceof Duct){ z0 = 0.95f * T; z *= 0.8f; } //관 속: 들여다보이는 바닥 위, 유리 아래
                }else if(r.whole && !r.unit && kind != unit){ z = Flats.flat(r) ? 1f : T; z0 = sunk > 0f ? -sunk : 0f; foot = z0;
                }else if(kind == wall){
                    if(Flats.flat(r)){ z = 1f; z0 = 0f; foot = 0f; } //方块墙：顶点已是格，固定 50px
                    else{ z = T * rel * 0.6f; z0 = r.fine() ? r.top * (T - z) : 3.2f * T - (2f + r.top) * z; foot = 0f; }
                }else if(kind == unit || r.unit && kind != bullet){
                    stand(kind, c, r, e.ghost, legs, alt, T, k, part, id, n, owner, hull, cs); z0 = uz0; z = uz; sx = usx; sy = 0f; foot = ufoot;
                    if(outline) z0 -= 0.3f;
                }else{
                    boolean main = block != null && (r.name.equals(block.name) || e.ghost); if(main) for(int i = 0; i < stack.size; i++){ Placed p = stack.items[i]; if(!p.r.bottom && p.w > c.w * 0.85f && p.h > c.h * 0.85f){ main = false; break; } }
                    float up = T - k, ground = sunk > 0f ? -sunk : 0f;
                    if(block instanceof mindustry.world.blocks.production.WallCrafter && hull != null && r != hull && r.name.contains("-rotator")){ //벽을 가는 부품: 네 톱니 기둥은 땅에서 테두리까지, 그 위에 덮개
                        boolean teeth = r.name.endsWith("-bottom"); float rim = supportCached(c, r, 0.85f, id, n); if(Float.isNaN(rim)) rim = hull.peak * T * 0.6f;
                        z = r.head ? T : Math.min(k, 2.2f * T / 3f / Math.max(r.peak, 0.1f)); z0 = teeth ? rim + 0.1f - r.peak * z : r.head ? rim - 2f * T / 3f : rim + 2.2f * T / 3f - r.peak * z; foot = teeth ? ground : rim - 0.4f;
                    }else
                    if(r.head && block != null && !Float.isNaN(lib.partTop(block, r))){ z = T; z0 = foot = lib.partTop(block, r) * T / tall - r.peak * T; } //포탑 머리: 윗면을 확정된 높이에 맞춘다
                    else
                    if(r == hull && !placed || r.solid && !r.hang && hull == null && (main || stack.isEmpty())){ z = T * (kind == build && r == hull ? lib.low(block) : r.low); z0 = 0f; foot = ground; placed = true; } //몸통까지 형태에 들어 있다
                    else if(r.hang){ z = T; z0 = 0f; foot = ground; } //벽에 걸친 뼈대: 땅에서 잰 높이와 다리까지 형태에 들어 있다
                    else if(kind == prop && r.rock >= 0f){ z = T; z0 = 0f; foot = ground; } //바위는 둥근 모양 그대로 키운다
                    else if(block instanceof Conduit){ z0 = (r.name.contains("-top-") ? -0.35f : -1.6f) * T + 2f * up; foot = ground; }
                    else if(r.bottom && hull != null){ z = k * 0.5f; boolean cut = !hull.asm && hull.at(1f, 1f) <= 0f; z0 = (cut ? 0.9f : 0.10f * hull.peak * T) - r.top * z; foot = ground; inset = cut ? 1f : !hull.asm ? 0.90f : Math.min(core(block), Float.isNaN(hull.mouth) ? 0.80f : hull.mouth + 0.08f); } //재해석한 몸통 안쪽 바닥. 귀퉁이가 잘린 몸통이면 밖으로 보이는 밑판
                    else if(inside && hull.asm && !Float.isNaN(hull.window) && !stack.isEmpty()){ z = k * 0.5f; z0 = level(hull, T) + 0.10f * stack.size - r.peak * z; if(!Float.isNaN(fluidTop)) z0 = Math.max(z0, fluidTop + 0.12f - r.peak * z * 0.6f); foot = Math.max(level(hull, T) - 1f, ground); float far = r.reach() * Math.abs(c.w) / (r.w * 0.25f) + Math.max(Math.abs(c.x - cx), Math.abs(c.y - cy)), room = block.size * 4f - 0.5f; if(far > room){ //벽 밖으로 나가지 않게 줄이되, 창으로 보이는 끝은 창에 남겨 둔다
                        float lx = r.leanX(), ly = r.leanY(), l = Mathf.len(lx, ly), hub = Float.isNaN(hull.mouth) || l < 1f ? 0f : hull.mouth * block.size * 1.8f; inset = (room - hub) / (far - hub);
                        if(hub > 0f){ float push = (1f - inset) * hub / l; c.x += (c.m00 * lx + c.m01 * ly) * push; c.y += (c.m10 * lx + c.m11 * ly) * push; } } }
                    else if(inside && stack.isEmpty()){ z = k * 0.5f; float lv = level(hull, T); z0 = lv - r.peak * z; foot = ground; inset = Math.min(0.94f, hull.fit(lv / T) * hull.w * 0.25f / c.w); if(!Float.isNaN(hull.mouth)) inset = Math.min(inset, (hull.mouth * hull.w * 0.25f + 0.6f) / Math.abs(c.w)); } //몸통의 창으로 보이는 표시
                    else if(r.bottom){ z0 = -1.25f * T + r.top * up; foot = ground; }
                    else if(main || stack.isEmpty()){ z0 = isLow ? -T + 2f * up : r.top * up; foot = ground; }
                    else{
                        boolean deep = hull != null && placed && !turning; float s = supportCached(c, r, deep ? 0.85f : 0.5f, id, n); //속이 깊은 건물에서는 테두리에 걸쳐 얹힌다
                        if(Float.isNaN(s)){ z0 = isLow ? -T + 2f * up : r.top * up; foot = ground; }
                        else if(Flats.flat(r)){ z0 = s; z = 1f; foot = Math.max(ground, s - 1f); } //方块部件：直接落在支撑面（主体顶）上
                        else{ z0 = r.fine() ? s + (0.35f + 0.45f * part) * T * 0.8f - r.seat * k : s + (0.55f + 0.75f * part) * T * 0.8f - 2f * k; foot = turning ? s - 0.25f : Math.min(z0, s - 2f * T); if(!turning) foot = Math.max(foot, ground); if(deep){ float want = lib.partTop(block, r); if(!Float.isNaN(want)) z0 = Math.max(want, s + 0.25f * T) - r.peak * k; foot = Math.min(supportCached(c, r, 0.2f, id, n + 128), z0 + r.peak * k) - 0.25f; } }
                    }
                    //분류기와 공급기는 본체 구멍 밑에 색판을 먼저 그린다. 높아진 본체 속에 파묻히지 않게 판을 끌어올린다
                    if(kind == build && hull == null && stack.isEmpty() && !main && (block instanceof Sorter || block instanceof mindustry.world.blocks.sandbox.ItemSource)){ Relief b = lib.byName.get(block.name); if(b != null) z0 += Math.max(b.top * T * 0.86f - (z0 + r.top * z), 0f); }
                    if(outline){ z0 -= 0.35f * T * 0.6f; }
                }
                //덧붙는 부품의 옆면이 본체 옆면과 한 평면에 겹쳐 얼룩지지 않게 아주 조금 키운다
                float grow = inset < 1f ? inset : kind == build && r.fine() && !stack.isEmpty() ? 1.006f : 1f, kx = c.w * grow / (r.w * 0.25f), ky = c.h * grow / (r.h * 0.25f), m00 = c.m00 * kx, m01 = c.m01 * ky, m10 = c.m10 * kx, m11 = c.m11 * ky;
                if(c.u2 < c.u){ m00 = -m00; m10 = -m10; }
                boolean open = r.side != null && !lod && kind == build && al >= 0.97f && yard == null;
                int level = r.side != null && !lod ? 0 : level(r, away - Math.abs(c.w) * 0.6f, lod); boolean small = level == 4 || !r.baked; //메시는 아래만 뚫린 뚜껑 모양이라, 눈이 밑동보다 높고 안에 들어가 있지 않으면 뒤를 보는 면은 보일 수 없다
                int face = small || !r.fine() || al < 0.97f || sx != 0f || sy != 0f || cam.eye.z < (foot < 1e5f ? foot : z0) + 0.2f || cam.eye.z < 40f && Mathf.dst(cam.eye.x, cam.eye.y, c.x, c.y) < Math.abs(c.w) + Math.abs(c.h) ? 0 : m00 * m11 - m01 * m10 > 0f ? 1 : 2;
                float mix = r.ring == null || alpha(c.mix) > 0f ? c.mix : glow(bridge == null ? 0f : spans.lit(bridge)); //스스로 빛나는 재료가 켜진 정도
                if(!open){ FloatSeq gd = group(r, level, al < 0.97f, face).data; push(gd, c.x, c.y, z0, z, m00, m01, m10, m11, sx, sy, c.color, mix, foot); if(kind == unit && alt > 2f) gd.items[gd.size - 1] = airVeil; if(film != null && !e.item) coat(film, r, level, c.x, c.y, z0, z, m00, m01, m10, m11, sx, sy, foot, kind == unit && alt > 2f); }
                if(r.ring != null && level < 4){ float zr = z0 + (bridge == null ? 0f : spans.up(bridge) * z / tall); push(group(r.ring, level, al < 0.97f, face).data, c.x, c.y, zr, z, m00, m01, m10, m11, sx, sy, c.color, mix, 1e6f); if(film != null) coat(film, r.ring, level, c.x, c.y, zr, z, m00, m01, m10, m11, sx, sy, 1e6f, false); topZ = Math.max(topZ, z0 + (r.ring.peak + Spans.lift / tall) * z); }
                if(r.glass != null && kind == build && !lod && al > 0.97f){
                    Group g = groupOf.get(r.glass, () -> new Group[30])[0]; if(g == null){ g = new Group(); g.r = r.glass; g.tex = r.glass.region; groupOf.get(r.glass)[0] = g; } g.home = 3; if(g.data.isEmpty()) panes.add(g); touch(g);
                    see.note(g, 3); push(g.data, c.x, c.y, z0, z, m00, m01, m10, m11, 0f, 0f, c.color, c.mix, 1e6f); float pz = z0 + r.glass.edge * z; pane = Float.isNaN(pane) ? pz : Math.min(pane, pz);
                }
                if(!outline && !(legs && r.name.contains("-leg"))){
                    float det = m00 * m11 - m01 * m10; if(Math.abs(det) < 1e-6f) continue;
                    Placed p = placed(); p.level = level; p.r = r; p.x = c.x; p.y = c.y; p.z0 = z0; p.zs = z; p.i00 = m11 / det; p.i01 = -m01 / det; p.i10 = -m10 / det; p.i11 = m00 / det; p.w = c.w; p.h = c.h; p.m00 = c.m00; p.m10 = c.m10; p.top = z0 + (r.solid || r.hang || heights ? r.peak : r.top) * z; p.foot = foot;
                    if(r.head) p.top = z0 + r.peak * z;
                    p.yard = open; if(open){ yard = p; yardCmd = c; java.util.Arrays.fill(p.gates, 0); }
                    if(kind == build && block != null && heights && !tops.containsKey(block.id)) arc.util.Log.info("PART @ @ @ @", block.name, r.name, z0, p.top);
                    if(!e.item) stack.add(p);
                    topZ = Math.max(topZ, p.top);
                }
                continue;
            }
            //같은 크기·위치의 덧그림(팀 색, 액체, 발열, 출력 방향 표식)은 아래 메시 표면에 입힌다. 본체는 90도 회전 대칭이라 돌려 그린 표식도 맞는다
            if(c.rect && solid && !(screen && e == null) && !(inside && hull.asm && c.blend == Blending.additive && !Float.isNaN(fluidTop))){
                Placed on = null;
                for(int i = stack.size - 1; i >= 0; i--){ Placed p = stack.items[i]; if(same(p, c, e)){ on = p; break; } }
                if(on != null){
                    boolean first = true;
                    for(int i = stack.size - 1; i >= 0; i--){ Placed q = stack.items[i]; if(!first && !((on.r.asm && q.r.asm && !q.r.bottom || block instanceof StackConveyor) && same(q, c, e))) continue; if(first){ if(q != on) continue; first = false; }
                        boolean mark = e != null && e.decal != null && q.r.fine(); float kx = (mark ? Math.abs(q.w) : c.w) / (q.r.w * 0.25f), ky = (mark ? Math.abs(q.h) : c.h) / (q.r.h * 0.25f); //표식 그림은 본체 크기에 맞춰 여백을 채워 두었다
                        FloatSeq dd = drape(q.r, q.level == 4 ? 0 : q.level, c, e).data; push(dd, c.x, c.y, q.z0, q.zs, c.m00 * kx, c.m01 * ky, c.m10 * kx, c.m11 * ky, 0f, 0f, c.color, c.mix, q.foot); if(kind == unit && alt > 2f) dd.items[dd.size - 1] = airVeil;
                    }
                    continue;
                }
            }
            if(c.rect && (kind == unit ? e != null && e.worn : kind == build && (cargoEnd > 0 && e != null && e.worn || c.blend == Blending.additive || e != null && e.flat && !e.beam)) && !plain(c) && glowOn(c, e)) continue;
            if(inside && stack.isEmpty()) topZ = Math.max(topZ, level(hull, T));
            if(inside && c.rect && plain(c) && !Float.isNaN(hull.mouth)){ float lim = (hull.mouth * block.size * 4f + 0.6f) * 2f; c.w = Mathf.clamp(c.w, -lim, lim); c.h = Mathf.clamp(c.h, -lim, lim); } //껍데기 속에 까는 색판은 구멍으로 보이는 만큼만
            if(kind == build && block != null && !stack.isEmpty() && !lib.fire.contains(block.id) && c.layer < Layer.shields - 0.5f && plain(c)){ //건물 위로 퍼지는 고리와 선: 한 고리는 한 높이에 눕힌다
                if(n >= hoopEnd) hoopZ = hoop(cs, n, cx, cy, block.size * 4f, topZ); if(!Float.isNaN(hoopZ)){ level(c, hoopZ); continue; }
            }
            if(kind != bullet && Math.abs(c.layer - Layer.shields) < 0.5f && !c.rect && plain(c)){ int used = waves.shield(owner, cs, n, kind == unit && alt > 2f ? alt : 0f, kind == build ? topZ + 4f : 0f); if(used > 0){ n += used - 1; continue; } }
            if(kind == effect && !c.rect){ if(owner instanceof EffectState s && (shields.hit(s, Math.max(alt, 4f)) || shields.split(s))) break; int used = waves.take(owner, cs, n, alt, surface(cx, cy)); if(used > 0){ n += used - 1; continue; } }
            hearth = placed && block != null && lib.fire.contains(block.id) ? hull : null; lid = inside && hull.asm && hull.glass != null ? hull : null; int ns = sheets.size; sheet(kind, c, alt, topZ, cx, cy); hearth = lid = null;
            if(sheets.size > ns) sheets.peek().glow = kind == build && c.layer < Layer.power - 0.5f ? c.blend == Blending.additive || e != null && e.flat || !c.rect && block != null && lib.fire.contains(block.id) ? 1f : e != null ? e.glow : 0f : c.fan == Cmd.along ? 0.6f : 0f;
        }
        if(yard != null) fence(yard, yardCmd, film);
        if(kind == build && block != null && heights && !tops.containsKey(block.id)) arc.util.Log.info("TOP @ @ @", block.name, topZ, block.size);
        if(kind != build || block == null || id < 0) return; //짓는 중인 건물(id가 -1)의 높이는 다 지은 것의 높이가 아니다
        if(block.hasPower && !rims.containsKey(id)) rim(id, block, cx, cy);
        { tops.put(block.id, topZ); if(!Float.isNaN(pane)) paneZ.put(block.id, pane); }
    }

    /** 팀 색 칸(-cell)이 몸체 밖으로 나온 끝(dagger, mace, nova 등): 몸체 뒤쪽 모서리의 높이에 눕혀, 몸체를 벗어난 곳만 보이게 한다 */
    private void tail(Cmd c, Placed p){
        float y = p.r.h - 2f, z = 0f; while(y > p.r.h / 2f && (z = p.r.at(p.r.w / 2f, y)) <= 0f) y -= 4f;
        boolean old = laid; laid = true; sheet(effect, c, p.z0 + (z > 0f ? z : 0.68f * p.r.peak) * p.zs, 0f, c.x, c.y); laid = old;
    }
    private float uz0, uz, usx, ufoot, cargoZ, cargoFit; private boolean aloft; private Unit cargo; private int cargoEnd = -1; //cargo: 건물이나 수송 유닛에 실린 유닛
    /** 유닛 부품이 서는 자리. 조립한 부품은 높이가 형태에 들어 있다(땅이나 떠 있는 높이에서 잰 값). 결과는 u로 시작하는 칸에 둔다 */
    private void stand(int kind, Cmd c, Relief r, boolean ghost, boolean legs, float alt, float T, float k, float part, int id, int n, Object owner, Relief hull, Seq<Cmd> cs){
        float z0, z = k, sx = 0f, foot = 1e6f; String name = owner instanceof Unit u ? u.type.name : "";
        if(r.unit && cargoEnd < 0 && (kind != unit || owner instanceof Payloadc)) load(kind, c, r, alt, T, id, owner, hull, cs);
        boolean out = away(c, ghost, owner), held = r.unit && !out && (kind != unit || n < cargoEnd); if(held){ alt = cargoZ; T *= cargoFit; legs = cargo instanceof Legsc; name = cargo == null ? "" : cargo.type.name; }
        boolean limb = legs && limb(r);
        if(r.unit && !limb){ z = Flats.flat(r) ? 1f : T; z0 = !ghost ? alt + lib.lift(name, r.name) * T / tall : held || out ? alt - (Flats.flat(r) ? r.edge : r.edge * T) : alt - (Flats.flat(r) ? r.peak : r.peak * T); } //완성 그림은 몸체만 있으므로 바닥에 붙인다. 方块体顶点已是格，不再乘高度倍率
        else if(legs && r.name.endsWith("-foot")){ z0 = -0.9f; z = 0.8f * T * 0.6f; }
        else if(legs && r.name.endsWith("-leg-base")){ z = 0.55f * T * 0.6f; z0 = 2.4f * T; sx = -4.6f * T / Math.max(c.w, 1f); }
        else if(legs && r.name.endsWith("-leg")){ z = 0.55f * T * 0.6f; z0 = 3.9f * T; sx = 1.6f * T / Math.max(c.w, 1f); }
        else if(legs && r.name.endsWith("-joint")){ z = 0.6f * T * 0.6f; z0 = 4.4f * T; }
        else if(r.whole){ z = Flats.flat(r) ? 1f : T; z0 = alt; } //方块体顶点已是格，不乘高度倍率；궤도 몸체
        else{
            float s = supportCached(c, r, 0.6f, id, n), thin = 0.45f + 0.55f * part; boolean first = Float.isNaN(s);
            float bottom = legs ? 3.2f * T : alt; z = k * thin;
            if(first){ z0 = bottom + r.top * (T - k) * thin * 0.55f + (legs || alt > 1f ? 0f : -0.9f * z); foot = alt > 1f ? z0 + r.seat * z - 1.25f * T : bottom; }
            else{ z0 = s + (0.5f + 0.6f * part) * T * 0.62f - (r.fine() ? r.seat : 2f) * z; if(r.fine()) foot = s - 0.25f; }
        }
        if(r.unit && limb){ z = T; if(held) z0 += alt; if(sx != 0f) sx *= Math.max(c.w, 1f) / (r.w * 0.25f); }
        uz0 = z0; uz = z; usx = sx; ufoot = foot;
    }
    private static boolean limb(Relief r){ return r.name.endsWith("-foot") || r.name.endsWith("-leg-base") || r.name.endsWith("-leg") || r.name.endsWith("-joint"); }
    /** 조립 공장이 건물 밖의 나올 자리에 비추는 완성 유닛의 그림: 실린 것이 아니다 */
    private static boolean away(Cmd c, boolean ghost, Object owner){ return ghost && owner instanceof Building b && Math.max(Math.abs(c.x - b.x), Math.abs(c.y - b.y)) > b.block.size * 4f; }
    private static Unit carried(Object owner){
        mindustry.world.blocks.payloads.Payload p = owner instanceof Payloadc q ? q.hasPayload() ? q.payloads().first() : null : owner instanceof Building b ? b.getPayload() : null; return p instanceof UnitPayload q ? q.unit : null;
    }
    /** 실린 유닛이 설 바닥과 높이의 비율. 건물 속에서는 지붕보다 높지 않게, 수송 유닛 밑에서는 땅에 닿지 않게 높이만 줄인다 */
    private void load(int kind, Cmd c, Relief r, float alt, float T, int id, Object owner, Relief hull, Seq<Cmd> cs){
        cargo = carried(owner); cargoEnd = cs.size; cargoZ = 0f; cargoFit = 1f; if(kind == unit && cargo == null){ cargoEnd = 0; return; }
        if(kind == unit) for(int i = 0; i < cs.size; i++){ Cmd q = cs.items[i]; if(q.e != null && q.e.name.startsWith(((Unit)owner).type.name) && !black(q.color)){ cargoEnd = i; break; } } //제 몸은 실은 것 다음에 그린다
        float high = 1f, low = cargo instanceof Legsc ? 1e6f : 0f; for(int i = 0; i < cargoEnd; i++){ Cmd q = cs.items[i]; Relief f = q.e == null ? null : q.e.relief; if(f == null || !f.unit || black(q.color) || away(q, q.e.ghost, owner)) continue; high = Math.max(high, (q.e.ghost ? f.peak - f.edge : f.peak) * T); if(!q.e.ghost) low = Math.min(low, f.edge * T); }
        if(low > 9e5f) low = 0f; high = Math.max(high - low, 1f); //실린 유닛은 게임이 다리를 그리지 않으므로 몸체의 밑면을 바닥에 놓는다
        if(kind == unit){ cargoFit = Math.min(1f, Math.max(alt - 1f, 1f) / high); cargoZ = alt - high * cargoFit; }
        else if(hull != null && hull.floor > 0f){ cargoZ = hull.floor * T; cargoFit = Mathf.clamp((hull.peak * T - cargoZ - 0.5f) / high, 0.3f, 1f); }
        else{ float s = owner instanceof Building b ? under(b.x, b.y) : supportCached(c, r, 0.5f, id, 0); cargoZ = Float.isNaN(s) ? Math.max(alt, 0f) : s; }
        cargoZ -= low * cargoFit;
    }

    /** 궤도 띠: 곧게 편 띠 메시를 고리로 말고, 유닛이 달린 만큼 돌린다. 높이는 몸체와 같은 배율을 쓴다. */
    void tread(Cmd c, Relief r, Object owner, float alt, float T){
        float f = 0f; if(owner instanceof Tankc k && owner instanceof Unit u) f = (k.treadTime() % u.type.treadFrames) / u.type.treadFrames;
        float kx = c.w / (r.w * 0.25f), ky = c.h / (r.h * 0.25f); push(group(r, false, alpha(c.color) < 0.97f).data, c.x, c.y, alt, 1f, c.m00 * kx, c.m01 * ky, c.m10 * kx, c.m11 * ky, f * 18f, r.top * T, c.color, c.mix, 1e6f);
    }

    /** 유체 한 칸: 담긴 양만큼 수면이 올라가고, 관에서는 관을 따라 흐른다. */
    final IntFloatMap pipeLow = new IntFloatMap(); //관은 곧든 굽든 수면 높이가 같아야 이어진다
    boolean tankDone; final IntMap<Relief> vessels = new IntMap<>();
    /** 유체가 담긴 그릇의 유리판: 본체 그림에 유리가 있으면 그 모양대로 채운다. */
    Relief vessel(Block block, int bits){
        int k = block.id * 8 + bits; Relief r = vessels.get(k);
        if(r == null && !vessels.containsKey(k)){ Relief f = lib.byName.get(block instanceof Conduit ? block.name + "-top-" + bits : block.name); vessels.put(k, r = f == null ? null : f.glass); }
        return r;
    }
    Relief shell; //지금 그리는 유체를 감싸는 몸통
    Relief hearth; //지금 불꽃을 그리는 화로의 몸통
    Relief lid; //유리 밑에 제 바닥이 따로 있는 몸통. 속에 그리는 불꽃은 그 바닥 위에 놓는다
    /** 불꽃이 타는 높이: 가운데 구덩이의 바닥과 테두리 사이. r: 불꽃의 반지름(픽셀) */
    static float mouth(Relief h, float r){
        float x = h.w / 2f, y = h.h / 2f, floor = h.at(x, y), rim = floor;
        for(float d = 4f; d <= Math.min(r + 6f, h.w * 0.45f); d += 3f) for(int i = 0; i < 8; i++) rim = Math.max(rim, h.at(x + Mathf.cosDeg(i * 45f) * d, y + Mathf.sinDeg(i * 45f) * d));
        return rim < floor + 0.15f ? floor : Mathf.lerp(floor, rim, 0.6f);
    }
    /** 몸통의 창으로 들여다보이는 것이 놓일 높이: 창틀 바로 아래. 창이 없으면 몸통 높이의 62% */
    /** 조립한 건물의 들어간 벽 안쪽이 차지하는 비율. 속에 놓는 것은 이보다 크면 벽 밖으로 비어져 나온다 */
    static float core(Block b){ return b.size == 1 ? 0.79f : b.size == 2 ? 0.85f : b.size == 3 ? 0.88f : 0.90f; }
    boolean stirred; //유체 다음에 그려지는 속 부품이 있는 건물
    static float level(Relief hull, float T){ return Float.isNaN(hull.window) ? 0.62f * hull.peak * T : Math.max(hull.window * T / 3f - 0.6f, 1f); }
    void fluid(Cmd c, boolean gas, boolean mask, Block block, Object owner, float cx, float cy, float al, float zs){
        float s = under(c.x, c.y), lo = Float.isNaN(s) ? 0.5f : s, hi, amp; float full = Mathf.clamp(al); int type = gas ? Fluids.gas : Fluids.still; float dx = 1f, dy = 0f, curve = 0f;
        Conduit.ConduitBuild pipe = owner instanceof Conduit.ConduitBuild b ? b : null; Relief v = mask ? null : vessel(block, pipe == null ? 0 : pipe.blendbits);
        if(v != null && tankDone) return; tankDone = true;
        if(pipe != null){
            var b = pipe; if(!pipeLow.containsKey(block.id)) pipeLow.put(block.id, lo / zs); lo = pipeLow.get(block.id, 0f) * zs; dx = Geometry.d4x(b.rotation); dy = Geometry.d4y(b.rotation); type = b.blendbits == 1 ? Fluids.bend : Fluids.straight; curve = -b.yscl; hi = lo + 1.35f * zs; amp = 0.17f;
        }else if(mask){ hi = lo + 0.75f * zs; amp = 0.07f; }
        else{ hi = paneZ.get(block.id, lo + 1.6f) - 0.3f; if(v == null) hi = Math.min(hi, lo + 1.6f * zs); hi = Math.max(hi, lo + 0.4f); amp = Math.min((hi - lo) * 0.14f, 0.30f); }
        if(mask && !stack.isEmpty() && stack.peek().r.head){ lo = floor(c); hi = lo + 1.15f * hs / tall; } //머리에 난 창: 속 바닥에서 차오른다
        if(shell != null && v == null && !Float.isNaN(shell.window)){ hi = Math.max(shell.window * hs / 3f - 0.2f, 0.8f); if(shell.glass != null) hi = Math.max(Math.min(hi, shell.glass.edge * hs - 0.25f), 0.8f); if(stirred) hi = Math.max(hi - 0.9f, 0.8f); lo = Math.max(hi - 1.4f, 0.3f); amp = 0.12f; } //창으로 보이는 쇳물: 창틀 바로 아래
        float z = Mathf.lerp(lo + 0.12f + amp * 0.6f, hi - amp * 0.4f, full), lum = 0f;
        if(shell != null && v == null && !Float.isNaN(s) && !Float.isNaN(shell.window) && s > z - 0.1f && s < shell.window * hs / 3f + 0.8f) z = s + 0.12f; //먼저 그린 속 부품(가운데 판)이 더 높으면 그 위에 고인다
        if(owner instanceof Building b && b.liquids != null){ Liquid l = b.liquids.current(); if(l != null) lum = Math.min(l.lightColor.a * 2f, 0.85f); }
        if(v != null){ //그릇 모양 그대로 한 장으로
            float a = pipe == null ? 0f : pipe.rotation * 90f, cs = Mathf.cosDeg(a), sn = Mathf.sinDeg(a), w = v.w * 0.25f, h = v.h * 0.25f, fx = pipe == null ? 1f : pipe.xscl, fy = pipe == null ? 1f : pipe.yscl; TextureRegion t = v.region;
            fluids.add(t.texture, cx, cy, z, amp, cs * w * fx, -sn * h * fy, sn * w * fx, cs * h * fy, t.u, t.v, t.u2, t.v2, dx, dy, type, cx, cy, curve, lum, fade(c.color, 1f / Math.max(al, 0.01f)));
            fluidTop = z + amp; return;
        }
        float in = shell == null || mask ? 1f : shell.fit(z / Math.max(hs, 0.1f)) * 0.8f; if(in < 1f && !Float.isNaN(shell.mouth)) in = Math.min(Math.min(shell.mouth + 0.05f, in * 1.2f), core(block)); //뚫린 자리까지만
        fluids.add(mask ? c.tex : null, cx + (c.x - cx) * in, cy + (c.y - cy) * in, z, amp, c.m00 * c.w * in, c.m01 * c.h * in, c.m10 * c.w * in, c.m11 * c.h * in, c.u, c.v, c.u2, c.v2, dx, dy, type, cx, cy, curve, lum, fade(c.color, 1f / Math.max(al, 0.01f)));
        fluidTop = Float.isNaN(fluidTop) ? z + amp : Math.max(fluidTop, z + amp);
    }

    /** 바닥에 고인 유체. */
    void puddle(Puddle p){
        float f = Mathf.clamp(p.amount / (70f / 1.5f)), d = f * 21f; if(d < 0.5f || p.liquid == null) return;
        fluids.add(null, p.x, p.y, 0.14f + Math.abs(p.id % 11) * 0.012f, 0.06f, d, 0f, 0f, d, 0f, 0f, 1f, 1f, 1f, 0f, Fluids.puddle, p.x, p.y, 0f, Math.min(p.liquid.lightColor.a * 2f, 0.85f), Tmp.c1.set(p.liquid.color).a(1f).toFloatBits());
    }

    final IntFloatMap tops = new IntFloatMap();
    /** 이 위치에서 이펙트가 올라앉을 높이: 건물이면 그 건물 윗면, 지형 벽이면 벽 윗면, 아니면 바닥. */
    float surface(float x, float y){
        Tile t = world.tileWorld(x, y); if(t == null) return 0.3f;
        if(t.build != null) return tops.get(t.build.block.id, 4f * hs);
        return t.block() instanceof StaticWall ? Flats.WALL_H : 0.3f;
    }

    final IntMap<float[]> rims = new IntMap<>(); //건물의 테두리 안쪽(전력선이 닿는 자리)에서 열여섯 방향의 높이
    /** 전력선이 닿는 자리의 높이. 가운데가 솟은 건물에서 선이 허공에 뜨지 않게 한다 */
    float rim(Building b, float x, float y, float or){ float[] r = rims.get(b.block.id + (b.block.rotate ? b.rotation * 10000 : 0)); if(r == null) return or; float v = r[Mathf.mod(Mathf.round(Mathf.angle(x - b.x, y - b.y) / 22.5f), 16)]; return Float.isNaN(v) ? or : v; }
    private byte[] nurses = {};
    /** 수리 광선을 쏘는 유닛인지 */
    private boolean nurse(mindustry.type.UnitType t){ if(t.id >= nurses.length) nurses = java.util.Arrays.copyOf(nurses, content.units().size); if(nurses[t.id] == 0) nurses[t.id] = (byte)(t.weapons.contains(w -> w instanceof mindustry.type.weapons.RepairBeamWeapon) ? 2 : 1); return nurses[t.id] == 2; }
    /** 유닛이 이 총알을 쏜 높이. 조립한 무기는 형태에 든 높이의 가운데, 나머지와 그보다 낮은 무기는 low */
    private float muzzle(Bullet b, Unit u, float low){
        for(var m : u.mounts) if(m.weapon.bullet == b.type){ Relief r = lib.byName.get(m.weapon.name); if(r != null && r.unit) low = Math.max(low, (r.edge + r.peak) / 2f * hs + lib.lift(u.type.name, r.name) * hs / tall); break; }
        return low + u.elevation * flyZ;
    }
    /** 유닛의 몸 가운데쯤의 높이 */
    float belly(Unit u){ return (u.type.flying || u.elevation > 0.01f ? u.elevation * flyZ : 0f) + 1.2f * hs; }

    float supportCached(Cmd c, Relief r, float pick, int id, int n){
        if(id < 0) return support(c, r, pick);
        long k = (long)id << 32 | (long)(n & 0xff) << 24 | System.identityHashCode(r) & 0xffffff; Float f = supports.get(k);
        if(f == null) supports.put(k, f = support(c, r, pick));
        return f;
    }

    static boolean letter(Texture t){ for(TextureRegion r : mindustry.ui.Fonts.outline.getRegions()) if(r.texture == t) return true; return false; }

    Sheet newSheet(){ if(sheetUsed >= sheetPool.size) sheetPool.add(new Sheet()); Sheet s = sheetPool.items[sheetUsed++]; s.glow = 0f; s.over = false; s.deep = soaked; if(soaked) sinking = true; sheets.add(s); return s; }

    final Vec3 v1 = new Vec3(), v2 = new Vec3(), v3 = new Vec3(), right = new Vec3(), up = new Vec3();

    /** 화면에서 한 점보다 작아 보이지 않는 그림인지 */
    private boolean tiny(Cmd c){
        if(speck < 0.2f) return false; float w = c.rect ? Math.abs(c.w) : Math.max(Math.abs(c.q[0] - c.q[12]), Math.abs(c.q[6] - c.q[18])), h = c.rect ? Math.abs(c.h) : Math.max(Math.abs(c.q[1] - c.q[13]), Math.abs(c.q[7] - c.q[19]));
        return Math.max(w, h) < speck || c.e != null && c.e.name.equals("block-border") && w < speck * 8f; //팀 표시는 그림에서 가는 선만 보인다
    }
    /** 메시가 없는 그림: 바닥·표면 무늬는 눕히고, 총알·이펙트는 카메라를 향하게 세운다. */
    private boolean laid; //카메라를 향해 세우지 말고 눕힐지
    void sheet(int kind, Cmd c, float alt, float topZ, float cx, float cy){
        if(tiny(c)) return;
        float z; boolean face = false, anchor = false;
        if(kind == overlay){ z = 0.15f; anchor = c.layer >= Layer.playerName || glyphs != null && c.tex == glyphs && !(c.u == Core.atlas.white().u && c.v == Core.atlas.white().v); }
        else if(c.layer >= Layer.playerName){ z = alt + 6f; anchor = true; }
        else if(kind == build && c.layer >= Layer.overlayUI - 0.5f && letter(c.tex) && !(c.u == Core.atlas.white().u && c.v == Core.atlas.white().v)){ z = topZ + 3f; anchor = true; } //건물이 띄우는 글자(훈련용 표적의 수치)는 한 덩어리로 화면을 향한다
        else if(kind == build || kind == prop){
            float s = under(c.x, c.y); if(lid != null){ float f = lid.at((c.x - cx) * 4f + lid.w / 2f, lid.h / 2f - (c.y - cy) * 4f) * hs; if(f > 0f && (Float.isNaN(lid.window) || f < lid.window * hs / 3f)) s = Float.isNaN(s) ? f : Math.max(s, f); } if(hearth != null && c.layer < Layer.power - 0.5f && Math.abs(c.x - cx) + Math.abs(c.y - cy) < 2f) s = Math.max(Float.isNaN(s) ? 0f : s, mouth(hearth, Math.abs(c.w) * 2f) * hs); z = (Float.isNaN(s) ? Math.max(topZ, 0.1f) : s) + (screen ? 0.3f : 0.07f); if(!Float.isNaN(fluidTop)) z = Math.max(z, fluidTop + 0.05f);
            if(c.rect && c.e != null && c.e.name.endsWith("-blur")){ float r = Math.abs(c.w) * 0.36f; for(int i = 0; i < 16; i++) for(int k = 1; k <= 3; k++){ float v = under(c.x + Mathf.cosDeg(i * 22.5f) * r * k / 3f, c.y + Mathf.sinDeg(i * 22.5f) * r * k / 3f); if(!Float.isNaN(v)) z = Math.max(z, v + 0.1f); } }
            if(c.e != null && c.e.name.endsWith("-team-top")) z += 0.05f * hs; //지뢰의 팀 색: 높이표가 0.05 단위로 내림한 값이라 윗면에 묻히지 않게 그만큼 올린다
            if(c.e != null && c.e.beam && c.layer >= Layer.power - 1.5f){ z = Math.max(topZ, 2f) * 0.6f; face = true; }else
            if(c.layer >= Layer.power - 0.5f){ z = Math.max(topZ, 2f) + 0.5f; face = c.blend == Blending.additive || c.layer >= Layer.bullet - 1f || c.layer <= Layer.power + 0.5f; }
        }else if(kind == unit){
            if(c.layer <= Layer.debris + 1f) z = 0.12f;
            else{ float s = under(c.x, c.y); z = (Float.isNaN(s) ? alt + 0.8f : s) + 0.08f; face = Float.isNaN(s) && c.blend == Blending.additive; }
        }else{
            z = soaked ? alt : c.layer < Layer.block - 0.5f ? 0.12f : Math.max(alt, 0.5f); face = c.layer >= Layer.block && !soaked && !laid;
        }
        if(puffs.on && puffs.take(kind, c, z, hearth != null)) return; //연기와 불은 평면 대신 덩어리로
        Sheet s = newSheet(); s.tex = c.tex; s.blend = c.blend; s.layer = c.layer; s.order = sheets.size; s.depth = kind != overlay && !anchor;
        float[] o = s.v;
        if(c.rect){
            float hw = c.w / 2f, hh = c.h / 2f;
            if(anchor){
                float dx = c.x - cx, dy = c.y - cy; v1.set(cx, cy, z).mulAdd(right, dx).mulAdd(up, dy);
                v2.set(right).scl(c.m00).mulAdd(up, c.m10).scl(hw); v3.set(right).scl(c.m01).mulAdd(up, c.m11).scl(hh);
            }else if(face){
                v1.set(c.x, c.y, z); boolean longX = Math.abs(c.w) >= Math.abs(c.h);
                if(Math.max(Math.abs(c.w), Math.abs(c.h)) > Math.min(Math.abs(c.w), Math.abs(c.h)) * 1.6f){ //긴 그림은 축을 따라 눕히고 폭만 카메라 쪽으로
                    Vec3 a = longX ? v2 : v3, b = longX ? v3 : v2; a.set(longX ? c.m00 : c.m01, longX ? c.m10 : c.m11, 0f);
                    b.set(cam.eye).sub(v1).nor().crs(a); if(b.len2() < 0.001f) b.set(longX ? c.m01 : c.m00, longX ? c.m11 : c.m10, 0f); b.nor(); if((longX ? b.dot(-a.y, a.x, 0) : b.dot(a.y, -a.x, 0)) < 0) b.scl(-1f);
                    a.scl(longX ? hw : hh); b.scl(longX ? hh : hw);
                }else{ float lift = Math.max(Math.abs(hw), Math.abs(hh)) * 0.95f * Math.max(up.z, 0.15f); if(kind == effect) v1.z += lift; else if(kind != unit) v1.z = Math.max(v1.z, lift); v2.set(right).scl(c.m00).mulAdd(up, c.m10).scl(hw); v3.set(right).scl(c.m01).mulAdd(up, c.m11).scl(hh); }
            }else{ v1.set(c.x, c.y, z); v2.set(c.m00 * hw, c.m10 * hw, 0f); v3.set(c.m01 * hh, c.m11 * hh, 0f); }
            put(o, 0, v1.x - v2.x - v3.x, v1.y - v2.y - v3.y, v1.z - v2.z - v3.z, c.color, c.u, c.v2, c.mix); put(o, 7, v1.x + v2.x - v3.x, v1.y + v2.y - v3.y, v1.z + v2.z - v3.z, c.color, c.u2, c.v2, c.mix);
            put(o, 14, v1.x + v2.x + v3.x, v1.y + v2.y + v3.y, v1.z + v2.z + v3.z, c.color, c.u2, c.v, c.mix); put(o, 21, v1.x - v2.x + v3.x, v1.y - v2.y + v3.y, v1.z - v2.z + v3.z, c.color, c.u, c.v, c.mix);
        }else{
            float[] q = c.q;
            if(face && !anchor && (kind == bullet || kind == effect) && whole(o, c, kind, z, cx, cy)) return;
            if(face && line(o, c, z)) return;
            if(face && !anchor){ float rad = 0f; for(int i = 0; i < 24; i += 6) rad = Math.max(rad, Mathf.dst(q[i], q[i + 1], c.x, c.y)); float lift = rad * 0.95f * Math.max(up.z, 0.15f); if(rad < 14f) z = kind == effect ? z + lift : Math.max(z, lift); }
            for(int i = 0; i < 4; i++){
                int k = i * 6;
                if(anchor || (face && Mathf.dst(q[k], q[k + 1], c.x, c.y) < 14f)){ float ox = anchor ? cx : c.x, oy = anchor ? cy : c.y; v1.set(ox, oy, z).mulAdd(right, q[k] - ox).mulAdd(up, q[k + 1] - oy); put(o, i * 7, v1.x, v1.y, v1.z, q[k + 2], q[k + 3], q[k + 4], q[k + 5]); }
                else put(o, i * 7, q[k], q[k + 1], z, q[k + 2], q[k + 3], q[k + 4], q[k + 5]);
            }
        }
    }

    /** 그림 없이 한 색으로 칠한 도형(선, 단색 채우기) */
    static boolean plain(Cmd c){ TextureRegion w = Core.atlas.white(); if(c.tex != w.texture) return false; float u = c.rect ? (c.u + c.u2) / 2f : c.q[3], v = c.rect ? (c.v + c.v2) / 2f : c.q[4]; return u >= w.u && u <= w.u2 && v >= w.v && v <= w.v2; }

    int hoopEnd; float hoopZ; private final float[] corner = new float[8];
    float[] corners(Cmd c){
        float[] p = corner;
        if(c.rect) for(int i = 0; i < 4; i++){ float lx = (i == 0 || i == 3 ? -0.5f : 0.5f) * c.w, ly = (i < 2 ? -0.5f : 0.5f) * c.h; p[i * 2] = c.x + c.m00 * lx + c.m01 * ly; p[i * 2 + 1] = c.y + c.m10 * lx + c.m11 * ly; }
        else for(int i = 0; i < 4; i++){ p[i * 2] = c.q[i * 6]; p[i * 2 + 1] = c.q[i * 6 + 1]; }
        return p;
    }
    /** n번째부터 이어지는 선과 단색 도형 가운데 한 고리를 이루는 것(가운데에서 같은 거리에 있거나 끝이 맞닿은 것)을 묶고, 그 고리를 눕힐 높이를 준다. 지나는 자리의 가장 높은 곳에 얹으므로 표면에 묻히거나 변마다 어긋나지 않는다. 묶을 것이 아니면 NaN */
    float hoop(Seq<Cmd> cs, int n, float cx, float cy, float half, float topZ){
        Cmd c = cs.items[n]; float far = -1f, z = Float.NaN; float px = 0f, py = 0f, qx = 0f, qy = 0f; int m = n; boolean ring = true;
        for(; m < cs.size; m++){
            Cmd d = cs.items[m]; if(m > n && (!plain(d) || d.layer != c.layer || alpha(d.color) <= 0.004f)) break;
            float[] p = corners(d); float r = 0f; boolean touch = false;
            for(int i = 0; i < 8; i += 2){ r = Math.max(r, Mathf.dst(p[i], p[i + 1], cx, cy)); if(Math.abs(p[i] - cx) > half + 2f || Math.abs(p[i + 1] - cy) > half + 2f){ hoopEnd = n + 1; return Float.NaN; } if(m > n) for(int k = 0; k < 8; k += 2) if(Math.abs(p[i] - last[k]) < 0.06f && Math.abs(p[i + 1] - last[k + 1]) < 0.06f) touch = true; }
            if(m > n && !touch && Math.abs(r - far) > 0.06f) break; if(m > n && Math.abs(r - far) > 0.06f) ring = false; far = r; System.arraycopy(p, 0, last, 0, 8);
            float a = Mathf.dst(p[0], p[1], p[2], p[3]), b = Mathf.dst(p[2], p[3], p[4], p[5]); if(Math.min(a, b) > 2.6f){ hoopEnd = n + 1; return Float.NaN; } //면을 채운 도형은 고리가 아니다(전지의 충전 표시처럼 속에 놓인다)
            int k = Mathf.clamp(Mathf.ceil(Math.max(a, b)), 1, 12), o = a >= b ? 0 : 2;
            for(int i = 0; i <= k; i++) for(int e = 0; e < 2; e++){ int s = e == 0 ? o : (o + 6) % 8, t = e == 0 ? o + 2 : (o + 4) % 8; float f = i / (float)k, v = under(Mathf.clamp(Mathf.lerp(p[s], p[t], f), cx - half + 0.3f, cx + half - 0.3f), Mathf.clamp(Mathf.lerp(p[s + 1], p[t + 1], f), cy - half + 0.3f, cy + half - 0.3f)); if(!Float.isNaN(v) && (Float.isNaN(z) || v > z)) z = v; }
        }
        hoopEnd = m; if(c.layer >= Layer.power - 0.5f && !(ring && m - n >= 3)) return Float.NaN;
        z = Float.isNaN(z) ? topZ : z; if(c.layer >= Layer.power - 0.5f) z = Math.max(z, topZ + 0.4f); if(!Float.isNaN(fluidTop)) z = Math.max(z, fluidTop); return z + 0.1f;
    }
    private final float[] last = new float[8];
    /** 이 높이에 반듯하게 눕힌다. */
    void level(Cmd c, float z){ level(c, z, 1f); }
    void level(Cmd c, float z, float thin){
        if(tiny(c)) return;
        float[] p = corners(c); Sheet s = newSheet(); s.tex = c.tex; s.blend = c.blend; s.layer = c.layer; s.order = sheets.size; s.depth = true; float u = Core.atlas.white().u, v = Core.atlas.white().v;
        for(int i = 0; i < 4; i++) put(s.v, i * 7, p[i * 2], p[i * 2 + 1], z, thin < 1f ? fade(c.rect ? c.color : c.q[i * 6 + 2], thin) : c.rect ? c.color : c.q[i * 6 + 2], u, v, c.rect ? c.mix : c.q[i * 6 + 5]);
    }

    /** 그림을 이 높이에 그대로 눕힌다. */
    private void print(Cmd c, float z){
        float[] p = corners(c); Sheet s = newSheet(); s.tex = c.tex; s.blend = c.blend; s.layer = c.layer; s.order = sheets.size; s.depth = s.over = true; //유리보다 나중에 그려야 굴절로 뭉개지지 않는다
        for(int i = 0; i < 4; i++) put(s.v, i * 7, p[i * 2], p[i * 2 + 1], z, c.color, i == 0 || i == 3 ? c.u : c.u2, i < 2 ? c.v2 : c.v, c.mix);
    }

    /** 건설 광선: 유닛 쪽 끝은 유닛 높이, 건물 쪽 끝은 바닥 가까이에 둔다. 바닐라는 셰이더로 옅게 칠하므로 투명도를 낮춘다. */
    void beam(Cmd c, float cx, float cy, float alt){
        Sheet s = newSheet(); s.tex = c.tex; s.blend = c.blend; s.layer = c.layer; s.order = sheets.size; s.depth = true;
        float hw = c.w / 2f, hh = c.h / 2f;
        for(int i = 0; i < 4; i++){
            float x, y, u, v, col, mix; int k = i * 6;
            if(c.rect){
                float lx = i == 0 || i == 3 ? -hw : hw, ly = i < 2 ? -hh : hh; x = c.x + c.m00 * lx + c.m01 * ly; y = c.y + c.m10 * lx + c.m11 * ly; u = lx < 0 ? c.u : c.u2; v = ly < 0 ? c.v2 : c.v; col = c.color; mix = c.mix;
            }else{ x = c.q[k]; y = c.q[k + 1]; col = c.q[k + 2]; u = c.q[k + 3]; v = c.q[k + 4]; mix = c.q[k + 5]; }
            put(s.v, i * 7, x, y, Mathf.dst(x, y, cx, cy) < 6f ? alt + 1f : 3f, fade(col, 0.35f), u, v, mix);
        }
    }

    /** 가늘고 긴 사각형(선, 레이저)은 폭이 카메라를 향하도록 돌린다. */
    /** 총알과 효과의 도형: 꼭짓점이 따로 놀지 않게 하나로 세운다. 다룰 것이 아니면 false */
    private boolean whole(float[] o, Cmd c, int kind, float z, float cx, float cy){
        float[] q = c.q; if(c.fan == 0 && (spike(o, c, z) || line(o, c, z))) return true;
        if(c.fan == Cmd.along || c.fan == 0 && kind == bullet){ //나아가는 방향은 그대로 두고 폭만 카메라 쪽으로
            float a = heading(dressed), co = Mathf.cosDeg(a), si = Mathf.sinDeg(a); v1.set(co, si, 0f); v2.set(cam.eye).sub(cx, cy, z).crs(v1); if(v2.len2() < 0.0001f) v2.set(-si, co, 0f); v2.nor(); if(v2.x * -si + v2.y * co < 0f) v2.scl(-1f);
            for(int k = 0, i = 0; k < 24; k += 6, i += 7){ float dx = q[k] - cx, dy = q[k + 1] - cy, l = dx * co + dy * si, t = dy * co - dx * si; put(o, i, cx + co * l + v2.x * t, cy + si * l + v2.y * t, z + v2.z * t, q[k + 2], q[k + 3], q[k + 4], q[k + 5]); }
            c.fan = Cmd.along; return true;
        }
        boolean flat = c.fan == Cmd.flat; if(c.fan == 0) for(int k = 0; k < 24; k += 6) if(Mathf.dst(q[k], q[k + 1], c.x, c.y) >= 14f) flat = true;
        if(!flat && c.fan == 0) return false;
        for(int k = 0, i = 0; k < 24; k += 6, i += 7){ v1.set(q[k], q[k + 1], z); if(!flat) v1.set(q[0], q[1], z + 0.5f).mulAdd(right, q[k] - q[0]).mulAdd(up, q[k + 1] - q[1]); put(o, i, v1.x, v1.y, v1.z, q[k + 2], q[k + 3], q[k + 4], q[k + 5]); }
        return true;
    }
    /** 뾰족한 이등변삼각형(섬광의 팔): 밑변에서 끝으로 가는 방향은 그대로 두고 폭만 카메라 쪽으로 */
    private boolean spike(float[] o, Cmd c, float z){
        float[] q = c.q; if(q[12] != q[18] || q[13] != q[19]) return false;
        for(int t = 0; t < 3; t++){
            int a = (t + 1) % 3 * 6, b = (t + 2) % 3 * 6, p = t * 6; float la = Mathf.dst(q[p], q[p + 1], q[a], q[a + 1]), lb = Mathf.dst(q[p], q[p + 1], q[b], q[b + 1]); if(Math.abs(la - lb) > 0.02f + la * 0.01f) continue;
            float mx = (q[a] + q[b]) / 2f, my = (q[a + 1] + q[b + 1]) / 2f, w = Mathf.dst(q[a], q[a + 1], q[b], q[b + 1]) / 2f; v1.set(q[p] - mx, q[p + 1] - my, 0f); v2.set(cam.eye).sub(mx, my, z).crs(v1); if(v2.len2() < 0.0001f) return false; v2.nor().scl(w);
            for(int i = 0; i < 4; i++){ int k = i * 6, v = Math.min(i, 2) * 6; float s = v == p ? 0f : v == a ? 1f : -1f; put(o, i * 7, v == p ? q[p] : mx + v2.x * s, v == p ? q[p + 1] : my + v2.y * s, z + v2.z * s, q[k + 2], q[k + 3], q[k + 4], q[k + 5]); }
            return true;
        }
        return false;
    }
    boolean line(float[] o, Cmd c, float z){
        float[] q = c.q; float l1 = Mathf.dst(q[0], q[1], q[6], q[7]), l2 = Mathf.dst(q[6], q[7], q[12], q[13]);
        if(Math.max(l1, l2) < Math.min(l1, l2) * 2.5f) return false;
        int s = l1 > l2 ? 0 : 1; int[] a = s == 0 ? new int[]{0, 3} : new int[]{0, 1}, b = s == 0 ? new int[]{1, 2} : new int[]{3, 2}; //양 끝의 꼭짓점 쌍
        float x1 = (q[a[0] * 6] + q[a[1] * 6]) / 2f, y1 = (q[a[0] * 6 + 1] + q[a[1] * 6 + 1]) / 2f, x2 = (q[b[0] * 6] + q[b[1] * 6]) / 2f, y2 = (q[b[0] * 6 + 1] + q[b[1] * 6 + 1]) / 2f;
        v1.set(x2 - x1, y2 - y1, 0f); v2.set(cam.eye).sub((x1 + x2) / 2f, (y1 + y2) / 2f, z).crs(v1); if(v2.len2() < 0.0001f) return false; v2.nor();
        float w1 = Mathf.dst(q[a[0] * 6], q[a[0] * 6 + 1], q[a[1] * 6], q[a[1] * 6 + 1]) / 2f, w2 = Mathf.dst(q[b[0] * 6], q[b[0] * 6 + 1], q[b[1] * 6], q[b[1] * 6 + 1]) / 2f;
        for(int i = 0; i < 2; i++){
            float sg = i == 0 ? 1f : -1f; int k = a[i] * 6; put(o, a[i] * 7, x1 + v2.x * w1 * sg, y1 + v2.y * w1 * sg, z + v2.z * w1 * sg, q[k + 2], q[k + 3], q[k + 4], q[k + 5]);
            k = b[i] * 6; put(o, b[i] * 7, x2 + v2.x * w2 * sg, y2 + v2.y * w2 * sg, z + v2.z * w2 * sg, q[k + 2], q[k + 3], q[k + 4], q[k + 5]);
        }
        return true;
    }

    /** 원본의 띠 그림을 두 점 사이에 세운다. 폭이 카메라를 향한다. w: 폭의 절반 */
    void ribbon(Cmd c, float x1, float y1, float z1, float x2, float y2, float z2, float w, float dim){
        v1.set(x2 - x1, y2 - y1, z2 - z1); v2.set(cam.eye).sub((x1 + x2) / 2f, (y1 + y2) / 2f, (z1 + z2) / 2f).crs(v1); if(v2.len2() < 0.0001f) return; v2.nor().scl(w); float k = dim < 1f ? fade(c.color, dim) : c.color;
        Sheet s = newSheet(); s.tex = c.tex; s.blend = c.blend; s.layer = c.layer; s.order = sheets.size; s.depth = true; s.glow = 0.4f; put(s.v, 0, x1 - v2.x, y1 - v2.y, z1 - v2.z, k, c.u, c.v2, c.mix); put(s.v, 7, x2 - v2.x, y2 - v2.y, z2 - v2.z, k, c.u2, c.v2, c.mix); put(s.v, 14, x2 + v2.x, y2 + v2.y, z2 + v2.z, k, c.u2, c.v, c.mix); put(s.v, 21, x1 + v2.x, y1 + v2.y, z1 + v2.z, k, c.u, c.v, c.mix);
    }
    /** 광선 끝의 둥근 그림을 이 자리에 카메라를 향해 세운다. */
    void disc(Cmd c, float x, float y, float z, float dim){
        float h = Math.abs(c.w) / 2f, k = dim < 1f ? fade(c.color, dim) : c.color; v1.set(x, y, z).mulAdd(cam.dir, -h * 0.4f); v2.set(right).scl(h); v3.set(up).scl(h); Sheet s = newSheet(); s.tex = c.tex; s.blend = c.blend; s.layer = c.layer; s.order = sheets.size; s.depth = true; s.glow = 0.4f;
        put(s.v, 0, v1.x - v2.x - v3.x, v1.y - v2.y - v3.y, v1.z - v2.z - v3.z, k, c.u, c.v2, c.mix); put(s.v, 7, v1.x + v2.x - v3.x, v1.y + v2.y - v3.y, v1.z + v2.z - v3.z, k, c.u2, c.v2, c.mix); put(s.v, 14, v1.x + v2.x + v3.x, v1.y + v2.y + v3.y, v1.z + v2.z + v3.z, k, c.u2, c.v, c.mix); put(s.v, 21, v1.x - v2.x + v3.x, v1.y - v2.y + v3.y, v1.z - v2.z + v3.z, k, c.u, c.v, c.mix);
    }

    /** 두 점을 잇는 가는 빛줄기. 폭이 카메라를 향하게 세운다. */
    void streak(Cmd c, float x1, float y1, float z1, float x2, float y2, float z2, float w){
        v1.set(x2 - x1, y2 - y1, z2 - z1); v2.set(cam.eye).sub((x1 + x2) / 2f, (y1 + y2) / 2f, (z1 + z2) / 2f).crs(v1); if(v2.len2() < 0.0001f) return; v2.nor().scl(w); float u = Core.atlas.white().u, v = Core.atlas.white().v;
        Sheet s = newSheet(); s.tex = Core.atlas.white().texture; s.blend = c.blend; s.layer = c.layer; s.order = sheets.size; s.depth = true; s.glow = 0.6f; put(s.v, 0, x1 - v2.x, y1 - v2.y, z1 - v2.z, c.color, u, v, c.mix); put(s.v, 7, x1 + v2.x, y1 + v2.y, z1 + v2.z, c.color, u, v, c.mix); put(s.v, 14, x2 + v2.x, y2 + v2.y, z2 + v2.z, c.color, u, v, c.mix); put(s.v, 21, x2 - v2.x, y2 - v2.y, z2 - v2.z, c.color, u, v, c.mix);
    }
    static void put(float[] o, int i, float x, float y, float z, float c, float u, float v, float m){ o[i] = x; o[i + 1] = y; o[i + 2] = z; o[i + 3] = c; o[i + 4] = u; o[i + 5] = v; o[i + 6] = m; }

    /** 날고 있는 유닛에 덮개를 씌울지. 맵 가장자리 어둠은 바닥 것이라 씌우지 않고, 조명·안개 규칙일 때만 씌운다. */
    float airVeil, sunk;

    void gather(){
        airVeil = state.rules.lighting && renderer.drawLight || state.rules.fog ? 1f : 0f; if(++pathAge > 240){ pathAge = 0; IntMap<Path> m = older; older = paths; paths = m; m.clear(); }
        for(Group g : opaque) g.data.clear(); for(Group g : clear) g.data.clear(); for(Group g : drapes) g.data.clear();
        for(Group g : panes) g.data.clear(); panes.clear(); fluids.clear(); puffs.clear(); waves.clear(); shields.clear(); beams.clear(); rays.clear(); bolts.clear(); cones.clear(); spans.clear(); see.clear();
        opaque.clear(); clear.clear(); drapes.clear(); sheets.clear(); sheetUsed = 0; rings.clear(); pools.gather(cam, tx0, ty0, tx1, ty1, lodDist, fog, split ? near : null); land.gather(cam, tx0, ty0, tx1, ty1, fineLand ? Core.settings.getInt("r3d-grass", 30) * 8f : -1f); cliffs.gather(cam, tx0, ty0, tx1, ty1, fog);
        Team pteam = player.team(); boolean lights = renderer.lights.enabled();
        //지형 벽(청크 캐시)
        long begun = Time.nanos(); for(int i = 0; i < chunks.length / 60 + 1; i++) chunks[turn = (turn + 1) % chunks.length].stale = true; //알림 없이 바뀐 칸도 1초 안에는 찾아낸다
        //가까운 것부터 늘어놓는다. 앞의 것이 먼저 그려져야 가려진 점을 계산하지 않고 넘어간다
        for(int i = 0; i < 64 && news.size > 0; i++){ Chunk c = news.pop(); if(c.moved) learn(c); } //화면 밖이라도 보호막이나 전력선은 화면 안까지 닿으므로, 바뀐 네모는 모두 다시 적는다
        around.clear(); for(int cy = Math.max(ty0 / chunk - 3, 0); cy <= Math.min(ty1 / chunk + 3, ch - 1); cy++) for(int cx = Math.max(tx0 / chunk - 3, 0); cx <= Math.min(tx1 / chunk + 3, cw - 1); cx++){
            Chunk c = chunks[cy * cw + cx]; float wx = (cx + 0.5f) * chunk * tilesize - 4f, wy = (cy + 0.5f) * chunk * tilesize - 4f, half; c.off = Mathf.dst(wx, wy, cam.eye.x, cam.eye.y); half = chunk * tilesize * 0.5f + (c.off < keepFrom + 92f ? c.brim * 1.5f + 2.5f : c.brim); //가까이서는 화면 밖 건물의 그림자도 들어오므로 여유를 더 둔다
            c.seen = Mathf.len(Math.max(Math.abs(cam.eye.x - wx) - half, 0f), Math.max(Math.abs(cam.eye.y - wy) - half, 0f)) < fog; int fit = c.seen ? boxed(wx, wy, half) : 0; c.seen = fit > 0; c.whole = fit > 1 && c.off + 92f < fog; if(c.seen || c.wide.size > 0 && c.off < fog + 92f + c.reach && cam.cam.frustum.containsSphere(wx, wy, 4f, 96f + c.reach)) around.add(c);
        }
        around.sort((a, b) -> Float.compare(a.off, b.off));
        for(Chunk c : around){
            if(!c.seen) continue; float wx = (c.cx + 0.5f) * chunk * tilesize - 4f, wy = (c.cy + 0.5f) * chunk * tilesize - 4f;
            if(c.dirty){ if(c.fresh && c.off > 800f && Time.nanos() - begun > 3000000L) continue; cache(c, c.cx, c.cy); c.fresh = false; } //먼 곳의 벽은 여러 프레임에 나눠 만든다
            if(c.data.isEmpty() && c.lod.isEmpty()) continue; boolean lod = c.off > lodDist; float d = Mathf.len(c.off, cam.eye.z) - 90f; int cull = cam.eye.z > 40f || Math.abs(cam.eye.x - wx) > 72f || Math.abs(cam.eye.y - wy) > 72f ? 1 : 0;
            for(var e : lod ? c.lod : c.data) group(e.key, level(e.key, d, lod), false, (!lod || e.key.steps) && e.key.fine() ? cull : 0).data.addAll(e.value.items, 0, e.value.size);
        }
        if((tick++ & 1) == 0 && Time.nanos() - begun < 600000L) for(int i = 0; i < 64; i++){ //한가한 프레임에는 둘레의 벽을 하나씩 미리 만들어 둔다
            int k = ahead = (ahead + 1) % chunks.length; Chunk c = chunks[k]; if(c.dirty && Mathf.dst((k % cw + 0.5f) * chunk * 8f, (k / cw + 0.5f) * chunk * 8f, cam.eye.x, cam.eye.y) < fog + 200f){ cache(c, k % cw, k / cw); c.fresh = false; break; }
        }
        if(sprites.on){ sprites.rest(); return; } //건물과 유닛은 입체로 만들지 않고 그림으로 눕힌다
        coats(); begun = Time.nanos(); remote.clear(); boolean pale = see.mode == See.fade; //먼 네모는 모아 둔 것을 다시 쓰고, 시간이 되는 만큼만 돌아가며 새로 만든다
        for(Chunk c : around){
            if(c.moved || c.stale) learn(c); if(c.lots.isEmpty()) continue; if(!c.seen){ for(int i = 0; i < c.wide.size; i++) one(world.tiles.geti(c.wide.items[i]), true, pteam, lights); continue; }
            c.off = Mathf.len(c.off, cam.eye.z); if(fog < 1000f || c.off - 92f < Math.max(lodDist, keepFrom) || pale && Mathf.dst((c.cx + 0.5f) * chunk * tilesize, (c.cy + 0.5f) * chunk * tilesize, see.at.x, see.at.y) < 200f){ c.kept = null; for(int i = 0, n = c.lots.size; i < n; i++) one(world.tiles.geti(c.lots.items[cam.dir.y < 0f ? n - 1 - i : i]), !c.whole, pteam, lights); }else remote.add(c);
        }
        if(remote.size > 0){ //컨베이어 위의 물건이 화면에서 한두 점을 움직일 동안은 적어 둔 것을 쓴다. 그보다 오래된 것은 많이 밀린 것부터 새로 만든다
            boolean missing = false; now = Time.nanos(); for(Chunk c : remote){ missing |= c.kept == null || !c.kept.ready; c.turn = c.kept == null ? 1e9f / c.off : (now - c.kept.at) / (40e6f * dot * c.off); } due.set(remote); due.sort((a, b) -> Float.compare(b.turn, a.turn)); long room = missing ? 8000000L : 2000000L; begun = Time.nanos();
            for(Chunk c : due) if(c.turn >= 1f && Time.nanos() - begun < room || c.kept != null && !c.kept.ready){ if(c.kept == null) c.kept = new Kept(); keep(c, pteam, lights); }else if(c.kept != null) again(c, pteam, lights); //아직 못 만든 곳은 다음 프레임에 이어서 만든다
        }
        sunk = 0f; screen = false; float pad = 60f;
        for(Drawc d : Groups.draw){
            if(d instanceof WeatherState || d instanceof Building || d instanceof PowerGraphUpdaterc) continue;
            float x = d.x(), y = d.y(), arm = d instanceof Unit u ? span(u) : d instanceof Player ? 1e6f : pad + d.clipSize() * 0.5f, brim = Math.max(arm, pad); if(Float.isNaN(x) || Float.isNaN(y)) continue;
            if(x < area.x - brim || y < area.y - brim || x > area.x + area.width + brim || y > area.y + area.height + brim || Mathf.dst2(x, y, cam.eye.x, cam.eye.y) > (fog + arm) * (fog + arm)) continue;
            int kind = effect; float alt = 4f; int id = -1;
            if(d instanceof Unit u){
                kind = unit; alt = u.type.flying || u.elevation > 0.01f ? u.elevation * flyZ : 0f; id = 1 << 20 | u.type.id;
                if(u.type.trailLength > 0) puffs.flew(u.id, x, y, alt, u.vel.len(), -1f); //사라진 뒤에 남는 꼬리의 높이
                if(!cam.cam.frustum.containsSphere(x, y, alt, arm)) continue;
                if(alt < 0.5f && !(u instanceof Legsc)){ float dp = pools.depthAt(world.tileWorld(x, y)); if(dp > 0f){ boolean boat = u.type.naval; if(!u.type.hovering) alt = boat ? 0.3f : -Math.min(dp * 0.35f, 0.8f); if(!u.inFogTo(pteam)) rings.add(x, y, u.hitSize * 0.42f, Mathf.clamp(0.35f + u.vel.len() * 0.6f, 0.35f, 1f)); } }
            }else if(d instanceof Bullet b){
                kind = bullet; Path q = path(b); alt = Mathf.lerp(q.from, q.to, Mathf.clamp(b.fin() / q.at)); if(b.type.scaleLife) alt += Mathf.slope(b.fin()) * 8f; if(!b.type.underwater) puffs.flew(b.id, b.x, b.y, alt, b.vel.len(), b.type.scaleLife ? 1f : 0f); shields.struck(b, alt); if(rays.shoot(b, q.from, q.to)) continue; shot = q; //곡사포는 포물선
            }else if(d instanceof Decal || d instanceof Puddle) alt = 0f;
            else if(d instanceof Fire) alt = 1.5f;
            else if(d instanceof EffectState s) alt = puffs.height(s, s.data instanceof Unit u ? 2f * hs + u.elevation * flyZ : s.data instanceof mindustry.type.UnitType t && t.flying ? flyZ : surface(x, y));
            else if(d instanceof Player p && p.unit() != null) alt = p.unit().elevation * flyZ;
            if(d instanceof Puddle p){ puddle(p); continue; }
            soaked = d instanceof Bullet b && b.type.underwater; //어뢰: 게임은 물을 그리면서 함께 그린다. 수면 아래의 제 깊이에 둔다
            float well = d instanceof EffectState ? beams.face(x, y) : Float.NaN; if(!Float.isNaN(well)) alt = well;
            if(soaked){ Bullet b = (Bullet)d; float dp = pools.depthAt(world.tileWorld(x, y)); alt = dp > 0f ? -0.35f - Math.min(dp * 0.35f, 1.1f) : 0.3f; puffs.flew(b.id, b.x, b.y, alt, b.vel.len(), 0f); cap.begin(); b.type.draw(b); b.type.drawLight(b); Draw.reset(); }else{ cap.begin(); d.draw(); Draw.reset(); if(kind == bullet ? shot((Bullet)d, alt) : d instanceof EffectState s && bolts.take(s, cap.cmds, alt)) continue; }
            if(!Float.isNaN(well)){ cap.shift(beams.shiftX, beams.shiftY); x += beams.shiftX; y += beams.shiftY; }
            if(d instanceof Unit u) see.begin(u, alt); resolve(kind, null, d, x, y, alt, kind == unit ? hs : 1f, id); see.end();
        }
        soaked = false; drapes.addAll(films); //팀 색 같은 덧그림까지 덮도록 맨 나중에 입힌다
        //건설 예정, 선택 표시 등
        cap.begin(); renderer.blocks.drawDestroyed(); Draw.reset(); resolve(overlay, null, null, cam.focus.x, cam.focus.y, 0f, hs, -1); //부서진 건물의 자리
        cap.begin(); renderer.overlays.drawBottom(); Draw.reset(); control.input.drawCommanded(); Draw.reset(); Draw.z(Layer.overlayUI); renderer.overlays.drawTop(); Draw.reset();
        float ms = 4f / renderer.getDisplayScale();
        resolve(overlay, null, null, cam.focus.x, cam.focus.y, 0f, hs, -1);
        for(var m : state.markers.worldMarkers) marker(m, ms);
        state.rules.objectives.eachRunning(o -> { for(var m : o.markers) if(m.world != -1) marker(m, ms); });
    }

    /** 총알이 지나는 높이. from: 나온 높이, to: 닿는 높이, at: 거기에 닿는 때(수명에 대한 비율). 쏜 것이 죽거나 움직여도, 겨누던 것이 바뀌어도 날던 길은 그대로이므로 처음 볼 때 정한다 */
    static class Path{ float from, to, at = 1f; }
    private IntMap<Path> paths = new IntMap<>(), older = new IntMap<>(); private int pathAge; private Path shot;
    private Path known(int id){ Path q = paths.get(id); return q != null ? q : older.get(id); }
    private Path path(Bullet b){
        boolean held = b.type.speed <= 0.01f && b.aimX != -1f; Path q = held ? null : known(b.id); boolean seen = q != null; if(!seen) q = new Path(); if(!held) paths.put(b.id, q); if(seen) return q; //held: 쏜 것에 붙어 있는 광선은 쏜 것을 따라 움직인다
        float low = 2f * hs; q.from = b.owner instanceof Unit u ? muzzle(b, u, low) : b.owner instanceof Building o ? tops.get(o.block.id, 4f * hs) * 0.92f : 4f * hs; q.to = b.type.collidesAir && !b.type.collidesGround ? flyZ + 1.5f : low;
        if(b.aimX == -1f && b.aimY == -1f){ int o = puffs.near(b.x, b.y); if(o >= 0){ q.from = puffs.nearZ; Path p = known(o); if(p != null && p.to > low + flyZ * 0.4f && b.type.collidesAir) q.to = q.from; } return q; } //터진 총알이 낳은 것: 어미가 터진 높이에서 나온다. 공중에서 터졌으면 그 높이로 퍼진다
        if(!b.type.collidesAir || b.type.scaleLife && b.type.collidesGround) return q; Unit t = b.owner instanceof mindustry.world.blocks.defense.turrets.Turret.TurretBuild o ? o.target instanceof Unit u ? u : null : world.buildWorld(b.aimX, b.aimY) != null ? null : Units.closestEnemy(b.team, b.aimX, b.aimY, 24f, u -> u.checkTarget(true, b.type.collidesGround));
        if(t != null && t.isFlying()){ q.to = belly(t); q.at = Mathf.clamp((b.time + b.dst(t) / Math.max(b.vel.len(), 0.1f)) / Math.max(b.lifetime, 0.01f), 0.05f, 1f); } return q; //나는 유닛을 쏘면 그 몸을 지난다
    }
    /** 총알의 그림을 광선이나 입체로 바꾼다. 남은 그림이 없으면 true */
    private boolean shot(Bullet b, float alt){
        if(b.type instanceof mindustry.entities.bullet.SapBulletType t){ float from = b.owner instanceof Unit u ? muzzle(b, u, 1.2f * hs) : shot.from, to = b.data instanceof Unit u ? belly(u) : b.data instanceof Building o ? surface(o.x, o.y) : 1f; if(beams.fire(b, cap.cmds, t.laserRegion, t.laserEndRegion, from, Mathf.lerp(to, from, Mathf.clamp(b.fin())), false)) return true; } //게임은 끝을 쏜 자리로 당기며 줄인다. 높이도 함께 당겨야 기울기가 그대로다
        if(b.type instanceof mindustry.entities.bullet.PointLaserBulletType t && beams.fire(b, cap.cmds, t.laser, t.laserEnd, shot.from, b.owner instanceof mindustry.world.blocks.defense.turrets.Turret.TurretBuild q && q.target instanceof Unit u ? belly(u) : surface(b.aimX, b.aimY) + 0.3f, true)) return true;
        return bolts.take(b, cap.cmds, shot, alt);
    }

    /** 맵 표식: 도형은 바닥에 두고 글자만 표식 위치에서 카메라를 향해 세운다. */
    void marker(mindustry.game.MapObjectives.ObjectiveMarker m, float ms){
        cap.begin(); m.draw(m.autoscale ? ms : 1); Draw.reset();
        if(m instanceof mindustry.game.MapObjectives.PosMarker p){ glyphs = mindustry.ui.Fonts.outline.getRegion().texture; resolve(overlay, null, null, p.pos.x, p.pos.y, 0f, hs, -1); glyphs = null; }
        else resolve(overlay, null, null, cam.focus.x, cam.focus.y, 0f, hs, -1);
    }
    Texture glyphs;

    static final float keepFrom = 640f; //이보다 가까운 건물은 프레임마다 새로 만든다
    /** 먼 네모의 건물을 입체로 바꿔 둔 것. lively: 연기나 보호막처럼 모아 둘 수 없는 것을 내는 건물(프레임마다 새로 만든다) */
    static class Kept{ final Seq<Group> group = new Seq<>(true, 16, Group.class); final IntSeq size = new IntSeq(), lively = new IntSeq(); final FloatSeq data = new FloatSeq(), beam = new FloatSeq(); final Seq<Sheet> sheet = new Seq<>(true, 16, Sheet.class), spare = new Seq<>(); final Fluids.Kept fluid = new Fluids.Kept(); long at; boolean ready; }
    private final Seq<Chunk> around = new Seq<>(), remote = new Seq<>(), due = new Seq<>(); //보이는 네모, 그중 먼 것, 새로 만들 차례대로 늘어놓은 것
     private final Seq<Group> touched = new Seq<>(true, 64, Group.class); private boolean keeping; private int stamp, tick; private long now;
    private void touch(Group g){ if(keeping && g.stamp != stamp){ g.stamp = stamp; g.mark = g.data.size; touched.add(g); } }
    private Seq<Group> home(Group g){ return g.home == 0 ? opaque : g.home == 1 ? drapes : g.home == 2 ? clear : panes; }

    /** 이 네모의 건물을 새로 만들면서, 다음 프레임에 그대로 쓸 수 있게 적어 둔다. */
    private void keep(Chunk c, Team pteam, boolean lights){
        Kept k = c.kept; keeping = true; stamp++; touched.clear(); int from = sheets.size, old = k.lively.size, rays = beams.size(); fluids.note(); k.at = now; beams.saving = true;
        for(int i = 0; i < c.lots.size; i++){
            int p = c.lots.items[i]; if(k.lively.contains(p)) continue; int a = puffs.size(), b = waves.size(), d = shields.size(), f = beams.live + cones.size() + spans.live; one(world.tiles.geti(p), false, pteam, lights); if(puffs.size() != a || waves.size() != b || shields.size() != d || beams.live + cones.size() + spans.live != f) k.lively.add(p);
        }
        keeping = beams.saving = false; k.group.clear(); k.size.clear(); k.data.clear(); k.spare.addAll(k.sheet); k.sheet.clear(); k.fluid.clear(); k.ready = k.lively.size == old;
        if(k.ready) for(int i = 0; i < touched.size; i++){ Group g = touched.items[i]; int n = g.data.size - g.mark; if(n <= 0) continue; k.group.add(g); k.size.add(n); k.data.addAll(g.data.items, g.mark, n); }
        if(k.ready) for(int i = from; i < sheets.size; i++){ Sheet s = sheets.get(i), o = k.spare.isEmpty() ? new Sheet() : k.spare.pop(); o.glow = s.glow; o.over = s.over; o.tex = s.tex; o.blend = s.blend; o.layer = s.layer; o.depth = s.depth; System.arraycopy(s.v, 0, o.v, 0, 28); k.sheet.add(o); }
        if(k.ready){ fluids.keep(k.fluid); beams.save(k.beam, rays); } //연기를 내는 건물을 새로 찾았으면, 그것을 뺀 나머지를 다음 프레임에 다시 적는다
        for(int i = 0; i < old; i++) one(world.tiles.geti(k.lively.items[i]), true, pteam, lights);
    }
    /** 적어 둔 것을 그대로 쓴다. */
    private void again(Chunk c, Team pteam, boolean lights){
        Kept k = c.kept; for(int i = 0, o = 0; i < k.group.size; i++){ Group g = k.group.items[i]; if(g.data.isEmpty()) home(g).add(g); g.data.addAll(k.data.items, o, k.size.items[i]); o += k.size.items[i]; }
        for(int i = 0; i < k.sheet.size; i++){ Sheet s = k.sheet.items[i]; sheets.add(s); s.order = sheets.size; } fluids.again(k.fluid); beams.load(k.beam);
        if(lights) for(int i = 0; i < c.lots.size; i++){ Building b = world.tiles.geti(c.lots.items[i]).build; if(b != null && !(b.inFogTo(pteam) && !b.wasVisible) && !k.lively.contains(c.lots.items[i])) b.drawLight(); }
        for(int i = 0; i < k.lively.size; i++) one(world.tiles.geti(k.lively.items[i]), true, pteam, lights);
    }

    /** 블록 하나를 입체로 바꾼다. cull: 화면 밖이면 건너뛸지 */
    private void one(Tile t, boolean cull, Team pteam, boolean lights){
        Block b = t.block(); if(b == Blocks.air || b instanceof StaticWall || b instanceof Cliff) return;
        Building bl = t.build; if(bl != null && bl.tile != t) return; float px = t.drawx(), py = t.drawy();
        if(cull){ float arm = span(b), own = b.size * 6f + 10f; if(!inside(px, py, own) && (arm <= own || !inside(px, py, arm) || !touches(bl))) return; }
        if(bl != null && bl.inFogTo(pteam) && !bl.wasVisible) return;
        if(screen = bl instanceof mindustry.world.blocks.logic.LogicDisplay.LogicDisplayBuild) display((mindustry.world.blocks.logic.LogicDisplay.LogicDisplayBuild)bl); cap.begin(); Draw.z(Layer.block);
        if(b.drawCached){ Draw.z(b.buildingCacheLayer.layer); b.drawBaseCached(t); Draw.reset(); }
        if(b instanceof mindustry.world.blocks.logic.TileableLogicDisplay d){ Draw.z(Layer.block - 0.05f); Draw.rect(d.backRegion, px, py); Draw.reset(); } //이어 붙이는 화면: 판을 먼저 세우고 그 위에 화면과 테두리를 얹는다
        if(b.drawDynamic){ Draw.z(Layer.block); b.drawBase(t); Draw.reset(); }
        float zs = hs;
        if(bl != null){
            if(bl.damaged()){ Draw.z(Layer.blockCracks); bl.drawCracks(); Draw.reset(); }
            if(bl.team != pteam && b.drawTeamOverlay){ Draw.z(Layer.block); bl.drawTeam(); Draw.reset(); }
            if(renderer.drawStatus && b.hasConsumers && bl.team == pteam && Mathf.dst(px, py, cam.eye.x, cam.eye.y) < 400f){ bl.drawStatus(); Draw.reset(); }
            if(lights) bl.drawLight();
            if(bl instanceof ConstructBuild q) zs *= Mathf.clamp(q.progress, 0.08f, 1f);
        }
        sunk = pools.depthAt(t); if(sunk > 0f) sunk += 0.5f; //물에 잠긴 건물은 벽을 바닥까지 내린다
        see.begin(bl); resolve(bl == null ? prop : build, bl instanceof ConstructBuild q ? q.current : b, bl, px, py, 0f, zs, bl instanceof ConstructBuild ? -1 : b.id + (bl != null && b.rotate ? bl.rotation * 10000 : 0)); see.end();
    }

    private boolean soaked; //지금 다루는 것이 물속에 있는지
    private boolean screen; //지금 다루는 건물이 로직 디스플레이인지. 화면의 판에 묻히지 않게 조금 더 띄운다
    private Batch real; //게임이 화면에 그릴 때 쓰는 것
    /** 로직 디스플레이은 그릴 차례가 되어야 제 화면에 명령을 옮겨 그린다. 모으는 동안에는 그려지지 않으므로 먼저 한 번 실제로 그리게 한다. 밖으로 나온 그림은 마지막에 장면으로 덮인다. */
    private void display(mindustry.world.blocks.logic.LogicDisplay.LogicDisplayBuild d){
        if(!renderer.drawDisplays || real == null || d.rootDisplay == null || d.rootDisplay.buffer != null && d.rootDisplay.commands.isEmpty()) return;
        Batch was = Core.batch; Core.batch = real; Draw.reset(); Draw.proj(flat); try{ d.draw(); Draw.flush(); }finally{ Draw.reset(); Draw.blend(); Core.batch = was; }
        if(d.rootDisplay instanceof mindustry.world.blocks.logic.TileableLogicDisplay.TileableLogicDisplayBuild t) t.frameId = -1; //모을 때 한 번 더 그리게 한다
    }

    private int turn, ahead; private final Seq<Chunk> news = new Seq<>(); //news: 놓인 것이 바뀌어 다시 적어야 할 네모
    private void learn(Chunk c){ int was = c.mark; survey(c, c.cx, c.cy); if(c.moved || c.mark != was) c.kept = null; c.moved = c.stale = false; }
    private float[] arms = {}, wings = {};
    /** 땅에 놓인 네모 상자(바닥에서 건물 높이까지)가 화면에 드는지. 0: 벗어남, 1: 일부, 2: 통째로. half: 한 변의 절반 */
    private int boxed(float x, float y, float half){
        int fit = 2; for(var p : cam.cam.frustum.planes){ float at = p.normal.x * x + p.normal.y * y + p.normal.z * 18f + p.d, r = (Math.abs(p.normal.x) + Math.abs(p.normal.y)) * half + Math.abs(p.normal.z) * 26f; if(at + r < 0f) return 0; if(at < r) fit = 1; } return fit;
    }
    /** 이 둘레가 화면과 표시 거리 안에 조금이라도 드는지 */
    private boolean inside(float x, float y, float r){ return cam.cam.frustum.containsSphere(x, y, 3f, r) && Mathf.dst2(x, y, cam.eye.x, cam.eye.y) < (fog + r) * (fog + r); }
    private boolean across(Building a, Building b){ return b != null && inside((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f, Mathf.dst(a.x, a.y, b.x, b.y) * 0.5f + 8f); }
    /** 몸은 화면 밖에 있는 건물이 그리는 전력선, 다리, 보호막이 화면 안까지 닿는지 */
    private boolean touches(Building q){
        if(q instanceof mindustry.world.blocks.power.PowerNode.PowerNodeBuild n){ for(int i = 0; i < n.power.links.size; i++){ Building o = world.build(n.power.links.items[i]); if(o != null && !(o.block instanceof mindustry.world.blocks.power.PowerNode && o.id >= n.id) && across(n, o)) return true; } return false; }
        if(q instanceof mindustry.world.blocks.power.BeamNode.BeamNodeBuild n){ for(Building o : n.links) if(across(n, o)) return true; return false; }
        if(q instanceof mindustry.world.blocks.distribution.ItemBridge.ItemBridgeBuild n) return n.link != -1 && across(n, world.build(n.link));
        if(q instanceof mindustry.world.blocks.distribution.DirectionBridge.DirectionBridgeBuild n) return across(n, n.findLink());
        if(q instanceof mindustry.world.blocks.defense.ForceProjector.ForceBuild n) return !n.broken && inside(n.x, n.y, n.realRadius() + 20f);
        return true;
    }
    /** 블록이 가운데에서 얼마나 멀리까지 그리는지. 게임이 화면 밖의 것을 거르는 데 쓰는 값에서 얻는다. */
    private float span(Block b){
        if(b.id >= arms.length) arms = java.util.Arrays.copyOf(arms, content.blocks().size); float r = arms[b.id];
        return r > 0f ? r : (arms[b.id] = Math.max(b.size * 6f + 10f, (b instanceof mindustry.world.blocks.power.PowerNode ? b.clipSize : b.clipSize * 0.5f) + 8f));
    }
    /** 유닛이 가운데에서 얼마나 멀리까지 그리는지: 몸과 다리, 보호막, 짓거나 캐는 빛줄기 */
    private float span(Unit u){
        mindustry.type.UnitType t = u.type; if(t.id >= wings.length) wings = java.util.Arrays.copyOf(wings, content.units().size); float r = wings[t.id];
        if(r <= 0f){
            r = Math.max(t.hitSize * 2f + 12f, u instanceof Legsc ? t.legLength + t.legBaseOffset + 12f : 0f);
            for(var a : t.abilities) r = Math.max(r, a instanceof mindustry.entities.abilities.ForceFieldAbility f ? f.radius + 12f : a instanceof mindustry.entities.abilities.EnergyFieldAbility f ? f.range + 12f : a instanceof mindustry.entities.abilities.ShieldArcAbility f ? f.radius + f.width + 12f : 0f); wings[t.id] = r;
        }
        return r + (u.activelyBuilding() ? t.buildRange : u.mining() ? t.mineRange : 0f);
    }
    /** 이 네모에서 지형 벽이 아닌 블록이 놓인 칸을 적어 둔다. */
    private void survey(Chunk c, int cx, int cy){
        c.lots.clear(); c.wide.clear(); c.reach = 0f; c.brim = 9f; int w = world.width(), h = 1;
        for(int y = cy * chunk; y < Math.min((cy + 1) * chunk, world.height()); y++) for(int x = cx * chunk; x < Math.min((cx + 1) * chunk, w); x++){
            Tile t = world.rawTile(x, y); Block b = t.block(); if(b == Blocks.air || b instanceof StaticWall || b instanceof Cliff || t.build != null && t.build.tile != t) continue;
            c.lots.add(x + y * w); h = h * 31 + x + y * w + b.id * 7919; float arm = span(b); c.reach = Math.max(c.reach, arm); c.brim = Math.max(c.brim, t.build == null ? arm : b.size * 4f + 5f); if(arm > b.size * 6f + 10f) c.wide.add(x + y * w);
        }
        c.mark = h;
    }

    boolean crowned;
    /** 숲에서의 자리. 2: 어둠에 완전히 덮여 보이지 않는다, 1: 사방이 나무라 윗부분만 보인다, 0: 가장자리 */
    static int forest(int x, int y){
        boolean dark = enableDarkness, in = true;
        for(int dx = -1; dx <= 1; dx++) for(int dy = -1; dy <= 1; dy++){ if(world.getDarkness(x + dx, y + dy) < 3.99f) dark = false; Tile o = world.tile(x + dx, y + dy); if(o != null && !(o.block() instanceof StaticTree)) in = false; }
        return dark ? 2 : in ? 1 : 0;
    }

    /** 나무 벽: 2D에서는 옆 벽과 맞닿는 쪽을 잘라 그리지만 입체에서는 한 그루를 온전히 세운다. */
    static void grown(Tile t){
        Block b = t.block(); TextureRegion r = b.variants > 0 ? b.variantRegions[Mathf.randomSeed(t.pos(), 0, Math.max(0, b.variantRegions.length - 1))] : b.region; Draw.rect(r, t.drawx(), t.drawy());
    }

    private Relief crestOf; private float crestX, crestY;
    /** 잇지 않는 벽 한 칸의 모델을 찾는다. 이어서 crest(x, y)로 윗면의 높이를 묻는다 */
    boolean crest(Tile t){
        Batch was = Core.batch; Core.batch = cap; cap.begin(); t.block().drawBase(t); Draw.reset(); Core.batch = was; crestOf = null; if(cap.cmds.isEmpty()) return false; Cmd c = cap.cmds.first(); Reliefs.Entry e = c.rect ? lib.find(c) : null; if(e == null) return false;
        crestOf = e.quadrant >= 0 ? e.large : e.relief; crestX = c.x; crestY = c.y; if(e.quadrant >= 0){ crestX += e.quadrant % 2 == 0 ? 4f : -4f; crestY += e.quadrant < 2 ? -4f : 4f; } return crestOf != null;
    }
    /** 벽 윗면의 높이(높이 배율 3배 기준). 알갱이가 앉을 자리 둘레를 함께 본다 */
    float crest(float x, float y){
        Relief r = crestOf; float a = 0f; for(int i = 0; i < 5; i++) a += r.at((x - crestX + (i < 4 ? Geometry.d4x(i) * 0.8f : 0f)) * 4f + r.w / 2f, r.h / 2f - (y - crestY + (i < 4 ? Geometry.d4y(i) * 0.8f : 0f)) * 4f) / 5f; float k = rel * 0.6f;
        return tall * (r.fine() ? r.top * (1f - k) + a * k : 3.2f - (2f + r.top) * k + a * k);
    }

    void cache(Chunk c, int cx, int cy){
        c.dirty = false; c.data.clear(); c.lod.clear();
        //잠시 이 청크만 그룹에 모은 뒤 옮겨 담는다
        Seq<Group> keepO = opaque.copy(); Seq<FloatSeq> keepD = new Seq<>(); for(Group g : opaque){ keepD.add(new FloatSeq(g.data)); g.data.clear(); } opaque.clear();
        for(int y = cy * chunk; y < Math.min((cy + 1) * chunk, world.height()); y++) for(int x = cx * chunk; x < Math.min((cx + 1) * chunk, world.width()); x++){
            Tile t = world.rawTile(x, y); if(!(t.block() instanceof StaticWall) && !(t.block() instanceof Cliff) || cliffy && Cliffs.natural(t.block())) continue;
            crowned = false; if(t.block() instanceof StaticTree){ int in = forest(x, y); if(in == 2) continue; crowned = in == 1; }
            cap.begin(); if(t.block() instanceof StaticTree) grown(t); else t.block().drawBase(t); Draw.reset(); boolean deep = world.getDarkness(x, y) > 3.4f;
            float ld = lodDist; lodDist = deep ? -1f : 1e9f; resolve(wall, t.block(), null, t.worldx(), t.worldy(), 0f, hs * (t.block() instanceof Cliff ? 0.7f : 1f), -1); lodDist = ld;
        }
        for(Group g : opaque) for(int i = inst - 1; i < g.data.size; i += inst) g.data.items[i] = 3f; //지형 벽 표시(가려진 곳 보기에서 구멍을 낸다)
        crowned = false;
        for(Group g : opaque){ if(g.level > 0) c.lod.get(g.r, FloatSeq::new).addAll(g.data); else{ c.data.get(g.r, FloatSeq::new).addAll(g.data); c.lod.get(g.r, FloatSeq::new).addAll(g.data); } if(g.level > 0) c.data.get(g.r, FloatSeq::new).addAll(g.data); g.data.clear(); }
        opaque.clear(); for(int i = 0; i < keepO.size; i++){ keepO.get(i).data.addAll(keepD.get(i)); opaque.add(keepO.get(i)); }
    }

    // ------------------------------------------------------------ 그리기

    /** 눈에서 수평으로 reach까지 화면에 보이는 바닥을 감싸는 네모 */
    private Rect ground(float reach, Rect out){
        float x0 = cam.eye.x, y0 = cam.eye.y, x1 = x0, y1 = y0;
        for(int i = 0; i < 4; i++){
            float nx = i % 2 == 0 ? -1 : 1, ny = i < 2 ? -1 : 1;
            Mat3D.prj(v1.set(nx, ny, -1f), cam.cam.invProjectionView); Mat3D.prj(v2.set(nx, ny, 0.5f), cam.cam.invProjectionView); v2.sub(v1).nor();
            float t = Math.min(v2.z < -0.0001f ? -v1.z / v2.z : 1e9f, reach / Math.max(Mathf.len(v2.x, v2.y), 0.0001f)), px = v1.x + v2.x * t, py = v1.y + v2.y * t;
            x0 = Math.min(x0, px); y0 = Math.min(y0, py); x1 = Math.max(x1, px); y1 = Math.max(y1, py);
        }
        return out.set(x0, y0, x1 - x0, y1 - y0);
    }

    /** 이번 프레임에 그릴 범위를 정한다. 카메라 둘레는 near가, 그 너머까지 보이면 나머지는 vast가 맡는다. */
    void bounds(){
        float w = world.unitWidth(), h = world.unitHeight(), far = drawDist >= endless ? Mathf.len(w, h) * 1.45f : drawDist * tilesize; fog = Math.max(far, cam.eye.z * 3.2f);
        ground(Math.max(700f, cam.eye.z * 1.6f), spread); cam.seen.set(spread.x - 24f, spread.y - 24f, spread.width + 48f, spread.height + 48f); //효과를 만들 거리. 더 먼 곳의 연기는 점보다 작다
        ground(fog, area); float x0 = Math.max(area.x, -4f), y0 = Math.max(area.y, -4f), x1 = Math.min(area.x + area.width, w - 4f), y1 = Math.min(area.y + area.height, h - 4f); if(x1 <= x0 || y1 <= y0){ x0 = Mathf.clamp(x0, -4f, w - 12f); y0 = Mathf.clamp(y0, -4f, h - 12f); x1 = x0 + 8f; y1 = y0 + 8f; } area.set(x0, y0, x1 - x0, y1 - y0);
        tx0 = Mathf.clamp((int)((x0 + 4f) / 8f), 0, world.width() - 1); ty0 = Mathf.clamp((int)((y0 + 4f) / 8f), 0, world.height() - 1); tx1 = Mathf.clamp((int)((x1 + 4f) / 8f), 0, world.width() - 1); ty1 = Mathf.clamp((int)((y1 + 4f) / 8f), 0, world.height() - 1);
        Plot p = near; ground(Math.max(Math.min(far, close * tilesize), cam.eye.z * 3.2f), spread); float need = Mathf.clamp(Math.max(spread.width, spread.height), 32 * tilesize - 64f, 420 * tilesize - 64f), mx = spread.x + spread.width / 2f, my = spread.y + spread.height / 2f;
        if(!(p.size > 0f && need > p.size * 0.62f && mx - need / 2f >= p.ax && my - need / 2f >= p.ay && mx + need / 2f <= p.ax + p.size && my + need / 2f <= p.ay + p.size)){ //이미 그린 네모 안이면 그대로 쓴다
            p.size = Mathf.ceil((need + 64f) / 64f) * 64f; p.ax = Mathf.floor((mx - p.size / 2f) / 8f) * 8f - 4f; p.ay = Mathf.floor((my - p.size / 2f) / 8f) * 8f - 4f; p.dirty = true;
        }
        split = x0 < p.ax || y0 < p.ay || x1 > p.ax + p.size || y1 > p.ay + p.size;
        twins.use(split); if(split && vast == null){ vast = new Plot(fineness, fineness / 2, fineness / 2); vast.size = Math.max(w, h); vast.ax = vast.ay = -4f; }
    }
    /** 위에서 내려다보는 카메라를 이 네모에 맞춘다. */
    private void look(Rect r){ flat.position.set(r.x + r.width / 2f, r.y + r.height / 2f); flat.resize(r.width, r.height); flat.update(); }
    private void look(Plot p){ flat.position.set(p.ax + p.size / 2f, p.ay + p.size / 2f); flat.resize(p.size, p.size); flat.update(); Draw.proj(flat); }

    /** 바닥은 바뀌었을 때만 다시 그린다. 게임이 움직이는 무늬를 입히는 바닥(진흙, 우주 등)이 보일 때만 이따금 새로 그린다. */
    private void pave(Plot p, int every){
        p.age++; if(!p.dirty && p.age < (land.stirs(p.ax, p.ay, p.size) ? every : 600)) return; p.dirty = false; p.age = 0; look(p);
        p.floor.begin(Color.black); renderer.blocks.floor.drawFloor(); Draw.flush(); p.floor.end(); if(keen > 0){ p.floor.getTexture().bind(0); Gl.generateMipmap(Gl.texture2d); } lap("바닥 그림"); pools.capture(ground, p.basin, p.size); lap("물가 번짐");
    }
    private static java.lang.reflect.Field lamps, bulbs; static{ try{ lamps = LightRenderer.class.getDeclaredField("lights"); bulbs = LightRenderer.class.getDeclaredField("circleIndex"); lamps.setAccessible(true); bulbs.setAccessible(true); }catch(ReflectiveOperationException e){ lamps = null; } }
    /** 덮개(어둠, 조명, 안개). keep: 조명을 한 번 더 그려야 하므로 게임이 비우지 않게 한다 */
    @SuppressWarnings("unchecked") private void cover(Plot p, boolean keep){
        look(p); p.veil.begin(Color.clear); Draw.reset(); Blending.normal.apply();
        if(enableDarkness) renderer.blocks.drawDarkness();
        if(state.rules.lighting && renderer.drawLight) try{
            Seq<Runnable> all = keep && lamps != null ? ((Seq<Runnable>)lamps.get(renderer.lights)).copy() : null; int n = all == null ? 0 : bulbs.getInt(renderer.lights);
            renderer.lights.draw(); Draw.flush(); Draw.sort(false); if(all != null){ ((Seq<Runnable>)lamps.get(renderer.lights)).addAll(all); bulbs.setInt(renderer.lights, n); } //조명은 끝나면서 정렬을 켜 놓는다
        }catch(IllegalAccessException e){ throw new RuntimeException(e); }
        if(state.rules.fog) renderer.fog.drawFog();
        Draw.reset(); Draw.flush(); p.veil.end();
    }

    public void render(){
        long t0 = Time.nanos(); share = pace.share();
        float ohs = hs, owh = wallH; hs = Core.settings.getInt("r3d-height", 100) / 100f * tall; float orl = rel; rel = Core.settings.getInt("r3d-relief", 55) / 100f; wallH = Core.settings.getInt("r3d-wall", 100) / 100f;
        boolean ocl = cliffy; cliffy = false; cliffs.sc = this; cliffs.join(false, rel); fineLand = Core.settings.getBool("r3d-ground", true); land.prepare(); //连体悬崖关停：墙一律原版贴图方块
        if(ohs != hs || owh != wallH || ocl != cliffy || orl != rel){ for(Chunk c : chunks){ c.dirty = true; c.kept = null; } supports.clear(); tops.clear(); rims.clear(); pipeLow.clear(); paneZ.clear(); }
        flyZ = Core.settings.getInt("r3d-fly", 26); lodDist = Core.settings.getInt("r3d-lod", 45) * 8f; drawDist = Core.settings.getInt("r3d-dist", 90); cam.range = drawDist >= endless ? Mathf.len(world.unitWidth(), world.unitHeight()) * 1.45f : drawDist * tilesize; dot = 2f * 0.41421f / lines(); pixel = 0.7f * 2f * 0.41421f / Core.graphics.getHeight() * 360f / lodDist; //모델은 그리는 해상도를 낮춰도 화면 크기로 고른다. 작은 부속까지 사라지면 낮춘 것보다 더 거칠어 보인다
        if(chunks.length == 0) reset();
        cam.ceiling = 9f * hs * Math.max(wallH, 1f); cam.place(); bounds(); see.update();
        right.set(cam.dir).crs(cam.cam.up).nor(); up.set(right).crs(cam.dir).nor();
        Batch van = real = Core.batch; Camera prev = Core.camera;
        //바닥과 덮개(어둠, 안개, 조명)를 위에서 본 텍스처로
lap("시작");         Core.camera = flat; Draw.flush(); Draw.sort(false); pave(near, 8); if(split) pave(vast, 45); lap("물가 번짐"); if(fineLand) land.tend(cam, dot, ground, flat); lap("바닥 굽기");
        //수집(바닐라 그리기 코드가 카메라 범위로 거르지 않도록 넓은 카메라 상태에서)
        look(area); Draw.proj(flat); Core.batch = cap; long t1 = Time.nanos(); boolean lively = renderer.animateShields; renderer.animateShields = false; //셰이더용 불투명 보호막 대신 선과 옅은 면으로
        try{ gather(); }finally{ Core.batch = van; renderer.animateShields = lively; }
        msGather = (Time.nanos() - t1) / 1e6f; lap("수집");
        if(split) cover(vast, true); cover(near, false); Core.camera = prev; lap("덮개");
        boolean sh = Core.settings.getBool("r3d-shadow", true); //wide: 높이 올라가 넓게 볼 때는 그만큼 넓은 곳까지 그림자를 드리운다. 그림자 지도의 한 점은 화면의 한 점보다 작게 지킨다
        float wide = Math.max(dot * cam.eye.z * 1400f / 520f, 1f), r = Mathf.clamp(near.size * 0.42f, 60f, 520f * wide); v1.set(cam.focus.x, cam.focus.y, 0f); if(cam.fly || cam.pitch < 30f) v1.set(cam.eye.x + cam.dir.x * r * 0.8f, cam.eye.y + cam.dir.y * r * 0.8f, 0f);
        float snap = r * 2f / fineness * 8f; v1.x = Mathf.round(v1.x / snap) * snap; v1.y = Mathf.round(v1.y / snap) * snap;
        v2.set(toSun).scl(900f * wide).add(v1); sun.setToOrtho(-r, r, -r, r, 100f * wide, 1700f * wide).mul(tmpM.setToLookAt(v2, v1, v3.set(0, 1, 0))); upload(56f / r);
        Gl.disable(Gl.scissorTest); Gl.disable(Gl.cullFace);
lap("올리기");         shadow.begin(); depthOn();
        if(sh){ depth.bind(); depth.setUniformMatrix4("u_proj", sun.val); depth.setUniformi("u_tex", 0); depth.setUniformf("u_mode", 0f); least = (skip & 2) != 0 ? 0 : 1; casting = true; draw(depth, opaque, 0); see.shade(depth); casting = false; least = 0; if(!cliffs.isEmpty()){ cliffs.depth.bind(); cliffs.depth.setUniformMatrix4("u_proj", sun.val); cliffs.depth.setUniformMatrix4("u_sun", sun.val); cliffs.depth.setUniformf("u_high", hs * wallH / tall); cliffs.draw(cliffs.depth, sun, 96f / r); } }
 lap("그림자");
        int W = Core.graphics.getWidth(), H = Core.graphics.getHeight(), w = Math.max(Math.round(W * share), 2), h = Math.max(Math.round(H * share), 2), aa = Core.settings.getInt("r3d-smooth", 2), ss = aa == 3 ? 2 : 1; if(w * ss > 5200) ss = 1;
        boolean fresh = false; if(scene.getWidth() != w * ss || scene.getHeight() != h * ss){ scene.resize(w * ss, h * ss); scene.getTexture().setFilter(Texture.TextureFilter.linear); fresh = true; }
        boolean hazy = Core.settings.getBool("r3d-glow", true) && hazy(w, h); back2.attach(w * ss, h * ss, fresh); ms = aa == 2 && canvas.resize(w, h, 4); land.sharp = ms ? 0.65f : 1f;
        scene.begin(back); if(ms) canvas.begin(back); else back2.bindDepth(); depthOn();
        shadow.bind(2); near.veil.getTexture().bind(3); near.floor.getTexture().bind(5); (split ? vast : near).veil.getTexture().bind(13); (split ? vast : near).floor.getTexture().bind(14); Gl.activeTexture(Gl.texture0);
        statTris = 0;
        lap("화면 준비");
        //메시
        mesh.bind(); common(mesh); mesh.setUniformi("u_tex", 0); mesh.setUniformf("u_toSun", toSun.x, toSun.y, toSun.z);
        see.cover(true); mesh.setUniformf("u_mode", 0f); draw(mesh, opaque, 1); fineOn(0f); draw(fine, opaque, 2); lap("건물·유닛");
        if(!cliffs.isEmpty()){ Shader c = cliffs.shader; c.bind(); common(c); c.setUniformi("u_ground", 5); c.setUniformf("u_toSun", toSun.x, toSun.y, toSun.z); c.setUniformf("u_high", hs * wallH / tall); statTris += cliffs.draw(c, null, 0f); } see.cover(false); lap("절벽");
        //바닥: 건물과 절벽을 먼저 그려, 가려진 바닥은 계산하지 않는다
        boolean up = land.raise(cam, fineLand); float ux = land.lift.x, uy = land.lift.y, uh = Ground.half; //k = -1: 구운 높이대로 솟은 카메라 둘레의 땅
        for(int k = up ? -1 : 0; k < (split ? 2 : 1); k++){ use(k <= 0 ? near : vast); groundS.bind(); common(groundS); groundS.setUniformi("u_tex", 0); land.lay(groundS, 11, fineLand); groundS.setUniformf("u_lift", land.aim.x, land.aim.y, Ground.wide, k < 0 ? land.raised : 0f); groundS.setUniformi("u_ground", 5); groundS.setUniformf("u_toSun", toSun.x, toSun.y, toSun.z); groundS.setUniformf("u_time", (Time.time / 60f) % 4096f); groundS.setUniformf("u_pools", pools.any ? 1f : 0f); if(pools.any){ pools.tone.bind(4); Gl.activeTexture(Gl.texture0); groundS.setUniformi("u_tone", 4); groundS.setUniformf("u_world", 1f / (world.width() * 8f), 1f / (world.height() * 8f)); }
            groundS.setUniformf("u_land", -4f, -4f, world.unitWidth() - 4f, world.unitHeight() - 4f); plot.floor.getTexture().bind(0);
            if(k < 0){ groundS.setUniformf("u_hole", 1f, 1f, 0f, 0f); groundS.setUniformf("u_low", 0f); statTris += land.raised(cam, groundS, pixel); continue; }
            if(k == 0){ if(up) groundS.setUniformf("u_hole", ux - uh + 1f, uy - uh + 1f, ux + uh - 1f, uy + uh - 1f); else groundS.setUniformf("u_hole", 1f, 1f, 0f, 0f); groundS.setUniformf("u_low", 0f); groundS.setUniformf("u_rect", near.ax, near.ay, near.size, near.size); }
            else{ groundS.setUniformf("u_hole", near.ax + 1f, near.ay + 1f, near.ax + near.size - 1f, near.ay + near.size - 1f); groundS.setUniformf("u_low", 0.05f); groundS.setUniformf("u_rect", -fog, -fog, world.unitWidth() + fog * 2f, world.unitHeight() + fog * 2f); }
            ground.render(groundS, Gl.triangles, 0, 6);
        } lap("땅");
        if(!pools.isEmpty()) for(int k = 0; k < (split ? 2 : 1); k++){ if(pools.none(k)) continue; use(k == 0 ? near : vast); poolOn(pools.bed); land.lay(pools.bed, 11, fineLand); plot.floor.getTexture().bind(0); plot.basin.pool.getTexture().bind(8); Gl.activeTexture(Gl.texture0); pools.bed.setUniformi("u_pool", 8); statTris += pools.draw(pools.bed, true, k); } use(near); lap("유체 바닥");
        if(land.lawn()){ Shader g = land.shader; g.bind(); common(g); land.bind(g, 11, true); float reach = Core.settings.getInt("r3d-grass", 30) * 8f; boolean own = fineLand && land.ready.contains(cam.eye.x - reach, cam.eye.y - reach) && land.ready.contains(cam.eye.x + reach, cam.eye.y + reach); (own ? land.tint : near.floor).getTexture().bind(0); g.setUniformi("u_tex", 0); if(own) g.setUniformf("u_cover", 0f, 0f, 1f / land.span, 0f); else g.setUniformf("u_cover", near.ax, near.ay, 1f / near.size, 0f); g.setUniformf("u_time", (Time.time / 60f) % 4096f); g.setUniformf("u_reach", Core.settings.getInt("r3d-grass", 30) * 8f); g.setUniformf("u_sunk", land.aim.x, land.aim.y, Ground.wide, land.raised); statTris += land.draw(); } lap("풀");
        if(hazy){ back2.shrink(glow, hazeNew); if(ms) canvas.bind(); else scene.bind(); Meter.copied(); }
        Gl.enable(Gl.blend); Gl.depthMask(false); Blending.normal.apply();
        mesh.bind(); mesh.setUniformf("u_mode", 1f); draw(mesh, drapes, 1); fineOn(1f); draw(fine, drapes, 2); lap("덧그림");
        if(sinking){ flushSheets(false, 3); Gl.enable(Gl.depthTest); Gl.depthMask(false); sinking = false; }
        if(!pools.isEmpty()){ behind(); Gl.depthMask(true); Blending.normal.apply(); for(int k = split ? 1 : 0; k >= 0; k--){ if(pools.none(k)) continue; use(k == 0 ? near : vast); for(Shader q : new Shader[]{pools.plain, pools.surface}){ waterOn(q, 0f); statTris += pools.draw(q, false, k); } } use(near); Gl.depthMask(false); back2.fresh = false; }
lap("수면");         if(!fluids.isEmpty()){ Gl.depthMask(true); Blending.normal.apply(); fluidOn(0f); fluids.draw(); Gl.depthMask(false); back2.fresh = false; }
        Gl.depthMask(true); Blending.normal.apply(); mesh.bind(); mesh.setUniformf("u_mode", 2f); draw(mesh, clear, 1); fineOn(2f); draw(fine, clear, 2); Gl.depthMask(false); if(!clear.isEmpty()) back2.fresh = false;
        see.draw(w * ss, h * ss);
lap("유체·반투명");         //평면 그림
        if(sprites.on){ sprites.draw(w * ss, h * ss); lap("스프라이트 보기"); }
        if(sprites.on || puffs.isEmpty() && waves.isEmpty() && shields.isEmpty() && beams.isEmpty() && rays.isEmpty() && bolts.isEmpty() && cones.isEmpty() && spans.isEmpty()) flushSheets(false, 0); else{ flushSheets(false, 1); lap("평면 그림"); if(puffs.isEmpty()){ back2.depth(); if(ms) canvas.bind(); else scene.bind(); back2.bind(6, 7); } puffs.paint(w * ss, h * ss); waves.draw(w * ss, h * ss, false); spans.draw(w * ss, h * ss, false); beams.draw(w * ss, h * ss, false); bolts.draw(w * ss, h * ss, false); rays.draw(w * ss, h * ss, false); cones.draw(w * ss, h * ss, false); shields.draw(w * ss, h * ss, false); lap("연기·불꽃"); flushSheets(false, 2); } if(sprites.on) statSheets += sprites.count; lap("평면 그림");
        if(!panes.isEmpty()){ behind(); Blending.normal.apply(); Gl.enable(Gl.blend); Gl.enable(Gl.depthTest); Gl.depthMask(false); glassS.bind(); common(glassS); looking(glassS); glassS.setUniformf("u_glow", 0f); glassS.setUniformf("u_time", (Time.time / 60f) % 4096f); glassS.setUniformi("u_tex", 0); glassS.setUniformi("u_ground", 5); glassS.setUniformf("u_toSun", toSun.x, toSun.y, toSun.z); glassS.setUniformf("u_mode", 0f); draw(glassS, panes, 0); }
        if(!panes.isEmpty() && sheets.contains(q -> q.over)) flushSheets(false, 4);
lap("유리");         Gl.depthMask(true); Gl.disable(Gl.depthTest); Gl.enable(Gl.blend); Blending.normal.apply();
        if(ms) canvas.resolve(scene); scene.end(); Meter.copied();
        boolean glowing = hazy && glow(w, h); Gl.activeTexture(Gl.texture0); lap("번짐");
        Draw.proj(0, 0, W, H); Draw.reset(); Draw.blend(Blending.disabled);
        if(aa == 1){ Gl.disable(Gl.blend); smooth.bind(); scene.getTexture().bind(0); smooth.setUniformi("u_tex", 0); smooth.setUniformf("u_px", 1f / w, 1f / h); ground.render(smooth, Gl.triangles, 0, 6); }else{ Draw.rect(Draw.wrap(scene.getTexture()), W / 2f, H / 2f, W, -H); Draw.flush(); }
        if(glowing){ Draw.blend(add); Draw.rect(Draw.wrap(glow2.getTexture()), W / 2f, H / 2f, W, -H); Draw.flush(); }
        Draw.blend(); Draw.proj(prev);
lap("합치기");         msTotal = (Time.nanos() - t0) / 1e6f;
    }

    /** 단계별 시간 재기(-Dr3d.prof=true 일 때만) */
    static final boolean prof = Boolean.getBoolean("r3d.prof"); static long lapT, lapC; public static final arc.struct.OrderedMap<String, Float> laps = new arc.struct.OrderedMap<>(), lapsCpu = new arc.struct.OrderedMap<>(); public interface Clock{ long now(); } public static Clock clock; //clock: 점검용 CPU 시계
    static int skip = 0;
    /** 처음 몇 프레임과 속도를 재는 동안 단계마다 그래픽 오류를 살펴 적어 둔다. 기기마다 다른 문제를 찾는 데 쓴다. */
    static final arc.struct.ObjectIntMap<String> faults = new arc.struct.ObjectIntMap<>(); private static int watched;
    private static void fault(String n){ if(watched > 90 && !Meter.on) return; if(n.equals("합치기")) watched++; int e = Gl.getError(); if(e != 0){ String k = n + " " + Integer.toHexString(e); if(faults.increment(k, 0, 1) == 0) Log.err("Relief 3D 그래픽 오류: @", k); } }
    static void lap(String n){ fault(n); if(Meter.on) Meter.lap(n); if(!prof) return; int err = Gl.getError(); if(err != 0) Log.err("Relief 3D GL @ (@)", err, n); Gl.finish(); long t = Time.nanos(); laps.put(n, (t - lapT) / 1e6f); if(clock != null){ long c = clock.now(); lapsCpu.put(n, (c - lapC) / 1e6f); lapC = c; } lapT = t; }

    static final Blending add = new Blending(Gl.one, Gl.one, Gl.one, Gl.one);

    /** 지금까지의 화면을 복사해 둔다. */
    void behind(){ Meter.cut(); back2.copy(); if(ms) canvas.bind(); else scene.bind(); back2.bind(6, 7); Meter.copied(); }
    void looking(Shader s){ s.setUniformi("u_back", 6); s.setUniformi("u_zbuf", 7); s.setUniformMatrix4("u_inv", cam.cam.invProjectionView.val); }

    void poolOn(Shader s){
        s.bind(); common(s); plot.basin.shore.getTexture().bind(9); pools.tone.bind(4); Gl.activeTexture(Gl.texture0); s.setUniformi("u_tex", 0); s.setUniformi("u_shore", 9); s.setUniformi("u_tone", 4); s.setUniformi("u_ground", 5);
        s.setUniformf("u_cover", plot.ax, plot.ay, 1f / plot.size, 0f); s.setUniformf("u_world", 1f / (world.width() * 8f), 1f / (world.height() * 8f)); s.setUniformf("u_time", (Time.time / 60f) % 4096f); s.setUniformf("u_toSun", toSun.x, toSun.y, toSun.z);
    }

    Texture noise; //게임의 유체 무늬가 쓰는 잡음 그림
    void waterOn(Shader s, float glow){
        poolOn(s); looking(s); s.setUniformf("u_glow", glow); s.setUniformf("u_ticks", Time.time); plot.basin.pool.getTexture().bind(8); if(noise == null) noise = Core.assets.get("sprites/noise.png", Texture.class); noise.bind(10); Gl.activeTexture(Gl.texture0); s.setUniformi("u_pool", 8); s.setUniformi("u_noise", 10); int n = Math.min(rings.size / 4, 12); System.arraycopy(rings.items, 0, ringV, 0, n * 4); s.setUniformf("u_rips", n); if(n > 0) s.setUniform4fv("u_rip[0]", ringV, 0, 48);
    }

    void fineOn(float mode){
        fine.bind(); common(fine); fine.setUniformi("u_tex", 0); fine.setUniformi("u_nrm", 1); fine.setUniformi("u_ground", 5); fine.setUniformf("u_toSun", toSun.x, toSun.y, toSun.z); fine.setUniformf("u_mode", mode);
    }

    void fluidOn(float glow){
        Shader s = fluids.shader; s.bind(); common(s); s.setUniformi("u_tex", 0); s.setUniformi("u_ground", 5); s.setUniformf("u_toSun", toSun.x, toSun.y, toSun.z); s.setUniformf("u_time", (Time.time / 60f) % 4096f); s.setUniformf("u_glow", glow);
    }

    /** 빛나는 부분만 작은 화면에 따로 그려 번지게 한 뒤 원래 화면에 더한다. */
    boolean hazeNew;
    /** 이번 장면에 번지게 할 것이 있는지. 있으면 번짐 화면의 크기를 맞춘다. */
    boolean hazy(int w, int h){
        boolean any = false; for(Group g : drapes) if(g.glow > 0f && !g.data.isEmpty()) any = true; for(Sheet s : sheets) if(s.glow > 0f) any = true; if(!fluids.isEmpty() || !panes.isEmpty() || pools.glowing || puffs.glowing() || !waves.isEmpty() || !shields.isEmpty() || !beams.isEmpty() || !rays.isEmpty() || !bolts.isEmpty() || !cones.isEmpty() || !spans.isEmpty()) any = true;
        if(!any) return false;
        int gw = Math.max(w / 2, 2), gh = Math.max(h / 2, 2);
        if(glow.getWidth() != gw || glow.getHeight() != gh){ glow.resize(gw, gh); glow2.resize(gw / 2, gh / 2); glow3.resize(gw / 2, gh / 2); for(FrameBuffer f : new FrameBuffer[]{glow, glow2, glow3}) f.getTexture().setFilter(Texture.TextureFilter.linear); hazeNew = true; }else hazeNew = false;
        return true;
    }

    boolean glow(int w, int h){
        glow.begin(Color.clear); Gl.enable(Gl.depthTest); Gl.depthFunc(Gl.lequal); Gl.enable(Gl.polygonOffsetFill); Gl.polygonOffset(-1f, -2f); //줄인 깊이는 반 점까지 어긋나므로 면의 기울기만큼 봐준다
        if((skip & 4) != 0){ depthOn(); Gl.disable(Gl.polygonOffsetFill);
        Gl.colorMask(false, false, false, false); depth.bind(); depth.setUniformMatrix4("u_proj", cam.cam.combined.val); depth.setUniformi("u_tex", 0); depth.setUniformf("u_mode", 0f); draw(depth, opaque, 0); if(!cliffs.isEmpty()){ cliffs.depth.bind(); cliffs.depth.setUniformMatrix4("u_proj", cam.cam.combined.val); cliffs.depth.setUniformMatrix4("u_sun", sun.val); cliffs.depth.setUniformf("u_high", hs * wallH / tall); cliffs.draw(cliffs.depth, null, 0f); } Gl.colorMask(true, true, true, true); }
        Gl.enable(Gl.blend); Gl.depthMask(false);
        glowS.bind(); common(glowS); glowS.setUniformi("u_tex", 0); glowS.setUniformi("u_nrm", 1); glowS.setUniformf("u_mode", 1f); draw(glowS, drapes, 3);
        if(pools.glowing){ for(int k = split ? 1 : 0; k >= 0; k--){ if(pools.none(k)) continue; use(k == 0 ? near : vast); for(Shader q : new Shader[]{pools.plain, pools.surface}){ waterOn(q, 1f); Blending.additive.apply(); pools.draw(q, false, k); } } use(near); }
        if(!fluids.isEmpty()){ fluidOn(1f); Blending.additive.apply(); fluids.draw(); }
        if(!panes.isEmpty()){ //유리에 맺힌 빛의 번짐
            Blending.additive.apply(); glassS.bind(); common(glassS); looking(glassS); glassS.setUniformi("u_tex", 0); glassS.setUniformi("u_ground", 5); glassS.setUniformf("u_toSun", toSun.x, toSun.y, toSun.z); glassS.setUniformf("u_mode", 0f); glassS.setUniformf("u_glow", 1f); draw(glassS, panes, 0);
        }
        flushSheets(true, 0); puffs.draw(w / 2, h / 2, true); waves.draw(w / 2, h / 2, true); spans.draw(w / 2, h / 2, true); beams.draw(w / 2, h / 2, true); bolts.draw(w / 2, h / 2, true); rays.draw(w / 2, h / 2, true); cones.draw(w / 2, h / 2, true); shields.draw(w / 2, h / 2, true); Gl.enable(Gl.depthTest);
        Gl.disable(Gl.polygonOffsetFill); Gl.depthMask(true); Gl.disable(Gl.depthTest); Gl.disable(Gl.blend); glow.end();
        Gl.activeTexture(Gl.texture0);
        for(int i = 0; i < 6; i++){
            FrameBuffer to = i % 2 == 0 ? glow3 : glow2; Texture from = i == 0 ? glow.getTexture() : i % 2 == 0 ? glow2.getTexture() : glow3.getTexture(); float r = 1f + i / 2 * 1.4f;
            to.begin(Color.black); blur.bind(); from.bind(0); blur.setUniformi("u_tex", 0); blur.setUniformf("u_gain", i == 5 ? 0.45f : 1f); blur.setUniformf("u_step", i % 2 == 0 ? r / to.getWidth() : 0f, i % 2 == 0 ? 0f : r / to.getHeight()); ground.render(blur, Gl.triangles, 0, 6); to.end();
        }
        Gl.enable(Gl.blend); Blending.normal.apply();
        return true;
    }

    /** 땅과 유체를 그릴 때 읽을 판을 바꾼다. */
    void use(Plot p){ if(plot == p) return; plot = p; p.veil.getTexture().bind(3); p.floor.getTexture().bind(5); Gl.activeTexture(Gl.texture0); }

    void common(Shader s){
        s.setUniformMatrix4("u_proj", cam.cam.combined.val); s.setUniformMatrix4("u_sun", sun.val); s.setUniformi("u_shadow", 2); s.setUniformi("u_veil", 3);
        s.setUniformf("u_area", plot.ax, plot.ay, 1f / plot.size, Core.settings.getBool("r3d-shadow", true) ? 1f : 0f); s.setUniformi("u_veil2", 13); s.setUniformi("u_ground2", 14); if(split && plot == near) s.setUniformf("u_wide", vast.ax, vast.ay, 1f / vast.size); else s.setUniformf("u_wide", 0f, 0f, 0f); s.setUniformf("u_eye", cam.eye.x, cam.eye.y, cam.eye.z); s.setUniformf("u_fog", back.r, back.g, back.b, fog); see.uniforms(s);
    }

    static void depthOn(){
        Gl.enable(Gl.depthTest); Gl.depthMask(true); Gl.depthFunc(Gl.lequal); Gl.disable(Gl.blend); Gl.clearDepthf(1f); Gl.clear(Gl.depthBufferBit);
    }

    boolean casting; //지금 그림자 지도에 그리는 중인지
    /** 모든 인스턴스를 버퍼 하나에 모아 한 번에 올린다. pad: 그림자 지도 바깥으로 이만큼 벗어난 것까지는 그림자를 그린다 */
    void upload(float pad){
        int n = 0; for(Group g : opaque) n += g.data.size; for(Group g : drapes) n += g.data.size; for(Group g : clear) n += g.data.size; for(Group g : panes) n += g.data.size; for(Seq<Group> l : see.lists) for(Group g : l) n += g.data.size;
        if(stream.capacity() < n) stream = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(n));
        Gpu.clear(stream); int o = 0;
        for(Seq<Group> l : new Seq[]{opaque, drapes, clear, panes}) for(Group g : l){ g.offset = o; if(l == opaque) lit(g, 1f + pad); else stream.put(g.data.items, 0, g.data.size); o += g.data.size; g.r.upload(); }
        for(Seq<Group> l : see.lists) for(Group g : l){ g.offset = o; g.lit = g.data.size / inst; stream.put(g.data.items, 0, g.data.size); o += g.data.size; g.r.upload(); }
        Gpu.flip(stream); statInst = n / inst; fluids.upload(); puffs.upload(); waves.upload(); beams.upload(); rays.upload(); bolts.upload(); cones.upload(); spans.upload();
        if(n == 0) return; Gl.bindBuffer(Gl.arrayBuffer, streamId); Gl.bufferData(Gl.arrayBuffer, n * 4, stream, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0); //그릴 것이 없을 때 빈 자료를 올리면 안드로이드가 오류를 낸다
    }
    private final IntSeq rest = new IntSeq();
    /** 한 묶음을 올릴 자리에 옮긴다. 그림자 지도에 드는 것을 앞에 모으되, 가까운 것부터라는 차례는 지킨다. */
    private void lit(Group g, float edge){
        float[] a = g.data.items, m = sun.val; int n = g.data.size, run = 0; boolean was = true; rest.clear(); g.lit = 0;
        for(int i = 0; i <= n; i += inst){
            boolean in = i < n && Math.abs(m[Mat3D.M00] * a[i] + m[Mat3D.M01] * a[i + 1] + m[Mat3D.M02] * a[i + 2] + m[Mat3D.M03]) < edge && Math.abs(m[Mat3D.M10] * a[i] + m[Mat3D.M11] * a[i + 1] + m[Mat3D.M12] * a[i + 2] + m[Mat3D.M13]) < edge;
            if(in == was && i < n) continue; if(i > run){ if(was){ stream.put(a, run, i - run); g.lit += (i - run) / inst; }else rest.add(run, i - run); } run = i; was = in;
        }
        for(int i = 0; i < rest.size; i += 2) stream.put(a, rest.items[i], rest.items[i + 1]);
    }

    /** which: 0 전부, 1 기본 메시, 2 정밀 메시, 3 빛나는 것 */
    void draw(Shader s, Seq<Group> groups, int which){
        Core.gl30.glBindVertexArray(vao);
        int[] loc = {s.getAttributeLocation("a_spot"), s.getAttributeLocation("a_pic"), s.getAttributeLocation("a_dir"), s.getAttributeLocation("i_a"), s.getAttributeLocation("i_m"), s.getAttributeLocation("i_s"), s.getAttributeLocation("i_col"), s.getAttributeLocation("i_mix")};
        for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        for(int i = 0; i < loc.length; i++) if(loc[i] >= 0){ Gl.enableVertexAttribArray(loc[i]); Core.gl30.glVertexAttribDivisor(loc[i], i >= 3 ? 1 : 0); }
        Texture last = null, lastN = null; int face = 0;
        for(Group g : groups){
            if((casting ? g.lit == 0 : g.data.isEmpty()) || g.tex == null || which == 1 && g.r.fine() || which == 2 && !g.r.fine() || which == 3 && g.glow <= 0f) continue;
            boolean hi = g.r.fine(), dp = s == depth && hi;
            if(hi && which >= 2 && g.r.normal.texture != lastN){ lastN = g.r.normal.texture; lastN.bind(1); Gl.activeTexture(Gl.texture0); }
            TextureRegion main = dp ? g.r.normal : g.tex;
            int lv = g.r.steps && g.level < least ? least : g.level; boolean lod = lv == 4, slim = lv > 0 && !lod; int buf = lod ? g.r.lodBuffer : slim ? g.r.slim : g.r.buffer, cnt = lod ? g.r.lodCount : slim ? g.r.len[lv - 1] : g.r.count, ni = casting ? g.lit : g.data.size / inst;
            if(main.texture != last){ last = main.texture; last.bind(0); }
            if(g.drape){ if(which == 3) Blending.additive.apply(); else g.blend.apply(); s.setUniformf("u_emis", g.glow); }else if(which == 2) s.setUniformf("u_emis", 0f);
            if(g.drape && which >= 2){ if(g.clip != null) s.setUniformf("u_clip", g.clip[0], g.clip[1], g.clip[2], g.clip[3]); else s.setUniformf("u_clip", -9f, -9f, 9f, 9f); s.setUniformf("u_coat", g.coat ? 1f : 0f); }
            if(hi) s.setUniformf("u_uvn", g.r.normal.u, g.r.normal.v, g.r.normal.u2, g.r.normal.v2);
            s.setUniformf("u_size", g.r.w, g.r.h); s.setUniformf("u_asm", g.r.asm ? (g.team != null ? 2f : 1f) + (lv > 0 ? 2f : 0f) : 0f); if(g.r.asm) s.setUniformf("u_sw", 6f / (g.r.w * g.r.dense), 6f / (g.r.h * g.r.dense), g.r.w * g.r.dense / 6); if(which == 2 && g.team != null) s.setUniformf("u_team", g.team.r, g.team.g, g.team.b); s.setUniformf("u_loop", g.r.loop ? 1f : 0f); if(which == 2) s.setUniformf("u_rock", g.r.rock); s.setUniformf("u_uv", main.u, main.v, main.u2, main.v2); s.setUniformf("u_cut", lod || !g.r.baked || g.r.plainModel ? hi ? 0.06f : 0.35f : 0f); //方块体贴原版贴图：透明像素必须裁掉（outline/单位轮廓才有镂空）
            int gf = (skip & 1) != 0 ? 0 : g.face; if(gf != face){ if(gf == 0) Gl.disable(Gl.cullFace); else{ Gl.enable(Gl.cullFace); Gl.frontFace(gf == 1 ? Gl.ccw : Gl.cw); } face = gf; }
            Gl.bindBuffer(Gl.elementArrayBuffer, lod ? g.r.lodIndex : slim ? g.r.slimIndex : g.r.index); Gl.bindBuffer(Gl.arrayBuffer, buf);
            for(int k = 0; k < 3; k++) if(loc[k] >= 0) Gl.vertexAttribPointer(loc[k], k == 0 ? 4 : k == 1 ? 2 : 3, k == 2 ? Gl.byteV : Gl.shortV, false, Pack.stride, k == 0 ? 0 : 4 + k * 4);
            Gl.bindBuffer(Gl.arrayBuffer, streamId); int is = inst * 4, o = g.offset * 4;
            ptr(loc[3], 4, is, o); ptr(loc[4], 4, is, o + 16);
            ptr(loc[5], 2, is, o + 32);
            if(loc[6] >= 0) Gl.vertexAttribPointer(loc[6], 4, Gl.unsignedByte, true, is, o + 40);
            if(loc[7] >= 0) Gl.vertexAttribPointer(loc[7], 4, Gl.unsignedByte, true, is, o + 44);
            int bl = s.getAttributeLocation("i_base"); if(bl >= 0){ Gl.enableVertexAttribArray(bl); Core.gl30.glVertexAttribDivisor(bl, 1); Gl.vertexAttribPointer(bl, 1, Gl.floatV, false, is, o + 48); }
            int vl = s.getAttributeLocation("i_veil"); if(vl >= 0){ Gl.enableVertexAttribArray(vl); Core.gl30.glVertexAttribDivisor(vl, 1); Gl.vertexAttribPointer(vl, 1, Gl.floatV, false, is, o + 52); }
            Core.gl30.glDrawElementsInstanced(Gl.triangles, cnt, Gl.unsignedShort, slim ? g.r.from[lv - 1] : 0, ni); statTris += cnt / 3 * ni;
        }
        if(face != 0){ Gl.disable(Gl.cullFace); Gl.frontFace(Gl.ccw); }
        Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0);
    }

    static void ptr(int loc, int n, int stride, int off){ if(loc >= 0) Gl.vertexAttribPointer(loc, n, Gl.floatV, false, stride, off); }

    boolean sinking; //물속에 그릴 평면 그림이 있는지
    /** part: 3 물속에 있는 것만, 0 그 밖의 전부, 1 연기 밑에 깔리는 것(바닥 무늬, 건물과 유닛의 평면 그림), 2 연기 위에 그리는 것(총알, 충격파, 글자) */
    void flushSheets(boolean onlyGlow, int part){
        sheets.sort((a, b) -> a.depth != b.depth ? (a.depth ? -1 : 1) : a.layer != b.layer ? Float.compare(a.layer, b.layer) : Integer.compare(a.order, b.order));
        statSheets = sheets.size; if(sheets.isEmpty()) return;
        sheetS.bind(); common(sheetS); sheetS.setUniformi("u_tex", 0);
        Texture tex = null; Blending bl = null; boolean depth = true, dark = false; int n = 0; int[] order = {0, 7, 14, 14, 21, 0};
        for(Sheet s : sheets){
            if(s.deep != (part == 3) || s.over != (part == 4) || onlyGlow && s.glow <= 0f || part != 0 && part < 3 && part == 1 != (s.depth && s.layer < Layer.bullet - 0.5f)) continue;
            boolean d = s.depth && (airVeil > 0f || s.layer < Layer.darkness); //게임이 어둠, 조명, 안개를 덮기 전에 그리는 것
            if(s.tex != tex || (onlyGlow ? Blending.additive : s.blend) != bl || s.depth != depth || d != dark || n >= 4095 * 42){
                sheetsOut(tex, bl, depth, dark, n); n = 0; tex = s.tex; bl = onlyGlow ? Blending.additive : s.blend; depth = s.depth; dark = d;
            }
            for(int k : order){ System.arraycopy(s.v, k, sheetV, n, 7); n += 7; }
        }
        sheetsOut(tex, bl, depth, dark, n);
    }

    void sheetsOut(Texture tex, Blending bl, boolean depth, boolean dark, int n){
        if(n == 0 || tex == null) return; sheetS.setUniformf("u_dark", !dark ? 0f : bl == Blending.additive ? 2f : 1f);
        tex.bind(0); bl.apply(); if(depth) Gl.enable(Gl.depthTest); else Gl.disable(Gl.depthTest);
        sheetMesh.setVertices(sheetV, 0, n); sheetMesh.render(sheetS, Gl.triangles, 0, n / 7);
    }
}
