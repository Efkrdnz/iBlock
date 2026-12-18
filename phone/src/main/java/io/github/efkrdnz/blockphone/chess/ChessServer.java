package io.github.efkrdnz.blockphone.chess;

import com.google.gson.Gson;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Util;

public final class ChessServer implements ChessLobby.Transport {
    private static final Gson JSON = new Gson();
    private static final Map<MinecraftServer, ChessServer> SERVERS = new HashMap<>();
    private final MinecraftServer server;
    private final ChessLobby lobby = new ChessLobby(this);
    private final Map<UUID, Integer> budget = new HashMap<>();

    private ChessServer(MinecraftServer server) { this.server = server; }

    public record Request(String command) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(BlockPhone.id("chess_action"));
        static final PacketCodec<RegistryByteBuf, Request> CODEC =
                PacketCodec.tuple(PacketCodecs.string(64), Request::command, Request::new);
        public Id<Request> getId() { return ID; }
    }

    public record State(String json) implements CustomPayload {
        public static final Id<State> ID = new Id<>(BlockPhone.id("chess_state"));
        static final PacketCodec<RegistryByteBuf, State> CODEC =
                PacketCodec.tuple(PacketCodecs.string(8192), State::json, State::new);
        public Id<State> getId() { return ID; }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(State.ID, State.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(s -> SERVERS.put(s, new ChessServer(s)));
        ServerLifecycleEvents.SERVER_STOPPED.register(SERVERS::remove);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                SERVERS.get(server).lobby.connection(handler.player.getUuid(), false, Util.getMeasuringTimeMs()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                SERVERS.get(server).lobby.connection(handler.player.getUuid(), true, Util.getMeasuringTimeMs()));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ChessServer instance = SERVERS.get(server);
            if (server.getTicks() % 20 == 0) instance.budget.clear();
            instance.lobby.tick(Util.getMeasuringTimeMs());
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.ID, (payload, context) -> {
            var p = context.player();
            ChessServer instance = SERVERS.get(context.server());
            if (instance.budget.merge(p.getUuid(), 1, Integer::sum) > 20) return;
            if (!hasPhone(p)) {
                p.sendMessage(Text.literal("You need a phone to play chess."), true);
                return;
            }
            instance.lobby.request(player(p), payload.command(), Util.getMeasuringTimeMs());
        });
    }

    private static boolean hasPhone(ServerPlayerEntity p) {
        return p.getInventory().count(PhoneItems.PHONE) > 0;
    }

    private static ChessLobby.Player player(ServerPlayerEntity p) {
        return new ChessLobby.Player(p.getUuid(), p.getGameProfile().getName());
    }

    public ChessLobby.Player find(String name) {
        var p = server.getPlayerManager().getPlayer(name);
        return p != null && hasPhone(p) && ServerPlayNetworking.canSend(p, State.ID) ? player(p) : null;
    }

    public void send(UUID id, ChessLobby.View view) {
        var p = server.getPlayerManager().getPlayer(id);
        if (p != null && ServerPlayNetworking.canSend(p, State.ID))
            ServerPlayNetworking.send(p, new State(JSON.toJson(view)));
    }

    public void invite(ChessLobby.Player target, String host, String code) {
        var p = server.getPlayerManager().getPlayer(target.id());
        if (p != null) p.sendMessage(Text.literal(host + " invited you to chess. ")
                .append(Text.literal("[Open " + code + "]").styled(style -> style.withColor(Formatting.AQUA)
                        .withUnderline(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                                "/phonechess " + code)))), false);
    }
}
