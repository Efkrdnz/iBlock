package io.github.efkrdnz.blocksocial.client.net;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** Voice messages downloaded from the server, the most recent few kept ready to play. */
public final class VoiceClips {
    private static final int CACHE_SIZE = 16;

    private static final Map<String, short[]> cache = new LinkedHashMap<>(16, 0.75F, true);
    private static final Set<String> loading = new HashSet<>();
    private static final Set<String> failed = new HashSet<>();
    private static final Map<String, ByteArrayOutputStream> parts = new HashMap<>();
    private static final Map<String, Integer> received = new HashMap<>();

    private VoiceClips() {
    }

    /** The sound if it is here; otherwise starts fetching it and returns null. */
    public static short @Nullable [] get(String peer, String id) {
        short[] pcm = cache.get(id);
        if (pcm != null || loading.contains(id) || failed.contains(id)) {
            return pcm;
        }
        loading.add(id);
        JsonObject args = new JsonObject();
        args.addProperty("peer", peer);
        args.addProperty("id", id);
        SocialClient.request("voice", args).exceptionally(error -> {
            loading.remove(id);
            parts.remove(id);
            failed.add(id);
            return null;
        });
        return null;
    }

    public static boolean isLoading(String id) {
        return loading.contains(id);
    }

    public static boolean isFailed(String id) {
        return failed.contains(id);
    }

    /** Keeps a voice message just sent, so it plays without downloading it back. */
    public static void remember(String id, short[] pcm) {
        cache.put(id, pcm);
        trim();
    }

    /** Pieces come on the same channel as photos; this takes the ones it asked for. */
    static void onChunk(SocialPayloads.ImageChunk chunk) {
        String id = chunk.imageId();
        if (!loading.contains(id)) {
            return;
        }
        int expected = chunk.index() == 0 ? 0 : received.getOrDefault(id, -1);
        if (chunk.index() != expected) {
            parts.remove(id);
            received.remove(id);
            return;
        }
        ByteArrayOutputStream data = chunk.index() == 0 ? new ByteArrayOutputStream() : parts.get(id);
        parts.put(id, data);
        data.writeBytes(chunk.data());
        received.put(id, expected + 1);
        if (expected + 1 == chunk.total()) {
            parts.remove(id);
            received.remove(id);
            loading.remove(id);
            short[] pcm = VoiceFormat.decode(data.toByteArray());
            if (pcm == null) {
                failed.add(id);
            } else {
                cache.put(id, pcm);
                trim();
            }
        }
    }

    private static void trim() {
        var it = cache.entrySet().iterator();
        while (cache.size() > CACHE_SIZE && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    static void clear() {
        cache.clear();
        loading.clear();
        failed.clear();
        parts.clear();
        received.clear();
    }
}
