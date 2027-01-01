package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;

import java.nio.*;

/** 건물 속 유체와 바닥에 고인 유체. 네모(또는 웅덩이) 하나가 물결치는 격자 하나다. */
public class Fluids{
    static final int inst = 21, cells = 8;
    /** 고임, 곧은 관, 굽은 관, 웅덩이, 기체 */
    static final int still = 0, straight = 1, bend = 2, puddle = 3, gas = 4;
    /** 모양을 정하는 그림(없으면 네모 전체)별 묶음 */
    private static class Batch{ Texture mask; final FloatSeq data = new FloatSeq(); int offset, from, since; }
    private final Seq<Batch> batches = new Seq<>();
    Shader shader; private final int grid, count, stream, vao; private FloatBuffer buf = Buffers.newFloatBuffer(1 << 14);

    public Fluids(String vert, String frag){
        Twins.now.add(vert, frag, s -> shader = s);
        count = cells * cells * 6; FloatBuffer b = Buffers.newFloatBuffer(count * 2);
        for(int y = 0; y < cells; y++) for(int x = 0; x < cells; x++) for(int k : new int[]{0, 1, 3, 3, 2, 0}) b.put((x + k % 2) / (float)cells).put((y + k / 2) / (float)cells);
        Gpu.flip(b); grid = Gl.genBuffer(); stream = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, grid); Gl.bufferData(Gl.arrayBuffer, count * 8, b, Gl.staticDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
        IntBuffer i = Buffers.newIntBuffer(1); Core.gl30.glGenVertexArrays(1, i); vao = i.get(0);
    }

    public void clear(){ for(Batch b : batches) b.data.clear(); }
    public boolean isEmpty(){ for(Batch b : batches) if(!b.data.isEmpty()) return false; return true; }

    public void add(Texture mask, float x, float y, float z, float amp, float m00, float m01, float m10, float m11, float u, float v, float u2, float v2, float dx, float dy, int type, float cx, float cy, float curve, float lum, float color){
        Batch b = null; for(Batch o : batches) if(o.mask == mask) b = o; if(b == null){ batches.add(b = new Batch()); b.mask = mask; } 
        FloatSeq d = b.data; d.ensureCapacity(inst); float[] a = d.items; int i = d.size;
        a[i] = x; a[i + 1] = y; a[i + 2] = z; a[i + 3] = amp; a[i + 4] = m00; a[i + 5] = m01; a[i + 6] = m10; a[i + 7] = m11; a[i + 8] = u; a[i + 9] = v; a[i + 10] = u2; a[i + 11] = v2;
        a[i + 12] = dx; a[i + 13] = dy; a[i + 14] = type; a[i + 15] = type == straight || type == bend ? 1f : -1f; a[i + 16] = cx; a[i + 17] = cy; a[i + 18] = curve; a[i + 19] = lum; a[i + 20] = color; d.size = i + inst;
    }

    /** 먼 건물 속 유체를 적어 둔 것 */
    static class Kept{ final Seq<Batch> batch = new Seq<>(); final IntSeq size = new IntSeq(); final FloatSeq data = new FloatSeq(); void clear(){ batch.clear(); size.clear(); data.clear(); } }
    void note(){ for(Batch b : batches) b.since = b.data.size; }
    /** note 뒤에 넣은 것을 적어 둔다. */
    void keep(Kept k){ k.clear(); for(Batch b : batches){ int n = b.data.size - b.since; if(n > 0){ k.batch.add(b); k.size.add(n); k.data.addAll(b.data.items, b.since, n); } } }
    void again(Kept k){ for(int i = 0, o = 0; i < k.batch.size; i++){ int n = k.size.items[i]; k.batch.get(i).data.addAll(k.data.items, o, n); o += n; } }

    /** mark 뒤에 넣은 유체를 옅게 한다(비친 건물 속 유체). */
    public void mark(){ for(Batch b : batches) b.from = b.data.size; }
    public void thin(float m){ for(Batch b : batches) for(int i = b.from + inst - 1; i < b.data.size; i += inst) b.data.items[i] = Scene.fade(b.data.items[i], m); }

    public void upload(){
        int n = 0; for(Batch b : batches) n += b.data.size; if(n == 0) return;
        if(buf.capacity() < n) buf = Buffers.newFloatBuffer(Mathf.nextPowerOfTwo(n)); Gpu.clear(buf); int o = 0;
        for(Batch b : batches){ b.offset = o; buf.put(b.data.items, 0, b.data.size); o += b.data.size; } Gpu.flip(buf);
        Gl.bindBuffer(Gl.arrayBuffer, stream); Gl.bufferData(Gl.arrayBuffer, n * 4, buf, Gl.streamDraw); Gl.bindBuffer(Gl.arrayBuffer, 0);
    }

    /** 셰이더는 이미 묶여 있어야 한다. */
    public void draw(){
        Core.gl30.glBindVertexArray(vao); for(int i = 0; i < 16; i++) Gl.disableVertexAttribArray(i);
        int p = shader.getAttributeLocation("a_pos"); String[] names = {"i_a", "i_m", "i_uv", "i_f", "i_g", "i_col"};
        for(Batch b : batches){
            if(b.data.isEmpty()) continue;
            shader.setUniformf("u_mask", b.mask == null ? 0f : 1f); if(b.mask != null) b.mask.bind(0);
            Gl.bindBuffer(Gl.arrayBuffer, grid); Gl.enableVertexAttribArray(p); Core.gl30.glVertexAttribDivisor(p, 0); Gl.vertexAttribPointer(p, 2, Gl.floatV, false, 8, 0);
            Gl.bindBuffer(Gl.arrayBuffer, stream);
            for(int k = 0; k < 6; k++){
                int l = shader.getAttributeLocation(names[k]); if(l < 0) continue;
                Gl.enableVertexAttribArray(l); Core.gl30.glVertexAttribDivisor(l, 1); int off = b.offset * 4 + k * 16;
                if(k == 5) Gl.vertexAttribPointer(l, 4, Gl.unsignedByte, true, inst * 4, off); else Gl.vertexAttribPointer(l, 4, Gl.floatV, false, inst * 4, off);
            }
            Core.gl30.glDrawArraysInstanced(Gl.triangles, 0, count, b.data.size / inst);
        }
        Gl.bindBuffer(Gl.arrayBuffer, 0); Core.gl30.glBindVertexArray(0);
    }
}
