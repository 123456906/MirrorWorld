package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.util.*;

import java.nio.*;

/** 광선이 닿은 자리에서 튀는 불티와, 강화된 채광기로 빨려 오르는 광석 알갱이. 자리는 시간과 번호만으로 정해지므로 따로 기억할 것이 없다. 화면에서 작아질수록 수를 줄인다. */
public class Sparks{
    static final int inst = 9; //하나당 float: 꼬리3+굵기, 머리3+밝기, 색
    final Scene sc; final Cam3D cam; Shader shader; private final int quad, stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 10); private float[] a = new float[inst * 128]; private int n;

    public Sparks(Scene sc, Cam3D cam, String vert, String frag){
        this.sc = sc; this.cam = cam; shader = Gpu.shader(vert, frag); FloatBuffer b = Buffers.newFloatBuffer(8); b.put(new float[]{-1f, 0f, 1f, 0f, -1f, 1f, 1f, 1f}); Gpu.flip(b); quad = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, quad); Gl.bufferData(Gl.arrayBuffer, 32, b, Gl.staticDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
        stream = Gl.genBuffer(); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }
    void clear(){ n = 0; }
    int size(){ return n; }

    private static float rnd(int s){ s = (s ^ s >>> 16) * 0x45d9f3b; s = (s ^ s >>> 16) * 0x45d9f3b; s ^= s >>> 16; return (s & 0xffffff) / 16777216f; }
    private static final Color c = new Color(), hot = Color.valueOf("ff7a26");
    /** 이 거리에서 그릴 수. 화면 한 점이 덮는 폭이 불티만 해지면 줄인다 */
    private int count(int most, float x, float y, float z){ float px = 2f * 0.41421f / Scene.lines() * Mathf.dst(Mathf.dst(x, y, cam.eye.x, cam.eye.y), z - cam.eye.z); return px < 0.07f ? most : px < 0.8f ? Mathf.ceil(most * Mathf.lerp(1f, 0.15f, (px - 0.07f) / 0.73f)) : 0; }

    /** 닿은 자리(x y z)에서 튀는 불티. ux uy uz: 광선이 온 쪽, ore: 광석의 색, vis: 투명도 */
    void burst(int seed, float x, float y, float z, float ux, float uy, float uz, Color ore, float vis, boolean strong){
        if(vis < 0.02f) return; float T = (Time.time / 60f) % 4096f; int most = count(strong ? 32 : 24, x, y, z);
        for(int i = 0; i < most; i++){ //솟구쳤다가 공기에 느려지며 떨어지고, 식으면서 하양에서 주황으로 어두워진다
            int k = seed * 8191 + i * 131; float rate = 1.5f + 1.6f * rnd(k), age = T * rate + rnd(k + 1); int born = (int)age; float life = age - born, tau = life / rate; k = k * 31 + born * 7919;
            float an = 360f * rnd(k + 2), out = 0.35f + 0.75f * rnd(k + 3), dx = Mathf.cosDeg(an) * out + ux * 0.45f, dy = Mathf.sinDeg(an) * out + uy * 0.45f, dz = 0.70f + uz * 0.45f, l = (float)Math.sqrt(dx * dx + dy * dy + dz * dz), sp = (15f + 32f * (float)Math.pow(rnd(k + 4), 1.6)) / l, slow = (float)Math.exp(-2.2f * tau), far = sp * (1f - slow) / 2.2f;
            float px = x + dx * far, py = y + dy * far, pz = z + dz * far - 17f * tau * tau; if(pz < 0.15f) continue; float vx = dx * sp * slow, vy = dy * sp * slow, vz = dz * sp * slow - 34f * tau, v = Math.max((float)Math.sqrt(vx * vx + vy * vy + vz * vz), 0.01f), len = Mathf.clamp(v * 0.085f, 0.4f, 3.4f) / v;
            c.set(ore).lerp(hot, 0.45f).mul(1.2f); c.a = vis * (1f - life * life); put(px - vx * len, py - vy * len, pz - vz * len, px, py, pz, (0.12f + 0.15f * rnd(k + 5)) * (1f - 0.4f * life), 1.7f * (1f - Mathf.clamp((life - 0.08f) / 0.6f) * 0.55f), c.toFloatBits());
        }
    }
    /** 광선을 감아 돌며 채광기 쪽으로 빨려 오르는 알갱이. a: 시작점(채광기), b: 닿은 자리, r: 색 띠의 반지름 */
    void rise(int seed, float ax, float ay, float az, float bx, float by, float bz, float r, Color ore, float vis){
        if(vis < 0.02f) return; float T = (Time.time / 60f) % 4096f, L = (float)Math.sqrt(Mathf.dst2(ax, ay, bx, by) + (az - bz) * (az - bz)); if(L < 4f) return; float x = (bx - ax) / L, y = (by - ay) / L, z = (bz - az) / L, h = Math.max(Mathf.len(x, y), 0.01f), sx = y / h, sy = -x / h, tx = -sy * z, ty = sx * z, tz = x * sy - y * sx; int most = count(7, bx, by, bz);
        for(int i = 0; i < most; i++){
            int k = seed * 8191 + i * 257 + 77; float go = (T * (0.55f + 0.35f * rnd(k)) + rnd(k + 1)) % 1f, spin = 4f + 3f * rnd(k + 2), an = 6.2831853f * rnd(k + 3) + T * spin, R = r * (1.1f + rnd(k + 4)) * Mathf.sin(3.14159265f * Math.min(go * 1.15f, 1f)), co = (float)Math.cos(an), si = (float)Math.sin(an);
            float px = bx + (ax - bx) * go + (sx * co + tx * si) * R, py = by + (ay - by) * go + (sy * co + ty * si) * R, pz = bz + (az - bz) * go + tz * si * R, vx = -x * L * 0.72f + (tx * co - sx * si) * R * spin, vy = -y * L * 0.72f + (ty * co - sy * si) * R * spin, vz = -z * L * 0.72f + tz * co * R * spin, v = Math.max((float)Math.sqrt(vx * vx + vy * vy + vz * vz), 0.01f), len = 1.6f * (1f - go * 0.5f) / v;
            c.set(ore).mul(1.25f); c.a = vis; put(px - vx * len, py - vy * len, pz - vz * len, px, py, pz, 0.17f * (1f - go * 0.4f), 1.3f, c.toFloatBits());
        }
    }
    private void put(float x1, float y1, float z1, float x2, float y2, float z2, float w, float lit, float color){
        if((n + 1) * inst > a.length) a = java.util.Arrays.copyOf(a, a.length * 2); int i = n++ * inst; a[i] = x1; a[i + 1] = y1; a[i + 2] = z1; a[i + 3] = w; a[i + 4] = x2; a[i + 5] = y2; a[i + 6] = z2; a[i + 7] = lit; a[i + 8] = color;
    }

    void upload(){
        if(n == 0) return; if(buf.capacity() < n * inst) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(n * inst)); Gpu.clear(buf); buf.put(a, 0, n * inst); Gpu.flip(buf); Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, n * inst * 4, buf, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }
    void draw(boolean glow){
        if(n == 0) return; Shader s = shader; s.bind(); s.setUniformMatrix4("u_proj", cam.cam.combined.val); s.setUniformf("u_eye", cam.eye.x, cam.eye.y, cam.eye.z); s.setUniformf("u_pix", 2f * 0.41421f / Scene.lines()); s.setUniformf("u_glow", glow ? 1f : 0f);
        Gl.depthMask(false); Gl.enable(Gl.depthTest); Gl.depthFunc(Gl.lequal); Puffs.over.apply(); Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        int p = s.getAttributeLocation("a_quad"); Gl.bindBuffer(Gl.arrayBuffer, quad); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 2, Gl.floatV, false, 8, 0);
        Gl.bindBuffer(Gl.arrayBuffer, stream); String[] names = {"i_a", "i_b", "i_col"}; for(int k = 0; k < 3; k++){ int l = s.getAttributeLocation(names[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); if(k == 2) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, 32); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, k * 16); }
        Core.gl30.glDrawArraysInstanced(Gl.triangleStrip, 0, 4, n); Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Blending.normal.apply();
    }
}
