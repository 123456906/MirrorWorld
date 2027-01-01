package relief3d;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.layout.*;
import mindustry.gen.*;
import mindustry.ui.*;

import static mindustry.Vars.*;

/** 휴대폰 화면에 얹는 조작: 가장자리의 작은 단추(설정 r3d-button), 시점을 돌리는 원판(r3d-turn), 이동 조이스틱(r3d-stick). */
final class Palm{
    private final Cam3D cam; private final Sprites sprites; private boolean open;

    Palm(Cam3D cam, Sprites sprites){ this.cam = cam; this.sprites = sprites; }

    private static boolean on(String name, boolean def){ return Core.settings.getBool(name, def); }
    private static boolean clear(){ return state.isGame() && ui.hudfrag.shown && !ui.minimapfrag.shown() && !ui.consolefrag.shown(); }

    void build(){
        ui.hudGroup.fill(t -> {
            t.name = "r3d-button"; t.left(); t.visible(() -> { boolean v = clear() && on("r3d-button", true); if(!v || !open) sprites.hold = false; return v; }); //누른 채 숨으면 떼는 것을 알 수 없다
            t.table(Styles.black5, q -> q.button(Icon.eye, Styles.clearNonei, () -> open = !open).size(46f).checked(b -> open));
            t.table(Styles.black5, q -> {
                q.defaults().size(156f, 46f).left(); q.visible(() -> open);
                row(q, Icon.box, () -> Core.bundle.get(cam.on ? "r3d.touch.flat" : "r3d.touch.solid"), () -> Core.settings.put("r3d-on", !on("r3d-on", true))); q.row();
                row(q, Icon.refresh, () -> Core.bundle.get("r3d.touch.home"), cam::home); q.row();
                var hold = row(q, Icon.fileImage, () -> Core.bundle.get("r3d.touch.sprites"), () -> {}); hold.update(() -> sprites.hold = hold.isPressed()); //누르고 있는 동안만
            });
        });
        Disc look = new Disc((x, y, first) -> { if(!first) cam.swing(x, y); }, false), move = new Disc(null, true);
        look.visible(() -> clear() && cam.on && !Touch3D.fingers()); move.visible(() -> { boolean v = clear() && cam.on && on("r3d-stick", false); if(!v) cam.stickX = cam.stickY = 0f; return v; });
        look.update(() -> place(look, true)); move.update(() -> { place(move, false); float k = move.visible ? move.knob.len() : 0f; cam.stickX = move.knob.x * k; cam.stickY = move.knob.y * k; if(!cam.fly && !move.knob.isZero(0.15f) && cam.on && !control.input.logicCutscene){ cam.toggleFly(); ui.showInfoToast("@r3d.fly.touch", 4f); } });
        ui.hudGroup.addChild(look); ui.hudGroup.addChild(move);
        ui.hudGroup.fill(t -> { t.name = "r3d-land"; t.bottom().left(); t.visible(() -> move.visible && cam.fly); t.button(Icon.undo, Styles.cleari, cam::home).size(46f).update(b -> t.setTranslation(move.x + move.getWidth() + Scl.scl(4f), move.y)); });
    }
    private static arc.scene.ui.Button row(Table t, Drawable icon, Prov<CharSequence> name, Runnable run){
        return t.button(b -> { b.left(); b.image(icon).size(28f).padLeft(8f).padRight(8f); b.label(name).left().growX().wrap().get().setFontScale(0.85f); }, Styles.cleart, run).get();
    }

    /** 원판의 자리. 세로 화면에서는 아래의 건설 목록과 그 위에 뜨는 설명을 비켜 올리고, 가로 화면에서는 명령 단추와 건설 목록 사이에 둔다. */
    private static void place(Disc d, boolean right){
        float w = ui.hudGroup.getWidth(), h = ui.hudGroup.getHeight(), s = Scl.scl(1f), size = 124f * s, gap = 12f * s; d.setSize(size); boolean tall = h > w;
        d.setPosition(right ? tall ? w - size - gap : w - size - 330f * s : tall ? gap : 172f * s, tall ? (right ? 460f : 330f) * s : gap);
    }

    interface Drag{ void get(float x, float y, boolean first); }
    /** 누른 채 끄는 원판. stick이면 손잡이가 가운데로 돌아오는 조이스틱이다. */
    static class Disc extends Element{
        final Vec2 knob = new Vec2(); private final Drag drag; private final boolean stick; private boolean held; private float lx, ly;
        Disc(Drag drag, boolean stick){
            this.drag = drag; this.stick = stick; touchable = Touchable.enabled;
            addListener(new InputListener(){
                @Override public boolean touchDown(InputEvent e, float x, float y, int pointer, KeyCode button){ if(held) return false; held = true; lx = x; ly = y; follow(x, y); return true; }
                @Override public void touchDragged(InputEvent e, float x, float y, int pointer){ if(Disc.this.drag != null) Disc.this.drag.get(x - lx, y - ly, false); lx = x; ly = y; follow(x, y); }
                @Override public void touchUp(InputEvent e, float x, float y, int pointer, KeyCode button){ held = false; knob.setZero(); }
            });
        }
        private void follow(float x, float y){ knob.set(x - width / 2f, y - height / 2f).scl(2f / (width * 0.72f)).limit(1f); }
        @Override public Element hit(float x, float y, boolean touch){ return super.hit(x, y, touch) != null && Mathf.within(x, y, width / 2f, height / 2f, width / 2f) ? this : null; }
        @Override public void act(float delta){ super.act(delta); if(!visible && held){ held = false; knob.setZero(); } }
        @Override public void draw(){
            float cx = x + width / 2f, cy = y + height / 2f, r = width / 2f, s = Scl.scl(1f); Draw.color(0f, 0f, 0f, 0.32f * parentAlpha); Fill.circle(cx, cy, r); Lines.stroke(2.5f * s, Color.white); Draw.alpha((held ? 0.75f : 0.4f) * parentAlpha); Lines.circle(cx, cy, r - 2f * s);
            if(stick) for(int i = 0; i < 4; i++){ float a = i * 90f; Fill.poly(cx + Angles.trnsx(a, r * 0.78f), cy + Angles.trnsy(a, r * 0.78f), 3, 7f * s, a); } else{ Lines.arc(cx, cy, r * 0.62f, 0.30f, 36f); Lines.arc(cx, cy, r * 0.62f, 0.30f, 216f); }
            Draw.color(1f, 1f, 1f, (held ? 0.85f : 0.5f) * parentAlpha); Fill.circle(cx + knob.x * r * 0.62f, cy + knob.y * r * 0.62f, r * 0.26f); Draw.reset();
        }
    }
}
