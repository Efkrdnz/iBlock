package io.github.efkrdnz.blocktech.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blocktech.BlockTech;
import io.github.efkrdnz.blocktech.block.DeviceBlockEntity;
import io.github.efkrdnz.blocktech.block.PrinterBlockEntity;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlock;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlockEntity;
import io.github.efkrdnz.blocktech.net.TechPayloads;
import io.github.efkrdnz.blocktech.server.TechData.Device;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.ChunkPos;
import org.jetbrains.annotations.Nullable;

/**
 * Answers the Cameras and Print apps. Players only see and control their own devices; every
 * request is checked here.
 */
public final class TechServer {
    public static final int NAME_LENGTH = 24;
    private static final Map<String, Long> COOLDOWNS = Map.of(
            "print", 2_000L,
            "rename", 300L,
            "aim", 40L);
    private static final Map<UUID, Map<String, Long>> lastAction = new HashMap<>();
    /** Pictures being sent to print, by player: the job number and its tiles. */
    private static final Map<UUID, PrintJob> jobs = new HashMap<>();

    private static final class PrintJob {
        final int id;
        final byte[][] tiles = new byte[TechPayloads.MAX_TILES][];

        PrintJob(int id) {
            this.id = id;
        }
    }

    private TechServer() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(TechPayloads.Request.ID,
                (payload, context) -> handle(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(TechPayloads.PrintTile.ID,
                (payload, context) -> receiveTile(context.player(), payload));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            TechData data = TechData.get(server);
            String name = player.getGameProfile().getName();
            if (!name.equals(data.playerNames.get(player.getUuid()))) {
                data.playerNames.put(player.getUuid(), name);
                data.markDirty();
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            lastAction.remove(handler.getPlayer().getUuid());
            jobs.remove(handler.getPlayer().getUuid());
        });
    }

    private static void handle(ServerPlayerEntity player, TechPayloads.Request request) {
        JsonObject result;
        boolean ok = true;
        try {
            JsonObject args = request.json().isEmpty() ? new JsonObject() : JsonParser.parseString(request.json()).getAsJsonObject();
            result = dispatch(player, request.action(), args);
        } catch (Refused e) {
            ok = false;
            result = new JsonObject();
            result.addProperty("error", e.getMessage());
        } catch (RuntimeException e) {
            BlockTech.LOGGER.warn("Bad BlockTech request '{}' from {}", request.action(), player.getGameProfile().getName(), e);
            ok = false;
            result = new JsonObject();
            result.addProperty("error", "bad_request");
        }
        ServerPlayNetworking.send(player, new TechPayloads.Response(request.requestId(), ok, result.toString()));
    }

    /** Does what a request from this player's phone asks, or throws {@link Refused}. Public for tests. */
    public static JsonObject dispatch(ServerPlayerEntity player, String action, JsonObject args) {
        cooldown(player, action);
        TechData data = TechData.get(player.getServer());
        return switch (action) {
            case "devices" -> devices(player, data);
            case "rename" -> {
                Device device = owned(player, data, args);
                String name = cleanName(args.get("name").getAsString());
                if (name.isEmpty()) {
                    throw new Refused("empty");
                }
                data.rename(device, name);
                DeviceBlockEntity block = loaded(player, device, DeviceBlockEntity.class);
                if (block != null) {
                    block.setName(name);
                }
                yield new JsonObject();
            }
            case "aim" -> {
                Device device = aimable(player, data, args);
                SecurityCameraBlockEntity camera = require(loaded(player, device, SecurityCameraBlockEntity.class));
                camera.aim(args.get("yaw").getAsFloat(), args.get("pitch").getAsFloat());
                JsonObject out = new JsonObject();
                out.addProperty("yaw", camera.yaw());
                out.addProperty("pitch", camera.pitch());
                yield out;
            }
            case "alerts" -> {
                Device device = owned(player, data, args);
                SecurityCameraBlockEntity camera = require(loaded(player, device, SecurityCameraBlockEntity.class));
                camera.setAlerts(args.get("on").getAsBoolean());
                yield new JsonObject();
            }
            case "print" -> print(player, data, args);
            default -> throw new Refused("unknown_action");
        };
    }

    private static JsonObject devices(ServerPlayerEntity player, TechData data) {
        JsonArray list = new JsonArray();
        for (Device device : data.ownedBy(player.getUuid())) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", device.id());
            entry.addProperty("type", device.type.key());
            entry.addProperty("name", device.name);
            entry.addProperty("dim", device.dimension.getValue().toString());
            entry.addProperty("x", device.pos.getX());
            entry.addProperty("y", device.pos.getY());
            entry.addProperty("z", device.pos.getZ());
            // A printer works from anywhere, so its chunk is loaded if it has to be.
            DeviceBlockEntity block = device.type == TechData.Type.PRINTER
                    ? reach(player, device, PrinterBlockEntity.class)
                    : loaded(player, device, DeviceBlockEntity.class);
            entry.addProperty("online", block != null);
            if (block instanceof SecurityCameraBlockEntity camera) {
                entry.addProperty("facing", camera.getCachedState().get(SecurityCameraBlock.FACING).asString());
                entry.addProperty("yaw", camera.yaw());
                entry.addProperty("pitch", camera.pitch());
                entry.addProperty("alerts", camera.alerts());
            } else if (block instanceof PrinterBlockEntity printer) {
                entry.addProperty("paper", printer.paper());
                entry.addProperty("ink", printer.ink());
            }
            list.add(entry);
        }
        data.petCams.forEach((pet, cam) -> {
            if (!cam.owner.equals(player.getUuid())) {
                return;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("id", "pet|" + pet);
            entry.addProperty("type", "minepro");
            entry.addProperty("name", cam.name);
            net.minecraft.entity.Entity entity = PetCams.find(player.getServer(), pet);
            entry.addProperty("online", entity != null);
            entry.addProperty("dim", (entity == null ? player.getWorld() : entity.getWorld()).getRegistryKey().getValue().toString());
            entry.addProperty("x", entity == null ? 0 : entity.getBlockX());
            entry.addProperty("y", entity == null ? 0 : entity.getBlockY());
            entry.addProperty("z", entity == null ? 0 : entity.getBlockZ());
            entry.addProperty("entity", entity == null ? -1 : entity.getId());
            list.add(entry);
        });
        JsonObject out = new JsonObject();
        out.add("devices", list);
        return out;
    }

    private static JsonObject print(ServerPlayerEntity player, TechData data, JsonObject args) {
        Device device = owned(player, data, args);
        PrinterBlockEntity printer = reach(player, device, PrinterBlockEntity.class);
        if (printer == null) {
            throw new Refused("printer_offline");
        }
        int cols = args.get("cols").getAsInt();
        int rows = args.get("rows").getAsInt();
        if (cols < 1 || rows < 1 || cols > 2 || rows > 2) {
            throw new Refused("bad_request");
        }
        PrintJob job = jobs.remove(player.getUuid());
        int count = cols * rows;
        if (job == null || job.id != args.get("job").getAsInt()) {
            throw new Refused("upload_missing");
        }
        byte[][] tiles = new byte[count][];
        for (int i = 0; i < count; i++) {
            if (job.tiles[i] == null || !Printing.validColors(job.tiles[i])) {
                throw new Refused("upload_missing");
            }
            tiles[i] = job.tiles[i];
        }
        boolean free = player.getAbilities().creativeMode;
        if (!free && printer.paper() < count) {
            throw new Refused("no_paper");
        }
        if (!free && printer.ink() < count) {
            throw new Refused("no_ink");
        }
        if (!free) {
            printer.use(count);
        }
        ServerWorld world = (ServerWorld) printer.getWorld();
        List<ItemStack> maps = Printing.makeMaps(world, tiles, cols, rows);
        Printing.eject(world, printer.getPos(), Printing.facing(world, printer.getPos()), maps);
        world.playSound(null, printer.getPos(), SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.BLOCKS, 1f, 1f);
        JsonObject out = new JsonObject();
        out.addProperty("printed", count);
        out.addProperty("paper", printer.paper());
        out.addProperty("ink", printer.ink());
        return out;
    }

    private static void receiveTile(ServerPlayerEntity player, TechPayloads.PrintTile tile) {
        if (tile.index() < 0 || tile.index() >= TechPayloads.MAX_TILES || tile.colors().length != TechPayloads.TILE_BYTES) {
            return;
        }
        PrintJob job = jobs.get(player.getUuid());
        if (job == null || job.id != tile.job()) {
            job = new PrintJob(tile.job());
            jobs.put(player.getUuid(), job);
        }
        job.tiles[tile.index()] = tile.colors();
    }

    /** Stores a tile as if the phone had sent it. For tests. */
    public static void acceptTile(ServerPlayerEntity player, int job, int index, byte[] colors) {
        receiveTile(player, new TechPayloads.PrintTile(job, index, colors));
    }

    private static Device owned(ServerPlayerEntity player, TechData data, JsonObject args) {
        Device device = data.find(args.get("id").getAsString());
        if (device == null || !device.owner.equals(player.getUuid())) {
            throw new Refused("not_found");
        }
        return device;
    }

    /** A camera this player owns, or may turn for now (see {@link io.github.efkrdnz.blocktech.TechHooks#canAim}). */
    private static Device aimable(ServerPlayerEntity player, TechData data, JsonObject args) {
        Device device = data.find(args.get("id").getAsString());
        if (device == null || !(device.owner.equals(player.getUuid())
                || io.github.efkrdnz.blocktech.TechHooks.canAim.test(player, device))) {
            throw new Refused("not_found");
        }
        return device;
    }

    /** The device's block entity if its chunk is loaded, else null. */
    @Nullable
    private static <T extends DeviceBlockEntity> T loaded(ServerPlayerEntity player, Device device, Class<T> type) {
        ServerWorld world = player.getServer().getWorld(device.dimension);
        if (world == null || !world.isChunkLoaded(ChunkPos.toLong(device.pos.getX() >> 4, device.pos.getZ() >> 4))) {
            return null;
        }
        return type.isInstance(world.getBlockEntity(device.pos)) ? type.cast(world.getBlockEntity(device.pos)) : null;
    }

    /**
     * The device's block entity, loading its chunk if nobody is near it. Printers are used from
     * far away; a chunk that isn't loaded is not the same as a printer that is gone.
     */
    @Nullable
    private static <T extends DeviceBlockEntity> T reach(ServerPlayerEntity player, Device device, Class<T> type) {
        ServerWorld world = player.getServer().getWorld(device.dimension);
        if (world == null || !world.getWorldBorder().contains(device.pos)) {
            return null;
        }
        world.getChunk(device.pos.getX() >> 4, device.pos.getZ() >> 4);
        var block = world.getBlockEntity(device.pos);
        return type.isInstance(block) ? type.cast(block) : null;
    }

    private static <T> T require(@Nullable T device) {
        if (device == null) {
            throw new Refused("offline");
        }
        return device;
    }

    static String cleanName(String name) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length() && out.length() < NAME_LENGTH; i++) {
            char c = name.charAt(i);
            if (c >= ' ' && c != '§' && c != 0x7F) {
                out.append(c);
            }
        }
        return out.toString().strip();
    }

    /** Forgets when a player last did things, so the next request isn't refused as too quick. For tests. */
    public static void forgetCooldowns(UUID player) {
        lastAction.remove(player);
    }

    private static void cooldown(ServerPlayerEntity player, String action) {
        Long wait = COOLDOWNS.get(action);
        if (wait == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Map<String, Long> times = lastAction.computeIfAbsent(player.getUuid(), k -> new HashMap<>());
        Long last = times.get(action);
        if (last != null && now - last < wait) {
            throw new Refused("slow_down");
        }
        times.put(action, now);
    }

    /** A request the server says no to; the message is a short key the app translates. */
    public static final class Refused extends RuntimeException {
        public Refused(String key) {
            super(key, null, false, false);
        }
    }
}
