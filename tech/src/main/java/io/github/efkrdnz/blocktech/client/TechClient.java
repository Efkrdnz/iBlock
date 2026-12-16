package io.github.efkrdnz.blocktech.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blocktech.BlockTech;
import io.github.efkrdnz.blocktech.net.TechPayloads;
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

/** The phone's line to the player's devices: requests, the device list, and motion alerts. */
public final class TechClient {
    public static final Identifier CAMERAS_APP = BlockTech.id("cameras");
    public static final Identifier PRINT_APP = BlockTech.id("print");
    public static final Identifier MINEPRO_APP = BlockTech.id("minepro");
    private static final long TIMEOUT_MS = 15_000;

    private static final Map<Integer, Pending> pending = new HashMap<>();
    private static int nextRequestId = 1;
    private static final List<TechDevice> devices = new ArrayList<>();
    private static boolean loaded;
    /** Motion alerts not yet looked at, for the app's badge. */
    private static int unseenAlerts;
    /** Network ids of the entities in this world that wear a MinePro. */
    private static final java.util.Set<Integer> petCamIds = new java.util.HashSet<>();

    private record Pending(CompletableFuture<JsonObject> future, long sentAt) {
    }

    private TechClient() {
    }

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(TechPayloads.Response.ID, (payload, context) -> onResponse(payload));
        ClientPlayNetworking.registerGlobalReceiver(TechPayloads.Event.ID, (payload, context) -> onEvent(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            MineProRecorder.cancel();
            reset();
        }));
        ClientTickEvents.END_CLIENT_TICK.register(client -> expireRequests());
        io.github.efkrdnz.blocktech.BlockTech.clientPetCams = petCamIds::contains;
    }

    /** False on servers without BlockTech, or when not in a world. */
    public static boolean available() {
        return MinecraftClient.getInstance().getNetworkHandler() != null
                && ClientPlayNetworking.canSend(TechPayloads.Request.ID);
    }

    public static List<TechDevice> devices() {
        return devices;
    }

    public static boolean loaded() {
        return loaded;
    }

    public static int unseenAlerts() {
        return unseenAlerts;
    }

    public static void seenAlerts() {
        unseenAlerts = 0;
        petCamIds.clear();
    }

    public static List<TechDevice> cameras() {
        return devices.stream().filter(TechDevice::camera).toList();
    }

    public static List<TechDevice> petCams() {
        return devices.stream().filter(TechDevice::petCam).toList();
    }

    public static boolean wearsMinePro(int entityId) {
        return petCamIds.contains(entityId);
    }

    public static java.util.Set<Integer> petCamIds() {
        return petCamIds;
    }

    public static List<TechDevice> printers() {
        return devices.stream().filter(TechDevice::printer).toList();
    }

    /** Fetches the device list again. */
    public static CompletableFuture<JsonObject> refresh() {
        return request("devices", new JsonObject()).thenApply(json -> {
            devices.clear();
            for (JsonElement entry : json.getAsJsonArray("devices")) {
                devices.add(TechDevice.of(entry.getAsJsonObject()));
            }
            loaded = true;
            return json;
        });
    }

    public static CompletableFuture<JsonObject> request(String action, JsonObject args) {
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        if (!available()) {
            future.completeExceptionally(new TechException("unavailable"));
            return future;
        }
        int id = nextRequestId++;
        pending.put(id, new Pending(future, System.currentTimeMillis()));
        ClientPlayNetworking.send(new TechPayloads.Request(id, action, args.toString()));
        return future;
    }

    /** Sends a picture's map tiles; follow with a "print" request naming the same job. */
    public static void sendTiles(int job, byte[][] tiles) {
        for (int i = 0; i < tiles.length; i++) {
            ClientPlayNetworking.send(new TechPayloads.PrintTile(job, i, tiles[i]));
        }
    }

    private static void onResponse(TechPayloads.Response response) {
        Pending request = pending.remove(response.requestId());
        if (request == null) {
            return;
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(response.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            request.future().completeExceptionally(new TechException("bad_response"));
            return;
        }
        if (response.ok()) {
            request.future().complete(json);
        } else {
            String key = json.has("error") ? json.get("error").getAsString() : "server_error";
            request.future().completeExceptionally(new TechException(key));
        }
    }

    private static void onEvent(TechPayloads.Event event) {
        JsonObject json;
        try {
            json = JsonParser.parseString(event.json()).getAsJsonObject();
        } catch (RuntimeException e) {
            BlockTech.LOGGER.warn("Bad BlockTech event {}", event.type());
            return;
        }
        if (event.type().equals("pet_cams")) {
            petCamIds.clear();
            for (JsonElement id : json.getAsJsonArray("ids")) {
                petCamIds.add(id.getAsInt());
            }
            return;
        }
        if (event.type().equals("motion")) {
            String camera = json.get("camera").getAsString();
            String what = json.get("what").getAsString();
            boolean player = json.get("player").getAsBoolean();
            unseenAlerts++;
            PhoneNotifications.post(CAMERAS_APP, Text.translatable("tech.blocktech.alert.title", camera),
                    Text.translatable(player ? "tech.blocktech.alert.player" : "tech.blocktech.alert.mob", what));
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
                request.future().completeExceptionally(new TechException("timeout"));
            }
        }
    }

    private static void reset() {
        for (Pending request : pending.values()) {
            request.future().completeExceptionally(new TechException("unavailable"));
        }
        pending.clear();
        devices.clear();
        loaded = false;
        unseenAlerts = 0;
        petCamIds.clear();
    }
}
