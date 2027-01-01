package relief3d;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import mindustry.gen.*;

import static mindustry.Vars.*;

/** Core.camera 대체품. 따라가기(회전·기울기·확대)와 자유 비행을 지원하고, 화면 좌표와 월드 좌표를 3D 기준으로 바꾼다. */
public class Cam3D extends Camera{
    public final Camera3D cam = new Camera3D();
    public boolean on, fly;
    public float yaw = 0f, pitch = 52f;             //pitch: 내려다보는 각도
    public final Vec3 eye = new Vec3(), focus = new Vec3(), dir = new Vec3();
    public See see; //가려진 곳 보기가 켜져 있으면 비친 건물을 지나쳐 집는다
    public Heights heights; public float ceiling = 12f, range = 720f; //range: 그리는 거리
    private final Vec3 a = new Vec3(), b = new Vec3();

    public interface Heights{ float at(float x, float y); }

    /** 렌더링 직전에 3D 카메라를 계산. */
    public void place(){
        float sy = Mathf.sinDeg(yaw), cy = Mathf.cosDeg(yaw), sp = Mathf.sinDeg(pitch), cp = Mathf.cosDeg(pitch);
        dir.set(sy * cp, cy * cp, -sp);
        cam.fov = 45f;
        if(!fly){
            focus.set(position.x, position.y, 0f);
            float dist = Core.graphics.getHeight() / Math.max(renderer.getDisplayScale(), 0.01f) / 2f / (float)Math.tan(cam.fov / 2f * Mathf.degRad);
            eye.set(focus).mulAdd(dir, -dist);
            eye.z = Math.max(eye.z, 1.2f);
        }else{
            focus.set(eye).mulAdd(dir, 40f);
        }
        cam.near = Mathf.clamp(eye.z * 0.05f, 0.4f, 8f); cam.far = Math.max(6000f, Mathf.len(range, eye.z) * 1.05f);
        cam.resize(Core.graphics.getWidth(), Core.graphics.getHeight());
        cam.position.set(eye); cam.up.set(sy * sp, cy * sp, cp); cam.direction.set(dir);
        cam.update();
    }

    public void toggleFly(){
        fly = !fly;
        if(!fly){ pitch = Mathf.clamp(pitch, 8f, 89f); if(mobile && player != null) position.set(player); } //휴대폰에서는 유닛이 카메라를 따라오므로 카메라를 유닛에게 돌려놓는다
    }
    public void home(){ if(fly) toggleFly(); yaw = 0f; pitch = 52f; }

    // ------------------------------------------------------------ 휴대폰

    public float tapX = Float.NaN, tapY = Float.NaN, stickX, stickY; //tap: 지금 다루는 손가락의 자리, stick: 조이스틱(-1..1)
    /** 화면에서 끈 만큼 시점을 돌리고 기울인다. */
    public void swing(float dx, float dy){ float k = 150f / Core.graphics.getHeight(); if(fly){ dx = -dx; dy = -dy; } yaw += dx * k; pitch = Mathf.clamp(pitch - dy * k, fly ? -80f : 6f, 89f); }
    /** 화면 방향의 이동을 땅 위의 방향으로 바꾼다. */
    public Vec2 along(Vec2 v){ v.y /= Math.max(Mathf.sinDeg(pitch), 0.25f); return v.rotate(-yaw); }
    /** 손가락이 (x - dx, y - dy)에서 (x, y)로 옮긴 동안 그 밑의 땅이 움직인 만큼. 먼 곳을 끌 때 화면이 튀지 않도록 가운데의 네 배까지만 따라간다. */
    public void drag(float x, float y, float dx, float dy, Vec2 out){
        float k = width / Core.graphics.getWidth(), most = Mathf.len(dx, dy) * k * 4f / Math.max(Mathf.sinDeg(pitch), 0.25f); along(out.set(dx * k, dy * k));
        if(!floor(x - dx, y - dy)) return; float gx = hit.x, gy = hit.y; if(floor(x, y)) out.set(hit.x - gx, hit.y - gy).limit(most);
    }
    /** 비행 중에 두 손가락을 벌리면 바라보는 땅으로 다가가고 오므리면 물러난다. grown: 간격이 늘어난 비율 */
    public void near(float grown){ float d = dir.z < -0.05f ? -eye.z / dir.z : eye.z * 2f; eye.mulAdd(dir.z < -0.05f ? dir : b.set(0f, 0f, -1f), d * (1f - 1f / Mathf.clamp(grown, 0.8f, 1.25f))); eye.z = Mathf.clamp(eye.z, 3f, 900f); }
    private final Vec2 hit = new Vec2();
    private boolean floor(float x, float y){
        float nx = 2f * x / Core.graphics.getWidth() - 1f, ny = 2f * y / Core.graphics.getHeight() - 1f; Mat3D.prj(a.set(nx, ny, -1f), cam.invProjectionView); Mat3D.prj(b.set(nx, ny, 0.5f), cam.invProjectionView); b.sub(a).nor(); if(b.z > -0.02f) return false; float t = -a.z / b.z; hit.set(a.x + b.x * t, a.y + b.y * t); return true;
    }

    /** 마우스가 가리키는 선이 높이 z를 지나는 자리. 눈앞에서 만나지 않으면 false */
    public boolean under(float z, Vec2 out){
        float nx = 2f * Core.input.mouseX() / Core.graphics.getWidth() - 1f, ny = 2f * Core.input.mouseY() / Core.graphics.getHeight() - 1f; Mat3D.prj(a.set(nx, ny, -1f), cam.invProjectionView); Mat3D.prj(b.set(nx, ny, 0.5f), cam.invProjectionView); b.sub(a);
        float t = (z - a.z) / b.z; out.set(a.x + b.x * t, a.y + b.y * t); return t > 0f && t < 1e6f;
    }

    Unit pin; //화면에서 두드린 나는 유닛. 두드린 것을 다루는 동안에는 어디를 물어도 이 유닛의 자리로 답한다
    private final Rect body = new Rect(); private final Vec2 at = new Vec2();
    /** 떠 있는 유닛은 보이는 자리에서 고른다. 게임은 가리킨 땅에서 찾으므로 그 뒤의 땅을 짚게 된다. grow: 몸 둘레의 여유 */
    public Unit flying(float grow, Boolf<Unit> ok){
        Scene scene = Relief3D.self.scene; if(!on || scene.sprites.on) return null; Unit best = null; float near = Float.MAX_VALUE;
        for(Unit u : Groups.unit){ if(u.elevation < 0.1f || !under(u.elevation * scene.flyZ + 1.2f * scene.hs, at)) continue; u.hitbox(body); float d = Mathf.dst2(at.x, at.y, u.x, u.y); if(d < near && body.grow(grow).contains(at) && ok.get(u)){ near = d; best = u; } } return best;
    }

    public void control(){
        if(!on) return;
        boolean typing = Core.scene.hasField() || Core.scene.hasDialog() || ui.chatfrag.shown();
        if(typing) return;
        if(Core.input.keyDown(Relief3D.look)){
            yaw += Core.input.deltaX() * 0.22f;
            pitch = Mathf.clamp(pitch - Core.input.deltaY() * 0.22f, fly ? -80f : 6f, 89f);
        }
        if(fly){
            float s = (18f + Math.max(eye.z, 0f) * 1.6f) * Time.delta / 60f * 4f * (Core.input.keyDown(mindustry.input.Binding.boost) ? 3f : 1f);
            float mx = Core.input.axis(mindustry.input.Binding.moveX), my = Core.input.axis(mindustry.input.Binding.moveY);
            a.set(Mathf.cosDeg(yaw), -Mathf.sinDeg(yaw), 0f);
            eye.mulAdd(dir, my * s).mulAdd(a, (mx + stickX) * s).add(Mathf.sinDeg(yaw) * stickY * s, Mathf.cosDeg(yaw) * stickY * s, 0f); //조이스틱은 높이를 지키며 움직인다. 내려다보는 채로 밀어도 땅에 처박히지 않는다
            eye.z = Mathf.clamp(eye.z, 1.2f, 1500f);
            eye.x = Mathf.clamp(eye.x, -200f, world.unitWidth() + 200f); eye.y = Mathf.clamp(eye.y, -200f, world.unitHeight() + 200f);
            position.set(eye.x, eye.y);
        }
    }

    /** 화면 좌표를 바닥(또는 가리키는 블록 위) 좌표로. */
    @Override public Vec2 unproject(Vec2 s, float vx, float vy, float vw, float vh){
        if(!on) return super.unproject(s, vx, vy, vw, vh); if(pin != null) return s.set(pin.x, pin.y);
        //바닐라 InputHandler.tileX/tileY는 (마우스x, 0), (0, 마우스y)로 축을 하나씩 묻는다. 2D에서는 같은 답이지만 3D에서는 달라지므로 실제 마우스 위치로 되돌린다
        float rx = Core.input.mouseX(), ry = Core.input.mouseY();
        if(!Float.isNaN(tapX)){ if(s.y == 0f && s.x == tapX) s.y = tapY; else if(s.x == 0f && s.y == tapY) s.x = tapX; }
        if(mobile){ if(s.y == 0f && s.x != 0f) s.y = ry; else if(s.x == 0f && s.y != 0f) s.x = rx; } //휴대폰에서는 묻는 사이에도 손가락이 움직인다
        else if(s.y == 0f && s.x == rx) s.y = ry; else if(s.x == 0f && s.y == ry) s.x = rx;
        float nx = 2f * (s.x - vx) / vw - 1f, ny = 2f * (s.y - vy) / vh - 1f;
        Mat3D.prj(a.set(nx, ny, -1f), cam.invProjectionView);
        Mat3D.prj(b.set(nx, ny, 0.5f), cam.invProjectionView);
        b.sub(a).nor();
        float limit = Math.max(2400f, range), t = b.z < -0.0005f ? Math.min(-a.z / b.z, limit) : limit;
        if(heights != null && b.z < -0.0005f && t < limit){
            float from = Math.max((ceiling - a.z) / b.z, 0f), step = 0.6f, fx = 0f, fy = 0f; boolean veiled = false;
            for(float k = from; k < t; k += Math.max(step, k * 0.0006f)){ float x = a.x + b.x * k, y = a.y + b.y * k, z = a.z + b.z * k; if(z < heights.at(x, y)){ if(see == null || !see.through(x, y)) return s.set(x, y); if(!veiled){ veiled = true; fx = x; fy = y; } } }
            if(veiled && !see.ground(a.x + b.x * t, a.y + b.y * t)) return s.set(fx, fy);
        }
        return s.set(a.x + b.x * t, a.y + b.y * t);
    }

    /** 게임은 카메라 네모 안에서 일어난 효과만 만든다. 2D 화면 크기의 네모로는 비스듬히 멀리 보이는 곳의 연기와 폭발이 빠지므로, 게임이 계산하는 동안만 눈에 보이는 땅 전체로 넓힌다(유닛 고르기 같은 조작은 원래 네모를 쓴다). */
    public final arc.math.geom.Rect seen = new arc.math.geom.Rect(); public boolean wide;
    @Override public arc.math.geom.Rect bounds(arc.math.geom.Rect out){ return on && wide && seen.width > 0f ? out.set(seen) : super.bounds(out); }

    @Override public Vec2 project(Vec2 w, float vx, float vy, float vw, float vh){
        if(!on) return super.project(w, vx, vy, vw, vh);
        a.set(w.x, w.y, 0f);
        if((a.x - eye.x) * dir.x + (a.y - eye.y) * dir.y + (0 - eye.z) * dir.z < 1f) return w.set(-9999f, -9999f);
        Mat3D.prj(a, cam.combined);
        return w.set(vw * (a.x + 1f) / 2f + vx, vh * (a.y + 1f) / 2f + vy);
    }
}
