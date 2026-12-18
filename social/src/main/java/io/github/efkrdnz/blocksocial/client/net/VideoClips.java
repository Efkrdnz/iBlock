package io.github.efkrdnz.blocksocial.client.net;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.gallery.VideoViewerScreen;
import io.github.efkrdnz.blocksocial.net.MessageVideo;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/** Clips are fetched only on tap. The temporary copy belongs to the viewer, never to the Gallery. */
public final class VideoClips {
    @Nullable
    private static Download active;

    private VideoClips() {
    }

    public static CompletableFuture<JsonObject> send(String peer, Path path) {
        MinecraftClient client = MinecraftClient.getInstance();
        var connection = client.getNetworkHandler();
        return CompletableFuture.supplyAsync(() -> read(path), Util.getIoWorkerExecutor()).thenComposeAsync(bytes -> {
            if (connection == null || client.getNetworkHandler() != connection || !SocialClient.videoMessages()) {
                throw new SocialException("unavailable");
            }
            JsonObject args = new JsonObject();
            args.addProperty("to", peer);
            args.addProperty("upload", SocialClient.upload(bytes));
            return SocialClient.request("send_video", args);
        }, client);
    }

    public static byte[] read(Path file) {
        try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = stream.readNBytes(MessageVideo.MAX_BYTES + 1);
            if (bytes.length > MessageVideo.MAX_BYTES) {
                throw new SocialException("video_large");
            }
            if (!MessageVideo.valid(bytes)) {
                throw new SocialException("bad_video");
            }
            return bytes;
        } catch (IOException e) {
            throw new SocialException("bad_video");
        }
    }

    public static CompletableFuture<Path> download(String peer, String id, int bytes) {
        JsonObject args = new JsonObject();
        args.addProperty("peer", peer);
        args.addProperty("id", id);
        return download("dm_video", args, id, bytes);
    }

    public static CompletableFuture<Path> downloadPost(JsonObject post) {
        JsonObject args = new JsonObject();
        args.addProperty("post", post.get("id").getAsLong());
        return download("post_video", args, post.get("video").getAsString(), post.get("videoBytes").getAsInt());
    }

    private static CompletableFuture<Path> download(String action, JsonObject args, String id, int bytes) {
        if (active != null) {
            return CompletableFuture.failedFuture(new SocialException("slow_down"));
        }
        if (bytes < 1 || bytes > MessageVideo.MAX_BYTES || !id.matches("[0-9a-f]{32}")) {
            return CompletableFuture.failedFuture(new SocialException("bad_video"));
        }
        Download download = new Download(MessageVideo.PREFIX + id, bytes);
        active = download;
        return SocialClient.request(action, args).whenComplete((json, error) -> active = null)
                .thenApplyAsync(json -> {
                    if (download.received != bytes || json.get("bytes").getAsInt() != bytes || !MessageVideo.valid(download.data)) {
                        throw new SocialException("bad_video");
                    }
                    return temporaryCopy(download.data);
                }, Util.getIoWorkerExecutor());
    }

    private static Path temporaryCopy(byte[] data) {
        Path path = null;
        try {
            path = VideoViewerScreen.createMessageFile();
            return Files.write(path, data, LinkOption.NOFOLLOW_LINKS, java.nio.file.StandardOpenOption.WRITE);
        } catch (IOException e) {
            if (path != null) {
                VideoViewerScreen.discardMessageFile(path);
            }
            throw new SocialException("bad_video");
        }
    }

    private static final class Download {
        final String id;
        final byte[] data;
        int received;

        Download(String id, int size) {
            this.id = id;
            data = new byte[size];
        }
    }

    static void onChunk(SocialPayloads.ImageChunk chunk) {
        Download current = active;
        if (current == null || !chunk.imageId().equals(current.id) || current.received < 0) {
            return;
        }
        int size = SocialPayloads.DOWNLOAD_CHUNK;
        int remaining = current.data.length - current.received;
        if (remaining <= 0 || chunk.index() != current.received / size
                || chunk.total() != (current.data.length + size - 1) / size
                || chunk.data().length != Math.min(remaining, size)) {
            current.received = -1;
            return;
        }
        System.arraycopy(chunk.data(), 0, current.data, current.received, chunk.data().length);
        current.received += chunk.data().length;
    }
}
