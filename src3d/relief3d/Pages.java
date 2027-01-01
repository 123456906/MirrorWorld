package relief3d;

import arc.*;
import arc.files.*;
import arc.graphics.*;
import arc.util.*;

import java.io.*;
import java.nio.*;
import java.util.zip.*;

/** 그림 묶음 읽기. PC용은 BC7(.bc7), 휴대폰용은 ASTC(.astc)로 압축해 둔 것을 그대로 그래픽칩에 올린다(메모리가 1/4 아래로 준다). 둘 다 받아주지 않으면 BC7을 풀어서 올린다. */
public class Pages{
    static final int bptc = 0x8E8C, astc5 = 0x93B2, astc6 = 0x93B4; //GL_COMPRESSED_RGBA_BPTC_UNORM, GL_COMPRESSED_RGBA_ASTC_5x5_KHR, 6x6

    //jar 안에서는 없는 파일의 부모 폴더를 알 수 없으므로 폴더와 이름을 따로 받는다
    static Fi packed(Fi root, String png){ if(Gpu.pack() == Gpu.astc){ Fi f = root.child(png.replace(".png", ".astc")); if(f.exists()) return f; } return root.child(png.replace(".png", ".bc7")); }
    public static boolean has(Fi root, String png){ return packed(root, png).exists() || root.child(png).exists(); }

    public static Texture open(Fi root, String png){
        Fi f = packed(root, png); Texture t = f.exists() ? new Texture(new Data(f)) : new Texture(root.child(png), true);
        t.setFilter(Texture.TextureFilter.mipMapLinearLinear, Texture.TextureFilter.linear); return t;
    }

    static class Data implements TextureData{
        final Fi file; int w, h;
        Data(Fi file){ this.file = file; try(DataInputStream in = open()){ w = in.readInt(); h = in.readInt(); }catch(IOException e){ throw new ArcRuntimeException("Relief 3D: " + file.name() + " 읽기 실패", e); } }
        DataInputStream open(){ return new DataInputStream(new BufferedInputStream(new InflaterInputStream(file.read(), new Inflater(), 1 << 16), 1 << 16)); }
        @Override public boolean isCustom(){ return true; }
        @Override public boolean isPrepared(){ return true; }
        @Override public void prepare(){}
        @Override public Pixmap consumePixmap(){ return null; }
        @Override public Pixmap getPixmap(){ return null; } //휴대폰용 게임에서는 인터페이스가 가진 기본 구현이 지워질 수 있어 직접 적는다
        @Override public boolean disposePixmap(){ return false; }
        @Override public int getWidth(){ return w; }
        @Override public int getHeight(){ return h; }
        @Override public Pixmap.Format getFormat(){ return Pixmap.Format.rgba8888; }
        @Override public boolean useMipMaps(){ return true; }

        @Override public void consumeCustomData(int target){
            boolean astc = file.extension().equals("astc"), direct = astc || Gpu.pack() == Gpu.bc7;
            try(DataInputStream in = open()){
                in.readInt(); in.readInt(); int n = in.readInt(), lw = w, lh = h, block = astc ? in.readInt() : 4, first = !direct && Gpu.es ? 1 : 0; ByteBuffer buf = null; //first: 휴대폰에서 풀어 올릴 때는 메모리가 모자라므로 가장 큰 단계를 건너뛴다
                for(int l = 0; l < n; l++, lw = Math.max(lw / 2, 1), lh = Math.max(lh / 2, 1)){
                    int bw = (lw + block - 1) / block, bh = (lh + block - 1) / block; byte[] row = new byte[bw * 16]; if(l < first){ for(int y = 0; y < bh; y++) in.readFully(row); continue; } int size = direct ? bw * bh * 16 : lw * lh * 4; if(buf == null) buf = Buffers.newByteBuffer(size); Gpu.clear(buf); int[] line = direct ? null : new int[bw * 16];
                    for(int y = 0; y < bh; y++){
                        in.readFully(row); if(direct){ buf.put(row); continue; }
                        for(int x = 0; x < bw; x++) decode(row, x * 16, line, x * 4, bw * 4);
                        for(int j = 0; j < 4 && y * 4 + j < lh; j++) for(int i = 0; i < lw; i++){ int c = line[j * bw * 4 + i]; buf.put((byte)c).put((byte)(c >> 8)).put((byte)(c >> 16)).put((byte)(c >> 24)); }
                    }
                    Gpu.flip(buf); if(direct) Gl.compressedTexImage2D(target, l, !astc ? bptc : block == 5 ? astc5 : astc6, lw, lh, 0, size, buf); else Gl.texImage2D(target, l - first, Gl.rgba, lw, lh, 0, Gl.rgba, Gl.unsignedByte, buf);
                }
                Gl.texParameteri(target, 0x813D, n - 1 - first); //GL_TEXTURE_MAX_LEVEL
                if(astc && Core.graphics.supportsExtension("GL_EXT_texture_compression_astc_decode_mode")) Gl.texParameteri(target, 0x8F69, 0x8058); //GL_TEXTURE_ASTC_DECODE_PRECISION_EXT = RGBA8: 풀어 둔 자리를 절반만 쓰게 한다
            }catch(IOException e){ throw new ArcRuntimeException("Relief 3D: " + file.name() + " 읽기 실패", e); }
        }
    }

    private static final int[] w4 = {0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64}, w2 = {0, 21, 43, 64};
    private static long bits(long lo, long hi, int at, int n){ long v = at >= 64 ? hi >>> at - 64 : at + n <= 64 || at == 0 ? lo >>> at : lo >>> at | hi << 64 - at; return v & (1L << n) - 1; }
    private static int mix(int a, int b, int w){ return a * (64 - w) + b * w + 32 >> 6; }

    /** BC7 한 덩어리(4x4점)를 푼다. 변환기가 쓰는 방식 5와 6만 안다. 결과: 아래 바이트부터 R G B A */
    static void decode(byte[] b, int o, int[] out, int at, int stride){
        long lo = 0, hi = 0; for(int i = 7; i >= 0; i--){ lo = lo << 8 | b[o + i] & 0xff; hi = hi << 8 | b[o + 8 + i] & 0xff; }
        if((lo & 0x7f) == 0x40){ //방식 6: 끝점 7비트 + 공통 1비트, 색과 알파가 같은 4비트 번호
            int[] e = new int[8]; for(int i = 0; i < 8; i++) e[i] = (int)bits(lo, hi, 7 + i * 7, 7) << 1 | (int)bits(lo, hi, 63 + i % 2, 1);
            int p = 65; for(int i = 0; i < 16; i++){ int n = i == 0 ? 3 : 4, w = w4[(int)bits(lo, hi, p, n)]; p += n; out[at + i / 4 * stride + i % 4] = mix(e[0], e[1], w) | mix(e[2], e[3], w) << 8 | mix(e[4], e[5], w) << 16 | mix(e[6], e[7], w) << 24; }
        }else if((lo & 0x3f) == 0x20){ //방식 5: 색과 알파가 따로 2비트 번호, 채널 하나를 알파와 맞바꿀 수 있다
            int rot = (int)bits(lo, hi, 6, 2); int[] e = new int[8]; for(int i = 0; i < 6; i++){ int c = (int)bits(lo, hi, 8 + i * 7, 7); e[i] = c << 1 | c >> 6; } e[6] = (int)bits(lo, hi, 50, 8); e[7] = (int)bits(lo, hi, 58, 8);
            int p = 66, q = 97; for(int i = 0; i < 16; i++){
                int n = i == 0 ? 1 : 2, w = w2[(int)bits(lo, hi, p, n)], v = w2[(int)bits(lo, hi, q, n)]; p += n; q += n; int r = mix(e[0], e[1], w), g = mix(e[2], e[3], w), l = mix(e[4], e[5], w), a = mix(e[6], e[7], v), t;
                if(rot == 1){ t = a; a = r; r = t; }else if(rot == 2){ t = a; a = g; g = t; }else if(rot == 3){ t = a; a = l; l = t; } out[at + i / 4 * stride + i % 4] = r | g << 8 | l << 16 | a << 24;
            }
        }else for(int i = 0; i < 16; i++) out[at + i / 4 * stride + i % 4] = 0;
    }
}
