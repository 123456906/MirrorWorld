package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.entities.*;
import mindustry.entities.bullet.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.blocks.defense.turrets.*;

import java.nio.*;

/** 공격 레이저(랜서, 멜트다운, 코르부스 등)를 입체로 그린다. 게임은 색이 다른 띠를 겹쳐 눕혀 그린다. 길이, 굵기, 끝의 뾰족함, 색, 시간에 따른 변화는 게임의 식을 그대로 쓴다 */
public class Rays{
    static final int inst = 19; //광선당 float: 시작점3+바깥 반지름, 끝점3+뾰족한 끝의 길이, 심과 색 띠의 비율, 옆 가시의 길이와 반폭, 뒤쪽 길이, 씨앗, 지난 정도(이어지는 광선은 -1), 가시의 각도, 색 셋
    final Scene sc; final Cam3D cam; Shader brief, steady; private final int cube, stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 9);
    private float[] a = new float[inst * 32]; private long[] order = new long[32]; private int n, held; private boolean on; private float rise; //나는 유닛을 노릴 때의 기울기
    private final ObjectMap<Class<?>, Boolean> plain = new ObjectMap<>();

    Rays(Scene sc, Cam3D cam, String vert, String frag){
        this.sc = sc; this.cam = cam; Twins.now.add(vert, frag, s -> brief = s); Twins.now.add(vert, "#define FLOW\n" + frag, s -> steady = s); cube = Waves.cube(); stream = Gl.genBuffer(); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }
    void clear(){ n = held = 0; on = !sc.sprites.on && Core.settings.getBool("r3d-fx", true); }
    boolean isEmpty(){ return n == 0; }

    /** 그리는 방법을 바꾼 다른 모드의 레이저는 건드리지 않는다 */
    private boolean plain(BulletType t, Class<?> base){
        Boolean b = plain.get(t.getClass()); if(b == null){ try{ b = t.getClass().getMethod("draw", Bullet.class).getDeclaringClass() == base; }catch(Throwable e){ b = false; } plain.put(t.getClass(), b); } return b;
    }
    /** 레이저면 입체로 적고 true. from: 쏘는 자리의 높이, to: 끝의 높이. 포탑이 나는 유닛을 노리면 광선이 그 몸을 지나게 한다 */
    boolean shoot(Bullet b, float from, float to){
        if(!on) return false; float dx = Mathf.cosDeg(b.rotation()), dy = Mathf.sinDeg(b.rotation()); rise = Float.NaN;
        if(b.owner instanceof Unit u) from = Math.max(from, sc.belly(u)); else if(b.owner instanceof Turret.TurretBuild t && t.target instanceof Unit u && u.isFlying() && b.within(t, t.block.size * 8f)) rise = (sc.belly(u) - from) / Math.max(b.dst(u), 8f);
        if(b.type instanceof LaserBulletType t && t.colors.length > 0 && plain(t, LaserBulletType.class)){
            float len = b.fdata * Mathf.curve(b.fin(), 0f, 0.2f), f = t.lengthFalloff, r = t.width * f * b.fout() / 2f; int m = t.colors.length;
            Drawf.light(b.x, b.y, b.x + dx * len * 1.1f, b.y + dy * len * 1.1f, t.width * 1.4f * b.fout(), t.colors[0], 0.6f);
            if(r > 0.01f) add(b, from, to, dx, dy, len, r, t.width * (f * 2f + 0.5f), 0f, Mathf.pow(f, m - 1), Mathf.pow(f, Math.max(m - 2, 0)), t.sideLength, t.sideWidth * r, Mathf.cosDeg(t.sideAngle), b.fin(), t.colors);
            return true;
        }
        if(b.type instanceof ContinuousLaserBulletType t && t.colors.length > 0 && plain(t, ContinuousLaserBulletType.class)){
            float fout = Mathf.clamp(b.time > b.lifetime - t.fadeTime ? 1f - (b.time - (t.lifetime - t.fadeTime)) / t.fadeTime : 1f), real = Damage.findLength(b, t.length * fout, t.laserAbsorb, t.pierceCap); int m = t.colors.length;
            float r = (t.width + Mathf.absin(Time.time, t.oscScl, t.oscMag)) * fout * t.strokeFrom / 2f, body = Math.max(0f, real - t.frontLength);
            Drawf.light(b.x, b.y, b.x + dx * real * 1.1f, b.y + dy * real * 1.1f, t.lightStroke, t.lightColor, t.lightOpacity);
            if(r > 0.01f) add(b, from, to, dx, dy, body, r, t.frontLength, t.backLength, t.strokeTo / t.strokeFrom, Mathf.lerp(t.strokeFrom, t.strokeTo, Math.max(m - 2, 0) / Math.max(m - 1f, 1f)) / t.strokeFrom, 0f, 0f, 0f, -1f, t.colors);
            return true;
        }
        if(b.type instanceof ContinuousFlameBulletType t && t.colors.length > 0 && plain(t, ContinuousFlameBulletType.class)){ //불길(서블리메이트)
            float in = b.fin(t.lengthInterp), real = Damage.findLength(b, t.length * in, t.laserAbsorb, t.pierceCap); Drawf.light(b.x, b.y, b.x + dx * real * 1.1f, b.y + dy * real * 1.1f, t.lightStroke, t.lightColor, t.lightOpacity);
            sc.bolts.jet(b, t, from, Float.isNaN(rise) ? (to - from) / Math.max(real, 8f) : rise, real, in); return true;
        }
        return false;
    }
    private void add(Bullet b, float from, float to, float dx, float dy, float len, float r, float tip, float back, float core, float band, float side, float half, float cos, float age, Color[] cs){
        float all = len + tip; if(!Float.isNaN(rise)) to = from + rise * all; float z2 = Mathf.lerp(from, to, all < 1f ? 0f : len / all), x2 = b.x + dx * len, y2 = b.y + dy * len;
        if(!cam.cam.frustum.containsSphere(b.x + dx * all / 2f, b.y + dy * all / 2f, (from + to) / 2f, all / 2f + back + Math.max(side, r * 4f))) return;
        if((n + 1) * inst > a.length) a = java.util.Arrays.copyOf(a, a.length * 2); if(n >= order.length) order = java.util.Arrays.copyOf(order, order.length * 2); int i = n * inst; float dim = sc.see.thin(b.x + dx * all / 2f, b.y + dy * all / 2f);
        a[i] = b.x; a[i + 1] = b.y; a[i + 2] = from; a[i + 3] = r; a[i + 4] = x2; a[i + 5] = y2; a[i + 6] = z2; a[i + 7] = tip; a[i + 8] = core; a[i + 9] = band; a[i + 10] = side; a[i + 11] = half; a[i + 12] = back; a[i + 13] = b.id * 0.6180339f % 1f; a[i + 14] = age; a[i + 15] = cos;
        int m = cs.length; a[i + 16] = cs[0].toFloatBits(); a[i + 17] = Tmp.c2.set(cs[Math.max(m - 2, 0)]).a(dim).toFloatBits(); a[i + 18] = cs[m - 1].toFloatBits();
        float mx = b.x + dx * all / 2f, my = b.y + dy * all / 2f; if(age < 0f) held++; order[n++] = (age < 0f ? Long.MIN_VALUE : 0L) | (long)Float.floatToIntBits(Mathf.dst2(mx, my, cam.eye.x, cam.eye.y)) << 32 | i;
    }
    void upload(){
        if(n == 0) return; java.util.Arrays.sort(order, 0, n); if(buf.capacity() < n * inst) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(n * inst)); Gpu.clear(buf); for(int k = n - 1; k >= 0; k--) buf.put(a, (int)order[k], inst); Gpu.flip(buf);
        Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, n * inst * 4, buf, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }
    /** held: 이어지는 광선의 수. 정렬하면 줄의 뒤쪽에 모이고 셰이더가 다르다 */
    void draw(int w, int h, boolean glow){
        if(n == 0) return; Gl.activeTexture(Gl.texture0 + 12); Gl.bindTexture(Puffs.tex3d, sc.puffs.noise); Gl.activeTexture(Gl.texture0); Gl.depthMask(false); Gl.disable(Gl.depthTest); Puffs.over.apply(); Gl.enable(Gl.cullFace); Gl.cullFace(Gl.front); Core.gl30.glBindVertexArray(vao);
        if(n > held) draw(brief, 0, n - held, w, h, glow); if(held > 0) draw(steady, n - held, held, w, h, glow);
        Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Gl.cullFace(Gl.back); Gl.disable(Gl.cullFace); Gl.enable(Gl.depthTest); Blending.normal.apply();
    }
    private static final String[] names = {"i_a", "i_b", "i_c", "i_d", "i_out", "i_band", "i_core"};
    private void draw(Shader s, int from, int count, int w, int h, boolean glow){
        s.bind(); sc.common(s); s.setUniformi("u_zbuf", 7); s.setUniformi("u_noise", 12); s.setUniformf("u_lens", cam.cam.near, cam.cam.far, 1f / w, 1f / h); s.setUniformf("u_front", cam.dir.x, cam.dir.y, cam.dir.z); s.setUniformf("u_glow", glow ? 1f : 0f); s.setUniformf("u_pix", 2f * 0.41421f / Scene.lines()); s.setUniformf("u_dark", sc.airVeil); s.setUniformf("u_clock", (Time.time / 60f) % 4096f);
        for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i); int p = s.getAttributeLocation("a_pos"), at = from * inst * 4; Gl.bindBuffer(Gl.arrayBuffer, cube); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 3, Gl.floatV, false, 12, 0);
        Gl.bindBuffer(Gl.arrayBuffer, stream); for(int k = 0; k < 7; k++){ int l = s.getAttributeLocation(names[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); if(k > 3) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, at + 64 + (k - 4) * 4); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, at + k * 16); }
        Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, 36, count);
    }
}
