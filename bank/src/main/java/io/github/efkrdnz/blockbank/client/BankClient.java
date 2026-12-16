package io.github.efkrdnz.blockbank.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blockbank.BlockBank;
import io.github.efkrdnz.blockbank.net.BankPayloads;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * The phone's line to the bank. Keeps the balance and the newest transactions the server last
 * sent, so the app, the phone in hand and villager trades can show them straight away.
 */
public final class BankClient {
    public static final Identifier APP = BlockBank.id("bank");
    private static final long TIMEOUT_MS = 15_000;
    /** Transactions kept for the app between loads. */
    private static final int KEEP = 50;

    private static final Map<Integer, Pending> pending = new HashMap<>();
    private static int nextRequestId = 1;
    private static long balance;
    private static boolean known;
    private static final List<JsonObject> history = new ArrayList<>();
    /** Bumped whenever the balance or history change, so screens know to redraw lists. */
    private static int version;

    private record Pending(CompletableFuture<JsonObject> future, long sentAt) {
    }

    private BankClient() {
    }

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(BankPayloads.Response.ID, (payload, context) -> onResponse(payload));
        ClientPlayNetworking.registerGlobalReceiver(BankPayloads.Event.ID, (payload, context) -> onEvent(payload));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (available()) {
                refresh();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(BankClient::reset));
        ClientTickEvents.END_CLIENT_TICK.register(client -> expireRequests());
    }

    /** False on servers without BlockBank, or when not in a world. */
    public static boolean available() {
        return MinecraftClient.getInstance().getNetworkHandler() != null
                && ClientPlayNetworking.canSend(BankPayloads.Request.ID);
    }

    public static long balance() {
        return balance;
    }

    /** Whether the server has told us the balance yet. */
    public static boolean known() {
        return known && available();
    }

    public static List<JsonObject> history() {
        return history;
    }

    public static int version() {
        return version;
    }

    /** Fetches the balance and statement again. */
    public static CompletableFuture<JsonObject> refresh() {
        return request("account", new JsonObject()).thenApply(json -> {
            setBalance(json.get("balance").getAsLong());
            history.clear();
            for (JsonElement tx : json.getAsJsonArray("history")) {
                history.add(tx.getAsJsonObject());
            }
            version++;
            return json;
        });
    }

    public static CompletableFuture<JsonObject> request(String action, JsonObject args) {
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        if (!available()) {
            future.completeExceptionally(new BankException("unavailable"));
            return future;
        }
        int id = nextRequestId++;
        pending.put(id, new Pending(future, System.currentTimeMillis()));
        ClientPlayNetworking.send(new BankPayloads.Request(id, action, args.toString()));
        return future;
    }

    /** Takes the "balance" that many answers carry. */
    public static void takeBalance(JsonObject json) {
        if (json.has("balance")) {
            setBalance(json.get("balance").getAsLong());
        }
    }

    private static void setBalance(long value) {
        balance = value;
        known = true;
        version++;
    }

    private static void onResponse(BankPayloads.Response response) {
        Pending request = pending.remove(response.requestId());
        if (request == null) {
            return;
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(response.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            request.future().completeExceptionally(new BankException("bad_response"));
            return;
        }
        if (response.ok()) {
            request.future().complete(json);
        } else {
            String key = json.has("error") ? json.get("error").getAsString() : "server_error";
            request.future().completeExceptionally(new BankException(key));
        }
    }

    private static void onEvent(BankPayloads.Event event) {
        JsonObject json;
        try {
            json = JsonParser.parseString(event.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            BlockBank.LOGGER.warn("Bad BlockBank event {}", event.type());
            return;
        }
        switch (event.type()) {
            case "balance" -> {
                setBalance(json.get("balance").getAsLong());
                if (json.has("tx")) {
                    history.add(0, json.getAsJsonObject("tx"));
                    if (history.size() > KEEP) {
                        history.remove(history.size() - 1);
                    }
                    JsonObject tx = json.getAsJsonObject("tx");
                    if (tx.get("kind").getAsString().equals("admin")) {
                        PhoneNotifications.post(APP, Text.translatable("bank.blockbank.toast.admin"),
                                Money.signed(tx.get("amount").getAsLong()));
                    }
                }
            }
            case "received" -> {
                Text title = Text.translatable("bank.blockbank.toast.received", Money.text(json.get("amount").getAsLong()));
                String note = json.get("note").getAsString();
                Text body = note.isEmpty() ? Text.translatable("bank.blockbank.toast.from", json.get("name").getAsString())
                        : Text.translatable("bank.blockbank.toast.from_note", json.get("name").getAsString(), note);
                PhoneNotifications.post(APP, title, body);
            }
            default -> {
            }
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
                request.future().completeExceptionally(new BankException("timeout"));
            }
        }
    }

    private static void reset() {
        for (Pending request : pending.values()) {
            request.future().completeExceptionally(new BankException("unavailable"));
        }
        pending.clear();
        balance = 0;
        known = false;
        history.clear();
        version++;
    }

}
