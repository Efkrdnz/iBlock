package io.github.efkrdnz.blockphone.net;

import io.github.efkrdnz.blockphone.BlockPhone;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Whether a player has the big phone up in front of their face, so other players see them
 * holding it up. The phone's client says when it goes up and down; the server tells the
 * players who can see them.
 */
public final class PhoneUpPayloads {
    private static final Set<UUID> UP = new HashSet<>();

    private PhoneUpPayloads() {
    }

    /** Client to server: my phone is up (or down). */
    public record PhoneUp(boolean up) implements CustomPayload {
        public static final Id<PhoneUp> ID = new Id<>(BlockPhone.id("phone_up"));
        public static final PacketCodec<RegistryByteBuf, PhoneUp> CODEC =
                PacketCodec.tuple(PacketCodecs.BOOL, PhoneUp::up, PhoneUp::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Server to client: the player with this entity id has their phone up (or down). */
    public record PhoneUpState(int entityId, boolean up) implements CustomPayload {
        public static final Id<PhoneUpState> ID = new Id<>(BlockPhone.id("phone_up_state"));
        public static final PacketCodec<RegistryByteBuf, PhoneUpState> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, PhoneUpState::entityId, PacketCodecs.BOOL, PhoneUpState::up, PhoneUpState::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(PhoneUp.ID, PhoneUp.CODEC);
        PayloadTypeRegistry.playS2C().register(PhoneUpState.ID, PhoneUpState.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PhoneUp.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            boolean changed = payload.up() ? UP.add(player.getUuid()) : UP.remove(player.getUuid());
            if (changed) {
                PhoneUpState state = new PhoneUpState(player.getId(), payload.up());
                for (ServerPlayerEntity other : PlayerLookup.tracking(player)) {
                    if (other != player && ServerPlayNetworking.canSend(other, PhoneUpState.ID)) {
                        ServerPlayNetworking.send(other, state);
                    }
                }
            }
        });
        // A player who comes into view with the phone already up.
        EntityTrackingEvents.START_TRACKING.register((entity, tracker) -> {
            if (entity instanceof ServerPlayerEntity player && UP.contains(player.getUuid())
                    && ServerPlayNetworking.canSend(tracker, PhoneUpState.ID)) {
                ServerPlayNetworking.send(tracker, new PhoneUpState(player.getId(), true));
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> UP.remove(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> UP.clear());
    }
}
