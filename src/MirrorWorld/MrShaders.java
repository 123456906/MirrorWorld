package MirrorWorld;

import arc.files.Fi;
import mindustry.Vars;
import mindustry.graphics.Shaders;
import mindustry.mod.Mods;

/** 模组着色器文件加载：优先 mod 根目录 shaders/，回退原版目录。 */
public final class MrShaders {

    private MrShaders(){
    }

    public static Fi fi(String name){
        try{
            Mods.LoadedMod mod = Vars.mods == null ? null : Vars.mods.getMod("mirror-world");
            if(mod != null){
                Fi dir = mod.root.child("shaders");
                if(dir.exists() && dir.child(name).exists()) return dir.child(name);
            }
        }catch(Throwable ignored){}
        return Shaders.getShaderFi(name);
    }
}
