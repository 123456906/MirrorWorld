package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.util.*;

/** 그래픽 규격의 차이를 한곳에 모은다. PC는 OpenGL 3.3, 휴대폰은 OpenGL ES 3.0. */
final class Gpu{
    /** 휴대폰의 규격인지 */
    static final boolean es = Core.app != null && !Core.app.isDesktop();
    static final int unpack = 0, bc7 = 1, astc = 2;
    /** 점검용: 셰이더 오류가 있어도 멈추지 않고 끝까지 모아 적는다 */
    static final boolean lint = Boolean.getBoolean("r3d.lint"); static int wrong;

    /** 이 모드를 돌릴 수 있는 그래픽카드인지 */
    static boolean enough(){
        if(Core.gl30 == null) return false; GLVersion v = Core.graphics.getGLVersion();
        return es ? v.atLeast(3, 0) : v.atLeast(3, 3) || Core.graphics.supportsExtension("GL_ARB_instanced_arrays");
    }

    private static int pack = -1;
    /** 그림을 어떤 형식으로 올릴지. 지원한다고 알리고도 받아 주지 않는 드라이버에 대비해 작은 조각을 실제로 올려 보고 정한다. */
    static int pack(){ if(pack < 0){ pack = suits(); if(pack != unpack && !takes(pack == bc7 ? Pages.bptc : Pages.astc5, pack == bc7 ? 4 : 5)) pack = unpack; } return pack; }
    private static boolean takes(int format, int block){
        for(int i = 0; i < 16 && Gl.getError() != 0; i++); int t = Gl.genTexture(); Gl.bindTexture(Gl.texture2d, t); Gl.compressedTexImage2D(Gl.texture2d, 0, format, block, block, 0, 16, Buffers.newByteBuffer(16)); boolean ok = Gl.getError() == 0; Gl.bindTexture(Gl.texture2d, 0); Gl.deleteTexture(t);
        if(!ok) Log.info("Relief 3D: 압축된 그림(@)을 받아 주지 않아 풀어서 올립니다", format == Pages.bptc ? "BC7" : "ASTC"); return ok;
    }
    /** 그래픽카드가 직접 읽는 그림 압축 형식. 소프트웨어 렌더러는 읽을 수는 있어도 점마다 다시 풀어 매우 느리므로 풀어서 올린다. */
    private static int suits(){
        String s = System.getProperty("r3d.bc7"), r = String.valueOf(Gl.getString(Gl.renderer)).toLowerCase(); GLVersion v = Core.graphics.getGLVersion(); if(s != null) return s.equals("true") ? es ? astc : bc7 : unpack; //점검용
        if(r.contains("llvmpipe") || r.contains("softpipe") || r.contains("swiftshader") || r.contains("gdi generic") || r.contains("basic render")) return unpack;
        if(es) return v.atLeast(3, 2) || Core.graphics.supportsExtension("GL_KHR_texture_compression_astc_ldr") ? astc : unpack;
        return v.atLeast(4, 2) || Core.graphics.supportsExtension("GL_ARB_texture_compression_bptc") ? bc7 : unpack;
    }

    /** 새 자바는 flip()이 돌려주는 형식이 달라 안드로이드에서 찾지 못한다. 옛 모양으로 부른다. */
    static void flip(java.nio.Buffer b){ b.flip(); }
    static void clear(java.nio.Buffer b){ b.clear(); }

    /** 그림 묶음에서 네모난 조각을 읽는다 */
    static void read(Texture t, int x, int y, int w, int h, java.nio.ByteBuffer to){
        java.nio.IntBuffer was = Buffers.newIntBuffer(16); Gl.getIntegerv(Gl.framebufferBinding, was); int f = Gl.genFramebuffer(); Gl.bindFramebuffer(Gl.framebuffer, f); Gl.framebufferTexture2D(Gl.framebuffer, Gl.colorAttachment0, Gl.texture2d, t.getTextureObjectHandle(), 0);
        clear(to); Gl.pixelStorei(Gl.packAlignment, 1); Gl.readPixels(x, y, w, h, Gl.rgba, Gl.unsignedByte, to); Gl.bindFramebuffer(Gl.framebuffer, was.get(0)); Gl.deleteFramebuffer(f);
    }

    static Shader shader(String vert, String frag){
        if(!es) return new Shader(vert, frag);
        if(!lint) return new Pocket(vert, frag);
        try{ return new Pocket(vert, frag); }catch(RuntimeException e){ wrong++; Log.err("셰이더 오류 @: @", wrong, e.getMessage()); return new Shader("void main(){ gl_Position = vec4(0.0); }", "void main(){ gl_FragColor = vec4(1.0); }"); }
    }

    /** 휴대폰의 셰이더. 게임은 색 계산을 낮은 정밀도로 하게 하지만, 3D 자리 계산에는 모자라므로 모두 높은 정밀도로 쓴다. */
    static class Pocket extends Shader{
        Pocket(String vert, String frag){ super(vert, frag); }
        @Override protected String preprocess(String source, boolean fragment){
            String s = super.preprocess(source, fragment); int line = s.indexOf('\n') + 1;
            return s.substring(0, line) + "precision highp float; precision highp int; precision highp sampler2D; precision highp sampler3D; precision highp sampler2DShadow;\n" + s.substring(line).replace("out lowp vec4 fragColor", "out vec4 fragColor").replace("precision mediump float;", "").replace("precision mediump int;", "");
        }
    }
}
