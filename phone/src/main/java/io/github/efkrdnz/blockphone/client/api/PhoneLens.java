package io.github.efkrdnz.blockphone.client.api;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.mixin.client.GameRendererAccessor;
import io.github.efkrdnz.blockphone.mixin.client.MinecraftClientAccessor;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * The phone's camera hardware: a live picture of the world, as the back camera (what the
 * player sees, without the hand) or the front camera (the player, from the phone held at
 * arm's length), cropped to the phone's shape and zoomed. The game's own view is never
 * changed: selfies and native video use a separate world render before the gameplay pass.
 *
 * <p>Apps that need the camera ({@link #request}) ask for it every tick; the highest
 * priority asking wins. The picture is a frame buffer texture, so draw it with
 * {@link #draw}; {@link #snapshot} reads it back, and {@link #addFrameListener} runs code
 * each frame once a new picture is ready (on the render thread, outside other rendering),
 * which is where photos and videos are taken.
 */
public final class PhoneLens {
    /** Priority of a call's video. */
    public static final int PRIORITY_CALL = 0;
    /** Priority of the Camera app: while it is open, it is what a call shows. */
    public static final int PRIORITY_CAMERA = 10;
    public static final float MAX_ZOOM = 6.0F;
    /**
     * A request keeps the camera on for this many client ticks. Counted in ticks, not time,
     * so a slow frame (a world loading, say) does not turn it off.
     */
    private static final int REQUEST_TICKS = 3;
    /** The front camera draws the world at most this often (about 30 times a second). */
    private static final long SELFIE_FRAME_MS = 30L;
    /** Frame buffers are freed after the camera has been off this long. */
    private static final long FREE_AFTER_MS = 5000L;

    private static int priority = Integer.MIN_VALUE;
    private static long requestedAt = -1L;
    private static long ticks;
    private static boolean selfie;
    private static boolean wide;
    private static float zoom = 1.0F;
    /** The zoom shown, easing towards {@link #zoom} each frame so zooming is smooth. */
    private static float shownZoom = 1.0F;
    private static long lastFrameAt;
    /** How quickly the shown zoom catches up: about two thirds of the way in this many ms. */
    private static final float ZOOM_EASE_MS = 70F;
    private static boolean everyFrame;
    private static boolean nativeVideo;

    @Nullable
    private static Framebuffer lensWorld;
    @Nullable
    private static SimpleFramebuffer view;
    @Nullable
    private static SimpleFramebuffer small;
    private static boolean viewSelfie;
    private static boolean renderingLens;
    private static long lastSelfieAt;
    private static long lastActiveAt;
    private static final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private PhoneLens() {
    }

    /**
     * Asks for the camera for the next few ticks; call every tick while it is
     * needed. Ignored while a higher priority holds the camera.
     *
     * @param selfie the front camera, looking back at the player
     * @param zoom   1 to {@link #MAX_ZOOM}
     * @param wide   sideways (16:9) rather than upright (9:16)
     */
    public static void request(int priority, boolean selfie, float zoom, boolean wide) {
        request(priority, selfie, zoom, wide, false);
    }

    /** Native video needs its own rear view even before the shutter starts the recorder. */
    public static void requestVideo(boolean selfie, float zoom, boolean wide) {
        request(PRIORITY_CAMERA, selfie, zoom, wide, true);
    }

    private static void request(int priority, boolean selfie, float zoom, boolean wide, boolean video) {
        long now = ticks;
        if (!active() || priority >= PhoneLens.priority) {
            PhoneLens.priority = priority;
            nativeVideo = video;
            PhoneLens.selfie = selfie;
            PhoneLens.zoom = MathHelper.clamp(zoom, 1.0F, MAX_ZOOM);
            if (!active()) {
                shownZoom = PhoneLens.zoom; // Turning on: no zooming in from before.
            }
            PhoneLens.wide = wide;
            PhoneLens.everyFrame = false;
            requestedAt = now;
        }
    }

    /** Draws the front camera every frame (when filming) rather than about 30 times a second. */
    public static void requestEveryFrame() {
        everyFrame = true;
    }

    /** Whether the camera is on. */
    public static boolean active() {
        return requestedAt >= 0 && ticks - requestedAt <= REQUEST_TICKS;
    }

    /** The priority that holds the camera, or {@link Integer#MIN_VALUE} when it is off. */
    public static int owner() {
        return active() ? priority : Integer.MIN_VALUE;
    }

    public static boolean selfie() {
        return selfie;
    }

    public static boolean wide() {
        return wide;
    }

    public static float zoom() {
        return zoom;
    }

    /** True while the front camera is drawing the world (the player is then seen from the phone). */
    public static boolean isRenderingSelfie() {
        return renderingLens && selfie;
    }

    /** Suppress recursive capture and listener dispatch during either lens pass. */
    public static boolean isRenderingLens() {
        return renderingLens;
    }

    public static void init() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(client -> ticks++);
    }

    /** Runs each frame, on the render thread, once the camera's picture is up to date. */
    public static void addFrameListener(Runnable listener) {
        listeners.add(listener);
    }

    /** The camera's picture, as big as the window allows; null before the camera's first frame. */
    public static @Nullable Framebuffer view() {
        return active() ? view : null;
    }

    // ---- called from GameRenderer ----

    /** Before the world is drawn: draw the selected lens if it needs a separate pass. */
    public static void beforeWorld(RenderTickCounter tickCounter) {
        long now = Util.getMeasuringTimeMs();
        MinecraftClient client = MinecraftClient.getInstance();
        if (!active() || client.world == null || client.player == null) {
            if (now - lastActiveAt > FREE_AFTER_MS) {
                free();
            }
            return;
        }
        lastActiveAt = now;
        // Zoom eases towards what was asked, in steps that look the same at every zoom.
        float dt = Math.min(200, now - lastFrameAt);
        lastFrameAt = now;
        float k = 1 - (float) Math.exp(-dt / ZOOM_EASE_MS);
        shownZoom = (float) Math.exp(MathHelper.lerp(k, Math.log(shownZoom), Math.log(zoom)));
        if (Math.abs(shownZoom - zoom) < 0.002F) {
            shownZoom = zoom;
        }
        if (selfie) {
            // The shared buffer may still contain a rear frame after switching lenses.
            if (!viewSelfie || everyFrame || now - lastSelfieAt >= SELFIE_FRAME_MS || lensWorld == null) {
                lastSelfieAt = now;
                renderLens(client, tickCounter, Perspective.THIRD_PERSON_FRONT);
            }
        } else if (nativeVideo) {
            renderLens(client, tickCounter, Perspective.FIRST_PERSON);
        } else {
            return;
        }
        crop(lensWorld);
        viewSelfie = selfie;
    }

    /** Only the outer gameplay pass publishes a frame. */
    public static void afterWorld() {
        if (!active()) {
            return;
        }
        if (!selfie && !nativeVideo) {
            crop(MinecraftClient.getInstance().getFramebuffer());
            viewSelfie = false;
        }
        if (view != null) {
            for (Runnable listener : listeners) {
                listener.run();
            }
        }
        // Making a frame buffer (the first time, or after a resize) points drawing at it, with
        // its size: back to the game's, or the hand would be drawn into the wrong part of the window.
        MinecraftClient.getInstance().getFramebuffer().beginWrite(true);
    }

    private static void renderLens(MinecraftClient client, RenderTickCounter tickCounter, Perspective lens) {
        Framebuffer main = client.getFramebuffer();
        if (lensWorld == null) {
            lensWorld = new SimpleFramebuffer(main.textureWidth, main.textureHeight, true, MinecraftClient.IS_SYSTEM_MAC);
            lensWorld.setClearColor(0, 0, 0, 1);
        } else if (lensWorld.textureWidth != main.textureWidth || lensWorld.textureHeight != main.textureHeight) {
            lensWorld.resize(main.textureWidth, main.textureHeight, MinecraftClient.IS_SYSTEM_MAC);
        }
        GameRenderer renderer = client.gameRenderer;
        GameRendererAccessor state = (GameRendererAccessor) renderer;
        boolean hand = state.blockphone$renderHand();
        boolean outline = state.blockphone$blockOutlineEnabled();
        Perspective perspective = client.options.getPerspective();
        renderingLens = true;
        try {
            // The world renderer draws into the game's frame buffer (and copies from it), so
            // stand ours in for it while the world is drawn from the phone.
            ((MinecraftClientAccessor) client).blockphone$setFramebuffer(lensWorld);
            lensWorld.beginWrite(true);
            client.options.setPerspective(lens);
            renderer.setRenderHand(false);
            renderer.setBlockOutlineEnabled(false);
            renderer.renderWorld(tickCounter);
        } finally {
            client.options.setPerspective(perspective);
            renderer.setRenderHand(hand);
            renderer.setBlockOutlineEnabled(outline);
            ((MinecraftClientAccessor) client).blockphone$setFramebuffer(main);
            renderingLens = false;
            main.beginWrite(true);
        }
    }

    /** Copies the middle of {@code source}, in the phone's shape and zoomed, into the view. */
    private static void crop(@Nullable Framebuffer source) {
        if (source == null) {
            return;
        }
        int sw = source.textureWidth;
        int sh = source.textureHeight;
        int ratioW = wide ? 16 : 9;
        int ratioH = wide ? 9 : 16;
        int cropW = Math.min(sw, sh * ratioW / ratioH);
        int cropH = Math.min(sh, sw * ratioH / ratioW);
        int vw = Math.max(2, cropW & ~1);
        int vh = Math.max(2, cropH & ~1);
        int previous = GlStateManager.getBoundFramebuffer();
        if (view == null || view.textureWidth != vw || view.textureHeight != vh) {
            if (view != null) {
                view.delete();
            }
            view = new SimpleFramebuffer(vw, vh, false, MinecraftClient.IS_SYSTEM_MAC);
            view.setTexFilter(GL11.GL_LINEAR);
        }
        int zw = Math.max(2, Math.round(cropW / shownZoom));
        int zh = Math.max(2, Math.round(cropH / shownZoom));
        int x0 = (sw - zw) / 2;
        int y0 = (sh - zh) / 2;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.fbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, view.fbo);
        GlStateManager._glBlitFrameBuffer(x0, y0, x0 + zw, y0 + zh, 0, 0, vw, vh, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        // The world leaves see-through pixels in its frame buffer (far terrain, in fog), which
        // the screen of the phone in hand, drawn see-through, would show as black: make it solid.
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, view.fbo);
        RenderSystem.colorMask(false, false, false, true);
        RenderSystem.clearColor(0, 0, 0, 1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
        RenderSystem.colorMask(true, true, true, true);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, previous);
    }

    private static void free() {
        shownZoom = zoom;
        if (lensWorld != null) {
            lensWorld.delete();
            lensWorld = null;
        }
        if (view != null) {
            view.delete();
            view = null;
        }
        if (small != null) {
            small.delete();
            small = null;
        }
    }

    // ---- using the picture ----

    /**
     * Draws the camera's picture in a rectangle: filling it ({@code cover}, cutting off what
     * does not fit) or fitted inside it with black bars. Draws black when the camera is off.
     */
    public static void draw(DrawContext ctx, int x, int y, int w, int h, boolean cover) {
        Framebuffer picture = view();
        if (picture == null) {
            ctx.fill(x, y, x + w, y + h, 0xFF000000);
            return;
        }
        drawTexture(ctx, picture.getColorAttachment(), picture.textureWidth, picture.textureHeight, x, y, w, h, cover, true);
    }

    /**
     * Draws a texture in a rectangle, as {@link #draw} does the camera's: any texture id,
     * {@code bottomUp} for a frame buffer's.
     */
    public static void drawTexture(DrawContext ctx, int texture, int texW, int texH, float x, float y, float w, float h,
                                   boolean cover, boolean bottomUp) {
        float picture = texW / (float) texH;
        float box = w / h;
        float u0 = 0;
        float u1 = 1;
        float v0 = 0;
        float v1 = 1;
        if (cover) {
            if (picture > box) {
                float keep = box / picture;
                u0 = (1 - keep) / 2;
                u1 = 1 - u0;
            } else {
                float keep = picture / box;
                v0 = (1 - keep) / 2;
                v1 = 1 - v0;
            }
        } else {
            ctx.fill((int) x, (int) y, (int) Math.ceil(x + w), (int) Math.ceil(y + h), 0xFF000000);
            if (picture > box) {
                float fh = w / picture;
                y += (h - fh) / 2;
                h = fh;
            } else {
                float fw = h * picture;
                x += (w - fw) / 2;
                w = fw;
            }
        }
        if (bottomUp) {
            // A frame buffer's rows run from the bottom up: the top of the picture is v = 1.
            v0 = 1 - v0;
            v1 = 1 - v1;
        }
        ctx.draw();
        RenderSystem.setShader(GameRenderer::getPositionTexProgram);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        Matrix4f matrix = ctx.getMatrices().peek().getPositionMatrix();
        BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE);
        buffer.vertex(matrix, x, y, 0).texture(u0, v0);
        buffer.vertex(matrix, x, y + h, 0).texture(u0, v1);
        buffer.vertex(matrix, x + w, y + h, 0).texture(u1, v1);
        buffer.vertex(matrix, x + w, y, 0).texture(u1, v0);
        BufferRenderer.drawWithGlobalProgram(buffer.end());
        RenderSystem.enableBlend();
    }

    /**
     * The camera's picture, made small ({@code width} by {@code height}, cut to that shape),
     * for sending. Render thread; the caller closes the image. Null when the camera is off.
     */
    public static @Nullable NativeImage snapshot(int width, int height) {
        RenderSystem.assertOnRenderThread();
        Framebuffer picture = view();
        if (picture == null) {
            return null;
        }
        if (small == null || small.textureWidth != width || small.textureHeight != height) {
            if (small != null) {
                small.delete();
            }
            small = new SimpleFramebuffer(width, height, false, MinecraftClient.IS_SYSTEM_MAC);
        }
        int pw = picture.textureWidth;
        int ph = picture.textureHeight;
        int cw = Math.min(pw, Math.round(ph * width / (float) height));
        int ch = Math.min(ph, Math.round(pw * height / (float) width));
        int x0 = (pw - cw) / 2;
        int y0 = (ph - ch) / 2;
        int previous = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, picture.fbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, small.fbo);
        GlStateManager._glBlitFrameBuffer(x0, y0, x0 + cw, y0 + ch, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, previous);
        NativeImage image = new NativeImage(width, height, false);
        RenderSystem.bindTexture(small.getColorAttachment());
        image.loadFromTextureImage(0, true);
        image.mirrorVertically();
        return image;
    }

    /** The whole picture at full size, for a photo. Render thread; the caller closes the image. */
    public static @Nullable NativeImage photo() {
        RenderSystem.assertOnRenderThread();
        Framebuffer picture = view();
        if (picture == null) {
            return null;
        }
        NativeImage image = new NativeImage(picture.textureWidth, picture.textureHeight, false);
        RenderSystem.bindTexture(picture.getColorAttachment());
        image.loadFromTextureImage(0, true);
        image.mirrorVertically();
        return image;
    }

    /** Whether the picture now comes from the front camera. */
    public static boolean showingSelfie() {
        return viewSelfie;
    }
}
