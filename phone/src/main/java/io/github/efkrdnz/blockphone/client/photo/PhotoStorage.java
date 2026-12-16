package io.github.efkrdnz.blockphone.client.photo;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;

/**
 * Photos live in {@code .minecraft/blockphone/photos/} as PNG files, each with a
 * JSON sidecar holding where and how it was taken. Screenshots are read from the
 * normal {@code .minecraft/screenshots/} folder.
 */
public final class PhotoStorage {
    /** Longest side of a saved photo, in pixels. Bigger frames are scaled down. */
    public static final int MAX_PHOTO_SIZE = 1920;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");

    private PhotoStorage() {
    }

    public static Path photosDir() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("blockphone").resolve("photos");
    }

    public static Path screenshotsDir() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("screenshots");
    }

    /** PNG files in {@code dir}, newest first. A missing folder is an empty list. */
    public static List<Path> list(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> pngs = new ArrayList<>(files
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".png"))
                    .filter(Files::isRegularFile)
                    .toList());
            pngs.sort(Comparator.comparing(PhotoStorage::lastModified).reversed());
            return pngs;
        } catch (IOException e) {
            BlockPhone.LOGGER.warn("Could not list {}", dir, e);
            return List.of();
        }
    }

    public static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    /**
     * Scales, filters and writes a captured frame on the IO thread. Takes ownership of
     * {@code frame} and closes it.
     */
    public static CompletableFuture<Path> save(NativeImage frame, PhotoFilter filter, JsonObject metadata) {
        return CompletableFuture.supplyAsync(() -> {
            try (frame; NativeImage photo = scaleDown(frame, MAX_PHOTO_SIZE)) {
                photo.apply(filter::apply);
                Path dir = photosDir();
                Files.createDirectories(dir);
                Path file = uniqueFile(dir, FILE_NAME.format(LocalDateTime.now()));
                photo.writeTo(file);
                try (Writer writer = Files.newBufferedWriter(sidecar(file))) {
                    GSON.toJson(metadata, writer);
                }
                return file;
            } catch (IOException e) {
                throw new RuntimeException("Could not save photo", e);
            }
        }, Util.getIoWorkerExecutor());
    }

    /** A copy of {@code image} whose longest side is at most {@code maxSize}. */
    public static NativeImage scaleDown(NativeImage image, int maxSize) {
        int width = image.getWidth();
        int height = image.getHeight();
        float scale = Math.min(1.0F, maxSize / (float) Math.max(width, height));
        int newWidth = Math.max(1, Math.round(width * scale));
        int newHeight = Math.max(1, Math.round(height * scale));
        NativeImage out = new NativeImage(image.getFormat(), newWidth, newHeight, false);
        if (scale == 1.0F) {
            out.copyFrom(image);
        } else {
            image.resizeSubRectTo(0, 0, width, height, out);
        }
        return out;
    }

    private static Path uniqueFile(Path dir, String baseName) {
        Path file = dir.resolve(baseName + ".png");
        for (int i = 2; Files.exists(file); i++) {
            file = dir.resolve(baseName + "_" + i + ".png");
        }
        return file;
    }

    private static Path sidecar(Path png) {
        String name = png.getFileName().toString();
        return png.resolveSibling(name.substring(0, name.length() - 4) + ".json");
    }

    /** The JSON written next to a camera photo; empty for screenshots. */
    public static Optional<JsonObject> readMetadata(Path png) {
        Path json = sidecar(png);
        if (!Files.isRegularFile(json)) {
            return Optional.empty();
        }
        try (Reader reader = Files.newBufferedReader(json)) {
            return Optional.ofNullable(GSON.fromJson(reader, JsonObject.class));
        } catch (Exception e) {
            BlockPhone.LOGGER.warn("Could not read {}", json, e);
            return Optional.empty();
        }
    }

    public static void delete(Path png) throws IOException {
        Files.deleteIfExists(png);
        Files.deleteIfExists(sidecar(png));
    }
}
