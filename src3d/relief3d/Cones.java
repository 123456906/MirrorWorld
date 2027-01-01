package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;

import java.nio.*;

/** 건설 광선을 입체로 그린다. 게임은 유닛의 앞머리에서 짓는 자리의 두 모서리까지 부채꼴을 눕혀 그린다. 그 부채꼴에서 꼭대기와 짓는 자리를 되찾아, 유닛에서 짓는 자리로 퍼지는 네모뿔 모양의 빛으로 바꾼다. */
public class Cones{
    static final int inst = 9; //광선당 float: 꼭대기3+밑면 한 변의 절반, 밑면의 가운데3+씨앗, 색
    final Scene sc; final Cam3D cam; Shader shader; private final int cube, stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 8);
    private float[] a = new float[inst * 16]; private long[] order = new long[16]; private int n; public boolean on, full; //full: 입체로 그릴지. 아니면 두 선만 유닛에서 짓는 자리까지 잇는다

    public Cones(Scene sc, Cam3D cam, String vert, String frag){
        this.sc = sc; this.cam = cam; Twins.now.add(vert, frag, s -> shader = s); cube = Waves.cube(); stream = Gl.genBuffer(); IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }
    public void clear(){ n = 0; on = !sc.sprites.on; full = Core.settings.getBool("r3d-fx", true); }
    public boolean isEmpty(){ return n == 0; }
    int size(){ return n; }

    private final float[] e1 = new float[4], e2 = new float[4];
    /** 가는 선이면 두 끝을 되찾는다. 게임은 선의 두 끝을 굵기의 절반만큼 더 길게 그린다 */
    private boolean ends(Cmd c, float[] o){
        if(!Scene.plain(c)) return false; float[] p = sc.corners(c); float l1 = Mathf.dst(p[0], p[1], p[2], p[3]), l2 = Mathf.dst(p[2], p[3], p[4], p[5]); if(Math.max(l1, l2) < Math.min(l1, l2) * 2.5f) return false; boolean x = l1 > l2; float l = Math.max(l1, l2), cut = Math.min(l1, l2) * 0.5f / l;
        float ax = (p[0] + p[x ? 6 : 2]) / 2f, ay = (p[1] + p[x ? 7 : 3]) / 2f, bx = (p[4] + p[x ? 2 : 6]) / 2f, by = (p[5] + p[x ? 3 : 7]) / 2f; o[0] = Mathf.lerp(ax, bx, cut); o[1] = Mathf.lerp(ay, by, cut); o[2] = Mathf.lerp(bx, ax, cut); o[3] = Mathf.lerp(by, ay, cut); return true;
    }
    /** at번째부터 이어지는 선 두 개가 한 부채꼴이면 네모뿔로 바꾸고 쓴 그림의 수를 준다. alt: 유닛의 높이 */
    int take(Object owner, Seq<Cmd> cs, int at, float alt){
        if(!on) return 0; Cmd c = cs.items[at]; float half = 0f;
        if(!ends(c, e1)){ if(Scene.plain(c)){ float[] p = sc.corners(c); half = Mathf.dst(p[0], p[1], p[2], p[3]) / 2f; if(Math.abs(Mathf.dst(p[2], p[3], p[4], p[5]) / 2f - half) > 0.1f) return 0; if(half < 3.2f && owner instanceof Unit) return 1; sc.level(c, sc.surface(c.x, c.y) + 0.15f, 0.45f); return 1; } return 0; } //유닛 앞머리의 작은 네모는 꼭대기의 빛이 대신하고, 짓는 자리를 덮는 네모는 눕힌다
        if(at + 1 >= cs.size || cs.items[at + 1].layer != c.layer || !ends(cs.items[at + 1], e2)) return 0;
        int i = 0, j = 0; float best = 1e9f; for(int k = 0; k < 4; k++){ float d = Mathf.dst(e1[k / 2 * 2], e1[k / 2 * 2 + 1], e2[k % 2 * 2], e2[k % 2 * 2 + 1]); if(d < best){ best = d; i = k / 2 * 2; j = k % 2 * 2; } } if(best > 0.3f) return 0;
        float ax = e1[i], ay = e1[i + 1], px = e1[2 - i], py = e1[3 - i], qx = e2[2 - j], qy = e2[3 - j], dx = Math.abs(px - qx), dy = Math.abs(py - qy), x = (px + qx) / 2f, y = (py + qy) / 2f; half = Math.max(dx, dy) / 2f; if(half < 1f) return 0;
        if(Math.abs(dx - dy) > half){ if(dx < dy) x += Math.signum(x - ax) * half; else y += Math.signum(y - ay) * half; } //두 모서리가 이웃한 것이면 짓는 자리는 그 너머에 있다
        float s = owner instanceof Unit ? sc.under(ax, ay) : Float.NaN, z = Float.isNaN(s) ? alt + 1.4f : Mathf.lerp(alt, s, 0.45f); if(!full){ sc.streak(c, ax, ay, z, px, py, 0.3f, 0.5f); sc.streak(cs.items[at + 1], ax, ay, z, qx, qy, 0.3f, 0.5f); return 2; } add(ax, ay, z, x, y, 0.2f, half, c.rect ? c.color : c.q[2]); return 2;
    }
    private void add(float ax, float ay, float az, float x, float y, float z, float half, float color){
        float mx = (ax + x) / 2f, my = (ay + y) / 2f, mz = (az + z) / 2f; if(!cam.cam.frustum.containsSphere(mx, my, mz, (float)Math.sqrt(Mathf.dst2(ax, ay, x, y) + az * az) / 2f + half * 1.5f)) return;
        if((n + 1) * inst > a.length) a = java.util.Arrays.copyOf(a, a.length * 2); if(n >= order.length) order = java.util.Arrays.copyOf(order, order.length * 2); int i = n * inst; float dim = sc.see.thin(x, y);
        a[i] = ax; a[i + 1] = ay; a[i + 2] = az; a[i + 3] = half; a[i + 4] = x; a[i + 5] = y; a[i + 6] = z; a[i + 7] = 0f; a[i + 8] = dim < 1f ? Scene.fade(color, dim) : color; order[n++] = (long)Float.floatToIntBits(Mathf.dst2(mx, my, cam.eye.x, cam.eye.y)) << 32 | i;
    }
    void upload(){
        if(n == 0) return; java.util.Arrays.sort(order, 0, n); if(buf.capacity() < n * inst) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(n * inst)); Gpu.clear(buf); for(int k = n - 1; k >= 0; k--) buf.put(a, (int)order[k], inst); Gpu.flip(buf);
        Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, n * inst * 4, buf, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }
    /** w h: 지금 그리는 화면의 크기. glow: 번짐 화면에 빛만 더한다 */
    void draw(int w, int h, boolean glow){
        if(n == 0) return; Shader s = shader; s.bind(); sc.common(s); s.setUniformi("u_zbuf", 7); s.setUniformf("u_lens", cam.cam.near, cam.cam.far, 1f / w, 1f / h); s.setUniformf("u_front", cam.dir.x, cam.dir.y, cam.dir.z); s.setUniformf("u_glow", glow ? 1f : 0f); s.setUniformf("u_pix", 2f * 0.41421f / Scene.lines()); s.setUniformf("u_dark", sc.airVeil); s.setUniformf("u_tick", Time.time % 100000f);
        Gl.depthMask(false); Gl.disable(Gl.depthTest); Puffs.over.apply(); Gl.enable(Gl.cullFace); Gl.cullFace(Gl.front); Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        int p = s.getAttributeLocation("a_pos"); Gl.bindBuffer(Gl.arrayBuffer, cube); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 3, Gl.floatV, false, 12, 0);
        Gl.bindBuffer(Gl.arrayBuffer, stream); String[] names = {"i_a", "i_b", "i_col"}; for(int k = 0; k < 3; k++){ int l = s.getAttributeLocation(names[k]); if(l < 0) continue; Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); if(k == 2) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, 32); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, k * 16); }
        Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, 36, n); Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0); Gl.cullFace(Gl.back); Gl.disable(Gl.cullFace); Gl.enable(Gl.depthTest); Blending.normal.apply();
    }
}
