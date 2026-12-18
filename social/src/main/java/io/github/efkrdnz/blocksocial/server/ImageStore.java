package io.github.efkrdnz.blocksocial.server;

import io.github.efkrdnz.blocksocial.BlockSocial;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import org.jetbrains.annotations.Nullable;

/** Post photos, stored as PNG files in {@code <world>/blocksocial/images/}. */
public final class ImageStore {
    public static final int MAX_BYTES = 1_500_000;
    public static final int MAX_SIDE = 1024;
    private static final Pattern ID = Pattern.compile("[0-9a-f]{16}");
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final SecureRandom RANDOM = new SecureRandom();

    private ImageStore() {
    }

    public static boolean isValidId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    private static Path dir(MinecraftServer server) {
        return server.getSavePath(WorldSavePath.ROOT).resolve(BlockSocial.MOD_ID).resolve("images");
    }

    /** Checks an uploaded photo and returns its size, or null when it is not a usable PNG. */
    public static int @Nullable [] inspect(byte[] png) {
        if (png.length < 24 || png.length > MAX_BYTES) {
            return null;
        }
        for (int i = 0; i < PNG_MAGIC.length; i++) {
            if (png[i] != PNG_MAGIC[i]) {
                return null;
            }
        }
        // Bound poster dimensions before ImageIO allocates a raster.
        var header = java.nio.ByteBuffer.wrap(png);
        if (header.getInt(8) != 13 || header.getInt(12) != 0x49484452
                || header.getInt(16) <= 0 || header.getInt(16) > MAX_SIDE
                || header.getInt(20) <= 0 || header.getInt(20) > MAX_SIDE) {
            return null;
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null || image.getWidth() > MAX_SIDE || image.getHeight() > MAX_SIDE) {
                return null;
            }
            return new int[]{image.getWidth(), image.getHeight()};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static String save(MinecraftServer server, byte[] png) throws IOException {
        Path dir = dir(server);
        Files.createDirectories(dir);
        String id;
        do {
            byte[] bytes = new byte[8];
            RANDOM.nextBytes(bytes);
            id = HexFormat.of().formatHex(bytes);
        } while (Files.exists(dir.resolve(id + ".png")));
        Files.write(dir.resolve(id + ".png"), png);
        return id;
    }

    public static @Nullable byte[] read(MinecraftServer server, String id) {
        if (!isValidId(id)) {
            return null;
        }
        try {
            return Files.readAllBytes(dir(server).resolve(id + ".png"));
        } catch (IOException e) {
            return null;
        }
    }

    public static void delete(MinecraftServer server, String id) {
        if (isValidId(id)) {
            try {
                Files.deleteIfExists(dir(server).resolve(id + ".png"));
            } catch (IOException e) {
                BlockSocial.LOGGER.warn("Could not delete image {}", id, e);
            }
        }
    }
}
