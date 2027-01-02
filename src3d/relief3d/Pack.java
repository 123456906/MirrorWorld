package relief3d;

import arc.graphics.*;
import arc.util.*;

import java.nio.*;
import java.util.zip.*;

/** 모델 하나의 정점과 번호를 눌러 담은 것(models.bin의 한 조각). 그래픽 메모리에 올릴 때만 편다: 모두 펴 두면 240MB가 넘어 휴대폰에서는 메모리가 모자란다.
 *  담은 순서는 converter/seal.py에 있다. 편 정점은 16바이트: x y z 그늘(short 넷), 그림 u v(short 둘), 법선(byte 셋, 빈칸 하나). 배율은 mesh.vert에 있다. */
final class Pack{
    static final int stride = 16;
    final int points; final int[] marks; private final byte[] data; //points: 정점 수, marks: 단계마다의 번호 수
    private int side = -1, lid = Short.MAX_VALUE; private float w, h; //네 변 가운데 하나만 쓰거나, 이 높이(1/256)에서 꼭지를 자른 것

    Pack(int points, int[] marks, byte[] data){ this.points = points; this.marks = marks; this.data = data; }

    private boolean plain; //Flats 运行时生成：data 已是展开后的 models.bin 布局，不再解压
    /** Flats 运行时生成用。verts = points*15 字节（6 个 little-endian short：x*16,y*16,z*256,AO*255,u*16,v*16 + 法线 3 byte）；
     *  ks = unfold 编码的顶点号差值（k=0 表示新顶点）。 */
    static Pack from(byte[] verts, short[] ks){
        byte[] all = new byte[verts.length + ks.length * 2];
        System.arraycopy(verts, 0, all, 0, verts.length);
        //顶点号区布局必须与 unfold() plain 分支的读法一致：先全部低字节，再全部高字节（分离，非交错）
        for(int i = 0; i < ks.length; i++) all[verts.length + i] = (byte)ks[i];
        for(int i = 0; i < ks.length; i++) all[verts.length + ks.length + i] = (byte)(ks[i] >> 8);
        Pack p = new Pack(verts.length / 15, new int[]{ks.length}, all);
        p.plain = true;
        return p;
    }
    private Pack copy(){ Pack p = new Pack(points, marks, data); p.side = side; p.lid = lid; p.w = w; p.h = h; return p; }
    /** 가운데에서 본 방향으로 나눈 네 변 가운데 하나. 대각선을 넘는 삼각형은 변환기가 미리 잘라 두었다. 그쪽에 아무것도 없으면 null */
    Pack side(int k, float w, float h){ Pack p = copy(); p.side = k; p.w = w; p.h = h; p.unfold(); return total == 0 ? null : p; }
    /** 높이 z(형태 단위) 위를 눌러 평평하게 자른 것 */
    Pack lid(float z){ Pack p = copy(); p.lid = (int)(z * 256f); return p; }

    //펴는 자리는 모델마다 새로 잡지 않고 함께 쓴다(그리는 스레드에서만 부른다)
    private static byte[] raw = new byte[1 << 16]; private static short[] v = new short[1 << 14], id = new short[1 << 14]; private static byte[] n = new byte[1 << 13]; private static int total;
    private static ByteBuffer points8, marks8;
    private void unfold(){
        int m = 0; for(int k : marks) m += k; int size = points * 15 + m * 2; if(raw.length < size) raw = new byte[size]; if(v.length < points * 6) v = new short[points * 6]; if(n.length < points * 3) n = new byte[points * 3]; if(id.length < m) id = new short[m];
        int o = 0;
        if(plain){ //Flats 生成的未压缩数据：通道已是最终值，直接展开
            for(int c = 0; c < 6; c++, o += points * 2) for(int i = 0; i < points; i++) v[i * 6 + c] = (short)(data[o + i * 2] & 0xff | (data[o + i * 2 + 1] & 0xff) << 8);
            for(int c = 0; c < 3; c++, o += points) for(int i = 0; i < points; i++) n[i * 3 + c] = data[o + i];
            for(int i = 0, next = 0; i < m; i++){ int k = data[o + i] & 0xff | (data[o + m + i] & 0xff) << 8; id[i] = (short)(next - k); if(k == 0) next++; }
        }else{
        Inflater f = new Inflater(); f.setInput(data); try{ while(o < size){ int k = f.inflate(raw, o, size - o); if(k <= 0) break; o += k; } }catch(DataFormatException e){ throw new ArcRuntimeException("Relief 3D: models.bin 읽기 실패", e); }finally{ f.end(); }
        if(o < size) throw new ArcRuntimeException("Relief 3D: models.bin이 잘렸습니다"); o = 0;
        for(int c = 0; c < 6; c++, o += points * 2){ int a = 0; for(int i = 0; i < points; i++){ int z = raw[o + i] & 0xff | (raw[o + points + i] & 0xff) << 8; a += z >>> 1 ^ -(z & 1); v[i * 6 + c] = (short)a; } }
        for(int c = 0; c < 3; c++, o += points){ byte a = 0; for(int i = 0; i < points; i++) n[i * 3 + c] = a += raw[o + i]; }
        for(int i = 0, next = 0; i < m; i++){ int k = raw[o + i] & 0xff | (raw[o + m + i] & 0xff) << 8; id[i] = (short)(next - k); if(k == 0) next++; }
        }
        if(lid < Short.MAX_VALUE) for(int i = 2; i < points * 6; i += 6) if(v[i] > lid) v[i] = (short)lid;
        total = m; if(side < 0) return; total = 0;
        for(int i = 0; i < m; i += 3){
            float x = 0f, y = 0f; for(int k = 0; k < 3; k++){ int p = (id[i + k] & 0xffff) * 6; x += v[p]; y += v[p + 1]; }
            if(Relief.quarter(x / 48f - w / 2f, h / 2f - y / 48f) == side) for(int k = 0; k < 3; k++) id[total++] = id[i + k];
        }
    }

    /** 펴서 그래픽 메모리에 올린다. 반환: 정점 버퍼, 번호 버퍼, 번호 수 */
    int[] upload(){
        unfold(); ByteBuffer a = points8 = room(points8, points * stride); for(int i = 0; i < points; i++){ for(int k = 0; k < 6; k++) a.putShort(v[i * 6 + k]); a.put(n[i * 3]).put(n[i * 3 + 1]).put(n[i * 3 + 2]).put((byte)0); }
        ByteBuffer b = marks8 = room(marks8, total * 2); for(int i = 0; i < total; i++) b.putShort(id[i]);
        int all = total; return new int[]{store(a), store(b), all};
    }
    private static ByteBuffer room(ByteBuffer b, int size){ if(b == null || b.capacity() < size) b = Buffers.newByteBuffer(Math.max(size, 1 << 16)); Gpu.clear(b); return b; }
    private static int store(ByteBuffer b){ int size = b.position(); Gpu.flip(b); int i = Gl.genBuffer(); Gl.bindBuffer(Gl.arrayBuffer, i); Gl.bufferData(Gl.arrayBuffer, size, b, Gl.staticDraw); Gl.bindBuffer(Gl.arrayBuffer, 0); return i; }

    /** 변환 결과가 없는 그림(다른 모드 등)과 먼 곳에 쓰는 상자. top: 높이 */
    static int[] box(float w, float h, float top){
        ByteBuffer a = points8 = room(points8, 20 * stride); float e = 0.6f;
        quad(a, 0, h, top, w, h, top, w, 0, top, 0, 0, top, 0, 0, 1, 0, h, w, h, w, 0, 0, 0, 1f);
        quad(a, 0, h, 0, w, h, 0, w, h, top, 0, h, top, 0, -1, 0, 0, h - e, w, h - e, w, h - e, 0, h - e, .8f);
        quad(a, w, h, 0, w, 0, 0, w, 0, top, w, h, top, 1, 0, 0, w - e, h, w - e, 0, w - e, 0, w - e, h, .8f);
        quad(a, w, 0, 0, 0, 0, 0, 0, 0, top, w, 0, top, 0, 1, 0, w, e, 0, e, 0, e, w, e, .8f);
        quad(a, 0, 0, 0, 0, h, 0, 0, h, top, 0, 0, top, -1, 0, 0, e, 0, e, h, e, h, e, 0, .8f);
        ByteBuffer b = marks8 = room(marks8, 60); for(int f = 0; f < 20; f += 4) for(int i : new int[]{0, 1, 2, 2, 3, 0}) b.putShort((short)(f + i));
        return new int[]{store(a), store(b), 30};
    }
    private static void quad(ByteBuffer a, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4, int nx, int ny, int nz, float u1, float v1, float u2, float v2, float u3, float v3, float u4, float v4, float ao){
        float[][] p = {{x1, y1, z1, u1, v1}, {x2, y2, z2, u2, v2}, {x3, y3, z3, u3, v3}, {x4, y4, z4, u4, v4}};
        for(float[] q : p){ a.putShort(s(q[0], 16f)).putShort(s(q[1], 16f)).putShort(s(q[2], 256f)).putShort(s(ao, 255f)).putShort(s(q[3], 16f)).putShort(s(q[4], 16f)); a.put((byte)(nx * 127)).put((byte)(ny * 127)).put((byte)(nz * 127)).put((byte)0); }
    }
    private static short s(float a, float k){ return (short)Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(a * k))); }
}
