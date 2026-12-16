package io.github.efkrdnz.blockphone.client.photo;

import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/**
 * Loads photo files into textures off the render thread.
 *
 * <p>Thumbnails are cached (the most recently used {@value #MAX_THUMBNAILS}) and shared
 * by the gallery and the camera. Full-size images are loaded one at a time by whoever
 * shows them, and released with {@link #release}.
 */
public final class PhotoTextures {
    public static final int THUMBNAIL_SIZE = 128;
    public static final int FULL_SIZE = 2048;
    private static final int MAX_THUMBNAILS = 96;

    private static final Map<Path, PhotoTexture> THUMBNAILS = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Path, PhotoTexture> eldest) {
            if (size() > MAX_THUMBNAILS) {
                release(eldest.getValue());
                return true;
            }
            return false;
        }
    };
    private static final Set<Path> LOADING = new HashSet<>();
    private static final Set<Path> FAILED = new HashSet<>();
    /** Bumped by {@link #clear}, so loads started before it are thrown away. */
    private static int generation;

    private PhotoTextures() {
    }

    /** The thumbnail of {@code path}, or null while it loads (or if it cannot be read). */
    @Nullable
    public static PhotoTexture thumbnail(Path path) {
        PhotoTexture texture = THUMBNAILS.get(path);
        if (texture == null && !FAILED.contains(path) && LOADING.add(path)) {
            int startedIn = generation;
            load(path, THUMBNAIL_SIZE, loaded -> {
                LOADING.remove(path);
                if (loaded == null) {
                    FAILED.add(path);
                } else if (startedIn != generation) {
                    release(loaded);
                } else {
                    THUMBNAILS.put(path, loaded);
                }
            });
        }
        return texture;
    }

    /** Drops the cached thumbnail of a file that was deleted or changed. */
    public static void invalidate(Path path) {
        PhotoTexture texture = THUMBNAILS.remove(path);
        if (texture != null) {
            release(texture);
        }
        FAILED.remove(path);
    }

    /** Frees every cached thumbnail, e.g. when leaving a world. */
    public static void clear() {
        generation++;
        THUMBNAILS.values().forEach(PhotoTextures::release);
        THUMBNAILS.clear();
        LOADING.clear();
        FAILED.clear();
    }

    /**
     * Reads {@code path}, scales it so its longest side is at most {@code maxSize}, and
     * hands the texture to {@code callback} on the render thread (null if it failed).
     */
    public static void load(Path path, int maxSize, Consumer<@Nullable PhotoTexture> callback) {
        MinecraftClient client = MinecraftClient.getInstance();
        CompletableFuture.supplyAsync(() -> {
            try (InputStream in = Files.newInputStream(path); NativeImage image = NativeImage.read(in)) {
                return PhotoStorage.scaleDown(image, maxSize);
            } catch (Exception e) {
                BlockPhone.LOGGER.warn("Could not load photo {}", path, e);
                return null;
            }
        }, Util.getIoWorkerExecutor()).thenAcceptAsync(image -> {
            if (image == null) {
                callback.accept(null);
                return;
            }
            NativeImageBackedTexture texture = new NativeImageBackedTexture(image);
            var id = client.getTextureManager().registerDynamicTexture("blockphone_photo", texture);
            callback.accept(new PhotoTexture(id, image.getWidth(), image.getHeight()));
        }, client);
    }

    /** Uploads an already decoded image (takes ownership of it). Render thread only. */
    public static PhotoTexture upload(NativeImage image) {
        NativeImageBackedTexture texture = new NativeImageBackedTexture(image);
        var id = MinecraftClient.getInstance().getTextureManager().registerDynamicTexture("blockphone_photo", texture);
        return new PhotoTexture(id, image.getWidth(), image.getHeight());
    }

    public static void release(@Nullable PhotoTexture texture) {
        if (texture != null) {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(texture.id());
        }
    }
}
