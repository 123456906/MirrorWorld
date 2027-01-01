package MirrorWorld;

import arc.Core;
import arc.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 极轻量落盘诊断：初始化链路每一步的成败 + 关键变量值，追加写到
 * /storage/emulated/0/mw_debug.log（Termux 可直接读，不用连 logcat）。
 * 只在构建期诊断用，问题定位后可整体删除。
 */
public final class MrDebug{
    private static final String PATH = "/storage/emulated/0/mw_debug.log";
    private static boolean wrote = false;

    private MrDebug(){}

    public static void log(String msg){
        try{
            // 游戏进程对共享存储的写入需走它自己的外部存储权限；
            // 用 Core.settings 的目录兜底，两端都试。
            File f = new File(PATH);
            try(FileOutputStream fos = new FileOutputStream(f, true);
                OutputStreamWriter w = new OutputStreamWriter(wos(fos), StandardCharsets.UTF_8)){
                w.write(new SimpleDateFormat("HH:mm:ss").format(new Date()) + " " + msg + "\n");
            }
            wrote = true;
        }catch(Throwable t){
            // 共享存储写不进就写到游戏私有外部目录的兜底路径
            try{
                File f2 = new File(Core.settings.getDataDirectory(), "mw_debug.log");
                try(FileOutputStream fos = new FileOutputStream(f2, true);
                    OutputStreamWriter w = new OutputStreamWriter(wos(fos), StandardCharsets.UTF_8)){
                    w.write(new SimpleDateFormat("HH:mm:ss").format(new Date()) + " [fallback] " + msg + "\n");
                }
            }catch(Throwable ignored){}
        }
    }

    private static java.io.Writer wos(FileOutputStream fos){
        return new java.io.BufferedWriter(new OutputStreamWriter(fos, StandardCharsets.UTF_8), 256);
    }

    public static boolean wrote(){
        return wrote;
    }
}
