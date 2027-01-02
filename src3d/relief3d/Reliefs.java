package relief3d;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.struct.*;

import java.io.*;
import java.util.zip.*;

/** 변환된 메시 묶음을 읽고, 그리기 호출의 텍스처 영역으로 메시를 찾는다. */
public class Reliefs{
    public final ObjectMap<String, Relief> byName = new ObjectMap<>();
    private final ObjectMap<Texture, LongMap<Entry>> lookup = new ObjectMap<>();

    /** 텍스처 영역 하나에 대한 정보. relief가 null이면 평면 그림. */
    public static class Entry{ public String name; public Relief relief; public boolean shadow, item, ghost, flat, beam; public int quadrant = -1; public Relief large; public TextureRegion decal; public float glow; public boolean fluid, hush, worn; public Relief loop;
        /** 게임의 그림 묶음에서 똑같은 그림이라 한 자리를 함께 쓰는 이름들. 모델은 건물마다 다르므로 그리는 건물의 이름으로 고른다 */
        Seq<Entry> twins; private final ObjectMap<String, Entry> picked = new ObjectMap<>(2);
        public Entry of(String block){
            if(twins == null) return this;
            return picked.get(block, () -> { Entry best = this; int len = -1; for(Entry t : twins) if((t.name.equals(block) || t.name.startsWith(block + "-")) && (len < 0 || t.name.length() < len)){ best = t; len = t.name.length(); } return best; });
        }
    }

    static long key(Texture t, float u, float v, float u2, float v2){
        long x = Math.round(Math.min(u, u2) * t.width), y = Math.round(Math.min(v, v2) * t.height), w = Math.round(Math.abs(u2 - u) * t.width), h = Math.round(Math.abs(v2 - v) * t.height);
        return x | y << 16 | w << 32 | h << 48;
    }

    /** 정밀 변환된 메시. 같은 이름의 기본 메시를 대신한다. 정점이 없는 항목은 명암을 뺀 무늬. */
    public final ObjectMap<String, TextureRegion> decals = new ObjectMap<>();
    /** 통째로 만든 소품과 궤도의 이름 */
    private static final java.util.regex.Pattern WHOLE = java.util.regex.Pattern.compile("white-tree(-dead)?|(snow-|spore-)?pine|red-diamond-wall\\d|pur-bush(-bot)?|yellowcoral(-center)?|redweed\\d|spore-cluster\\d|(vibrant-)?crystal-(cluster|blocks|orbs)\\d|(stell|locus|precept|vanquish|conquer)-treads|tile-logic-display-(\\d+|back)"), LOOP = java.util.regex.Pattern.compile(".+-treads\\d+"), SLICE = java.util.regex.Pattern.compile("(.+-treads\\d+)-\\d+");
    private final Seq<Texture> loaded = new Seq<>();
    /** 자료를 다시 읽기 전에 그래픽 메모리를 비운다. */
    public void disposePages(){ loaded.each(Texture::dispose); loaded.clear(); }
    public void load(Fi root) throws IOException{
        loadTops(root.child("tops.txt")); Seq<Texture> pages = new Seq<>();
        for(int i = 0; Pages.has(root, "fine" + i + "_a.png"); i++) for(String k : new String[]{"_a", "_b"}){ Texture t = Pages.open(root, "fine" + i + k + ".png"); pages.add(t); loaded.add(t); }
        if(!root.child("models.bin").exists()){ cap(); return; } //全部模型由 Flats 程序化生成（baked 模型已移除）
        Seq<Relief> panes = new Seq<>(), fars = new Seq<>(); ObjectMap<String, Pack> few = new ObjectMap<>();
        try(DataInputStream in = new DataInputStream(new BufferedInputStream(root.child("models.bin").read(), 1 << 16))){
            if(in.readInt() != 0x52334431) throw new IOException("models.bin의 형식이 다릅니다");
            for(int i = in.readInt(); i > 0; i--){
                String name = in.readUTF(); int w = in.readShort(), h = in.readShort(), gw = in.readShort(), gh = in.readShort(); byte[] g = new byte[gw * gh]; in.readFully(g);
                int page = in.readByte(), tx = in.readShort(), ty = in.readShort(), sc = in.readByte() & 0xff, points = in.readUnsignedShort(), marks = in.readInt(); byte[] data = new byte[in.readInt()]; float lo = in.readShort(), hi = in.readShort(); boolean more = in.readByte() != 0; in.readFully(data);
                if(more){ int n = in.readUnsignedShort(); int[] m = {in.readInt(), in.readInt(), in.readInt()}; byte[] b = new byte[in.readInt()]; in.readFully(b); few.put(name, new Pack(n, m, b)); }
                Pack d = new Pack(points, new int[]{marks}, data); if(page < 0){ byName.put(name, new Relief(name, w, h, gw, gh, g, d)); continue; } //그림은 원본을 그대로 쓰는 간단한 메시
                boolean asm = (sc & 128) != 0, solid = (sc & 64) != 0, hang = (sc & 32) != 0, head = (sc & 16) != 0, unit = (sc & 8) != 0; sc &= 7; //아래 세 비트는 무늬 배율
                TextureRegion a = new TextureRegion(pages.get(page * 2), tx, ty, w * sc, h * sc);
                if(points == 0){ decals.put(name, a); continue; }
                Relief r = new Relief(name, w, h, gw, gh, g, d); r.solid = solid; r.asm = asm; r.unit = unit; r.dense = sc; r.hang = hang; r.region = a; r.normal = new TextureRegion(pages.get(page * 2 + 1), tx, ty, w * sc, h * sc);
                if(head){ r.head = true; r.peak = Math.max(hi, 0f) / 256f; }
                if(name.endsWith("@r")) r.peak = hi / 256f;
                if(unit){ r.edge = lo / 256f; r.peak = hi / 256f; }
                if(name.endsWith("#far") || name.endsWith("#crown")){ fars.add(r); continue; }
                r.loop = LOOP.matcher(name).matches(); r.whole = WHOLE.matcher(name).matches();
                if(name.endsWith("#glass")){ r.edge = lo / 256f; panes.add(r); }else{ if(name.contains("-wall") && (name.matches(".*-wall(\\d+|-large)")) && !name.matches("(copper|titanium|thorium|plastanium|phase|surge|scrap|tungsten|carbide|reinforced|beryllium|shielded).*")) r.rock = name.contains("ice") ? 3 : name.startsWith("snow") ? 2 : name.startsWith("salt") ? 5 : name.startsWith("spore") || name.startsWith("arkyic") ? 4 : name.startsWith("sand") || name.startsWith("dune") || name.startsWith("dirt") || name.startsWith("regolith") ? 1 : name.startsWith("metal") ? -1 : 0; else if(name.startsWith("shrubs")) r.rock = 6; else if(name.contains("boulder")) r.rock = name.contains("ice") ? 3 : name.startsWith("snow") ? 2 : name.startsWith("arkyic") ? 4 : name.startsWith("sand") ? 1 : 0; if(r.whole) r.rock = name.contains("pine") ? 7 : -1; /* 바늘잎은 결을 얹고, 나머지는 무늬 그림을 그대로 쓴다 */ byName.put(name, r); }
            }
        }
        for(Relief r : fars){ Relief f = byName.get(r.name.substring(0, r.name.indexOf('#'))); if(f == null) continue; if(r.name.endsWith("#far")) f.far = r.vertices(); else{ f.crown = r; r.whole = true; r.rock = f.rock; } }
        for(Relief r : fars) if(r.name.endsWith("#crown")){ Relief f = byName.get(r.name.substring(0, r.name.indexOf('#'))); if(f != null) r.far = f.far; }
        if(root.child("window.txt").exists()) for(String l : root.child("window.txt").readString().split("\n")){ String[] a = l.trim().split(" "); Relief f = a.length > 1 ? byName.get(a[0]) : null; if(f != null && f.solid){ if(!a[1].equals("-")) f.window = Float.parseFloat(a[1]); if(a.length > 2) f.mouth = Float.parseFloat(a[2]); } }
        for(String k : byName.keys().toSeq()) if(k.endsWith("@g")){ //화물이 드나드는 문
            Relief g = byName.remove(k), f = byName.get(k.substring(0, k.length() - 2)); if(f == null || !f.solid) continue;
            Relief[] q = g.quarters(); f.side = f.quarters(); f.gateIn = q[2]; f.gateOut = q[0]; f.floor = g.at(6f, g.h / 2f); //왼쪽은 어느 건물이나 들어오는 문이다. 오른쪽은 벽인 건물이 있다
        }
        for(Relief r : byName.values()) if(r.whole && r.name.endsWith("-treads")){ Relief b = byName.get(r.name.substring(0, r.name.length() - 7)); r.unit = b != null && b.unit; if(r.unit) r.edge = 0f; } //궤도는 몸체와 같은 바닥에 선다
        for(Relief r : panes){ Relief f = byName.get(r.name.substring(0, r.name.length() - 6)); if(f != null) f.glass = r; }
        cap(); //먼 거리용 단순 메시. 꼭지를 자른 받침은 단순 메시도 같은 높이에서 자른다
        for(var e : few){ Relief r = byName.get(e.key); if(r == null) continue; if(r.fine()) r.steps(e.value); for(Relief q : capped.values()) if(q.name.equals(r.name)) q.steps(e.value.lid(q.cutAt)); }
        for(String k : byName.keys().toSeq()) if(k.endsWith("@r")){ Relief g = byName.remove(k), f = byName.get(k.substring(0, k.length() - 2)); if(f != null) f.ring = g; } //따로 오르내리는 고리
    }

    /** 머리가 덮는 받침: tops.txt의 "블록 @받침그림 높이" 줄마다 꼭지를 자른 받침을 만들어 둔다. "블록 %받침그림 비율" 줄은 받침의 높이에 곱하는 값이다. */
    private final ObjectMap<String, Relief> capped = new ObjectMap<>();
    private final ObjectFloatMap<String> low = new ObjectFloatMap<>();
    /** 포탑 받침의 높이에 곱하는 값: 받침을 낮춘 만큼 머리가 두꺼워지고 전체 높이는 그대로다. */
    public float low(mindustry.world.Block b){ return b == null || low.isEmpty() ? 1f : low.get(b.name, 1f); }
    private void cap(){ capped.clear(); low.clear(); for(var b : partTops) for(var t : b.value) if(t.key.startsWith("%")){ low.put(b.key, t.value); Relief f = t.key.endsWith(b.key) ? byName.get(b.key) : null; if(f != null) f.low = t.value; }else if(t.key.startsWith("@")){ Relief f = byName.get(t.key.substring(1)); if(f != null && f.solid) capped.put(b.key, f.cut(t.value / 3f)); } }
    public Relief capped(mindustry.world.Block b, Relief base){ Relief r = b == null || base == null ? null : capped.get(b.name); return r != null && r.name.equals(base.name) ? r : base; }
    /** 덧얹는 부품의 윗면 높이: 전체 높이가 확정된 값에서 벗어나지 않게 한다. 없으면 NaN */
    private final ObjectMap<String, ObjectFloatMap<String>> partTops = new ObjectMap<>(); private final IntMap<ObjectFloatMap<Relief>> partCache = new IntMap<>();
    public void loadTops(Fi file){ if(file.exists()) for(String l : file.readString().split("\n")){ String[] a = l.trim().split(" "); if(a.length == 3) partTops.get(a[0], ObjectFloatMap::new).put(a[1], Float.parseFloat(a[2])); } }
    /** 여러 유닛이 함께 쓰는 부품을 이 유닛에서 올리거나 내리는 높이 */
    float lift(String unit, String part){ ObjectFloatMap<String> t = partTops.get(unit); return t == null ? 0f : t.get(part, 0f); }
    public float partTop(mindustry.world.Block b, Relief r){
        ObjectFloatMap<Relief> m = partCache.get(b.id); if(m == null) partCache.put(b.id, m = new ObjectFloatMap<>());
        if(!m.containsKey(r)){ ObjectFloatMap<String> t = partTops.get(b.name); m.put(r, t == null ? Float.NaN : t.get(r.name, Float.NaN)); }
        return m.get(r, Float.NaN);
    }
    /** 이 호출이 유체 그림(움직이는 프레임, 잘라 쓴 조각 포함)인지. 0 아님, 1 액체, 2 기체 */
    private final Seq<TextureRegion> liquidFrames = new Seq<>(), gasFrames = new Seq<>();
    public int fluid(Cmd c){
        float u = (c.u + c.u2) / 2f, v = (c.v + c.v2) / 2f;
        for(TextureRegion r : liquidFrames) if(r.texture == c.tex && u > r.u && u < r.u2 && v > r.v && v < r.v2) return 1;
        for(TextureRegion r : gasFrames) if(r.texture == c.tex && u > r.u && u < r.u2 && v > r.v && v < r.v2) return 2;
        return 0;
    }

    public void index(){
        lookup.clear(); liquidFrames.clear(); gasFrames.clear();
        for(var r : Core.atlas.getRegions()){ if(r.name.startsWith("fluid-liquid-")) liquidFrames.add(r); else if(r.name.startsWith("fluid-gas-")) gasFrames.add(r); }
        for(TextureAtlas.AtlasRegion r : Core.atlas.getRegions()){
            Entry e = new Entry(); e.name = r.name; Relief f = byName.get(r.name);
            if(f != null && f.w == r.width && f.h == r.height){ e.relief = f; if(!f.fine()) f.region = r; }
            var slice = r.name.contains("-treads") ? SLICE.matcher(r.name) : null; if(slice != null && slice.matches()) e.loop = byName.get(slice.group(1));
            e.decal = decals.get(r.name); if(e.decal != null) e.relief = null; e.glow = r.name.endsWith("-heat") || r.name.endsWith("-light") || r.name.endsWith("-lights") || r.name.contains("-glow") ? 1f : r.name.endsWith("-liquid") || r.name.startsWith("fluid-") || r.name.startsWith("liquid-") || r.name.equals("illuminator-top") ? 0.45f : 0f;
            e.shadow = r.name.endsWith("-shadow") || r.name.equals("circle-shadow") || r.name.equals("square-shadow"); e.item = r.name.startsWith("item-") && !r.name.equals("item-source") && !r.name.equals("item-void");
            if(r.name.endsWith("-full")){ //건설 예정/건설 중 표시는 완성 아이콘을 쓰므로 본체 메시로 바꾼다
                String b = r.name.substring(0, r.name.length() - 5); if(b.startsWith("block-") && !byName.containsKey(b)) b = b.substring(6); else if(b.startsWith("unit-")) b = b.substring(5);
                Relief g = byName.get(b); if(g != null && Core.atlas.has(b)){ e.relief = g; e.ghost = true; }
            }
            if(r.name.equals("thorium-reactor-top"))e.fluid = true; //냉각수가 비치는 창
            if(r.name.endsWith("-liquid")) e.fluid = true;
            Relief base = r.name.contains("-outline") ? byName.get(r.name.replace("-outline", "")) : null; e.hush = base != null && base.unit; e.worn = r.name.endsWith("-cell") || r.name.endsWith("-heat");
            put(r, e);
            if(r.name.endsWith("-large") && f != null && e.relief != null){ //지형 벽의 2x2 그림은 네 조각으로 나뉘어 그려진다
                TextureRegion[][] sp = r.split(r.width / 2, r.height / 2);
                if(sp.length >= 2 && sp[0].length >= 2) for(int x = 0; x < 2; x++) for(int y = 0; y < 2; y++){ Entry q = new Entry(); q.name = r.name; q.large = f; q.quadrant = x + y * 2; put(sp[x][y], q); }
            }
        }
    }

    /** 불꽃처럼 빛나는 덧그림은 부품이 아니므로 입체로 세우지 않는다. */
    public void flames(){
        for(var b : mindustry.Vars.content.blocks()){
            if(b instanceof mindustry.world.blocks.production.BeamDrill d) for(TextureRegion r : new TextureRegion[]{d.laser, d.laserEnd, d.laserCenter, d.laserBoost, d.laserEndBoost, d.laserCenterBoost}) beam(r); //채광기의 광선은 기둥이 아니라 빛이다
            if(b instanceof mindustry.world.blocks.power.BeamNode d){ beam(d.laser); beam(d.laserEnd); }
            if(b instanceof mindustry.world.blocks.defense.MendProjector m) flat(m.topRegion); else if(b instanceof mindustry.world.blocks.defense.OverdriveProjector o) flat(o.topRegion); //숨 쉬듯 깜박이는 빛은 부품으로 세우지 않고 표면에 입힌다
            try{
                var f = b.getClass().getField("drawer"); Object d = f.get(b); now = b; mark(d);
            }catch(ReflectiveOperationException ignored){}
        }
    }
    /** 불꽃을 그리는 블록 */
    public final IntSet fire = new IntSet(); private mindustry.world.Block now;
    private void mark(Object d){
        if(d instanceof mindustry.world.draw.DrawFlame || d instanceof mindustry.world.draw.DrawArcSmelt || d instanceof mindustry.world.draw.DrawPlasma) fire.add(now.id);
        if(d instanceof mindustry.world.draw.DrawMulti m) for(var x : m.drawers) mark(x);
        if(d instanceof mindustry.world.draw.DrawFlame f) flat(f.top); else if(d instanceof mindustry.world.draw.DrawWarmupRegion w) flat(w.region); //달아오르는 빛은 부품이 아니라 몸체 표면에 입힌다
    }
    private void beam(TextureRegion r){ if(r == null || !r.found()) return; LongMap<Entry> m = lookup.get(r.texture); Entry e = m == null ? null : m.get(key(r.texture, r.u, r.v, r.u2, r.v2)); if(e != null) e.flat = e.beam = true; }
    private void flat(TextureRegion r){ if(r == null || !r.found()) return; LongMap<Entry> m = lookup.get(r.texture); Entry e = m == null ? null : m.get(key(r.texture, r.u, r.v, r.u2, r.v2)); if(e != null) e.flat = true; }

    /** 같은 자리의 그림을 여러 이름이 함께 쓰기도 한다. 이미 입체로 바꿀 수 있는 이름이 있으면 그것을 지킨다. */
    private void put(TextureRegion r, Entry e){ LongMap<Entry> m = lookup.get(r.texture, LongMap::new); long k = key(r.texture, r.u, r.v, r.u2, r.v2); Entry o = m.get(k); if(o != null && o != e){ Seq<Entry> l = o.twins == null ? Seq.with(o) : o.twins; l.addUnique(e); for(Entry t : l) t.twins = l; } if(o != null && o.relief != null && (e.relief == null || o.relief.fine() && !e.relief.fine() || e.name.endsWith("-outline") && !o.name.endsWith("-outline"))) return; m.put(k, e); }

    private Entry plate;
    /** 분류기와 자원 공급기가 본체 구멍 밑에 까는 색판. 흰 점은 온갖 선에도 쓰이므로 그림 정보에 적어 두지 않고 따로 둔다. */
    public Entry plate(){ if(plate == null){ plate = new Entry(); plate.name = "plate"; Relief f = Relief.box("plate", 32, 32); f.region = Core.atlas.white(); plate.relief = f; } return plate; }

    /** 메시가 없는 영역을 상자로 등록. */
    public Entry box(Cmd c, Entry e){
        int w = Math.max(Math.round(Math.abs(c.u2 - c.u) * c.tex.width), 1), h = Math.max(Math.round(Math.abs(c.v2 - c.v) * c.tex.height), 1);
        TextureRegion r = new TextureRegion(c.tex, c.u, c.v, c.u2, c.v2);
        Relief f = Relief.box(e == null ? "?" : e.name, w, h); f.region = r;
        if(e == null){ e = new Entry(); e.name = "?"; put(r, e); }
        e.relief = f;
        return e;
    }

    public Entry find(Cmd c){
        LongMap<Entry> m = lookup.get(c.tex);
        return m == null ? null : m.get(key(c.tex, c.u, c.v, c.u2, c.v2));
    }
}
