package io.github.efkrdnz.blockcasino.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/**
 * A table friends play at together. Members join and leave; the game decides what each can do
 * and what each sees ({@link #state}). Open rooms are listed for everyone on the server, others
 * only for the players invited. Everything here runs on the server thread.
 */
public abstract class Room {
    final int id;
    final String game;
    UUID host;
    boolean open;
    final List<UUID> members = new ArrayList<>();
    final Map<UUID, String> names = new HashMap<>();
    final Set<UUID> invited = new HashSet<>();

    Room(int id, String game, boolean open) {
        this.id = id;
        this.game = game;
        this.open = open;
    }

    abstract int capacity();

    /** A player sat down; they are already in {@link #members}. */
    abstract void joined(UUID player, String name);

    /** A player got up: give back bets not yet played, play out a hand they were in. */
    abstract void left(MinecraftServer server, UUID player);

    /** Does what a member asks; throws {@link CasinoServer.Refused} if they can't. */
    abstract void act(MinecraftServer server, UUID player, String action, JsonObject args);

    /** Moves the game on when a timer runs out; true if anything changed. */
    abstract boolean tick(MinecraftServer server, long now);

    /** The server stops: settle or give back everything on the table. */
    abstract void shutdown(MinecraftServer server);

    /** The game as this member may see it. */
    abstract JsonObject gameState(UUID viewer, long now);

    String hostName() {
        return names.getOrDefault(host, "?");
    }

    boolean visibleTo(UUID player) {
        return open || invited.contains(player) || members.contains(player);
    }

    /** A line in the rooms list. */
    JsonObject summary(UUID viewer) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id);
        json.addProperty("game", game);
        json.addProperty("host", hostName());
        json.addProperty("players", members.size());
        json.addProperty("max", capacity());
        json.addProperty("open", open);
        json.addProperty("invited", invited.contains(viewer));
        json.addProperty("member", members.contains(viewer));
        return json;
    }

    JsonObject state(UUID viewer, long now) {
        JsonObject json = gameState(viewer, now);
        json.addProperty("id", id);
        json.addProperty("game", game);
        json.addProperty("host", hostName());
        json.addProperty("you_host", viewer.equals(host));
        json.addProperty("open", open);
        JsonArray list = new JsonArray();
        for (UUID member : members) {
            list.add(names.getOrDefault(member, "?"));
        }
        json.add("members", list);
        return json;
    }

    /** Milliseconds until a deadline, for the clients' countdowns; 0 when there is none. */
    static long left(long deadline, long now) {
        return deadline <= 0 ? 0 : Math.max(0, deadline - now);
    }
}
