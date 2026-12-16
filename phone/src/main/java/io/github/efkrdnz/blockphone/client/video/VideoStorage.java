package io.github.efkrdnz.blockphone.client.video;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.MinecraftClient;

/**
 * Videos live in {@code .minecraft/blockphone/videos/} as MP4 files. Next to each is a
 * PNG picture from it (what the gallery shows) and the same JSON details a photo has,
 * plus a {@code video} entry with its length and size.
 */
public final class VideoStorage {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");

    private VideoStorage() {
    }

    public static Path videosDir() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("blockphone").resolve("videos");
    }

    /** The pictures of the videos, newest first; {@link #videoFor} gives each one's video. */
    public static List<Path> listPosters() {
        return PhotoStorage.list(videosDir()).stream().filter(p -> Files.isRegularFile(videoFor(p))).toList();
    }

    public static Path newVideoFile() throws IOException {
        Path dir = videosDir();
        Files.createDirectories(dir);
        String base = FILE_NAME.format(LocalDateTime.now());
        Path file = dir.resolve(base + ".mp4");
        for (int i = 2; Files.exists(file); i++) {
            file = dir.resolve(base + "_" + i + ".mp4");
        }
        return file;
    }

    /** True if {@code path} is the picture of a video. */
    public static boolean isPoster(Path path) {
        return path.getFileName().toString().toLowerCase().endsWith(".png") && Files.isRegularFile(videoFor(path));
    }

    public static Path videoFor(Path poster) {
        return poster.resolveSibling(stem(poster) + ".mp4");
    }

    public static Path posterFor(Path video) {
        return video.resolveSibling(stem(video) + ".png");
    }

    private static String stem(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    public static void writeMetadata(Path poster, JsonObject metadata) throws IOException {
        try (Writer writer = Files.newBufferedWriter(poster.resolveSibling(stem(poster) + ".json"))) {
            GSON.toJson(metadata, writer);
        }
    }

    /** Length in seconds, from the video's details; 0 if unknown. */
    public static double duration(Path poster) {
        Optional<JsonObject> meta = PhotoStorage.readMetadata(poster);
        if (meta.isPresent() && meta.get().get("video") instanceof JsonObject video) {
            JsonElement duration = video.get("duration");
            if (duration != null && duration.isJsonPrimitive()) {
                return duration.getAsDouble();
            }
        }
        return 0;
    }

    /** "0:07", "1:23". */
    public static String formatTime(double seconds) {
        int s = (int) Math.max(0, Math.round(seconds));
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    public static void delete(Path poster) throws IOException {
        Files.deleteIfExists(videoFor(poster));
        PhotoStorage.delete(poster);
    }
}
