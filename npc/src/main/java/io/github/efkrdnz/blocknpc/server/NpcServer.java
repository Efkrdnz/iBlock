package io.github.efkrdnz.blocknpc.server;

import io.github.efkrdnz.blocknpc.NpcEntity;
import io.github.efkrdnz.blocknpc.net.NpcPayloads;
import io.github.efkrdnz.blocksocial.server.SocialBots;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import org.jetbrains.annotations.Nullable;

/** The running server's NPCs. */
public final class NpcServer {
    /** How many NPCs a player who is not an operator may have. */
    static final int MAX_PER_PLAYER = 3;

    private record Task(int tick, Runnable action) {
    }

    @Nullable
    private static MinecraftServer server;
    private static Map<UUID, Npc> npcs = Map.of();
    private static final List<Task> tasks = new ArrayList<>();

    private NpcServer() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(started -> {
            server = started;
            npcs = NpcData.get(started).npcs;
            npcs.values().forEach(npc -> SocialBots.add(started, npc));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
            server = null;
            npcs = Map.of();
            tasks.clear();
            SocialBots.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(NpcServer::tick);
        ServerPlayNetworking.registerGlobalReceiver(NpcPayloads.PhotoTaken.ID, (payload, context) -> {
            for (Npc npc : new ArrayList<>(npcs.values())) {
                if (npc.photo.taken(context.player(), payload)) {
                    return;
                }
            }
        });
    }

    @Nullable
    static MinecraftServer server() {
        return server;
    }

    @Nullable
    public static Npc get(UUID id) {
        return npcs.get(id);
    }

    static Collection<Npc> all() {
        return npcs.values();
    }

    @Nullable
    static Npc named(String name) {
        for (Npc npc : npcs.values()) {
            if (npc.name().equalsIgnoreCase(name)) {
                return npc;
            }
        }
        return null;
    }

    /** The same name is the same person, so one who was removed and comes back has their old chats and posts. */
    static UUID idFor(String name) {
        return UUID.nameUUIDFromBytes(("blocknpc:" + name.toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
    }

    /** Public for tests. */
    public static Npc spawn(ServerPlayerEntity owner, String name) {
        MinecraftServer server = owner.getServer();
        Npc npc = new Npc(idFor(name), name, owner.getUuid());
        NpcData data = NpcData.get(server);
        data.npcs.put(npc.id(), npc);
        data.markDirty();
        SocialBots.add(server, npc);
        npc.spawnBody(owner);
        return npc;
    }

    /** Public for tests. */
    public static void remove(MinecraftServer server, Npc npc) {
        // First the entry: removing the body then finds nothing left to do, and a body in a chunk
        // that isn't loaded goes when it loads.
        NpcData data = NpcData.get(server);
        data.npcs.remove(npc.id());
        data.markDirty();
        SocialBots.remove(server, npc.id());
        NpcEntity body = npc.body(server);
        if (body != null) {
            body.discard();
        }
    }

    /** A body was killed; with the NPC's current one goes the NPC. */
    public static void bodyGone(MinecraftServer server, UUID id, UUID body) {
        Npc npc = npcs.get(id);
        if (npc != null && npc.isBody(body)) {
            remove(server, npc);
        }
    }

    static void later(MinecraftServer server, int ticks, Runnable action) {
        tasks.add(new Task(server.getTicks() + ticks, action));
    }

    private static void tick(MinecraftServer server) {
        if (!tasks.isEmpty()) {
            List<Task> due = tasks.stream().filter(task -> task.tick() <= server.getTicks()).toList();
            tasks.removeAll(due);
            due.forEach(task -> task.action().run());
        }
        for (Npc npc : new ArrayList<>(npcs.values())) {
            npc.tick(server);
        }
    }
}
