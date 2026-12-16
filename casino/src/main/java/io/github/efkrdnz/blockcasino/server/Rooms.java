package io.github.efkrdnz.blockcasino.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockcasino.net.CasinoPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Every room on the server: making them, joining, leaving and inviting, and sending each
 * member the room as it changes. A player is in at most one room. Rooms live in memory: when
 * the server stops, hands in play are settled and bets not yet played are given back.
 */
public final class Rooms {
    /** The time rooms go by. Tests replace it to move timers on. */
    public static LongSupplier clock = System::currentTimeMillis;

    private static final Map<Integer, Room> rooms = new LinkedHashMap<>();
    private static final Map<UUID, Room> roomOf = new HashMap<>();
    private static int nextId = 1;

    private Rooms() {
    }

    static JsonObject dispatch(ServerPlayerEntity player, String action, JsonObject args) {
        MinecraftServer server = player.getServer();
        UUID id = player.getUuid();
        String name = player.getGameProfile().getName();
        return switch (action) {
            case "rooms" -> list(server, id);
            case "room_create" -> create(server, id, name, gameArg(args), !args.has("open") || args.get("open").getAsBoolean());
            case "room_join" -> join(server, id, name, args.get("id").getAsInt());
            case "room_leave" -> {
                left(server, id);
                yield list(server, id);
            }
            case "room_invite" -> invite(server, id, args);
            case "players" -> players(server, id);
            case "room_act" -> act(server, id, args);
            default -> throw new CasinoServer.Refused("unknown_action");
        };
    }

    private static String gameArg(JsonObject args) {
        String game = args.has("game") ? args.get("game").getAsString() : "";
        if (!game.equals("blackjack") && !game.equals("roulette") && !game.equals("poker")) {
            throw new CasinoServer.Refused("bad_request");
        }
        return game;
    }

    /** The rooms this player can see, and the one they are in. */
    public static JsonObject list(MinecraftServer server, UUID player) {
        JsonArray list = new JsonArray();
        for (Room room : rooms.values()) {
            if (room.visibleTo(player)) {
                list.add(room.summary(player));
            }
        }
        JsonObject out = new JsonObject();
        out.add("rooms", list);
        Room mine = roomOf.get(player);
        if (mine != null) {
            out.add("room", state(server, mine, player));
        }
        return out;
    }

    public static JsonObject create(MinecraftServer server, UUID player, String name, String game, boolean open) {
        left(server, player);
        int id = nextId++;
        Room room = switch (game) {
            case "blackjack" -> new BlackjackRoom(id, open);
            case "poker" -> new PokerRoom(id, open);
            default -> new RouletteRoom(id, open);
        };
        room.host = player;
        rooms.put(id, room);
        enter(room, player, name);
        broadcast(server, room);
        return state(server, room, player);
    }

    public static JsonObject join(MinecraftServer server, UUID player, String name, int id) {
        Room room = rooms.get(id);
        if (room == null) {
            throw new CasinoServer.Refused("no_room");
        }
        if (room.members.contains(player)) {
            return state(server, room, player);
        }
        if (!room.visibleTo(player)) {
            throw new CasinoServer.Refused("not_invited");
        }
        if (room.members.size() >= room.capacity()) {
            throw new CasinoServer.Refused("room_full");
        }
        left(server, player);
        enter(room, player, name);
        room.invited.remove(player);
        broadcast(server, room);
        return state(server, room, player);
    }

    private static void enter(Room room, UUID player, String name) {
        room.members.add(player);
        room.names.put(player, name);
        roomOf.put(player, room);
        room.joined(player, name);
    }

    /** Takes a player out of their room, if any; an empty room closes. */
    public static void left(MinecraftServer server, UUID player) {
        Room room = roomOf.remove(player);
        if (room == null) {
            return;
        }
        room.left(server, player);
        room.members.remove(player);
        if (room.members.isEmpty()) {
            room.shutdown(server);
            rooms.remove(room.id);
            return;
        }
        if (player.equals(room.host)) {
            room.host = room.members.get(0);
        }
        broadcast(server, room);
    }

    private static JsonObject invite(MinecraftServer server, UUID player, JsonObject args) {
        Room room = roomOf.get(player);
        if (room == null) {
            throw new CasinoServer.Refused("no_room");
        }
        UUID to;
        try {
            to = UUID.fromString(args.get("to").getAsString());
        } catch (RuntimeException e) {
            throw new CasinoServer.Refused("unknown_player");
        }
        String toName = BankData.get(server).names.get(to);
        if (toName == null || to.equals(player)) {
            throw new CasinoServer.Refused("unknown_player");
        }
        room.invited.add(to);
        ServerPlayerEntity online = server.getPlayerManager().getPlayer(to);
        if (online != null && ServerPlayNetworking.canSend(online, CasinoPayloads.Event.ID)) {
            JsonObject event = room.summary(to);
            event.addProperty("from", room.names.getOrDefault(player, "?"));
            ServerPlayNetworking.send(online, new CasinoPayloads.Event("invite", event.toString()));
        }
        JsonObject out = new JsonObject();
        out.addProperty("name", toName);
        return out;
    }

    /** Players online now, to invite. */
    private static JsonObject players(MinecraftServer server, UUID player) {
        JsonArray list = new JsonArray();
        for (ServerPlayerEntity other : server.getPlayerManager().getPlayerList()) {
            if (other.getUuid().equals(player)) {
                continue;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("id", other.getUuidAsString());
            entry.addProperty("name", other.getGameProfile().getName());
            Room room = roomOf.get(player);
            entry.addProperty("here", room != null && room.members.contains(other.getUuid()));
            entry.addProperty("invited", room != null && room.invited.contains(other.getUuid()));
            list.add(entry);
        }
        JsonObject out = new JsonObject();
        out.add("players", list);
        return out;
    }

    public static JsonObject act(MinecraftServer server, UUID player, JsonObject args) {
        Room room = roomOf.get(player);
        if (room == null) {
            throw new CasinoServer.Refused("no_room");
        }
        String what = args.has("action") ? args.get("action").getAsString() : "";
        room.act(server, player, what, args);
        broadcast(server, room);
        return state(server, room, player);
    }

    static void tick(MinecraftServer server) {
        if (rooms.isEmpty()) {
            return;
        }
        long now = clock.getAsLong();
        for (Room room : new ArrayList<>(rooms.values())) {
            if (room.tick(server, now)) {
                broadcast(server, room);
            }
        }
    }

    static void stop(MinecraftServer server) {
        for (Room room : rooms.values()) {
            room.shutdown(server);
        }
        rooms.clear();
        roomOf.clear();
    }

    /**
     * The room as a member sees it, with their balance after everything paid so far: the app
     * shows winnings only once the cards or the ball say so, and needs the figure to hold back.
     */
    static JsonObject state(MinecraftServer server, Room room, UUID member) {
        JsonObject json = room.state(member, clock.getAsLong());
        json.addProperty("balance", BankData.get(server).balance(member));
        return json;
    }

    /** The room a player is in, as they see it; null if none. */
    public static JsonObject stateOf(MinecraftServer server, UUID player) {
        Room room = roomOf.get(player);
        return room == null ? null : state(server, room, player);
    }

    /** Sends each member online the room as they may see it. */
    static void broadcast(MinecraftServer server, Room room) {
        for (UUID member : room.members) {
            ServerPlayerEntity online = server.getPlayerManager().getPlayer(member);
            if (online != null && ServerPlayNetworking.canSend(online, CasinoPayloads.Event.ID)) {
                ServerPlayNetworking.send(online, new CasinoPayloads.Event("room", state(server, room, member).toString()));
            }
        }
    }

    /** The room a player is in, as they see it; null if none. For tests. */
    public static JsonObject stateOf(UUID player) {
        Room room = roomOf.get(player);
        return room == null ? null : room.state(player, clock.getAsLong());
    }

    /** Puts a ready-made shoe on the blackjack table a player sits at. For tests. */
    public static void stackShoe(UUID player, io.github.efkrdnz.blockcasino.game.Shoe shoe) {
        if (roomOf.get(player) instanceof BlackjackRoom room) {
            room.shoe = shoe;
        }
    }

    /** Deals the next poker hand at a player's table from a deck a test knows. */
    public static void stackDeck(UUID player, io.github.efkrdnz.blockcasino.game.Deck deck) {
        if (roomOf.get(player) instanceof PokerRoom room) {
            room.nextDeck = deck;
        }
    }

    /** Runs the timers now, as the server tick does. For tests. */
    public static void tickNow(MinecraftServer server) {
        tick(server);
    }
}
