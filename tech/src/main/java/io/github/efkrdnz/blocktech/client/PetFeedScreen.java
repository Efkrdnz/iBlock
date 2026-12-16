package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Watching through the MinePro on a pet: the view moves and turns with the pet's head. Scroll
 * to zoom, R or the red button to film, Q/E for your other pets' MinePros.
 */
public class PetFeedScreen extends Screen implements FeedHost {
    private final Screen parent;
    private final List<TechDevice> cams;
    private int index;
    private float zoom = 1;
    private boolean signal;
    private int vx;
    private int vy;
    private int vw;
    private int vh;

    public PetFeedScreen(Screen parent, List<TechDevice> cams, int index) {
        super(Text.translatable("app.blocktech.minepro"));
        this.parent = parent;
        this.cams = cams;
        this.index = MathHelper.clamp(index, 0, cams.size() - 1);
    }

    private TechDevice cam() {
        return cams.get(index);
    }

    /** The pet on this client, or null when it is too far away to see. */
    @Nullable
    private Entity pet() {
        TechDevice cam = cam();
        if (client == null || client.world == null || cam.entity() < 0) {
            return null;
        }
        Entity entity = client.world.getEntityById(cam.entity());
        return entity != null && !entity.isRemoved() && entity.getUuidAsString().equals(cam.id().substring(4)) ? entity : null;
    }

    @Override
    protected void init() {
        textRenderer = PhoneFonts.ui(client.textRenderer);
        int[] view = FeedChrome.viewport(width, height);
        vx = view[0];
        vy = view[1];
        vw = view[2];
        vh = view[3];
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // The world behind is the feed.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        try (var ignored = PhoneFonts.scope()) {
            renderInterface(ctx, mouseX, mouseY, delta);
        }
    }

    private void renderInterface(DrawContext ctx, int mouseX, int mouseY, float delta) {
        Entity pet = pet();
        signal = pet != null;
        if (signal) {
            CameraFeed.follow(pet, zoom);
        } else {
            CameraFeed.stop();
        }
        FeedChrome.bezel(ctx, width, height, vx, vy, vw, vh);
        if (!signal) {
            FeedChrome.staticNoise(ctx, vx, vy, vw, vh);
            ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable("tech.blocktech.feed.no_signal"),
                    vx + vw / 2, vy + vh / 2 - 8, 0xFFFFFFFF);
            ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable("tech.blocktech.minepro.range"),
                    vx + vw / 2, vy + vh / 2 + 4, 0xFFB0B0B0);
        } else {
            FeedChrome.brackets(ctx, vx, vy, vw, vh);
            FeedChrome.recordingTime(ctx, textRenderer, vx, vy);
            int m = 8;
            ctx.drawTextWithShadow(textRenderer, FeedChrome.clock(client), vx + m + 4, vy + vh - m - 12, 0xFFFFFFFF);
            String zoomText = String.format("%.1fx", zoom);
            ctx.drawTextWithShadow(textRenderer, zoomText, vx + vw - m - 4 - textRenderer.getWidth(zoomText),
                    vy + vh - m - 12, 0xFFFFFFFF);
        }
        // Top bar.
        FeedChrome.titleBar(ctx, vx, vy, vw);
        if (signal) {
            if ((System.currentTimeMillis() / 600) % 2 == 0) {
                FeedChrome.liveDot(ctx, vx, vy);
            }
            ctx.drawTextWithShadow(textRenderer, Text.translatable("tech.blocktech.feed.live"), vx + 14, vy + 3, 0xFFFFFFFF);
        }
        String title = cam().name() + (cams.size() > 1 ? "  " + (index + 1) + "/" + cams.size() : "");
        ctx.drawCenteredTextWithShadow(textRenderer, title, vx + vw / 2, vy + 3, 0xFFFFFFFF);
        FeedChrome.recordButton(ctx, textRenderer, vx, vy, vw, mouseX, mouseY);
        ctx.drawTextWithShadow(textRenderer, "x", vx + vw - 10, vy + 3,
                mouseX >= vx + vw - 14 && mouseY >= vy && mouseY < vy + 14 ? FeedChrome.GREEN : 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable("tech.blocktech.minepro.feed_help"),
                vx + vw / 2, vy + vh + 14, 0xFFB0B0B0);
    }

    public void record() {
        if (!signal && !MineProRecorder.recording()) {
            return;
        }
        MineProRecorder.toggleFeed("pet:" + cam().name());
    }

    private void switchCam(int step) {
        if (cams.size() < 2) {
            return;
        }
        if (MineProRecorder.recording(MineProRecorder.Mode.FEED)) {
            MineProRecorder.stop();
        }
        index = Math.floorMod(index + step, cams.size());
        zoom = 1;
        PhoneSounds.click();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && FeedChrome.hoverRecord(vx, vy, vw, mouseX, mouseY)) {
            PhoneSounds.click();
            record();
            return true;
        }
        if (button == 0 && mouseY >= vy && mouseY < vy + 14 && mouseX >= vx + vw - 14) {
            PhoneSounds.click();
            close();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        zoom = MathHelper.clamp(zoom + (float) verticalAmount * 0.25f, 1, 4);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_R -> record();
            case GLFW.GLFW_KEY_Q -> switchCam(-1);
            case GLFW.GLFW_KEY_E -> switchCam(1);
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        return true;
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    @Override
    public void removed() {
        CameraFeed.stop();
    }
}
