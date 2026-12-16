package io.github.efkrdnz.blockphone.client.handheld;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.VertexSorter;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.LiveHandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.screen.PhoneFrame;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.Window;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

/**
 * An app that has no hand view of its own, on the phone in hand: its big-phone screen, live and
 * small. A held pointer can tap and scroll it. Normal right-click (or Enter) opens the big phone
 * to use it, and closing that puts it back in the hand, where it was.
 */
final class ScreenMirrorView extends LiveHandheldView {
    /** How often the app is drawn again, in milliseconds: twenty times a second, smooth enough for a call. */
    private static final long REDRAW_MS = 50;

    private static SimpleFramebuffer window;

    private final PhoneScreen screen;
    private long drawnAt;
    private int initWidth = -1;
    private int initHeight = -1;
    private boolean failed;

    ScreenMirrorView(PhoneScreen screen) {
        this.screen = screen;
    }

    PhoneScreen screen() {
        return screen;
    }

    @Override
    public void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen != screen && initWidth >= 0) {
            screen.tick();
        }
    }

    @Override
    public boolean landscape() {
        return screen.frame() != null && screen.frame().landscape();
    }

    private int windowX(double x) {
        PhoneFrame f = screen.frame();
        return HandPointer.project(x, landscape() ? HandPointer.HEIGHT : HandPointer.WIDTH, f.screenLeft(), f.screenWidth());
    }

    private int windowY(double y) {
        PhoneFrame f = screen.frame();
        return HandPointer.project(y, landscape() ? HandPointer.WIDTH : HandPointer.HEIGHT, f.screenTop(), f.screenBottom() - f.screenTop());
    }

    @Override
    public boolean onPointerClick(double x, double y, int width, int height) {
        if (failed || initWidth < 0 || screen.frame() == null) return false;
        int mx = windowX(x), my = windowY(y);
        screen.mouseMoved(mx, my);
        boolean handled = screen.mouseClicked(mx, my, 0);
        if (HandheldPhone.isMirroring(screen)) {
            screen.mouseReleased(mx, my, 0);
            drawnAt = 0;
        }
        return handled;
    }

    @Override
    public boolean onPointerScroll(double x, double y, int width, int height, double horizontal, double vertical) {
        if (!failed && initWidth >= 0 && screen.frame() != null) {
            screen.mouseScrolled(windowX(x), windowY(y), horizontal, vertical);
            drawnAt = 0;
        }
        return true;
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        if (nav == PhoneNav.SELECT) {
            // Used with the mouse: up to the face, on the big phone.
            MinecraftClient.getInstance().setScreen(screen);
            return true;
        }
        return false;
    }

    @Override
    public @Nullable Screen openFullScreen(Screen home) {
        return screen;
    }

    @Override
    public void onClose() {
        if (MinecraftClient.getInstance().currentScreen != screen) {
            screen.removed();
        }
    }

    /**
     * Draws the whole app, as on the big phone, into a window-sized picture now and then; {@link
     * #paint} shows the phone screen's part of it. Called before the world is drawn.
     */
    boolean redraw(MinecraftClient client) {
        long now = Util.getMeasuringTimeMs();
        if (client.currentScreen == screen) {
            drawnAt = 0; // On the big phone: drawn there. Again as soon as it is back in the hand.
            return false;
        }
        if (failed || (window != null && now - drawnAt < REDRAW_MS)) {
            return false;
        }
        drawnAt = now;
        Window win = client.getWindow();
        int fbW = win.getFramebufferWidth();
        int fbH = win.getFramebufferHeight();
        int width = win.getScaledWidth();
        int height = win.getScaledHeight();
        if (initWidth != width || initHeight != height) {
            screen.init(client, width, height);
            initWidth = width;
            initHeight = height;
        }
        if (window == null) {
            window = new SimpleFramebuffer(fbW, fbH, true, MinecraftClient.IS_SYSTEM_MAC);
            window.setClearColor(0, 0, 0, 1);
            window.setTexFilter(GL11.GL_LINEAR);
        } else if (window.textureWidth != fbW || window.textureHeight != fbH) {
            window.resize(fbW, fbH, MinecraftClient.IS_SYSTEM_MAC);
            window.setTexFilter(GL11.GL_LINEAR);
        }
        window.clear(MinecraftClient.IS_SYSTEM_MAC);
        window.beginWrite(true);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, (float) (fbW / win.getScaleFactor()),
                (float) (fbH / win.getScaleFactor()), 0, 1000, 21000), VertexSorter.BY_Z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.translation(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        DiffuseLighting.enableGuiDepthLighting();
        DrawContext ctx = new DrawContext(client, client.getBufferBuilders().getEntityVertexConsumers());
        try {
            float delta = client.getRenderTickCounter().getTickDelta(false);
            if (HandCursor.active()) {
                screen.renderMirror(ctx, windowX(HandCursor.POSITION.x()), windowY(HandCursor.POSITION.y()), delta);
            } else {
                screen.renderMirror(ctx, delta);
            }
            ctx.draw();
        } catch (RuntimeException e) {
            // An app that cannot be drawn this way shows its last picture rather than breaking the game.
            failed = true;
            BlockPhone.LOGGER.warn("Could not show {} on the phone in hand", screen.getClass().getName(), e);
        } finally {
            RenderSystem.disableScissor();
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            window.endWrite();
            client.getFramebuffer().beginWrite(true);
        }
        return true;
    }

    @Override
    public void paint(DrawContext ctx, int width, int height) {
        ctx.fill(0, 0, width, height, 0xFF000000);
        Window win = MinecraftClient.getInstance().getWindow();
        PhoneFrame frame = screen.frame();
        if (window == null || frame == null) {
            return;
        }
        // The phone screen's part of the window, in texture coordinates; frame buffers run bottom up.
        double scale = win.getScaleFactor();
        float u0 = (float) (frame.screenLeft() * scale / window.textureWidth);
        float u1 = (float) (frame.screenRight() * scale / window.textureWidth);
        float vTop = 1 - (float) (frame.screenTop() * scale / window.textureHeight);
        float vBottom = 1 - (float) (frame.screenBottom() * scale / window.textureHeight);
        ctx.draw();
        RenderSystem.setShader(GameRenderer::getPositionTexProgram);
        RenderSystem.setShaderTexture(0, window.getColorAttachment());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        Matrix4f matrix = ctx.getMatrices().peek().getPositionMatrix();
        BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE);
        buffer.vertex(matrix, 0, 0, 0).texture(u0, vTop);
        buffer.vertex(matrix, 0, height, 0).texture(u0, vBottom);
        buffer.vertex(matrix, width, height, 0).texture(u1, vBottom);
        buffer.vertex(matrix, width, 0, 0).texture(u1, vTop);
        BufferRenderer.drawWithGlobalProgram(buffer.end());
        RenderSystem.enableBlend();
    }
}
