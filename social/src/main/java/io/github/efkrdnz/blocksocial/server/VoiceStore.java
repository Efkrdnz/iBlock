package io.github.efkrdnz.blocksocial.server;

import io.github.efkrdnz.blocksocial.BlockSocial;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.regex.Pattern;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import org.jetbrains.annotations.Nullable;

/** Voice messages, stored as {@code .bpv} files in {@code <world>/blocksocial/voice/}. */
public final class VoiceStore {
    private static final Pattern ID = Pattern.compile("[0-9a-f]{16}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private VoiceStore() {
    }

    public static boolean isValidId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    private static Path dir(MinecraftServer server) {
        return server.getSavePath(WorldSavePath.ROOT).resolve(BlockSocial.MOD_ID).resolve("voice");
    }

    public static String save(MinecraftServer server, byte[] voice) throws IOException {
        Path dir = dir(server);
        Files.createDirectories(dir);
        String id;
        do {
            byte[] bytes = new byte[8];
            RANDOM.nextBytes(bytes);
            id = HexFormat.of().formatHex(bytes);
        } while (Files.exists(dir.resolve(id + ".bpv")));
        Files.write(dir.resolve(id + ".bpv"), voice);
        return id;
    }

    public static @Nullable byte[] read(MinecraftServer server, String id) {
        if (!isValidId(id)) {
            return null;
        }
        try {
            return Files.readAllBytes(dir(server).resolve(id + ".bpv"));
        } catch (IOException e) {
            return null;
        }
    }

    public static void delete(MinecraftServer server, @Nullable String id) {
        if (isValidId(id)) {
            try {
                Files.deleteIfExists(dir(server).resolve(id + ".bpv"));
            } catch (IOException e) {
                BlockSocial.LOGGER.warn("Could not delete voice message {}", id, e);
            }
        }
    }
}
