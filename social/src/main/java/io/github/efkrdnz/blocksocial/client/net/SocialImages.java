package io.github.efkrdnz.blocksocial.client.net;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/** Post photos downloaded from the server, kept as textures for the most recent few. */
public final class SocialImages {
    private static final int CACHE_SIZE = 24;
    private static final int MAX_SIDE = 512;

    private static final Map<String, PhotoTexture> cache = new LinkedHashMap<>(16, 0.75F, true);
    private static final Set<String> loading = new HashSet<>();
    private static final Set<String> failed = new HashSet<>();
    private static final Map<String, Download> downloads = new HashMap<>();
    /** Private photos keep their file for a while, so they can be saved to the Gallery. */
    private static final Set<String> keepPng = new HashSet<>();
    private static final Map<String, byte[]> pngs = new LinkedHashMap<>(8, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > 6;
        }
    };

    private static final class Download {
        final int total;
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        int received;

        Download(int total) {
            this.total = total;
        }
    }

    private SocialImages() {
    }

    /** The photo if it is ready; otherwise starts downloading it and returns null. */
    public static @Nullable PhotoTexture get(String imageId) {
        PhotoTexture texture = cache.get(imageId);
        if (texture != null || loading.contains(imageId) || failed.contains(imageId)) {
            return texture;
        }
        loading.add(imageId);
        JsonObject args = new JsonObject();
        args.addProperty("id", imageId);
        SocialClient.request("image", args).exceptionally(error -> {
            loading.remove(imageId);
            downloads.remove(imageId);
            failed.add(imageId);
            return null;
        });
        return null;
    }

    /** A photo from a private conversation with {@code peer}: like {@link #get}, through dm_image. */
    public static @Nullable PhotoTexture getPrivate(String peer, String imageId) {
        PhotoTexture texture = cache.get(imageId);
        if (texture != null || loading.contains(imageId) || failed.contains(imageId)) {
            return texture;
        }
        loading.add(imageId);
        keepPng.add(imageId);
        JsonObject args = new JsonObject();
        args.addProperty("peer", peer);
        args.addProperty("id", imageId);
        SocialClient.request("dm_image", args).exceptionally(error -> {
            loading.remove(imageId);
            downloads.remove(imageId);
            failed.add(imageId);
            return null;
        });
        return null;
    }

    /** The file of a private photo downloaded lately, for saving it; null if it isn't kept. */
    public static byte @Nullable [] png(String imageId) {
        return pngs.get(imageId);
    }

    public static boolean isFailed(String imageId) {
        return failed.contains(imageId);
    }

    static void onChunk(SocialPayloads.ImageChunk chunk) {
        String id = chunk.imageId();
        if (!loading.contains(id)) {
            return;
        }
        Download download = chunk.index() == 0 ? new Download(chunk.total()) : downloads.get(id);
        if (download == null || chunk.index() != download.received || chunk.total() != download.total) {
            downloads.remove(id);
            return;
        }
        downloads.put(id, download);
        download.data.writeBytes(chunk.data());
        download.received++;
        if (download.received == download.total) {
            downloads.remove(id);
            byte[] png = download.data.toByteArray();
            if (keepPng.remove(id)) {
                pngs.put(id, png);
            }
            decode(id, png);
        }
    }

    private static void decode(String id, byte[] png) {
        MinecraftClient client = MinecraftClient.getInstance();
        CompletableFuture.supplyAsync(() -> {
            try (NativeImage image = NativeImage.read(new ByteArrayInputStream(png))) {
                return PhotoStorage.scaleDown(image, MAX_SIDE);
            } catch (Exception e) {
                BlockSocial.LOGGER.warn("Could not read Blockgram photo {}", id, e);
                return null;
            }
        }, Util.getIoWorkerExecutor()).thenAcceptAsync(image -> {
            if (!loading.remove(id)) {
                if (image != null) {
                    image.close();
                }
                return;
            }
            if (image == null) {
                failed.add(id);
                return;
            }
            cache.put(id, PhotoTextures.upload(image));
            trim();
        }, client);
    }

    private static void trim() {
        var it = cache.entrySet().iterator();
        while (cache.size() > CACHE_SIZE && it.hasNext()) {
            PhotoTextures.release(it.next().getValue());
            it.remove();
        }
    }

    static void clear() {
        cache.values().forEach(PhotoTextures::release);
        cache.clear();
        loading.clear();
        failed.clear();
        downloads.clear();
        keepPng.clear();
        pngs.clear();
    }
}
