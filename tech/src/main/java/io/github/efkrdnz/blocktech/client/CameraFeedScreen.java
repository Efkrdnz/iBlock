package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.block.CameraMount;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlockEntity;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

/**
 * A live camera feed on the phone, held sideways. Drag or use the arrow keys / WASD to turn
 * the camera (as far as its mount lets it), scroll to zoom, Q and E for the previous and next
 * camera. The new aim is saved on the camera, so its head turns in the world too.
 */
public class CameraFeedScreen extends Screen implements FeedHost {
    private static final float KEY_TURN_SPEED = 70; // degrees per second
    private static final float DRAG_SPEED = 0.35f;
    private static final long AIM_SEND_MS = 100;
    private static final int GREEN = FeedChrome.GREEN;

    private final Screen parent;
    private final List<TechDevice> cameras;
    private int index;
    private float yaw;
    private float pitch;
    private float zoom = 1;
    private boolean aimChanged;
    private long lastAimSent;
    private long lastFrame;
    private boolean signal;
    // Viewport, in GUI pixels.
    private int vx;
    private int vy;
    private int vw;
    private int vh;

    public CameraFeedScreen(Screen parent, List<TechDevice> cameras, int index) {
        super(Text.translatable("app.blocktech.cameras"));
        this.parent = parent;
        this.cameras = cameras;
        this.index = MathHelper.clamp(index, 0, cameras.size() - 1);
        startCamera();
    }

    protected TechDevice camera() {
        return cameras.get(index);
    }

    /** Where the picture is drawn: x, y, width and height in GUI pixels. */
    protected int[] viewport() {
        return new int[]{vx, vy, vw, vh};
    }

    /** Whether the picture is showing (the camera is in range and not jammed). */
    protected boolean signal() {
        return signal;
    }

    private void startCamera() {
        TechDevice camera = camera();
        yaw = camera.yaw();
        pitch = camera.pitch();
        aimChanged = false;
        // The live block entity knows the latest aim if the camera is nearby.
        SecurityCameraBlockEntity live = live();
        if (live != null) {
            yaw = live.yaw();
            pitch = live.pitch();
        }
    }

    /** The camera's block entity on this client, or null when it is out of range. */
    SecurityCameraBlockEntity live() {
        TechDevice camera = camera();
        if (client == null || client.world == null || client.world.getRegistryKey() != camera.dimension()
                || !client.world.getChunkManager().isChunkLoaded(camera.pos().getX() >> 4, camera.pos().getZ() >> 4)) {
            return null;
        }
        return client.world.getBlockEntity(camera.pos()) instanceof SecurityCameraBlockEntity live ? live : null;
    }

    @Override
    protected void init() {
        textRenderer = PhoneFonts.ui(client.textRenderer);
        // A phone on its side, as large as the window allows at 16:9.
        int[] view = FeedChrome.viewport(width, height);
        vx = view[0];
        vy = view[1];
        vw = view[2];
        vh = view[3];
        if (lastFrame == 0) {
            startCamera();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // The world behind is the feed: no blur, no darkening.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        try (var ignored = PhoneFonts.scope()) {
            renderInterface(ctx, mouseX, mouseY, delta);
        }
    }

    private void renderInterface(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long now = System.currentTimeMillis();
        float seconds = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        turnWithKeys(seconds);
        TechDevice camera = camera();
        SecurityCameraBlockEntity live = live();
        boolean jammed = io.github.efkrdnz.blocktech.TechHooks.feedJammed.test(camera.id());
        signal = live != null && !jammed;
        if (signal) {
            Vec3d lens = CameraMount.lens(camera.pos(), yaw, pitch);
            CameraFeed.show(camera.pos(), lens, yaw, pitch, zoom);
        } else {
            CameraFeed.stop();
        }
        sendAim(now, false);

        FeedChrome.bezel(ctx, width, height, vx, vy, vw, vh);

        if (!signal) {
            FeedChrome.staticNoise(ctx, vx, vy, vw, vh);
            Text lost = Text.translatable(jammed ? "tech.blocktech.feed.jammed"
                    : camera.online() ? "tech.blocktech.feed.no_signal" : "tech.blocktech.feed.offline");
            ctx.drawCenteredTextWithShadow(textRenderer, lost, vx + vw / 2, vy + vh / 2 - 8, 0xFFFFFFFF);
            ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable(jammed ? "tech.blocktech.feed.jammed_hint" : "tech.blocktech.feed.range"),
                    vx + vw / 2, vy + vh / 2 + 4, 0xFFB0B0B0);
        } else {
            drawOverlay(ctx, camera);
        }
        drawTopBar(ctx, camera, mouseX, mouseY);
    }

    void drawOverlay(DrawContext ctx, TechDevice camera) {
        // Corner brackets.
        int m = 8;
        int l = 12;
        int c = 0xC0FFFFFF;
        ctx.fill(vx + m, vy + m + 14, vx + m + l, vy + m + 15, c);
        ctx.fill(vx + m, vy + m + 14, vx + m + 1, vy + m + 14 + l, c);
        ctx.fill(vx + vw - m - l, vy + m + 14, vx + vw - m, vy + m + 15, c);
        ctx.fill(vx + vw - m - 1, vy + m + 14, vx + vw - m, vy + m + 14 + l, c);
        ctx.fill(vx + m, vy + vh - m - 1, vx + m + l, vy + vh - m, c);
        ctx.fill(vx + m, vy + vh - m - l, vx + m + 1, vy + vh - m, c);
        ctx.fill(vx + vw - m - l, vy + vh - m - 1, vx + vw - m, vy + vh - m, c);
        ctx.fill(vx + vw - m - 1, vy + vh - m - l, vx + vw - m, vy + vh - m, c);

        // Bottom line: clock, heading and zoom.
        String clock = FeedChrome.clock(client);
        ctx.drawTextWithShadow(textRenderer, clock, vx + m + 4, vy + vh - m - 12, 0xFFFFFFFF);
        String heading = Text.translatable("tech.blocktech.feed.heading", compass(yaw), Math.round(-pitch)).getString();
        String zoomText = String.format("%.1fx", zoom);
        ctx.drawTextWithShadow(textRenderer, heading + "  " + zoomText,
                vx + vw - m - 4 - textRenderer.getWidth(heading + "  " + zoomText), vy + vh - m - 12, 0xFFFFFFFF);

        // Turn limits: a small bar for pan (wall cameras) and one for tilt.
        int barY = vy + vh - m - 22;
        if (CameraMount.kind(camera.facing()) == CameraMount.Kind.WALL) {
            float base = camera.facing().asRotation();
            float offset = MathHelper.wrapDegrees(yaw - base);
            int bw = 60;
            int bx = vx + vw / 2 - bw / 2;
            ctx.fill(bx, barY, bx + bw, barY + 2, 0x80FFFFFF);
            int knob = bx + Math.round((offset + CameraMount.WALL_PAN) / (2 * CameraMount.WALL_PAN) * (bw - 4));
            ctx.fill(knob, barY - 2, knob + 4, barY + 4, GREEN);
        }
        float min = CameraMount.minPitch(camera.facing());
        float max = CameraMount.maxPitch(camera.facing());
        int bh = 50;
        int by = vy + vh / 2 - bh / 2;
        int bx = vx + vw - m - 6;
        ctx.fill(bx, by, bx + 2, by + bh, 0x80FFFFFF);
        int knob = by + Math.round((pitch - min) / (max - min) * (bh - 4));
        ctx.fill(bx - 2, knob, bx + 4, knob + 4, GREEN);

        drawHelp(ctx);
    }

    void drawHelp(DrawContext ctx) {
        ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable("tech.blocktech.feed.help"),
                vx + vw / 2, vy + vh + 14, 0xFFB0B0B0);
    }

    void drawTopBar(DrawContext ctx, TechDevice camera, int mouseX, int mouseY) {
        FeedChrome.titleBar(ctx, vx, vy, vw);
        boolean blink = (System.currentTimeMillis() / 600) % 2 == 0;
        if (signal()) {
            if (blink) {
                FeedChrome.liveDot(ctx, vx, vy);
            }
            ctx.drawTextWithShadow(textRenderer, Text.translatable("tech.blocktech.feed.live"), vx + 14, vy + 3, 0xFFFFFFFF);
        }
        String title = feedTitle();
        ctx.drawCenteredTextWithShadow(textRenderer, title, vx + vw / 2, vy + 3, 0xFFFFFFFF);
        if (cameras.size() > 1) {
            int lx = vx + vw / 2 - textRenderer.getWidth(title) / 2 - 14;
            int rx = vx + vw / 2 + textRenderer.getWidth(title) / 2 + 8;
            ctx.drawTextWithShadow(textRenderer, "<", lx, vy + 3, inArrow(mouseX, mouseY, lx) ? GREEN : 0xFFFFFFFF);
            ctx.drawTextWithShadow(textRenderer, ">", rx, vy + 3, inArrow(mouseX, mouseY, rx) ? GREEN : 0xFFFFFFFF);
        }
        FeedChrome.recordButton(ctx, textRenderer, vx, vy, vw, mouseX, mouseY);
        String close = "x";
        ctx.drawTextWithShadow(textRenderer, close, vx + vw - 10, vy + 3,
                mouseX >= vx + vw - 14 && mouseY < vy + 14 && mouseY >= vy ? GREEN : 0xFFFFFFFF);
    }

    private boolean inArrow(double mouseX, double mouseY, int x) {
        return mouseX >= x - 3 && mouseX < x + 9 && mouseY >= vy && mouseY < vy + 14;
    }

    private static String compass(float yaw) {
        String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        int i = Math.floorMod(Math.round(MathHelper.wrapDegrees(yaw) / 45f), 8);
        return names[i];
    }

    String feedTitle() {
        return camera().name() + "  " + (index + 1) + "/" + cameras.size();
    }

    boolean down(long window, int key) {
        return InputUtil.isKeyPressed(window, key);
    }

    private void turnWithKeys(float seconds) {
        if (client == null || seconds <= 0) {
            return;
        }
        long window = client.getWindow().getHandle();
        float dx = 0;
        float dy = 0;
        if (down(window, GLFW.GLFW_KEY_LEFT) || down(window, GLFW.GLFW_KEY_A)) {
            dx -= 1;
        }
        if (down(window, GLFW.GLFW_KEY_RIGHT) || down(window, GLFW.GLFW_KEY_D)) {
            dx += 1;
        }
        if (down(window, GLFW.GLFW_KEY_UP) || down(window, GLFW.GLFW_KEY_W)) {
            dy -= 1;
        }
        if (down(window, GLFW.GLFW_KEY_DOWN) || down(window, GLFW.GLFW_KEY_S)) {
            dy += 1;
        }
        if (dx != 0 || dy != 0) {
            float speed = KEY_TURN_SPEED * seconds / zoom;
            turn(dx * speed, dy * speed);
        }
    }

    /** Turns the camera by these many degrees, within its mount's limits. */
    public void turn(float dYaw, float dPitch) {
        if (!signal && lastFrame != 0) {
            return;
        }
        TechDevice camera = camera();
        float newYaw = CameraMount.clampYaw(camera.facing(), yaw + dYaw);
        float newPitch = CameraMount.clampPitch(camera.facing(), pitch + dPitch);
        if (newYaw != yaw || newPitch != pitch) {
            yaw = newYaw;
            pitch = newPitch;
            aimChanged = true;
        }
    }

    private void sendAim(long now, boolean force) {
        if (!aimChanged || (!force && now - lastAimSent < AIM_SEND_MS)) {
            return;
        }
        aimChanged = false;
        lastAimSent = now;
        JsonObject args = new JsonObject();
        args.addProperty("id", camera().id());
        args.addProperty("yaw", yaw);
        args.addProperty("pitch", pitch);
        TechClient.request("aim", args).exceptionally(error -> {
            if (TechException.key(error).equals("slow_down")) {
                aimChanged = true; // try again on the next send
            }
            return null;
        });
        updateList();
    }

    /** Keeps the list the feed was opened from in step with the new aim. */
    private void updateList() {
        TechDevice c = camera();
        cameras.set(index, new TechDevice(c.id(), c.type(), c.name(), c.dimension(), c.pos(), c.online(), c.facing(),
                yaw, pitch, c.alerts(), c.paper(), c.ink(), c.entity()));
    }

    float yaw() { return yaw; }
    float pitch() { return pitch; }
    float zoom() { return zoom; }
    int count() { return cameras.size(); }
    int number() { return index + 1; }

    // Share aim limits and rate-limited server requests with the dedicated viewer.
    void updateEmbedded(boolean available, boolean keyboard) {
        signal = available;
        long now = System.currentTimeMillis();
        if (keyboard && signal && lastFrame != 0) turnWithKeys(Math.min(0.1f, (now - lastFrame) / 1000f));
        lastFrame = now;
        if (signal) sendAim(now, false);
        else aimChanged = false;
    }

    void finishEmbedded() {
        sendAim(System.currentTimeMillis(), true);
    }

    void switchCamera(int step) {
        if (cameras.size() < 2) {
            return;
        }
        sendAim(System.currentTimeMillis(), true);
        index = Math.floorMod(index + step, cameras.size());
        zoom = 1;
        lastFrame = 0;
        startCamera();
        PhoneSounds.click();
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (button == 0) {
            turn((float) deltaX * DRAG_SPEED * 2 / zoom, (float) deltaY * DRAG_SPEED * 2 / zoom);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        zoom = MathHelper.clamp(zoom + (float) verticalAmount * 0.25f, 1, 4);
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && FeedChrome.hoverRecord(vx, vy, vw, mouseX, mouseY)) {
            PhoneSounds.click();
            record();
            return true;
        }
        if (button == 0 && mouseY >= vy && mouseY < vy + 14) {
            if (mouseX >= vx + vw - 14) {
                PhoneSounds.click();
                close();
                return true;
            }
            String title = feedTitle();
            int lx = vx + vw / 2 - textRenderer.getWidth(title) / 2 - 14;
            int rx = vx + vw / 2 + textRenderer.getWidth(title) / 2 + 8;
            if (inArrow(mouseX, mouseY, lx)) {
                switchCamera(-1);
                return true;
            }
            if (inArrow(mouseX, mouseY, rx)) {
                switchCamera(1);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_PAGE_UP -> {
                switchCamera(-1);
                return true;
            }
            case GLFW.GLFW_KEY_E, GLFW.GLFW_KEY_PAGE_DOWN -> {
                switchCamera(1);
                return true;
            }
            case GLFW.GLFW_KEY_R -> {
                record();
                return true;
            }
            case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> {
                zoom = Math.min(4, zoom + 0.5f);
                return true;
            }
            case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> {
                zoom = Math.max(1, zoom - 0.5f);
                return true;
            }
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
    }

    /** Starts or stops filming this camera's picture. */
    public void record() {
        if (!signal && !MineProRecorder.recording()) {
            return;
        }
        MineProRecorder.toggleFeed("camera:" + camera().name());
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    @Override
    public void removed() {
        sendAim(System.currentTimeMillis(), true);
        CameraFeed.stop();
    }

    /** For the demo: sets the aim and zoom as if the player had turned the camera. */
    public void setView(float newYaw, float newPitch, float newZoom) {
        TechDevice camera = camera();
        yaw = CameraMount.clampYaw(camera.facing(), newYaw);
        pitch = CameraMount.clampPitch(camera.facing(), newPitch);
        zoom = MathHelper.clamp(newZoom, 1, 4);
        aimChanged = true;
    }
}
