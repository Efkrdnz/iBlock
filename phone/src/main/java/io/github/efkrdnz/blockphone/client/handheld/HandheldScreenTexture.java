package io.github.efkrdnz.blockphone.client.handheld;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.VertexSorter;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/**
 * The picture on the phone in hand: an off-screen frame buffer that GUI code draws
 * in logical 90 x 150 coordinates. Sky samples at a higher density to preserve
 * small type, while the classic texture keeps its original pixel grid.
 */
public final class HandheldScreenTexture {
    public static final int WIDTH = 90;
    public static final int HEIGHT = 150;
    public static final Identifier ID = BlockPhone.id("handheld_screen");

    private static Framebuffer framebuffer;

    private HandheldScreenTexture() {
    }

    /** Draws into the texture. Must run on the render thread, outside other rendering. */
    public static void draw(MinecraftClient client, Consumer<DrawContext> painter) {
        int scale = PhoneAppearance.modern() ? 3 : 1;
        int tw = WIDTH * scale;
        int th = HEIGHT * scale;
        if (framebuffer == null) {
            framebuffer = new SimpleFramebuffer(tw, th, false, MinecraftClient.IS_SYSTEM_MAC);
            framebuffer.setClearColor(0, 0, 0, 1);
            client.getTextureManager().registerTexture(ID, new Texture());
        } else if (framebuffer.textureWidth != tw || framebuffer.textureHeight != th) {
            framebuffer.resize(tw, th, MinecraftClient.IS_SYSTEM_MAC);
        }
        framebuffer.clear(MinecraftClient.IS_SYSTEM_MAC);
        framebuffer.beginWrite(true);
        // GUI layers replace destination alpha. The finished phone display is opaque glass.
        if (scale > 1) RenderSystem.colorMask(true, true, true, false);

        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, WIDTH, HEIGHT, 0, 1000, 21000), VertexSorter.BY_Z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.translation(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();

        DrawContext ctx = new DrawContext(client, client.getBufferBuilders().getEntityVertexConsumers());
        try (var ignored = PhoneFonts.scope()) {
            painter.accept(ctx);
            ctx.draw();
        } finally {
            if (scale > 1) RenderSystem.colorMask(true, true, true, true);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            framebuffer.endWrite();
            client.getFramebuffer().beginWrite(true);
        }
    }

    /** Points the texture manager at the frame buffer's colour attachment. */
    private static final class Texture extends AbstractTexture {
        @Override
        public int getGlId() {
            return framebuffer.getColorAttachment();
        }

        @Override
        public void clearGlId() {
            // The frame buffer owns the GL texture.
        }

        @Override
        public void load(ResourceManager manager) {
        }

        @Override
        public void setFilter(boolean bilinear, boolean mipmap) {
            // The entity render pass requests nearest, even for the higher-density Sky framebuffer.
            super.setFilter(framebuffer.textureWidth > WIDTH, false);
        }
    }
}
