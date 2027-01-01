package relief3d;

import arc.func.*;
import arc.graphics.gl.*;
import arc.struct.*;

/** 덮개나 바닥 그림을 읽는 셰이더는 판이 둘이다. 보통 판은 카메라 둘레의 그림만 읽고, 넓은 판(WIDE)은 그 너머에서 맵 전체의 그림도 읽는다.
 *  둘레만 보일 때 쓸데없이 읽지 않도록 갈아 끼우며, 넓은 판은 처음 필요해질 때 만든다. */
final class Twins{
    static Twins now;
    private static class Twin{ String vert, frag; Shader plain, wide; Cons<Shader> set; }
    private final Seq<Twin> all = new Seq<>(); private boolean wide;

    void add(String vert, String frag, Cons<Shader> set){ Twin t = new Twin(); t.vert = vert; t.frag = frag; t.set = set; t.plain = Gpu.shader(vert, frag); all.add(t); set.get(t.plain); }
    void use(boolean w){
        if(w == wide) return; wide = w; for(Twin t : all){ if(w && t.wide == null) t.wide = Gpu.shader(t.vert, "#define WIDE\n" + t.frag); t.set.get(w ? t.wide : t.plain); }
    }
}
