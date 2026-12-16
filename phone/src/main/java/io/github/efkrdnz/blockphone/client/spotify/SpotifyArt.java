package io.github.efkrdnz.blockphone.client.spotify;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import org.jetbrains.annotations.Nullable;

/** Album covers, downloaded once and kept as textures (the most recent few dozen). */
public final class SpotifyArt {
    private static final int MAX = 48;
    private static final Map<String, PhotoTexture> TEXTURES = new LinkedHashMap<>(16, 0.75F, true);
    private static final Set<String> LOADING = new HashSet<>();
    private static final Set<String> FAILED = new HashSet<>();

    private SpotifyArt() {
    }

    /** The cover at {@code url}, or null while it downloads (it starts downloading now). */
    public static @Nullable PhotoTexture get(String url) {
        if (url == null || url.isEmpty()) {
            return null;
        }
        PhotoTexture texture = TEXTURES.get(url);
        if (texture != null || LOADING.contains(url) || FAILED.contains(url)) {
            return texture;
        }
        LOADING.add(url);
        SpotifyApi.EXECUTOR.execute(() -> {
            NativeImage image = null;
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).GET().build();
                HttpResponse<byte[]> response = SpotifyApi.HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
                // Covers are JPEGs, which Minecraft cannot read itself.
                BufferedImage read = response.statusCode() == 200 ? ImageIO.read(new ByteArrayInputStream(response.body())) : null;
                if (read != null) {
                    image = toNative(read);
                }
            } catch (Exception e) {
                BlockPhone.LOGGER.debug("Could not load cover {}", url, e);
            }
            NativeImage loaded = image;
            MinecraftClient.getInstance().execute(() -> {
                LOADING.remove(url);
                if (loaded == null) {
                    FAILED.add(url);
                    return;
                }
                TEXTURES.put(url, PhotoTextures.upload(loaded));
                if (TEXTURES.size() > MAX) {
                    var oldest = TEXTURES.entrySet().iterator().next();
                    PhotoTextures.release(oldest.getValue());
                    TEXTURES.remove(oldest.getKey());
                }
            });
        });
        return null;
    }

    private static NativeImage toNative(BufferedImage read) {
        int w = read.getWidth();
        int h = read.getHeight();
        NativeImage image = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = read.getRGB(x, y);
                // NativeImage wants ABGR.
                int abgr = (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16);
                image.setColor(x, y, abgr);
            }
        }
        return image;
    }

    /** Draws a cover in a square, or a placeholder note while it loads (or if there is none). */
    public static void draw(DrawContext ctx, String url, int x, int y, int size) {
        PhotoTexture texture = get(url);
        if (texture != null) {
            ctx.drawTexture(texture.id(), x, y, size, size, 0, 0, texture.width(), texture.height(),
                    texture.width(), texture.height());
            return;
        }
        ctx.fill(x, y, x + size, y + size, 0xFF2A2A34);
        SpotifyIcons.draw(ctx, SpotifyIcons.NOTE, x + (size - 7) / 2, y + (size - 7) / 2, 0xFF5A5A6A);
    }

    /** Frees every cover, when leaving the world. */
    public static void clear() {
        TEXTURES.values().forEach(PhotoTextures::release);
        TEXTURES.clear();
        FAILED.clear();
    }
}
