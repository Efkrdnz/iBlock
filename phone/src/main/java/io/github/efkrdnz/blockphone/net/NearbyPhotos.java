package io.github.efkrdnz.blockphone.net;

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
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Util;

/** Direct, opt-in local sharing. No uploads before consent, server files, or client-supplied paths. */
public final class NearbyPhotos {
    public static final int LIST = 1, OFFER = 2, ACCEPT = 3, REJECT = 4, DATA = 5, SAVED = 6,
            CANCEL = 7, FAILED = 8, TIMEOUT = 9, UNAVAILABLE = 10, BUSY = 11, READY = 12, COMMIT = 13;
    private static final byte[] EMPTY = new byte[0];

    public record Packet(int op, String token, String info, int value, byte[] bytes) implements CustomPayload {
        public static final Id<Packet> ID = new Id<>(BlockPhone.id("nearby_photo"));
        public static final PacketCodec<RegistryByteBuf, Packet> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Packet::op, PacketCodecs.string(36), Packet::token,
                PacketCodecs.string(2048), Packet::info, PacketCodecs.VAR_INT, Packet::value,
                PacketCodecs.byteArray(PhotoTransfer.CHUNK), Packet::bytes, Packet::new);
        public Packet(int op, String token) {
            this(op, token, "", 0, EMPTY);
        }
        @Override public Id<Packet> getId() { return ID; }
    }

    private record Share(ServerPlayerEntity from, ServerPlayerEntity to, String token, PhotoTransfer transfer) {
        void finish(int op) {
            active.remove(from.getUuid(), this);
            active.remove(to.getUuid(), this);
            send(from, new Packet(op, token));
            send(to, new Packet(op, token));
        }
    }

    private static final Map<UUID, Share> active = new HashMap<>();
    private static final Map<UUID, Long> nextList = new HashMap<>();
    private static final Map<UUID, Long> nextOffer = new HashMap<>();
    private static final Map<UUID, Long> nextWarning = new HashMap<>();
    private static final Map<UUID, Long> nextInvite = new HashMap<>();

    private NearbyPhotos() {
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Packet.ID, Packet.CODEC);
        PayloadTypeRegistry.playS2C().register(Packet.ID, Packet.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Packet.ID, (p, ctx) -> receive(ctx.player(), p));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (active.isEmpty() || server.getTicks() % 10 != 0) return;
            long now = Util.getMeasuringTimeMs();
            for (Share s : java.util.Set.copyOf(active.values())) {
                if (s.transfer.expired(now)) s.finish(TIMEOUT);
                else if (!s.transfer.committed() && !eligible(s.from, s.to)) s.finish(UNAVAILABLE);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.player.getUuid();
            Share s = active.get(id);
            if (s != null) s.finish(UNAVAILABLE);
            nextList.remove(id);
            nextOffer.remove(id);
            nextWarning.remove(id);
            nextInvite.remove(id);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            active.clear();
            nextList.clear();
            nextOffer.clear();
            nextWarning.clear();
            nextInvite.clear();
        });
    }

    private static boolean holding(ServerPlayerEntity p) {
        return p != null && p.isAlive() && !p.isSpectator() && p.isHolding(PhoneItems.PHONE)
                && ServerPlayNetworking.canSend(p, Packet.ID);
    }

    private static boolean eligible(ServerPlayerEntity from, ServerPlayerEntity to) {
        return from != to && holding(from) && holding(to)
                && PhotoTransfer.closeEnough(from.getWorld() == to.getWorld(), from.squaredDistanceTo(to));
    }

    private static void send(ServerPlayerEntity p, Packet packet) {
        if (!p.isDisconnected() && ServerPlayNetworking.canSend(p, Packet.ID)) ServerPlayNetworking.send(p, packet);
    }

    private static void receive(ServerPlayerEntity p, Packet packet) {
        UUID actor = p.getUuid();
        long now = Util.getMeasuringTimeMs();
        if (packet.op == LIST) {
            if (now < nextList.getOrDefault(actor, 0L)) return;
            nextList.put(actor, now + 750);
            StringBuilder names = new StringBuilder();
            if (holding(p)) {
                for (ServerPlayerEntity other : p.getServerWorld().getPlayers()) {
                    if (names.length() > 1940) break;
                    if (eligible(p, other) && !active.containsKey(other.getUuid())
                            && now >= nextInvite.getOrDefault(other.getUuid(), 0L)) {
                        names.append(other.getUuid()).append(':').append(other.getGameProfile().getName()).append('\n');
                    }
                }
            }
            send(p, new Packet(LIST, packet.token, names.toString(), 0, EMPTY));
            return;
        }
        if (packet.op == OFFER) {
            if (now < nextOffer.getOrDefault(actor, 0L)) {
                if (now >= nextWarning.getOrDefault(actor, 0L)) {
                    send(p, new Packet(BUSY, packet.token));
                    nextWarning.put(actor, now + 500);
                }
                return;
            }
            nextOffer.put(actor, now + 5000);
            if (active.containsKey(actor) || packet.value < 33 || packet.value > PhotoTransfer.LIMIT
                    || packet.token.length() != 36 || packet.info.length() != 36 || packet.bytes.length != 0) {
                send(p, new Packet(FAILED, packet.token));
                return;
            }
            UUID target;
            try {
                target = UUID.fromString(packet.info);
            } catch (IllegalArgumentException invalid) {
                return;
            }
            ServerPlayerEntity other = p.getServer().getPlayerManager().getPlayer(target);
            if (!eligible(p, other)) {
                send(p, new Packet(UNAVAILABLE, packet.token));
            } else if (active.containsKey(target) || now < nextInvite.getOrDefault(target, 0L)) {
                send(p, new Packet(BUSY, packet.token));
            } else {
                nextInvite.put(target, now + 10_000);
                Share share = new Share(p, other, packet.token, new PhotoTransfer(actor, target, packet.value, now));
                active.put(actor, share);
                active.put(target, share);
                send(other, new Packet(OFFER, packet.token, p.getGameProfile().getName(), packet.value, EMPTY));
            }
            return;
        }
        Share s = active.get(actor);
        if (s == null || !s.token.equals(packet.token)) return;
        if (s.transfer.expired(now)) s.finish(TIMEOUT);
        else if (s.transfer.committed()) {
            if (p == s.to && (packet.op == SAVED || packet.op == FAILED)) s.finish(packet.op);
        }
        else if (!eligible(s.from, s.to)) s.finish(UNAVAILABLE);
        else if (packet.op == CANCEL || packet.op == FAILED) s.finish(packet.op);
        else if (packet.op == REJECT && p == s.to && !s.transfer.accepted()) s.finish(REJECT);
        else if (packet.op == ACCEPT && s.transfer.accept(actor, now)) send(s.from, new Packet(ACCEPT, s.token));
        else if (packet.op == READY && s.transfer.commit(actor, now)) {
            send(s.from, new Packet(COMMIT, s.token));
            send(s.to, new Packet(COMMIT, s.token));
        }
        else if (packet.op == DATA && p == s.from) {
            if (s.transfer.append(actor, packet.value, packet.bytes, now)) {
                send(s.to, new Packet(DATA, s.token, "", packet.value, packet.bytes));
            } else {
                s.finish(FAILED);
            }
        }
    }
}
