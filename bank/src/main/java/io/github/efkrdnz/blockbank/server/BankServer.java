package io.github.efkrdnz.blockbank.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blockbank.BlockBank;
import io.github.efkrdnz.blockbank.block.AtmBlock;
import io.github.efkrdnz.blockbank.block.BankBlocks;
import io.github.efkrdnz.blockbank.net.BankPayloads;
import io.github.efkrdnz.blockbank.server.BankData.Account;
import io.github.efkrdnz.blockbank.server.BankData.Transaction;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * The bank itself. Answers the Bank app and the ATMs, and is the only place where balances
 * change ({@link #change}), so every change is saved, written in the statement and sent to
 * the player's phone. Everything is checked here, never trusted from the client.
 */
public final class BankServer {
    /** Largest amount moved by one request, to keep numbers sane. */
    public static final long MAX_AMOUNT = 1_000_000;
    public static final int NOTE_LENGTH = 60;
    private static final int HISTORY_PAGE = 50;
    /** Emeralds handed out by one withdrawal, at most (36 full stacks). */
    private static final long MAX_WITHDRAW = 36 * 64;

    private static final Map<String, Long> COOLDOWNS = Map.of(
            "send", 500L,
            "atm", 150L);
    private static final Map<UUID, Map<String, Long>> lastAction = new HashMap<>();

    private BankServer() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(BankPayloads.Request.ID,
                (payload, context) -> handle(context.player(), payload));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            BankData data = BankData.get(server);
            String name = player.getGameProfile().getName();
            if (!name.equals(data.names.get(player.getUuid()))) {
                data.names.put(player.getUuid(), name);
                data.markDirty();
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lastAction.remove(handler.getPlayer().getUuid()));
    }

    // ---- the one way balances change ----

    /**
     * Adds {@code delta} (negative to take) to a player's balance and writes it in their
     * statement. Returns false, changing nothing, if the balance would go below zero.
     */
    public static boolean change(MinecraftServer server, UUID player, long delta, String kind, String party, String note) {
        BankData data = BankData.get(server);
        Account account = data.account(player);
        long after = account.balance + delta;
        if (after < 0) {
            return false;
        }
        account.balance = after;
        Transaction tx = new Transaction(System.currentTimeMillis(), delta, kind, party, note, after);
        account.add(tx);
        data.markDirty();
        ServerPlayerEntity online = server.getPlayerManager().getPlayer(player);
        if (online != null && ServerPlayNetworking.canSend(online, BankPayloads.Event.ID)) {
            JsonObject event = new JsonObject();
            event.addProperty("balance", after);
            event.add("tx", txJson(tx));
            ServerPlayNetworking.send(online, new BankPayloads.Event("balance", event.toString()));
        }
        return true;
    }

    /** Pays a villager (or another merchant) from the player's account. */
    public static boolean payMerchant(ServerPlayerEntity player, long amount, String merchant) {
        return change(player.getServer(), player.getUuid(), -amount, "villager", merchant, "");
    }

    // ---- requests ----

    private static void handle(ServerPlayerEntity player, BankPayloads.Request request) {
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
            BlockBank.LOGGER.warn("Bad BlockBank request '{}' from {}", request.action(), player.getGameProfile().getName(), e);
            ok = false;
            result = new JsonObject();
            result.addProperty("error", "bad_request");
        }
        ServerPlayNetworking.send(player, new BankPayloads.Response(request.requestId(), ok, result.toString()));
    }

    /**
     * Does what a request from this player's phone asks and returns the answer, or throws
     * {@link Refused}. Public so tests can drive the bank without a network connection.
     */
    public static JsonObject dispatch(ServerPlayerEntity player, String action, JsonObject args) {
        BankData data = BankData.get(player.getServer());
        cooldown(player, action);
        return switch (action) {
            case "hello" -> {
                JsonObject out = new JsonObject();
                out.addProperty("self", player.getUuidAsString());
                out.addProperty("balance", data.balance(player.getUuid()));
                yield out;
            }
            case "account" -> account(player, data);
            case "players" -> players(player, data);
            case "send" -> send(player, data, args);
            case "atm" -> atm(player, data, args);
            default -> throw new Refused("unknown_action");
        };
    }

    private static JsonObject account(ServerPlayerEntity player, BankData data) {
        Account account = data.accounts.get(player.getUuid());
        JsonArray history = new JsonArray();
        if (account != null) {
            List<Transaction> list = account.history;
            for (int i = list.size() - 1; i >= 0 && history.size() < HISTORY_PAGE; i--) {
                history.add(txJson(list.get(i)));
            }
        }
        JsonObject out = new JsonObject();
        out.addProperty("balance", data.balance(player.getUuid()));
        out.add("history", history);
        return out;
    }

    private static JsonObject players(ServerPlayerEntity player, BankData data) {
        JsonArray list = new JsonArray();
        data.names.forEach((id, name) -> {
            if (id.equals(player.getUuid())) {
                return;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("id", id.toString());
            entry.addProperty("name", name);
            entry.addProperty("online", player.getServer().getPlayerManager().getPlayer(id) != null);
            list.add(entry);
        });
        JsonObject out = new JsonObject();
        out.add("players", list);
        return out;
    }

    private static JsonObject send(ServerPlayerEntity player, BankData data, JsonObject args) {
        UUID to;
        try {
            to = UUID.fromString(args.get("to").getAsString());
        } catch (RuntimeException e) {
            throw new Refused("unknown_player");
        }
        if (to.equals(player.getUuid())) {
            throw new Refused("self");
        }
        String recipient = data.names.get(to);
        if (recipient == null) {
            throw new Refused("unknown_player");
        }
        long amount = amount(args);
        String note = cleanNote(args.has("note") ? args.get("note").getAsString() : "");
        String sender = player.getGameProfile().getName();
        MinecraftServer server = player.getServer();
        if (!change(server, player.getUuid(), -amount, "sent", recipient, note)) {
            throw new Refused("insufficient");
        }
        change(server, to, amount, "received", sender, note);
        ServerPlayerEntity online = server.getPlayerManager().getPlayer(to);
        if (online != null && ServerPlayNetworking.canSend(online, BankPayloads.Event.ID)) {
            JsonObject event = new JsonObject();
            event.addProperty("name", sender);
            event.addProperty("amount", amount);
            event.addProperty("note", note);
            ServerPlayNetworking.send(online, new BankPayloads.Event("received", event.toString()));
        }
        return balanceOnly(player, data);
    }

    private static JsonObject atm(ServerPlayerEntity player, BankData data, JsonObject args) {
        BlockPos pos = new BlockPos(args.get("x").getAsInt(), args.get("y").getAsInt(), args.get("z").getAsInt());
        if (!player.getServerWorld().getBlockState(pos).isOf(BankBlocks.ATM)
                || player.getPos().squaredDistanceTo(Vec3d.ofCenter(pos)) > AtmBlock.REACH * AtmBlock.REACH) {
            throw new Refused("no_atm");
        }
        MinecraftServer server = player.getServer();
        PlayerInventory inventory = player.getInventory();
        String op = args.get("op").getAsString();
        JsonObject out;
        switch (op) {
            case "deposit_all" -> {
                long total = Cash.count(inventory);
                if (total == 0) {
                    throw new Refused("no_emeralds");
                }
                Cash.take(player, total);
                change(server, player.getUuid(), total, "deposit", "", "");
                out = balanceOnly(player, data);
                out.addProperty("moved", total);
            }
            case "deposit" -> {
                long amount = amount(args);
                if (Cash.count(inventory) < amount) {
                    throw new Refused("no_emeralds");
                }
                Cash.take(player, amount);
                change(server, player.getUuid(), amount, "deposit", "", "");
                out = balanceOnly(player, data);
                out.addProperty("moved", amount);
            }
            case "withdraw" -> {
                long amount = amount(args);
                if (amount > MAX_WITHDRAW) {
                    throw new Refused("too_much_cash");
                }
                if (!change(server, player.getUuid(), -amount, "withdraw", "", "")) {
                    throw new Refused("insufficient");
                }
                Cash.give(player, amount);
                out = balanceOnly(player, data);
                out.addProperty("moved", amount);
            }
            default -> throw new Refused("bad_request");
        }
        out.addProperty("cash", Cash.count(inventory));
        return out;
    }

    /** How many emeralds the player carries, for the ATM screen. */
    public static long cash(ServerPlayerEntity player) {
        return Cash.count(player.getInventory());
    }

    private static JsonObject balanceOnly(ServerPlayerEntity player, BankData data) {
        JsonObject out = new JsonObject();
        out.addProperty("balance", data.balance(player.getUuid()));
        return out;
    }

    static JsonObject txJson(Transaction tx) {
        JsonObject json = new JsonObject();
        json.addProperty("time", tx.time());
        json.addProperty("amount", tx.amount());
        json.addProperty("kind", tx.kind());
        json.addProperty("party", tx.party());
        json.addProperty("note", tx.note());
        json.addProperty("after", tx.balanceAfter());
        return json;
    }

    private static long amount(JsonObject args) {
        long amount;
        try {
            amount = args.get("amount").getAsLong();
        } catch (RuntimeException e) {
            throw new Refused("bad_amount");
        }
        if (amount <= 0 || amount > MAX_AMOUNT) {
            throw new Refused("bad_amount");
        }
        return amount;
    }

    /** Keeps notes to one short line of printable text, without formatting codes. */
    static String cleanNote(String note) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < note.length() && out.length() < NOTE_LENGTH; i++) {
            char c = note.charAt(i);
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

    /** Emeralds in a player's inventory: loose ones and emerald blocks (worth 9). */
    static final class Cash {
        private Cash() {
        }

        static long count(PlayerInventory inventory) {
            long total = 0;
            for (int i = 0; i < inventory.size(); i++) {
                ItemStack stack = inventory.getStack(i);
                if (stack.isOf(Items.EMERALD)) {
                    total += stack.getCount();
                } else if (stack.isOf(Items.EMERALD_BLOCK)) {
                    total += 9L * stack.getCount();
                }
            }
            return total;
        }

        /** Takes {@code amount} emeralds, loose ones first, breaking blocks and giving change if needed. */
        static void take(ServerPlayerEntity player, long amount) {
            PlayerInventory inventory = player.getInventory();
            long left = amount;
            for (int i = 0; i < inventory.size() && left > 0; i++) {
                ItemStack stack = inventory.getStack(i);
                if (stack.isOf(Items.EMERALD)) {
                    int n = (int) Math.min(left, stack.getCount());
                    stack.decrement(n);
                    left -= n;
                }
            }
            for (int i = 0; i < inventory.size() && left > 0; i++) {
                ItemStack stack = inventory.getStack(i);
                if (stack.isOf(Items.EMERALD_BLOCK)) {
                    int blocks = (int) Math.min((left + 8) / 9, stack.getCount());
                    stack.decrement(blocks);
                    left -= 9L * blocks;
                }
            }
            if (left < 0) {
                give(player, -left);
            }
            inventory.markDirty();
        }

        /** Gives emeralds, in full stacks where possible; what doesn't fit drops at the player's feet. */
        static void give(ServerPlayerEntity player, long amount) {
            long left = amount;
            while (left > 0) {
                int n = (int) Math.min(left, 64);
                player.getInventory().offerOrDrop(new ItemStack(Items.EMERALD, n));
                left -= n;
            }
        }
    }

    /** A request the bank says no to; the message is a short key the app translates. */
    public static final class Refused extends RuntimeException {
        public Refused(String key) {
            super(key, null, false, false);
        }
    }
}
