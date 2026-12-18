package io.github.efkrdnz.blocknpc.net;

import io.github.efkrdnz.blocknpc.BlockNpc;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/**
 * Only games can draw the world, so an NPC's photo is taken by the game of the player in it: the
 * server asks for a picture through the NPC's eyes, and the game sends it back as an upload.
 */
public final class NpcPayloads {
    private NpcPayloads() {
    }

    /** Server to client: take the picture {@code npc} (an entity id) sees of you. */
    public record TakePhoto(int token, int npc) implements CustomPayload {
        public static final Id<TakePhoto> ID = new Id<>(BlockNpc.id("take_photo"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, TakePhoto> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, TakePhoto::token,
                PacketCodecs.VAR_INT, TakePhoto::npc,
                TakePhoto::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Client to server: the picture is uploaded ({@code SocialClient.upload}), or -1 if it failed. */
    public record PhotoTaken(int token, int upload) implements CustomPayload {
        public static final Id<PhotoTaken> ID = new Id<>(BlockNpc.id("photo_taken"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, PhotoTaken> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, PhotoTaken::token,
                PacketCodecs.VAR_INT, PhotoTaken::upload,
                PhotoTaken::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(TakePhoto.ID, TakePhoto.CODEC);
        PayloadTypeRegistry.playC2S().register(PhotoTaken.ID, PhotoTaken.CODEC);
    }
}
