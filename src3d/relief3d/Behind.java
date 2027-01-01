package relief3d;

import arc.*;
import arc.graphics.*;

import java.nio.*;

/** 지금까지 그린 화면과 깊이의 사본. 유리와 물이 뒤쪽을 굴절시키고 주변을 비추려면 필요하다. */
public class Behind{
    static final int depth24 = 0x81A6, unsignedInt = 0x1405, readFbo = 0x8CA8, drawFbo = 0x8CA9;
    private int fbo, color, depth, own, w, h;
    boolean fresh; //깊이 사본이 지금 장면의 깊이와 같은지. 사본을 뜬 뒤 장면에 깊이를 쓰는 곳은 false로 되돌려야 한다

    private static int tex(int inner, int format, int type, int w, int h, int filter){
        int id = Gl.genTexture(); Gl.bindTexture(Gl.texture2d, id);
        Gl.texImage2D(Gl.texture2d, 0, inner, w, h, 0, format, type, null);
        Gl.texParameteri(Gl.texture2d, Gl.textureMinFilter, filter); Gl.texParameteri(Gl.texture2d, Gl.textureMagFilter, filter);
        Gl.texParameteri(Gl.texture2d, Gl.textureWrapS, Gl.clampToEdge); Gl.texParameteri(Gl.texture2d, Gl.textureWrapT, Gl.clampToEdge); return id;
    }

    /** 장면 버퍼가 묶인 상태에서 부른다. 깊이를 24비트로 바꿔 달고, 크기가 바뀌면 사본을 다시 만든다. */
    public void attach(int nw, int nh, boolean changed){
        fresh = false;
        if(nw != w || nh != h){
            if(fbo != 0){ Gl.deleteFramebuffer(fbo); Gl.deleteTexture(color); Gl.deleteTexture(depth); Gl.deleteTexture(own); }
            w = nw; h = nh; changed = true; Gl.activeTexture(Gl.texture0);
            color = tex(0x8058, Gl.rgba, Gl.unsignedByte, w, h, Gl.linear); depth = tex(depth24, Gl.depthComponent, unsignedInt, w, h, Gl.nearest); own = tex(depth24, Gl.depthComponent, unsignedInt, w, h, Gl.nearest);
            Gl.bindTexture(Gl.texture2d, 0); fbo = Gl.genFramebuffer(); Gl.bindFramebuffer(drawFbo, fbo);
            Gl.framebufferTexture2D(drawFbo, Gl.colorAttachment0, Gl.texture2d, color, 0); Gl.framebufferTexture2D(drawFbo, Gl.depthAttachment, Gl.texture2d, depth, 0);
        }
        if(changed) dirty = true;
    }
    private boolean dirty;

    public void bindDepth(){ if(dirty){ Gl.framebufferTexture2D(Gl.framebuffer, Gl.depthAttachment, Gl.texture2d, own, 0); dirty = false; } }

    /** 장면 버퍼가 묶인 상태에서 부른다. 끝나면 장면 버퍼를 다시 묶어야 한다. */
    public void copy(){
        Gl.bindFramebuffer(drawFbo, fbo); Core.gl30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, fresh ? Gl.colorBufferBit : Gl.colorBufferBit | Gl.depthBufferBit, Gl.nearest); fresh = true;
    }

    /** 깊이만 옮긴다. 연기가 물체와 만나는 곳을 부드럽게 지우는 데 쓴다. 끝나면 장면 버퍼를 다시 묶어야 한다. */
    public void depth(){ if(fresh) return; Gl.bindFramebuffer(drawFbo, fbo); Core.gl30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, Gl.depthBufferBit, Gl.nearest); fresh = true; }

    private int haze;
    /** 장면 버퍼가 묶인 상태에서 부른다. 지금까지의 깊이를 줄여 번짐 화면에 옮긴다. 가리는 물체를 번짐 화면에 한 번 더 그리지 않기 위해서다. 끝나면 장면 버퍼를 다시 묶어야 한다. */
    public void shrink(arc.graphics.gl.FrameBuffer to, boolean renew){
        int gw = to.getWidth(), gh = to.getHeight(); Gl.bindFramebuffer(drawFbo, fbo); Core.gl30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, Gl.depthBufferBit, Gl.nearest); fresh = true;
        Gl.bindFramebuffer(readFbo, fbo); Gl.bindFramebuffer(drawFbo, to.getFramebufferHandle());
        if(renew){ if(haze != 0) Gl.deleteRenderbuffer(haze); haze = Gl.genRenderbuffer(); Gl.bindRenderbuffer(Gl.renderbuffer, haze); Gl.renderbufferStorage(Gl.renderbuffer, depth24, gw, gh); Gl.bindRenderbuffer(Gl.renderbuffer, 0); Gl.framebufferRenderbuffer(drawFbo, Gl.depthAttachment, Gl.renderbuffer, haze); }
        Core.gl30.glBlitFramebuffer(0, 0, w, h, 0, 0, gw, gh, Gl.depthBufferBit, Gl.nearest);
    }

    public void bind(int c, int d){
        Gl.activeTexture(Gl.texture0 + c); Gl.bindTexture(Gl.texture2d, color); Gl.activeTexture(Gl.texture0 + d); Gl.bindTexture(Gl.texture2d, depth); Gl.activeTexture(Gl.texture0);
    }
}
