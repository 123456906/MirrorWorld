package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.core.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.SettingsMenuDialog.*;

import java.nio.*;
import java.util.*;

import static mindustry.Vars.*;

/** 속도 측정(설정 r3d-meter, 기본 키 F3). 단계마다 CPU와 그래픽카드가 쓴 시간을 재어 화면에 띄우고, 글로 복사한다.
 *  그래픽카드 시간은 타이머 쿼리를 단계마다 하나씩 이어 걸고, 몇 프레임 뒤 결과가 나온 것만 읽으므로 그리기를 멈추게 하지 않는다. 꺼져 있으면 단계마다 참거짓 하나만 본다. */
public class Meter{
    static final int elapsed = 0x88BF, bits = 0x8864, value = 0x8866, ready = 0x8867; //GL_TIME_ELAPSED, GL_QUERY_COUNTER_BITS, GL_QUERY_RESULT, GL_QUERY_RESULT_AVAILABLE
    static final int most = 64, flights = 12; //한 프레임에서 나눌 수 있는 구간 수, 결과를 기다릴 수 있는 프레임 수
    static final float span = 5f, beat = 0.25f; //평균을 내는 시간, 화면 숫자를 바꾸는 간격(초)

    /** 화면의 한 줄과 그 안의 단계. 앞은 줄의 글 열쇠, 뒤는 (Scene.lap에 넘기는 이름, 그 글 열쇠)의 되풀이. 여기 없는 이름이 불리면 그 이름으로 한 줄이 더해진다 */
    private static final String[][] plan = {
        {"game", "게임 계산", "game"},
        {"collect", "원본 호출", "calls", "시작", "begin", "수집", "gather", "올리기", "upload"},
        {"layer", "바닥 그림", "image", "바닥 굽기", "bake", "물가 번짐", "shore", "덮개", "veil"},
        {"shadow", "그림자", "shadow"},
        {"solid", "건물·유닛", "solid", "덧그림", "drape"},
        {"sprites", "스프라이트 보기", "sprites"},
        {"cliff", "절벽", "cliff"},
        {"ground", "땅", "ground", "풀", "grass"},
        {"water", "유체 바닥", "bed", "수면", "water"},
        {"fluid", "유체·반투명", "fluid", "유리", "glass"},
        {"effect", "평면 그림", "effect", "연기·불꽃", "puff"},
        {"glow", "번짐", "glow"},
        {"copy", "화면 준비", "ready", "화면 복사", "copy", "합치기", "blend"},
        {"flat", "2D 그리기", "flat"},
        {"ui", "화면 글자·단추", "ui"}};

    static class Stage{ String id, name; Line line; int n; float cpu, gpu, cpuTop, gpuTop; } //Top: 한 프레임에 가장 오래 걸린 때
    static class Line{ String id, name; final Seq<Stage> parts = new Seq<>(); float cpu, gpu; boolean used; Label title, card, chip; }
    private static final Seq<Line> lines = new Seq<>(); private static final Seq<Stage> stages = new Seq<>(); private static final ObjectMap<String, Stage> known = new ObjectMap<>();
    private static Stage copies, game, calls, shore; //copies: 화면 복사. 뒤의 셋: 바로 다음 구간(게임의 그리기 호출, 카메라, 물체 모으기)에서 CPU만 일하는 단계. 그동안은 쿼리를 걸지 않는다. 걸면 그래픽카드가 놀며 기다린 시간까지 잰다

    public static KeyBind key; static SettingsTable prefs; //prefs: 모드의 설정 화면. 복사할 때 여기 있는 설정을 모두 적는다
    static boolean on;

    static void init(){
        for(String[] p : plan){ Line l = new Line(); l.id = p[0]; lines.add(l); for(int i = 1; i < p.length; i += 2) stage(p[i], p[i + 1], l); } copies = known.get("화면 복사"); game = known.get("게임 계산"); calls = known.get("원본 호출"); shore = known.get("물가 번짐");
        Events.on(ClientLoadEvent.class, e -> clientLoad()); Events.run(Trigger.update, () -> safe(Meter::next)); Events.run(Trigger.preDraw, () -> { if(on) lap("게임 계산"); }); Events.run(Trigger.postDraw, () -> { if(on) lap(solid() ? "원본 호출" : "2D 그리기"); }); Events.run(Trigger.uiDrawEnd, () -> { if(on) done(); });
    }

    /** ClientLoad 时的 HUD 构建。内嵌（MirrorWorld bootstrap）时事件 fire 已过，
     *  由 Relief3D.bootstrap() 直接调用本方法，不再依赖监听器。 */
    static void clientLoad(){
        build();
    }
    private static void safe(Runnable r){ try{ r.run(); }catch(Throwable t){ Log.err("Relief 3D 속도 측정 오류. 측정을 끕니다.", t); on = false; Core.settings.put("r3d-meter", false); try{ drop(); }catch(Throwable e){ idle.clear(); flying.clear(); take = null; running = gpu = false; } } } //재는 쪽의 잘못으로 게임이 멈추지 않게
    private static boolean solid(){ return Relief3D.self.cam.on; } //지금 3D로 그리는지
    private static Stage stage(String name, String id, Line line){ Stage s = new Stage(); s.name = name; s.id = id; s.line = line; s.n = stages.size; line.parts.add(s); stages.add(s); known.put(name, s); return s; }
    private static Stage find(String name){
        Stage s = known.get(name); if(s != null) return s; if(stages.size >= most) return copies;
        Line l = new Line(); l.id = l.name = name; lines.insert(last == null ? 0 : lines.indexOf(last.line) + 1, l); return stage(name, null, l);
    }

    // ------------------------------------------------------------ 재기

    private static long head, mark, spent; private static double held, busy; private static Stage last; private static final double[] now = new double[most]; //head: 프레임이 시작된 때, mark: 지금 구간이 시작된 때, spent: 재는 데 쓴 시간, held: 아직 이름이 없는 구간의 시간, now: 이번 프레임의 단계별 CPU 시간

    /** 프레임의 경계. 지난 프레임을 마무리하고, 켜고 끄는 것을 살피고, 새 프레임을 시작한다. */
    private static void next(){
        boolean play = state.isGame(); if(play && Core.input.keyTap(key) && !Core.scene.hasField() && !ui.chatfrag.shown()) Core.settings.put("r3d-meter", !Core.settings.getBool("r3d-meter", false));
        boolean want = play && Core.settings.getBool("r3d-meter", false); if(want != on){ if(want) start(); else stop(); } if(!on) return;
        long t = Time.nanos(); if(head != 0) frame(t); collect(t); if(t - slot.from > beat * 1e9){ if(changed()) clear(); else{ sum(); show(); } slot = slots[at = (at + 1) % slots.length]; slot.clear(t); }
        if(take != null){ if(running) Core.gl30.glEndQuery(elapsed); running = false; idle.add(take); take = null; } //앞 프레임이 끝까지 그려지지 않았을 때
        if(gpu && idle.size > 0){ take = idle.pop(); take.n = from = 0; take.era = era; take.whole = ++count % 7 == 0; } last = null; held = 0; Arrays.fill(now, 0); head = t; mark = Time.nanos(); spent = mark - t;
    }
    /** 여기까지 걸린 시간을 이 단계의 것으로 적는다. calm: 다음 구간은 CPU만 일하므로 쿼리를 걸지 않고 쉰다 */
    static void lap(String name){ long t = Time.nanos(); Stage s = find(name); boolean calm = s == calls || s == shore || s == game && solid(); close(s, t, calm); if(!calm) open(); else if(soft && gpu) Gl.flush(); mark = Time.nanos(); spent += mark - t; }
    private static void close(Stage s, long t, boolean end){ last = s; now[s.n] += t - mark + held; held = 0; shut(s.n, end); if(take != null){ for(int i = from; i < take.n; i++) if(take.stage[i] < 0) take.stage[i] = s.n; from = take.n; } }
    /** 단계 가운데에 화면 복사가 끼어들 때: 앞부분은 이름을 비워 두었다가 다음 lap이 정하는 이름으로 넣는다. */
    static void cut(){ if(!on) return; long t = Time.nanos(); held += t - mark; shut(-1, false); open(); mark = Time.nanos(); spent += mark - t; }
    static void copied(){ if(!on) return; long t = Time.nanos(); now[copies.n] += t - mark; shut(copies.n, false); open(); mark = Time.nanos(); spent += mark - t; }
    private static void done(){ long t = Time.nanos(); close(find("화면 글자·단추"), t, true); if(take != null) (take.n > 0 ? flying : idle).add(take); take = null; long e = Time.nanos(); spent += e - t; busy = e - head; }

    //---- 그래픽카드 시간. 쿼리는 겹쳐 걸 수 없으므로 한 단계가 끝나는 자리에서 다음 것을 건다
    private static class Take{ final int[] query = new int[most], stage = new int[most]; int n, era; boolean whole; } //whole: 단계로 나누지 않고 잰 것. 나누어 잰 것의 합이 맞는지 견준다
    private static final Seq<Take> idle = new Seq<>(), flying = new Seq<>(); private static Take take; private static int from, count, era, stuck; private static long read; private static boolean gpu, running, soft; private static String why; private static final IntBuffer buf = Buffers.newIntBuffer(most); private static final double[] one = new double[most];

    private static void open(){ if(take == null || running || take.n >= most) return; Core.gl30.glBeginQuery(elapsed, take.query[take.n]); running = true; if(soft) Gl.flush(); } //soft: 소프트웨어 렌더러는 화면 조각마다 시각을 덮어써서, 여기서 구간을 끊어 주지 않으면 단계별 값이 틀린다. 진짜 그래픽카드에서는 끊지 않는다
    private static void shut(int stage, boolean end){ if(!running || take.whole && !end) return; Core.gl30.glEndQuery(elapsed); running = false; take.stage[take.n++] = stage; }
    private static boolean failed(){ return Gl.getError() != 0; }

    /** 타이머 쿼리를 쓸 수 있는지 하나를 걸어 본다. 쓸 수 없으면 까닭을 돌려준다. */
    private static String probe(){
        GL30 gl = Core.gl30; if(gl == null || !Core.graphics.supportsExtension(Gpu.es ? "GL_EXT_disjoint_timer_query" : "GL_ARB_timer_query") && (Gpu.es || !Core.graphics.getGLVersion().atLeast(3, 3))) return "r3d.meter.old";
        for(int i = 0; i < 16 && failed(); i++){} Gpu.clear(buf); gl.glGetQueryiv(elapsed, bits, buf); if(failed() || buf.get(0) == 0) return "r3d.meter.fail";
        for(int i = 0; i < flights; i++){ Take t = new Take(); gl.glGenQueries(most, buf); for(int k = 0; k < most; k++) t.query[k] = buf.get(k); idle.add(t); }
        gl.glBeginQuery(elapsed, idle.peek().query[0]); gl.glEndQuery(elapsed); return failed() ? "r3d.meter.fail" : null;
    }
    /** 결과가 나온 프레임만 읽는다. 읽을 때마다 드라이버의 작업 스레드와 발을 맞추게 되므로 여러 프레임 것을 몰아서 읽는다. */
    private static void collect(long t){
        if(!gpu || flying.isEmpty() || flying.size < flights / 2 && t - read < 1e8) return; GL30 gl = Core.gl30; read = t;
        while(flying.size > 0){
            Take f = flying.first(); gl.glGetQueryObjectuiv(f.query[f.n - 1], ready, buf); if(buf.get(0) == 0){ if(++stuck > 200) quit(); return; } stuck = 0; //200번을 물어도 나오지 않으면 고장으로 본다
            Arrays.fill(one, 0); for(int i = 0; i < f.n; i++){ gl.glGetQueryObjectuiv(f.query[i], value, buf); one[f.stage[i]] += buf.get(0) & 0xffffffffL; } flying.remove(0); idle.add(f); if(f.era != era) continue;
            if(f.whole){ slot.wholes++; for(double v : one) slot.whole += v; }else{ slot.shots++; for(int i = 0; i < stages.size; i++){ slot.gpu[i] += one[i]; slot.gpuTop[i] = Math.max(slot.gpuTop[i], one[i]); } }
        }
    }
    private static void quit(){ why = "r3d.meter.fail"; drop(); }
    private static void drop(){
        if(running){ Core.gl30.glEndQuery(elapsed); running = false; } if(take != null) idle.add(take); take = null; idle.addAll(flying); flying.clear(); gpu = false; stuck = 0;
        for(Take t : idle){ Gpu.clear(buf); buf.put(t.query); Gpu.flip(buf); Core.gl30.glDeleteQueries(most, buf); Gpu.clear(buf); } idle.clear();
    }

    private static void start(){ on = true; why = probe(); gpu = why == null; if(!gpu) drop(); String r = String.valueOf(Gl.getString(Gl.renderer)).toLowerCase(Locale.ROOT); soft = r.contains("llvmpipe") || r.contains("softpipe") || r.contains("swiftshader"); changed(); clear(); }
    private static void stop(){ on = false; drop(); }

    // ------------------------------------------------------------ 평균

    /** 0.25초 동안 모은 합(나노초). shots: 단계로 나누어 잰 프레임 수, wholes: 통째로 잰 프레임 수 */
    private static class Slot{ long from; int frames, shots, wholes; double time, busy, spent, whole, objects, tris, flats; final double[] cpu = new double[most], gpu = new double[most], cpuTop = new double[most], gpuTop = new double[most]; void clear(long t){ from = t; frames = shots = wholes = 0; time = busy = spent = whole = objects = tris = flats = 0; for(double[] a : new double[][]{cpu, gpu, cpuTop, gpuTop}) Arrays.fill(a, 0); } }
    private static final Slot[] slots = new Slot[32]; private static Slot slot; private static int at; static{ for(int i = 0; i < slots.length; i++) slots[i] = new Slot(); }
    private static final float[] times = new float[4096]; private static final long[] when = new long[4096]; private static int wrote; //프레임마다의 길이. 느린 쪽 1%를 고르는 데 쓴다
    static float fps, frame, slow, cpu, card, whole, own, secs; static int frames, objects, tris, flats; static Line worst; static boolean heavy; //card: 그래픽카드 시간, heavy: 그래픽카드가 발목을 잡는다(CPU보다 오래 걸리거나 프레임 내내 일한다. 그때 CPU 시간에는 그래픽카드를 기다린 시간이 섞인다)

    private static void clear(){ era++; for(Slot s : slots) s.clear(0); slot = slots[at = 0]; slot.clear(Time.nanos()); wrote = frames = 0; head = 0; worst = null; show(); }
    private static void frame(long t){
        slot.frames++; slot.time += t - head; slot.busy += busy; slot.spent += spent; for(int i = 0; i < stages.size; i++){ slot.cpu[i] += now[i]; slot.cpuTop[i] = Math.max(slot.cpuTop[i], now[i]); } int i = wrote++ & 4095; times[i] = (t - head) / 1e6f; when[i] = t;
        Scene s = Relief3D.self.scene; if(s != null){ slot.objects += s.statInst; slot.tris += s.statTris; slot.flats += s.statSheets; }
    }
    private static Object setting(String name){ return Core.settings.get(name, Core.settings.getDefault(name)); }
    private static int stamp; private static boolean changed(){ int h = Core.graphics.getWidth() * 31 + Core.graphics.getHeight(); h = h * 31 + (solid() ? 1 : 0); if(prefs != null) for(var s : prefs.getSettings()) if(s.name != null) h = h * 31 + String.valueOf(setting(s.name)).hashCode(); boolean c = h != stamp; stamp = h; return c; } //설정이나 창 크기가 바뀌면 처음부터 다시 모은다

    private static void sum(){
        long t = Time.nanos(); int shots = 0, wholes = 0, n = 0; frames = 0; double time = 0, b = 0, p = 0, w = 0, o = 0, r = 0, f = 0; double[] c = new double[most], g = new double[most]; for(Stage s : stages) s.cpuTop = s.gpuTop = 0f;
        for(Slot s : slots){ if(s.from == 0 || t - s.from > (span + beat) * 1e9) continue; frames += s.frames; shots += s.shots; wholes += s.wholes; time += s.time; b += s.busy; p += s.spent; w += s.whole; o += s.objects; r += s.tris; f += s.flats; for(Stage j : stages){ int i = j.n; c[i] += s.cpu[i]; g[i] += s.gpu[i]; j.cpuTop = Math.max(j.cpuTop, (float)s.cpuTop[i] / 1e6f); j.gpuTop = Math.max(j.gpuTop, (float)s.gpuTop[i] / 1e6f); } }
        if(frames == 0) return; double k = 1e-6 / frames, q = shots == 0 ? 0 : 1e-6 / shots; secs = (float)(time / 1e9); frame = (float)(time * k); fps = 1000f / frame; cpu = (float)(b * k); own = (float)(p * k); whole = wholes == 0 ? 0f : (float)(w * 1e-6 / wholes); objects = (int)(o / frames); tris = (int)(r / frames); flats = (int)(f / frames); card = 0f;
        for(Line l : lines){ l.cpu = l.gpu = 0f; l.used = false; for(Stage s : l.parts){ s.cpu = (float)(c[s.n] * k); s.gpu = (float)(g[s.n] * q); l.cpu += s.cpu; l.gpu += s.gpu; l.used |= c[s.n] > 0; } card += l.gpu; }
        if(gpu && shots > 60 && card <= 0f) quit(); //늘 0만 돌려주는 드라이버
        float[] v = new float[Math.min(wrote, times.length)]; for(int i = 0; i < v.length; i++) if(t - when[i] < span * 1e9) v[n++] = times[i]; Arrays.sort(v, 0, n); int m = Math.max(n / 100, 1); slow = n == 0 ? frame : 0f; for(int i = 0; i < m && n > 0; i++) slow += v[n - 1 - i] / m;
        heavy = gpu && (card >= cpu || card > frame * 0.85f); worst = null; for(Line l : lines) if(l.used && (worst == null || (heavy ? l.gpu > worst.gpu : l.cpu > worst.cpu))) worst = l;
    }

    // ------------------------------------------------------------ 화면

    static final Color blue = Color.valueOf("338ced"), orange = Color.valueOf("e76624"); //막대: 그래픽카드, CPU
    static final float wBar = 130f, wCard = 66f, wChip = 74f, tall = 20f; private static float wName; //칸 너비(이름 칸은 가장 긴 이름에 맞춘다), 줄 높이
    private static Table panel, body; private static Element wave; private static Label speed, pace, head1, all1, all2, foot; private static int sign;

    private static String word(String key){ return Core.bundle.get(key); }
    private static String ms(float v, int digits){ return v >= 100f ? String.valueOf(Math.round(v)) : Strings.fixed(v, digits); }
    private static void value(Label l, float v, boolean any){ l.setText(any ? ms(v, 2) : "-"); l.setColor(any && v >= 0.005f ? Color.white : Color.gray); }
    private static String many(int v){ return String.format(Locale.ROOT, "%,d", v); }
    private static Label text(Table t, String s, float w, int align, Color color){ Label l = new Label(s, Styles.defaultLabel); l.setAlignment(align); l.setColor(color); l.touchable = Touchable.disabled; var c = t.add(l).height(tall); if(w > 0f) c.width(w); return l; }

    /** 줄마다 두 막대: 위가 그래픽카드, 아래가 CPU. 모든 줄이 같은 자를 쓴다. 글자와 번갈아 그리지 않도록 한 번에 그린다. */
    private static class Bars extends Element{
        { touchable = Touchable.disabled; }
        @Override public void draw(){
            float u = Scl.scl(1f), h = tall * u, x0 = x + (wName + 4f) * u, w = width - (wName + wCard + wChip + 12f) * u, full = 0.001f; int i = 0; for(Line l : lines) if(l.used) full = Math.max(full, Math.max(l.cpu, l.gpu));
            for(Line l : lines) if(l.used){
                float y0 = y + height - h * ++i, my = y0 + h / 2f; if(l == worst){ Draw.color(Pal.accent, 0.2f * parentAlpha); Fill.crect(x - 4f * u, y0, width + 8f * u, h); }
                Draw.color(1f, 1f, 1f, 0.25f * parentAlpha); Fill.crect(x0 - 2f * u, y0, u, h); if(gpu){ Draw.color(blue, parentAlpha); Fill.crect(x0, my + u, w * l.gpu / full, 5f * u); } Draw.color(orange, parentAlpha); Fill.crect(x0, gpu ? my - 6f * u : my - 3f * u, w * l.cpu / full, 5f * u);
            }
            Draw.reset();
        }
    }

    private static void build(){
        for(Line l : lines) l.name = Core.bundle.get("r3d.line." + l.id, l.id);
        wave = ui.hudGroup.find("infotable"); panel = new Table(((TextureRegionDrawable)Tex.whiteui).tint(0f, 0f, 0f, 0.72f)){ @Override public void draw(){ long t = Time.nanos(); super.draw(); spent += Time.nanos() - t; } }; panel.name = "r3d-meter"; panel.visible(() -> on && !ui.minimapfrag.shown()); panel.update(Meter::place); panel.margin(8f, 10f, 8f, 10f); ui.hudGroup.addChild(panel);
        panel.defaults().growX(); panel.table(t -> { speed = text(t, "", 0f, Align.left, Pal.accent); speed.setFontScale(1.5f); t.getCell(speed).height(40f).minWidth(122f).padRight(12f); pace = text(t, "", 0f, Align.left, Color.white); t.getCell(pace).height(40f).padRight(12f); t.add().growX(); t.button("@r3d.meter.copy", Icon.copySmall, Styles.flatBordert, () -> safe(Meter::copy)).size(96f, 34f).name("r3d-meter-copy"); }).row();
        panel.table(t -> {
            head1 = text(t, "", 0f, Align.left, Color.lightGray); t.add().growX(); t.image(Tex.whiteui, blue).size(8f).padRight(4f).touchable(Touchable.disabled); text(t, word("r3d.meter.gpu"), 0f, Align.right, Color.lightGray); t.table(q -> { q.right(); q.image(Tex.whiteui, orange).size(8f).padRight(4f).touchable(Touchable.disabled); text(q, word("r3d.meter.cpu"), 0f, Align.right, Color.lightGray); }).width(wChip);
        }).padTop(4f).row();
        panel.table(t -> { text(t, word("r3d.meter.all"), 0f, Align.left, Color.white); t.add().growX(); all1 = text(t, "", wCard, Align.right, Color.white); all2 = text(t, "", wChip, Align.right, Color.white); }).row();
        panel.image(Tex.whiteui, Pal.gray).height(2f).padTop(2f).padBottom(2f).touchable(Touchable.disabled).row();
        body = new Table(); body.touchable = Touchable.disabled; panel.stack(new Bars(), body).row();
        panel.image(Tex.whiteui, Pal.gray).height(2f).padTop(2f).padBottom(2f).touchable(Touchable.disabled).row();
        foot = new Label("", Styles.defaultLabel); foot.setWrap(true); foot.touchable = Touchable.disabled; panel.add(foot).width(400f).left(); sign = 0; show();
    }

    private static void show(){
        if(panel == null) return; boolean any = frames > 0; int h = 1; if(any) for(Line l : lines) if(l.used) h = h * 31 + l.id.hashCode();
        if(any && h != sign){ sign = h; body.clearChildren(); wName = 0f; for(Line l : lines) wName = Math.max(wName, new Label(l.name, Styles.defaultLabel).getPrefWidth() / Scl.scl(1f) + 6f); for(Line l : lines) if(l.used){ l.title = text(body, l.name, wName, Align.left, Color.white); body.add().growX().minWidth(wBar); l.card = text(body, "", wCard, Align.right, Color.white); l.chip = text(body, "", wChip, Align.right, Color.white); body.row(); } panel.getCell(foot).width(Math.max(wName + wBar + wCard + wChip, 400f)); } //보일 줄이 바뀔 때만 표를 다시 짠다
        speed.setText(any ? (fps < 10f ? Strings.fixed(fps, 1) : Math.round(fps)) + " FPS" : "..."); pace.setText(any ? Core.bundle.format("r3d.meter.pace", ms(frame, 1), ms(slow, 1)) : ""); head1.setText(Core.bundle.format("r3d.meter.span", Mathf.clamp(Math.round(any ? secs : 0f), 1, (int)span))); value(all1, card, any && gpu); value(all2, cpu, any);
        if(sign != 0) for(Line l : lines) if(l.used && l.title != null){ boolean w = l == worst; l.title.setColor(w ? Pal.accent : Color.white); value(l.card, l.gpu, any && gpu && l.gpu > 0f); value(l.chip, l.cpu, any); }
        String s = ""; if(any && worst != null) s = "[accent]" + Core.bundle.format(heavy ? "r3d.meter.worst1" : "r3d.meter.worst2", worst.name, Math.round((heavy ? worst.gpu / card : worst.cpu / cpu) * 100f)) + "[]\n"; if(any) s += "[lightgray]" + (solid() ? Core.bundle.format("r3d.meter.count", many(objects), many(tris)) : word("r3d.meter.flat")) + "[]"; if(why != null || soft) s += "\n[lightgray]" + word(why != null ? why : "r3d.meter.soft") + "[]"; foot.setText(s);
    }
    /** 게임의 왼쪽 위 정보판 바로 아래. 왼쪽에 편집기 판, 도움말, 게임의 성능 표시가 있으면 그 옆으로 비킨다. */
    private static void place(){
        float u = Scl.scl(1f), side = state.isEditor() ? 338f : ui.hints.shown() && ui.hudfrag.shown() && Core.settings.getBool("hints", true) || Core.settings.getBool("showperformance") ? 420f : 0f, top = wave == null ? ui.hudGroup.getHeight() - 90f * u : wave.localToAscendantCoordinates(ui.hudGroup, Tmp.v1.set(0f, 0f)).y;
        panel.pack(); panel.setPosition(side * u, Math.max(top - 8f * u - panel.getHeight(), 0f));
    }

    // ------------------------------------------------------------ 복사

    static void copy(){ Core.app.setClipboardText(text()); if(ui.hudfrag.shown) ui.showInfoToast("@r3d.meter.copied", 4f); else ui.showInfoFade("@r3d.meter.copied", 4f); }
    private static void put(StringBuilder s, String key, Object... a){ s.append(Core.bundle.format("r3d.report." + key, a)).append('\n'); }
    private static String two(float v){ return Strings.fixed(v, 2); }
    private static String shot(float v){ return v > 0f ? two(v) : "-"; } //그래픽카드 시간. 재지 않는 구간은 줄표
    private static String part(float v, float all){ return all <= 0f ? "0" : String.valueOf(Math.round(v / all * 100f)); }

    /** 붙여 넣을 글. 사용자 이름, 파일 경로, 서버 주소, 플레이어 이름은 넣지 않는다. */
    public static String text(){
        sum(); StringBuilder s = new StringBuilder(); var v = Core.graphics.getGLVersion(); Runtime r = Runtime.getRuntime(); long mb = 1 << 20; Cam3D c = Relief3D.self.cam; Scene sc = Relief3D.self.scene;
        put(s, "title"); String ver = "embedded"; try{ var lm = mods.getMod(Relief3D.class); if(lm != null) ver = lm.meta.version; else { var lm2 = mods.getMod(MirrorWorld.MirrorWorld.class); if(lm2 != null) ver = lm2.meta.version; } }catch(Throwable ignored){} put(s, "version", ver, Version.combined()); put(s, "card", v.rendererString, v.vendorString, v.getDebugVersionString()); put(s, "bc7", Gpu.pack() == Gpu.unpack ? word("r3d.report.no") : Gpu.pack() == Gpu.astc ? "ASTC" : "BC7");
        put(s, "screen", Core.graphics.getWidth() + "x" + Core.graphics.getHeight(), word(Core.graphics.isFullscreen() ? "r3d.report.full" : "r3d.report.window"), Math.round(Scl.scl(1f) * 100f), word(Core.settings.getBool("vsync") ? "r3d.report.on" : "r3d.report.off"), Core.settings.getInt("fpscap") > 240 ? word("r3d.report.none") : Core.settings.getInt("fpscap"));
        put(s, "computer", System.getProperty("os.name") + " " + System.getProperty("os.arch"), r.availableProcessors(), System.getProperty("java.version")); put(s, "memory", (r.totalMemory() - r.freeMemory()) / mb, r.totalMemory() / mb, r.maxMemory() / mb);
        put(s, "map", state.map == null ? "?" : Strings.stripColors(state.map.name()), world.width() + "x" + world.height(), Groups.build.size(), Groups.unit.size());
        if(c.on){ float d = c.dir.z < -0.02f ? -c.eye.z / c.dir.z : 0f; put(s, "camera", word(c.fly ? "r3d.report.fly" : "r3d.report.follow"), Strings.fixed((c.eye.x + c.dir.x * d) / 8f, 1), Strings.fixed((c.eye.y + c.dir.y * d) / 8f, 1), Strings.fixed(d / 8f, 1), Strings.fixed(Mathf.mod(c.yaw, 360f), 0), Strings.fixed(c.pitch, 0)); }
        else put(s, "flat", Strings.fixed(Core.camera.position.x / 8f, 1), Strings.fixed(Core.camera.position.y / 8f, 1), Strings.fixed(Core.camera.width / 8f, 0));
        StringBuilder p = new StringBuilder(); if(prefs != null) for(var q : prefs.getSettings()) if(q.name != null) p.append(p.length() == 0 ? "" : ", ").append(q.name).append('=').append(setting(q.name)); put(s, "settings", p);
        if(frames == 0) return s.toString(); s.append('\n'); put(s, "span", Strings.fixed(secs, 1), frames); put(s, "frame", Strings.fixed(fps, 1), two(frame), two(slow)); put(s, gpu ? "total" : "total0", two(cpu), two(Math.max(frame - cpu, 0f)), two(card));
        if(gpu) put(s, "check", two(card), whole > 0f ? two(whole) : "-", two(own)); else s.append(word(why)).append('\n'); if(soft) s.append(word("r3d.meter.soft")).append('\n');
        if(c.on && sc != null) put(s, "count", many(objects), many(tris), many(flats), sc.opaque.size + sc.drapes.size + sc.clear.size + sc.panes.size); if(worst != null) s.append(Core.bundle.format(heavy ? "r3d.meter.worst1" : "r3d.meter.worst2", worst.name, part(heavy ? worst.gpu : worst.cpu, heavy ? card : cpu))).append('\n');
        if(!Scene.faults.isEmpty()){ StringBuilder f = new StringBuilder(); for(var q : Scene.faults) f.append(f.length() == 0 ? "" : ", ").append(q.key).append(" x").append(q.value); put(s, "faults", f); }
        s.append('\n'); String z = gpu ? "" : "0"; put(s, "stages" + z); for(Line l : lines) if(l.used){ put(s, "line" + z, l.name, two(l.cpu), part(l.cpu, cpu), shot(l.gpu), part(l.gpu, card)); if(l.parts.size > 1) for(Stage q : l.parts) put(s, "part" + z, name(q), two(q.cpu), shot(q.gpu)); }
        String top = peaks(); if(!top.isEmpty()){ s.append('\n'); put(s, "peak", top); } return s.toString();
    }
    private static String name(Stage q){ return q.line.parts.size == 1 ? q.line.name : Core.bundle.get("r3d.lap." + q.id, q.name); }

    private static class Peak{ final float over; final String text; Peak(float over, String text){ this.over = over; this.text = text; } }
    /** 평균에 묻히는 튀는 단계: 최대가 평균의 두 배를 넘고 0.5 ms 넘게 벌어진 것을, 벌어진 차례로 다섯까지. 몇 프레임마다 한 번씩 하는 일과 가끔 끊기는 까닭을 찾는 데 쓴다 */
    private static String peaks(){
        Seq<Peak> l = new Seq<>(); for(Stage q : stages) for(boolean g : new boolean[]{true, false}){ float a = g ? q.gpu : q.cpu, m = g ? q.gpuTop : q.cpuTop; if(m > a * 2f && m > a + 0.5f) l.add(new Peak(m - a, Core.bundle.format(g ? "r3d.report.peak1" : "r3d.report.peak2", name(q), two(m)))); }
        l.sort(q -> -q.over); l.truncate(5); return l.toString(", ", q -> q.text);
    }
}
