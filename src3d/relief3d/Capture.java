package relief3d;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.struct.*;

/** Core.batch 자리에 들어가 화면에 그리는 대신 호출을 모은다. */
public class Capture extends Batch{
    public final Seq<Cmd> cmds = new Seq<>(true, 256, Cmd.class);
    private final Seq<Cmd> pool = new Seq<>(true, 1024, Cmd.class);
    private int used;
    /** true면 아무것도 모으지 않는다(바닐라 2D 패스를 건너뛸 때). */
    public boolean mute;

    /** 한 대상(건물, 유닛 등)의 호출 묶음을 새로 시작. */
    public void begin(){
        cmds.clear(); used = 0;
        colorPacked = Color.whiteFloatBits; mixColorPacked = Color.clearFloatBits; blending = Blending.normal; z = 0;
    }

    /** 모은 것을 통째로 옮긴다. */
    public void shift(float dx, float dy){ for(Cmd c : cmds){ c.x += dx; c.y += dy; for(int i = 0; i < 24; i += 6){ c.q[i] += dx; c.q[i + 1] += dy; } } }

    private Cmd next(){
        if(used >= pool.size) pool.add(new Cmd());
        Cmd c = pool.items[used++];
        c.color = colorPacked; c.mix = mixColorPacked; c.layer = z; c.order = cmds.size; c.blend = blending; c.fan = 0;
        cmds.add(c);
        return c;
    }

    @Override protected void draw(TextureRegion r, float x, float y, float ox, float oy, float w, float h, float rot){
        if(mute || r == null || r.texture == null || w == 0 || h == 0) return;
        Cmd c = next();
        float cos = Mathf.cosDeg(rot), sin = Mathf.sinDeg(rot), dx = w / 2f - ox, dy = h / 2f - oy;
        c.rect = true; c.tex = r.texture; c.u = r.u; c.v = r.v; c.u2 = r.u2; c.v2 = r.v2;
        c.x = x + ox + cos * dx - sin * dy; c.y = y + oy + sin * dx + cos * dy; c.w = w; c.h = h;
        c.m00 = cos; c.m01 = -sin; c.m10 = sin; c.m11 = cos;
    }

    @Override protected void draw(Texture tex, float[] v, int off, int count){
        if(mute || tex == null) return;
        for(int i = off; i + 24 <= off + count; i += 24){
            Cmd c = next();
            c.tex = tex; c.rect = false;
            System.arraycopy(v, i, c.q, 0, 24);
            c.color = v[i + 2]; c.mix = v[i + 5];
            solve(c);
        }
    }

    /** 네 꼭짓점이 평행사변형이고 UV가 축에 맞으면 사각 스프라이트로 되돌린다(다리, 나무 등). */
    private void solve(Cmd c){
        float[] q = c.q; float u0 = Math.min(Math.min(q[3], q[9]), Math.min(q[15], q[21])), u1 = Math.max(Math.max(q[3], q[9]), Math.max(q[15], q[21]));
        float v0 = Math.min(Math.min(q[4], q[10]), Math.min(q[16], q[22])), v1 = Math.max(Math.max(q[4], q[10]), Math.max(q[16], q[22]));
        int bl = -1, br = -1, tl = -1;
        for(int i = 0; i < 4; i++){
            boolean left = q[i * 6 + 3] == u0, bottom = q[i * 6 + 4] == v1;
            if(left && bottom) bl = i * 6; else if(!left && bottom) br = i * 6; else if(left) tl = i * 6;
        }
        c.x = (q[0] + q[6] + q[12] + q[18]) / 4f; c.y = (q[1] + q[7] + q[13] + q[19]) / 4f;
        if(bl < 0 || br < 0 || tl < 0 || u1 <= u0 || v1 <= v0) return;
        float ax = q[br] - q[bl], ay = q[br + 1] - q[bl + 1], bx = q[tl] - q[bl], by = q[tl + 1] - q[bl + 1], w = Mathf.len(ax, ay), h = Mathf.len(bx, by);
        if(w < 0.01f || h < 0.01f || Math.abs(q[bl] + ax / 2f + bx / 2f - c.x) > 0.6f || Math.abs(q[bl + 1] + ay / 2f + by / 2f - c.y) > 0.6f) return;
        c.rect = true; c.u = u0; c.u2 = u1; c.v = v0; c.v2 = v1; c.w = w; c.h = h;
        c.m00 = ax / w; c.m10 = ay / w; c.m01 = bx / h; c.m11 = by / h;
    }

    @Override protected void draw(Runnable request){
        if(!mute) request.run();
    }
    @Override protected void flush(){}
    @Override protected void setBlending(Blending b){ blending = b; }
    @Override protected void setShader(Shader shader, boolean apply){}
    @Override protected void setProjection(Mat m){ projectionMatrix.set(m); }
    @Override protected void setTransform(Mat m){ transformMatrix.set(m); }
    @Override public void dispose(){}
}
