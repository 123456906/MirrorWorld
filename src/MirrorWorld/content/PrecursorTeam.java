package MirrorWorld.content;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.Texture;
import arc.graphics.g2d.TextureRegion;
import arc.util.Log;
import arc.util.Time;
import mindustry.game.EventType.ClientLoadEvent;
import mindustry.game.EventType.ContentInitEvent;
import mindustry.game.Team;
import mindustry.ui.Fonts;

import java.lang.reflect.Field;

public class PrecursorTeam {

    public static Team get() {
        return Team.get(7);
    }

    public static int getId() {
        return 7;
    }

    public static Color getColor() {
        return Color.valueOf("E6E6E6");
    }

    public static void load() {
        Events.on(ContentInitEvent.class, e -> {
            Team sharded = Team.get(1);
            if (sharded != null) {
                sharded.color.set(Color.valueOf("BFA25F"));
                sharded.setPalette(
                        Color.valueOf("BFA25F"),
                        Color.valueOf("8F7E56"),
                        Color.valueOf("5F5439")
                );
                Log.info("Sharded team color set to BFA25F");
            }

            Team crux = Team.get(2);
            if (crux != null) {
                crux.color.set(Color.valueOf("B33E47"));
                crux.setPalette(
                        Color.valueOf("B33E47"),
                        Color.valueOf("8F3139"),
                        Color.valueOf("5F2126")
                );
                Log.info("Crux team color set to B33E47");
            }

            Team precursor = Team.get(7);
            if (precursor != null) {
                precursor.name = "precursor";
                precursor.color.set(Color.valueOf("E6E6E6"));
                precursor.setPalette(
                        Color.valueOf("E6E6E6"),
                        Color.valueOf("ACACAC"),
                        Color.valueOf("737373")
                );
                Log.info("Team 7 set to precursor (E6E6E6)");

                extendBaseTeams(precursor);
            }
        });

        Events.on(ContentInitEvent.class, e -> Time.run(10f, () -> {
            Team t = Team.get(7);
            if (t != null) {
                Log.info(String.format(
                        "Precursor color: R=%.3f G=%.3f B=%.3f name=%s",
                        t.color.r, t.color.g, t.color.b, t.name
                ));
            }
        }));

        Events.on(ContentInitEvent.class, e -> Time.run(20f, () -> {
            if (Core.atlas.has("team-precursor")) {
                Log.info("[precursor] icon found: team-precursor");
            } else {
                Log.err("[precursor] icon NOT found in atlas (name: team-precursor)");
            }

            if (Core.atlas.has("team-sharded")) {
                Log.info("[precursor] reference: team-sharded found OK");
            }
        }));

        // 客户端字体加载完成后，把白队图标注册成字体图标并设为白队 emoji
        Events.on(ClientLoadEvent.class, e -> installTeamIcon());
    }

    /**
     * Team.baseTeams 是 static final 数组，Java 17 下普通反射无法改写；
     * 用 sun.misc.Unsafe 替换静态字段，让白队进入队伍列表 / 地图编辑器 / 规则对话框。
     */
    private static void extendBaseTeams(Team precursor) {
        try {
            Team[] oldArr = Team.baseTeams;
            if (oldArr == null) return;
            for (Team t : oldArr) {
                if (t == precursor) return;
            }

            Team[] newArr = new Team[oldArr.length + 1];
            System.arraycopy(oldArr, 0, newArr, 0, oldArr.length);
            newArr[oldArr.length] = precursor;

            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            Object unsafe = theUnsafe.get(null);

            Field field = Team.class.getDeclaredField("baseTeams");
            Object base = unsafeClass.getMethod("staticFieldBase", Field.class).invoke(unsafe, field);
            long offset = (Long) unsafeClass.getMethod("staticFieldOffset", Field.class).invoke(unsafe, field);
            unsafeClass.getMethod("putObject", Object.class, long.class, Object.class)
                    .invoke(unsafe, base, offset, newArr);

            Log.info("[precursor] baseTeams extended: " + Team.baseTeams.length);
        } catch (Throwable ex) {
            // 某些运行时没有可用的 Unsafe，保持原版 6 支基础队伍即可，不影响游戏
            Log.info("[precursor] baseTeams extension skipped: " + ex);
        }
    }

    /** 把 A 星图标注册为白队的队伍图标（用于 coloredName / 队伍列表）。 */
    private static void installTeamIcon() {
        try {
            Team precursor = get();
            if (precursor == null) return;

            TextureRegion region = Core.atlas.find("team-precursor");
            if (region == null || !region.found()) {
                Log.err("[precursor] team icon region not found");
                return;
            }

            // 字体图标必须来自 UI 图集页
            TextureRegion logo = Core.atlas.find("logo");
            Texture uiTex = logo != null && logo.found() ? logo.texture : null;
            if (uiTex != null && region.texture != uiTex) {
                Log.err("[precursor] team icon is not packed into UI atlas");
                return;
            }

            // 使用私有区码位，避免与现有图标冲突
            Fonts.registerIcon("precursor", "team-precursor", 0xE001, region);
            precursor.emoji = Fonts.getUnicodeStr("precursor");
            Log.info("[precursor] team icon installed (A-star icon)");
        } catch (Throwable t) {
            Log.err("[precursor] team icon install failed", t);
        }
    }
}