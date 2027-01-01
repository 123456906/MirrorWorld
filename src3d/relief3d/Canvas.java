package relief3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.gl.*;
import arc.util.*;

import java.nio.*;

/** 여러 표본(MSAA)으로 그리는 화면. 색 계산은 점마다 한 번만 하고 윤곽만 여러 번 재므로, 두 배로 키워 그리는 것보다 훨씬 가볍다. */
public class Canvas{
    static final int readFbo = 0x8CA8, drawFbo = 0x8CA9, maxSamples = 0x8D57, rgba8 = 0x8058, depth24 = 0x81A6;
    private int fbo, color, depth, w, h, samples; private boolean broken;

    /** 크기를 맞춘다. 그래픽 드라이버가 받아주지 않으면 false. */
    public boolean resize(int nw, int nh, int want){
        if(broken) return false; if(nw == w && nh == h && fbo != 0) return true;
        dispose(); w = nw; h = nh; IntBuffer b = Buffers.newIntBuffer(16); Gl.getIntegerv(maxSamples, b); samples = Math.min(want, b.get(0)); if(samples < 2){ broken = true; return false; }
        color = store(rgba8); depth = store(depth24); Gl.bindRenderbuffer(Gl.renderbuffer, 0); fbo = Gl.genFramebuffer(); Gl.bindFramebuffer(Gl.framebuffer, fbo);
        Gl.framebufferRenderbuffer(Gl.framebuffer, Gl.colorAttachment0, Gl.renderbuffer, color); Gl.framebufferRenderbuffer(Gl.framebuffer, Gl.depthAttachment, Gl.renderbuffer, depth);
        if(Gl.checkFramebufferStatus(Gl.framebuffer) != Gl.framebufferComplete){ Log.warn("Relief 3D: MSAA @x 사용 불가, 슈퍼샘플링 없이 그립니다.", samples); dispose(); broken = true; return false; }
        return true;
    }
    private int store(int format){ int id = Gl.genRenderbuffer(); Gl.bindRenderbuffer(Gl.renderbuffer, id); Core.gl30.glRenderbufferStorageMultisample(Gl.renderbuffer, samples, format, w, h); return id; }

    public void bind(){ Gl.bindFramebuffer(Gl.framebuffer, fbo); }
    public void begin(Color c){ bind(); Gl.viewport(0, 0, w, h); Gl.clearColor(c.r, c.g, c.b, c.a); Gl.clear(Gl.colorBufferBit | Gl.depthBufferBit); }
    /** 표본을 합쳐 보통 화면으로 옮긴다. */
    public void resolve(FrameBuffer to){
        Gl.bindFramebuffer(readFbo, fbo); Gl.bindFramebuffer(drawFbo, to.getFramebufferHandle()); Core.gl30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, Gl.colorBufferBit, Gl.nearest);
    }
    public void dispose(){ if(fbo != 0) Gl.deleteFramebuffer(fbo); if(color != 0) Gl.deleteRenderbuffer(color); if(depth != 0) Gl.deleteRenderbuffer(depth); fbo = color = depth = 0; }
}
