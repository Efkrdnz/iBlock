package io.github.efkrdnz.blocksocial.client.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

/**
 * The phone's line to the Minecraft server's BlockSocial. Requests return futures that
 * complete on the client thread; events (new messages, likes...) go to listeners.
 */
public final class SocialClient {
    private static final long TIMEOUT_MS = 15_000;

    private static final Map<Integer, Pending> pending = new HashMap<>();
    private static final List<BiConsumer<String, JsonObject>> listeners = new ArrayList<>();
    private static int nextRequestId = 1;
    private static int nextUploadId = 1;
    private static int unread;
    private static String selfId = "";
    /** Whether this server takes voice messages. */
    private static boolean voice = true;
    /** Whether this server allows calls. */
    private static boolean calls = true;
    private static boolean videoMessages;
    private static boolean videoPosts;

    private record Pending(CompletableFuture<JsonObject> future, long sentAt) {
    }

    private SocialClient() {
    }

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(SocialPayloads.Response.ID, (payload, context) -> onResponse(payload));
        ClientPlayNetworking.registerGlobalReceiver(SocialPayloads.Event.ID, (payload, context) -> onEvent(payload));
        ClientPlayNetworking.registerGlobalReceiver(SocialPayloads.ImageChunk.ID, (payload, context) -> {
            SocialImages.onChunk(payload);
            VoiceClips.onChunk(payload);
            VideoClips.onChunk(payload);
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (available()) {
                request("hello", new JsonObject()).thenAccept(hello -> {
                    selfId = hello.get("self").getAsString();
                    voice = hello.has("voice") && hello.get("voice").getAsBoolean();
                    calls = hello.has("calls") && hello.get("calls").getAsBoolean();
                    videoPosts = hello.has("videoPosts") && hello.get("videoPosts").getAsBoolean();
                    videoMessages = hello.has("videoMessages") && hello.get("videoMessages").getAsBoolean();
                    updateUnread(hello);
                });
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(SocialClient::reset));
        ClientTickEvents.END_CLIENT_TICK.register(client -> expireRequests());
    }

    /** False on servers without BlockSocial, or when not in a world. */
    public static boolean available() {
        return MinecraftClient.getInstance().getNetworkHandler() != null
                && ClientPlayNetworking.canSend(SocialPayloads.Request.ID);
    }

    public static CompletableFuture<JsonObject> request(String action, JsonObject args) {
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        if (!available()) {
            future.completeExceptionally(new SocialException("unavailable"));
            return future;
        }
        int id = nextRequestId++;
        pending.put(id, new Pending(future, System.currentTimeMillis()));
        ClientPlayNetworking.send(new SocialPayloads.Request(id, action, args.toString()));
        return future;
    }

    /** Sends a PNG in chunks; pass the returned id to the "post" request. */
    public static int upload(byte[] png) {
        int id = nextUploadId++;
        int total = Math.max(1, (png.length + SocialPayloads.UPLOAD_CHUNK - 1) / SocialPayloads.UPLOAD_CHUNK);
        for (int i = 0; i < total; i++) {
            int from = i * SocialPayloads.UPLOAD_CHUNK;
            byte[] part = java.util.Arrays.copyOfRange(png, from, Math.min(png.length, from + SocialPayloads.UPLOAD_CHUNK));
            ClientPlayNetworking.send(new SocialPayloads.UploadChunk(id, i, total, part));
        }
        return id;
    }

    /** Listens to server events; the listener is called on the client thread. */
    public static void addListener(BiConsumer<String, JsonObject> listener) {
        // Minecraft may re-initialize a screen on resize without calling removed().
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public static void removeListener(BiConsumer<String, JsonObject> listener) {
        listeners.remove(listener);
    }

    /** Unread direct messages, for the app badge. */
    public static int unread() {
        return available() ? unread : 0;
    }

    /** Takes the "unread" count that many responses carry. */
    public static void updateUnread(JsonObject json) {
        if (json.has("unread")) {
            unread = json.get("unread").getAsInt();
        }
    }

    public static boolean voiceAllowed() {
        return voice;
    }

    public static boolean callsAllowed() {
        return calls;
    }

    public static boolean videoPosts() {
        return videoPosts;
    }

    public static boolean videoMessages() {
        return videoMessages;
    }

    public static String selfId() {
        return selfId;
    }

    private static void onResponse(SocialPayloads.Response response) {
        Pending request = pending.remove(response.requestId());
        if (request == null) {
            return;
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(response.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            request.future().completeExceptionally(new SocialException("bad_response"));
            return;
        }
        if (response.ok()) {
            request.future().complete(json);
        } else {
            String key = json.has("error") ? json.get("error").getAsString() : "server_error";
            request.future().completeExceptionally(new SocialException(key));
        }
    }

    private static void onEvent(SocialPayloads.Event event) {
        JsonObject json;
        try {
            json = JsonParser.parseString(event.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            BlockSocial.LOGGER.warn("Bad BlockSocial event {}", event.type());
            return;
        }
        if (event.type().equals("message")) {
            updateUnread(json);
        }
        SocialNotifications.onEvent(event.type(), json);
        for (BiConsumer<String, JsonObject> listener : List.copyOf(listeners)) {
            listener.accept(event.type(), json);
        }
    }

    private static void expireRequests() {
        if (pending.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Pending> it = pending.values().iterator();
        while (it.hasNext()) {
            Pending request = it.next();
            if (now - request.sentAt() > TIMEOUT_MS) {
                it.remove();
                request.future().completeExceptionally(new SocialException("timeout"));
            }
        }
    }

    private static void reset() {
        for (Pending request : pending.values()) {
            request.future().completeExceptionally(new SocialException("unavailable"));
        }
        pending.clear();
        unread = 0;
        selfId = "";
        SocialImages.clear();
        VoiceClips.clear();
        voice = true;
        calls = true;
        videoMessages = false;
        videoPosts = false;
        io.github.efkrdnz.blocksocial.client.voice.VoicePlayer.stop();
    }
}
