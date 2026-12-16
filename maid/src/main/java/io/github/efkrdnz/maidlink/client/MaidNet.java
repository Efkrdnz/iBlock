package io.github.efkrdnz.maidlink.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.maidlink.net.MaidPayloads;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Requests to the server's MaidLink side. Answers arrive on the game thread. */
public final class MaidNet {
    private static final long TIMEOUT_MS = 10_000;
    private static final Map<Integer, Pending> pending = new HashMap<>();
    private static int nextId = 1;

    private record Pending(CompletableFuture<JsonObject> future, long sentAt) {
    }

    /** A request the server refused or never answered; the message is a short key. */
    public static class Refused extends RuntimeException {
        public Refused(String key) {
            super(key, null, false, false);
        }

        public static String key(Throwable error) {
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            return cause instanceof Refused ? cause.getMessage() : "server_error";
        }
    }

    private MaidNet() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MaidPayloads.Response.ID, (payload, context) -> onResponse(payload));
        ClientTickEvents.END_CLIENT_TICK.register(client -> expire());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            reset();
            MaidDirectory.reset();
        }));
    }

    /** Whether the server has MaidLink. */
    public static boolean available() {
        return ClientPlayNetworking.canSend(MaidPayloads.Request.ID);
    }

    public static CompletableFuture<JsonObject> request(String action, JsonObject args) {
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        if (!available()) {
            future.completeExceptionally(new Refused("unavailable"));
            return future;
        }
        int id = nextId++;
        pending.put(id, new Pending(future, System.currentTimeMillis()));
        ClientPlayNetworking.send(new MaidPayloads.Request(id, action, args.toString()));
        return future;
    }

    private static void onResponse(MaidPayloads.Response response) {
        Pending request = pending.remove(response.requestId());
        if (request == null) {
            return;
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(response.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            request.future().completeExceptionally(new Refused("bad_response"));
            return;
        }
        if (response.ok()) {
            request.future().complete(json);
        } else {
            request.future().completeExceptionally(new Refused(json.has("error") ? json.get("error").getAsString() : "server_error"));
        }
    }

    private static void expire() {
        if (pending.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Pending> it = pending.values().iterator();
        while (it.hasNext()) {
            Pending request = it.next();
            if (now - request.sentAt() > TIMEOUT_MS) {
                it.remove();
                request.future().completeExceptionally(new Refused("timeout"));
            }
        }
    }

    private static void reset() {
        for (Pending request : pending.values()) {
            request.future().completeExceptionally(new Refused("unavailable"));
        }
        pending.clear();
    }
}
