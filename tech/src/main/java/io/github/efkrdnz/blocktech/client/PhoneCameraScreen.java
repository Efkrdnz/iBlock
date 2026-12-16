package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blockphone.client.api.PhoneLens;
import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blocktech.TechHooks;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlockEntity;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Original landscape controls and casing, with a separate world pass for the linked device. */
public final class PhoneCameraScreen extends CameraFeedScreen {
    private final Set<Integer> held = new HashSet<>();
    private final SecurityLens lens = new SecurityLens();
    private SecurityCameraBlockEntity source;

    public PhoneCameraScreen(Screen parent, List<TechDevice> cameras, int index) {
        super(parent, cameras, index);
    }

    static PhoneCameraScreen current() {
        return MinecraftClient.getInstance().currentScreen instanceof PhoneCameraScreen screen ? screen : null;
    }

    private SecurityCameraBlockEntity authorized() {
        TechDevice device = camera();
        if (client.player == null || !TechClient.available() || TechHooks.feedJammed.test(device.id())
                || TechClient.cameras().stream().noneMatch(c -> c.id().equals(device.id()))) return null;
        SecurityCameraBlockEntity live = live();
        return live != null && !live.isRemoved() && client.player.getUuid().equals(live.owner()) ? live : null;
    }

    void capture(net.minecraft.client.render.RenderTickCounter ticks) {
        SecurityCameraBlockEntity live = authorized();
        if (source != live) {
            source = live;
            lens.invalidate();
        }
        if (!focused() || live == null) held.clear();
        updateEmbedded(live != null, focused());
        if (live != null) lens.capture(client, ticks, this);
    }

    static Framebuffer picture() {
        PhoneCameraScreen screen = current();
        return screen != null && screen.source != null && screen.source == screen.authorized()
                ? screen.lens.picture() : null;
    }

    @Override
    protected boolean signal() {
        return picture() != null;
    }

    private String unavailable() {
        TechDevice device = camera();
        if (TechHooks.feedJammed.test(device.id())) return "Signal jammed";
        if (client.world == null || client.world.getRegistryKey() != device.dimension()
                || !client.world.getChunkManager().isChunkLoaded(device.pos().getX() >> 4, device.pos().getZ() >> 4))
            return "Out of range";
        return authorized() == null || lens.failed() ? "Unavailable" : "Connecting...";
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        try (var ignored = PhoneFonts.scope()) {
            int[] box = viewport();
            int x = box[0], y = box[1], w = box[2], h = box[3];
            FeedChrome.bezel(ctx, width, height, x, y, w, h, 0x83071120);
            Framebuffer image = picture();
            if (image == null) {
                ctx.fill(x, y, x + w, y + h, 0xFF101827);
                drawHelp(ctx);
                ctx.drawCenteredTextWithShadow(textRenderer, unavailable(), x + w / 2, y + h / 2 - 4, 0xFFFFFFFF);
            } else {
                PhoneLens.drawTexture(ctx, image.getColorAttachment(), image.textureWidth, image.textureHeight,
                        x, y, w, h, true, true);
                // Keep the image behind both the status symbols and the clock.
                ctx.fillGradient(x, y + h - 32, x + w, y + h, 0x00101827, 0xB0101827);
                drawOverlay(ctx, camera());
                FeedChrome.recordingTime(ctx, textRenderer, x, y);
            }
            drawTopBar(ctx, camera(), mx, my);
            int bx = x + w - 56, by = y + 4;
            ctx.fill(bx, by, bx + 12, by + 6, 0xFFFFFFFF);
            ctx.fill(bx + 12, by + 2, bx + 13, by + 4, 0xFFFFFFFF);
            ctx.fill(bx + 1, by + 1, bx + 11, by + 5, 0xFF36C78A);
        }
    }

    @Override
    String feedTitle() {
        String suffix = "  " + number() + "/" + count();
        return PhoneText.fit(textRenderer, camera().name(), viewport()[2] - 150 - textRenderer.getWidth(suffix)) + suffix;
    }

    @Override
    void drawHelp(DrawContext ctx) {
        int[] box = viewport();
        Text help = Text.translatable("tech.blocktech.feed.help");
        int y = box[1] + box[3] + 14;
        int span = Math.min(width - 8, Math.max(194, textRenderer.getWidth(help) + 20));
        io.github.efkrdnz.blockphone.client.screen.ModernUi.round(ctx, (width - span) / 2, y - 4,
                span, 17, 7, 0xFA101827);
        PhoneText.drawCenteredFitted(ctx, textRenderer, help, width / 2, y, span - 12, 0xFFFFFFFF, false);
    }

    private boolean focused() {
        return client.currentScreen == this && client.isWindowFocused();
    }

    @Override
    public void tick() {
        if (!focused()) held.clear();
    }

    @Override
    boolean down(long window, int key) {
        return held.contains(key);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (!focused()) return false;
        return switch (key) {
            case GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_D,
                    GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> {
                held.add(key);
                yield true;
            }
            default -> super.keyPressed(key, scan, modifiers);
        };
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        return held.remove(key) || super.keyReleased(key, scan, modifiers);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return focused() && super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return focused() && picture() != null && super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int[] box = viewport();
        return focused() && x >= box[0] && x < box[0] + box[2] && super.mouseClicked(x, y, button);
    }

    @Override
    void switchCamera(int step) {
        if (count() < 2) return;
        MineProRecorder.endPhoneFeed();
        source = null;
        lens.invalidate();
        super.switchCamera(step);
    }

    @Override
    public void record() {
        if (picture() != null || MineProRecorder.recording(MineProRecorder.Mode.FEED)) super.record();
    }

    @Override
    public void removed() {
        held.clear();
        MineProRecorder.endPhoneFeed();
        finishEmbedded();
        source = null;
        lens.close();
    }
}
