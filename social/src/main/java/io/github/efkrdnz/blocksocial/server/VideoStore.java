package io.github.efkrdnz.blocksocial.server;

import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.net.MessageVideo;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import org.jetbrains.annotations.Nullable;

/** Clips are served only through an existing post or a matching conversation. Only server-generated ids are file names. */
final class VideoStore {
    private static final Pattern ID = Pattern.compile("[0-9a-f]{32}");

    private VideoStore() {
    }

    private static Path file(MinecraftServer server, String id) {
        return server.getSavePath(WorldSavePath.ROOT).resolve(BlockSocial.MOD_ID).resolve("videos").resolve(id + ".mp4");
    }

    static String save(MinecraftServer server, byte[] bytes) throws IOException {
        String id = UUID.randomUUID().toString().replace("-", "");
        Path file = file(server, id);
        Files.createDirectories(file.getParent());
        var output = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW);
        try (output) {
            output.write(bytes);
        } catch (IOException e) {
            delete(server, id);
            throw e;
        }
        return id;
    }

    static boolean inConversation(List<SocialData.Message> messages, String id) {
        return ID.matcher(id).matches() && messages.stream().anyMatch(message -> id.equals(message.video()));
    }

    static byte @Nullable [] read(MinecraftServer server, String id) {
        if (!ID.matcher(id).matches()) {
            return null;
        }
        try (var stream = Files.newInputStream(file(server, id), LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = stream.readNBytes(MessageVideo.MAX_BYTES + 1);
            return MessageVideo.valid(bytes) ? bytes : null;
        } catch (IOException e) {
            return null;
        }
    }

    static void delete(MinecraftServer server, @Nullable String id) {
        if (id != null && ID.matcher(id).matches()) {
            try {
                Files.deleteIfExists(file(server, id));
            } catch (IOException e) {
                BlockSocial.LOGGER.warn("Could not delete video {}", id, e);
            }
        }
    }
}
