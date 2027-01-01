package relief3d;

import arc.graphics.*;

/** 해에서 본 깊이. 그래픽카드의 깊이 비교 표본을 쓰므로 가장자리가 부드럽고 색 버퍼가 필요 없다. */
public class SunMap{
    static final int depth24 = 0x81A6, unsignedInt = 0x1405, compareMode = 0x884C, compareRef = 0x884E, compareFunc = 0x884D, border = 0x812F;
    public final int size; private final int fbo, tex;

    public SunMap(int size){
        this.size = size; tex = Gl.genTexture(); Gl.activeTexture(Gl.texture0); Gl.bindTexture(Gl.texture2d, tex); Gl.texImage2D(Gl.texture2d, 0, depth24, size, size, 0, Gl.depthComponent, unsignedInt, null);
        Gl.texParameteri(Gl.texture2d, Gl.textureMinFilter, Gl.linear); Gl.texParameteri(Gl.texture2d, Gl.textureMagFilter, Gl.linear); Gl.texParameteri(Gl.texture2d, Gl.textureWrapS, border); Gl.texParameteri(Gl.texture2d, Gl.textureWrapT, border);
        Gl.texParameteri(Gl.texture2d, compareMode, compareRef); Gl.texParameteri(Gl.texture2d, compareFunc, Gl.lequal); Gl.bindTexture(Gl.texture2d, 0);
        fbo = Gl.genFramebuffer(); Gl.bindFramebuffer(Gl.framebuffer, fbo); Gl.framebufferTexture2D(Gl.framebuffer, Gl.depthAttachment, Gl.texture2d, tex, 0); arc.Core.gl30.glDrawBuffers(1, none()); arc.Core.gl30.glReadBuffer(Gl.none);
        if(Gl.checkFramebufferStatus(Gl.framebuffer) != Gl.framebufferComplete) throw new IllegalStateException("그림자 버퍼를 만들 수 없습니다."); Gl.bindFramebuffer(Gl.framebuffer, 0);
    }
    private static java.nio.IntBuffer none(){ var b = arc.util.Buffers.newIntBuffer(1); b.put(Gl.none); Gpu.flip(b); return b; }
    public void begin(){ Gl.bindFramebuffer(Gl.framebuffer, fbo); Gl.viewport(0, 0, size, size); }
    public void bind(int unit){ Gl.activeTexture(Gl.texture0 + unit); Gl.bindTexture(Gl.texture2d, tex); Gl.activeTexture(Gl.texture0); }
}
