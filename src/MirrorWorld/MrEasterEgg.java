package MirrorWorld;

import arc.Core;
import arc.graphics.g2d.TextureRegion;
import arc.scene.event.ClickListener;
import arc.scene.event.InputEvent;
import arc.scene.event.Touchable;
import arc.scene.style.Drawable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.Dialog;
import arc.scene.ui.Image;
import arc.scene.ui.layout.Cell;
import arc.scene.ui.layout.Table;
import arc.util.Log;
import arc.util.Time;
import mindustry.Vars;
import mindustry.ui.Styles;

import java.util.Arrays;

/**
 * 彩蛋页面：主界面长按「镜界导览」后出现。
 * 中间显示静态 PNG，点击后播放 GIF 帧动画 2 秒，然后恢复为静态 PNG。
 */
public final class MrEasterEgg {

    private static final int FRAME_COUNT = 8;
    private static final float PLAY_SECONDS = 2f;

    private static Dialog dialog;
    private static Image image;
    private static Cell<Image> imageCell;
    private static Drawable staticDrawable;
    private static Drawable[] frames;

    private static boolean loaded;
    private static boolean playing;
    private static float startTime;
    private static int currentFrame = -1;

    private MrEasterEgg() {
    }

    public static void show() {
        if (Vars.headless) return;
        try {
            if (dialog == null) build();
            if (dialog == null || image == null) return;

            playing = false;
            currentFrame = -1;
            image.setDrawable(staticDrawable != null ? staticDrawable : Styles.black);
            // 每次打开按当前屏幕尺寸重新适配图片大小
            float size = 300f;
            if (Core.scene != null) {
                size = Math.max(140f, Math.min(320f, Math.min(Core.scene.getWidth(), Core.scene.getHeight()) * 0.55f));
            }
            if (imageCell != null) {
                imageCell.size(size, size);
                if (image.parent != null) image.parent.invalidateHierarchy();
            }
            dialog.show();
        } catch (Throwable t) {
            Log.err("[MirrorWorld] easter egg show failed", t);
        }
    }

    private static void build() {
        loadResources();
        if (staticDrawable == null) return;

        dialog = new Dialog("", Styles.defaultDialog);
        dialog.setFillParent(true);
        dialog.setBackground(Styles.black8);
        dialog.cont.clear();
        dialog.cont.margin(0f);

        Table page = new Table();
        page.center();

        image = new Image(staticDrawable);
        image.touchable = Touchable.enabled;
        image.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                startPlayback();
            }
        });

        float size = 300f;
        if (Core.scene != null) {
            size = Math.max(140f, Math.min(320f, Math.min(Core.scene.getWidth(), Core.scene.getHeight()) * 0.55f));
        }
        imageCell = page.add(image).size(size, size);
        imageCell.row();
        page.button(Core.bundle.get("mr.easter.close", "关闭"), Styles.defaultt, dialog::hide)
                .size(150f, 44f).padTop(18f);

        dialog.cont.add(page).grow();

        image.update(MrEasterEgg::tick);
    }

    private static void loadResources() {
        if (loaded) return;
        loaded = true;
        try {
            TextureRegion staticRegion = Core.atlas.find("easter-static");
            if (staticRegion != null && staticRegion.found()) {
                staticDrawable = new TextureRegionDrawable(staticRegion);
            } else {
                Log.err("[MirrorWorld] easter static region not found");
            }

            TextureRegionDrawable[] temp = new TextureRegionDrawable[FRAME_COUNT];
            int count = 0;
            for (int i = 0; i < FRAME_COUNT; i++) {
                TextureRegion region = Core.atlas.find("easter-frame-" + i);
                if (region != null && region.found()) {
                    temp[count++] = new TextureRegionDrawable(region);
                    if (staticDrawable == null && i == 0) {
                        staticDrawable = temp[0];
                    }
                }
            }
            frames = Arrays.copyOf(temp, count);
            if (count == 0 && staticDrawable != null) {
                frames = new Drawable[]{staticDrawable};
            }
        } catch (Throwable t) {
            Log.err("[MirrorWorld] easter egg resources load failed", t);
        }
    }

    private static void startPlayback() {
        if (playing || image == null || frames == null || frames.length == 0) return;
        playing = true;
        startTime = Time.time;
        currentFrame = -1;
        tick();
    }

    private static void tick() {
        if (!playing || image == null || frames == null || frames.length == 0) return;
        try {
            float elapsed = Time.time - startTime;
            if (elapsed >= PLAY_SECONDS) {
                playing = false;
                currentFrame = -1;
                image.setDrawable(staticDrawable != null ? staticDrawable : frames[frames.length - 1]);
                return;
            }
            float frameDur = PLAY_SECONDS / frames.length;
            int idx = Math.min(frames.length - 1, (int) (elapsed / frameDur));
            if (idx != currentFrame) {
                currentFrame = idx;
                image.setDrawable(frames[idx]);
            }
        } catch (Throwable t) {
            playing = false;
            Log.err("[MirrorWorld] easter egg playback failed", t);
        }
    }
}
