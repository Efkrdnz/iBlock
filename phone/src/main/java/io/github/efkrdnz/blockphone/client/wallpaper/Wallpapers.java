package io.github.efkrdnz.blockphone.client.wallpaper;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.resource.Resource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * The chosen wallpaper and how to draw it. Pictures are found in every mod and resource
 * pack under {@code assets/<namespace>/textures/gui/wallpaper/}, named by the language key
 * {@code wallpaper.<namespace>.<file name>}.
 */
public final class Wallpapers {
    public static final String FOLDER = "textures/gui/wallpaper";
    /** Colour choices: top and bottom, ARGB. */
    public static final int[][] COLORS = {
            {0xFF2E4A7A, 0xFF7A4A8C}, {0xFF3A2A6A, 0xFFF08850}, {0xFF2F6B3A, 0xFF0F2A1A}, {0xFF3AA0D0, 0xFF123A6A},
            {0xFF8A2A1A, 0xFF2A0A0A}, {0xFF2A2A4A, 0xFF7A5AA0}, {0xFF40A890, 0xFF1A3A5A}, {0xFF5A5A66, 0xFF1C1C24},
            {0xFF1C1C24, 0xFF1C1C24}, {0xFF3F8F4F, 0xFF3F8F4F}, {0xFF3A6FC4, 0xFF3A6FC4}, {0xFFC04848, 0xFFC04848},
            {0xFFD9A62E, 0xFFD9A62E}, {0xFF8A5AC0, 0xFF8A5AC0}, {0xFFD86A9A, 0xFFD86A9A}, {0xFF6A6A78, 0xFF6A6A78},
    };

    private static final Map<Identifier, int[]> IMAGE_SIZES = new HashMap<>();
    @Nullable
    private static Wallpaper current;
    @Nullable
    private static PhotoTexture photo;
    @Nullable
    private static String photoFor;
    private static boolean photoLoading;

    private Wallpapers() {
    }

    public static Wallpaper current() {
        if (current == null) {
            current = Wallpaper.parse(PhoneSettings.get().wallpaper);
        }
        return current;
    }

    public static void set(Wallpaper wallpaper) {
        current = wallpaper;
        PhoneSettings.get().wallpaper = wallpaper.toString();
        PhoneSettings.save();
    }

    /** Draws the current wallpaper into the box. */
    public static void draw(DrawContext ctx, int x, int y, int width, int height) {
        draw(ctx, current(), x, y, width, height, true);
    }

    /**
     * Draws {@code wallpaper} into the box. Photos other than the current wallpaper are drawn
     * from their Gallery thumbnail ({@code full} false), for pickers.
     */
    public static void draw(DrawContext ctx, Wallpaper wallpaper, int x, int y, int width, int height, boolean full) {
        switch (wallpaper.kind()) {
            case IMAGE -> {
                Identifier id = Identifier.tryParse(wallpaper.value());
                int[] size = id == null ? null : imageSize(id);
                if (size == null) {
                    drawGradient(ctx, Wallpaper.DEFAULT, x, y, width, height);
                    return;
                }
                RenderSystem.enableBlend();
                drawCovered(ctx, id, size[0], size[1], x, y, width, height);
                RenderSystem.disableBlend();
            }
            case GRADIENT -> drawGradient(ctx, wallpaper, x, y, width, height);
            case PHOTO -> {
                PhotoTexture texture = full ? photo(wallpaper) : PhotoTextures.thumbnail(Path.of(wallpaper.value()));
                if (texture == null) {
                    drawGradient(ctx, Wallpaper.gradient(0xFF1C1C24, 0xFF1C1C24), x, y, width, height);
                    return;
                }
                PhotoDrawing.drawCovered(ctx, texture, x, y, width, height);
                // A light shade so white labels stay readable on bright photos.
                ctx.fill(x, y, x + width, y + height, 0x30000000);
            }
        }
    }

    private static void drawGradient(DrawContext ctx, Wallpaper wallpaper, int x, int y, int width, int height) {
        int top = wallpaper.top();
        int bottom = wallpaper.bottom();
        if (top == bottom) {
            ctx.fill(x, y, x + width, y + height, top);
            return;
        }
        if (PhoneAppearance.modern()) {
            ctx.fillGradient(x, y, x + width, y + height, top, bottom);
            return;
        }
        // In bands, for the pixel-art look.
        int band = height > 160 ? 4 : 3;
        for (int by = 0; by < height; by += band) {
            ctx.fill(x, y + by, x + width, y + Math.min(height, by + band), lerp(top, bottom, by / (float) height));
        }
    }

    private static void drawCovered(DrawContext ctx, Identifier id, int texW, int texH, int x, int y, int width, int height) {
        float scale = Math.max(width / (float) texW, height / (float) texH);
        int regionW = Math.min(texW, Math.round(width / scale));
        int regionH = Math.min(texH, Math.round(height / scale));
        ctx.drawTexture(id, x, y, width, height, (texW - regionW) / 2, (texH - regionH) / 2, regionW, regionH, texW, texH);
    }

    /** The full-size texture of the current photo wallpaper, loading it if needed. */
    @Nullable
    private static PhotoTexture photo(Wallpaper wallpaper) {
        if (!wallpaper.value().equals(photoFor)) {
            PhotoTextures.release(photo);
            photo = null;
            photoFor = wallpaper.value();
            photoLoading = false;
        }
        if (photo == null && !photoLoading) {
            Path file = Path.of(wallpaper.value());
            if (!Files.exists(file)) {
                return null;
            }
            photoLoading = true;
            String wanted = photoFor;
            PhotoTextures.load(file, 512, loaded -> {
                if (wanted.equals(photoFor)) {
                    photo = loaded;
                } else {
                    PhotoTextures.release(loaded);
                }
            });
        }
        return photo;
    }

    /** Width and height of a wallpaper picture, or null if it cannot be read. */
    @Nullable
    private static int[] imageSize(Identifier id) {
        return IMAGE_SIZES.computeIfAbsent(id, key -> {
            var resource = MinecraftClient.getInstance().getResourceManager().getResource(key);
            if (resource.isEmpty()) {
                return null;
            }
            try (InputStream in = resource.get().getInputStream(); NativeImage image = NativeImage.read(in)) {
                return new int[] {image.getWidth(), image.getHeight()};
            } catch (Exception e) {
                BlockPhone.LOGGER.warn("Could not read wallpaper {}", key, e);
                return null;
            }
        });
    }

    /** Every wallpaper picture in the loaded mods and resource packs, BlockPhone's own first. */
    public static List<Identifier> images() {
        IMAGE_SIZES.clear();
        Map<Identifier, Resource> found = MinecraftClient.getInstance().getResourceManager()
                .findResources(FOLDER, id -> id.getPath().endsWith(".png"));
        List<Identifier> ids = new ArrayList<>(found.keySet());
        ids.sort(Comparator.comparing((Identifier id) -> !id.getNamespace().equals(BlockPhone.MOD_ID))
                .thenComparing(Identifier::getNamespace).thenComparing(Identifier::getPath));
        return ids;
    }

    /** Name of a wallpaper picture: its language key, or the file name. */
    public static Text imageName(Identifier id) {
        String file = id.getPath().substring(id.getPath().lastIndexOf('/') + 1).replace(".png", "");
        return Text.translatableWithFallback("wallpaper." + id.getNamespace() + "." + file, file);
    }

    private static int lerp(int from, int to, float t) {
        int r = (int) (((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = (int) (((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = (int) ((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
