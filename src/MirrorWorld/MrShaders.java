package MirrorWorld;

import arc.files.Fi;
import arc.util.Log;
import mindustry.Vars;
import mindustry.graphics.Shaders;
import mindustry.mod.Mods;

/**
 * 模组着色器文件加载。
 *
 * 路径调研结论（v2 的雷）：
 *  - 本 mod jar 顶层是 MirrorWorld/ + assets/ + mod.hjson，mod.root = jar 根；
 *    shader 文件实际在 assets/shaders/ 下。
 *  - Mods.buildFiles 把 mod 内文件按相对 mod.root 的路径注册进 Vars.tree，
 *    即注册键为 "assets/shaders/xxx"（shaders 不在 specialFolders 排除表里，
 *    整个 assets/ 目录都被注册）。
 *  - 原版 Shaders.getShaderFi("shaders/xxx") 走 tree.get → 无命中时
 *    Core.files.internal("shaders/xxx")，安卓端原版 assets 在 APK 根的
 *    shaders/ 下才有，模组环境必挂。
 *  ⇒ 依次尝试：mod.root/assets/shaders（ZipFi 直读，最可靠）→
 *    Vars.tree 的 assets/shaders 键 → mod.root/shaders（jar 根兜底布局）。
 */
public final class MrShaders {

    private MrShaders(){
    }

    public static Fi fi(String name){
        // 1. mod.root/assets/shaders —— 当前 jar 布局，ZipFi 直读
        try{
            Mods.LoadedMod mod = Vars.mods == null ? null : Vars.mods.getMod("mirror-world");
            if(mod != null){
                Fi dir = mod.root.child("assets").child("shaders");
                if(dir.exists() && dir.child(name).exists()) return dir.child(name);
            }
        }catch(Throwable ignored){}

        // 2. Vars.tree 的注册键（目录型 mod / 变体布局）
        try{
            Fi f = Vars.tree.get("assets/shaders/" + name);
            if(f.exists()) return f;
        }catch(Throwable ignored){}

        // 3. jar 根 shaders/ 兜底布局
        try{
            Mods.LoadedMod mod = Vars.mods == null ? null : Vars.mods.getMod("mirror-world");
            if(mod != null){
                Fi dir = mod.root.child("shaders");
                if(dir.exists() && dir.child(name).exists()) return dir.child(name);
            }
        }catch(Throwable ignored){}

        // 4. 原版路径（桌面端可能命中，安卓端会失败但 Shader 构造会抛出并被上层捕获）
        try{
            Fi f = Shaders.getShaderFi(name);
            if(f != null && f.exists()) return f;
        }catch(Throwable ignored){}

        Log.err("[MirrorWorld] shader file not found: " + name);
        return Fi.get(name);    // 让 Shader 构造抛出可诊断的异常而不是 NPE
    }
}
