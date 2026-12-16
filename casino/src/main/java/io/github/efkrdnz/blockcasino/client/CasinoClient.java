package io.github.efkrdnz.blockcasino.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blockcasino.BlockCasino;
import io.github.efkrdnz.blockcasino.net.CasinoPayloads;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * The phone's line to the casino on the server: requests and their answers, and what the server
 * sends on its own: the room you sit at whenever it changes, and invitations from friends.
 */
public final class CasinoClient {
    public static final Identifier APP = BlockCasino.id("casino");
    private static final long TIMEOUT_MS = 15_000;

    private static final Map<Integer, Pending> pending = new HashMap<>();
    private static int nextRequestId = 1;

    private record Pending(CompletableFuture<JsonObject> future, long sentAt) {
    }

    /** The room this player sits at, as the server last sent it; null when none. */
    private static JsonObject room;
    /** When it came, for the countdowns it carries. */
    private static long roomAt;
    /** Goes up with every room update, so pages can tell they have a new one. */
    private static int roomVersion;
    /** Invitations not yet answered, newest first. */
    private static final List<JsonObject> invites = new ArrayList<>();

    private CasinoClient() {
    }

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(CasinoPayloads.Response.ID, (payload, context) -> onResponse(payload));
        ClientPlayNetworking.registerGlobalReceiver(CasinoPayloads.Event.ID, (payload, context) -> onEvent(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(CasinoClient::reset));
        ClientTickEvents.END_CLIENT_TICK.register(client -> expireRequests());
    }

    /** False on servers without BlockCasino, or when not in a world. */
    public static boolean available() {
        return MinecraftClient.getInstance().getNetworkHandler() != null
                && ClientPlayNetworking.canSend(CasinoPayloads.Request.ID);
    }

    public static CompletableFuture<JsonObject> request(String action, JsonObject args) {
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        if (!available()) {
            future.completeExceptionally(new CasinoException("unavailable"));
            return future;
        }
        int id = nextRequestId++;
        pending.put(id, new Pending(future, System.currentTimeMillis()));
        ClientPlayNetworking.send(new CasinoPayloads.Request(id, action, args.toString()));
        return future;
    }

    private static void onResponse(CasinoPayloads.Response response) {
        Pending request = pending.remove(response.requestId());
        if (request == null) {
            return;
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(response.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            request.future().completeExceptionally(new CasinoException("bad_response"));
            return;
        }
        if (response.ok()) {
            request.future().complete(json);
        } else {
            String key = json.has("error") ? json.get("error").getAsString() : "server_error";
            request.future().completeExceptionally(new CasinoException(key));
        }
    }

    private static void onEvent(CasinoPayloads.Event event) {
        JsonObject json;
        try {
            json = JsonParser.parseString(event.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        switch (event.type()) {
            case "room" -> setRoom(json);
            case "invite" -> {
                invites.removeIf(old -> old.get("id").getAsInt() == json.get("id").getAsInt());
                invites.add(0, json);
                String game = json.get("game").getAsString();
                PhoneNotifications.post(APP, Text.translatable("casino.blockcasino.invite.title", json.get("from").getAsString()),
                        Text.translatable("casino.blockcasino.invite.message", Text.translatable("casino.blockcasino." + game)));
            }
            default -> {
            }
        }
    }

    /** Takes in the room from an event or an answer; null when the player has left it. */
    static void setRoom(JsonObject next) {
        room = next;
        roomAt = System.currentTimeMillis();
        roomVersion++;
        if (next != null) {
            int id = next.get("id").getAsInt();
            invites.removeIf(invite -> invite.get("id").getAsInt() == id);
        }
    }

    static JsonObject room() {
        return room;
    }

    static int roomVersion() {
        return roomVersion;
    }

    /** Milliseconds left on the room's current timer; 0 when it has none. */
    static long roomTimeLeft() {
        if (room == null || !room.has("deadline_in")) {
            return 0;
        }
        return Math.max(0, room.get("deadline_in").getAsLong() - (System.currentTimeMillis() - roomAt));
    }

    static List<JsonObject> invites() {
        return invites;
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
                request.future().completeExceptionally(new CasinoException("timeout"));
            }
        }
    }

    private static void reset() {
        for (Pending request : pending.values()) {
            request.future().completeExceptionally(new CasinoException("unavailable"));
        }
        pending.clear();
        room = null;
        roomVersion++;
        invites.clear();
    }
}
