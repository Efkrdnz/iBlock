package io.github.efkrdnz.maidlink.net;

import io.github.efkrdnz.maidlink.MaidLink;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Network messages between the MaidLink app and the server: JSON requests and answers. */
public final class MaidPayloads {
    private MaidPayloads() {
    }

    /** Client to server: do something ({@code action}) and answer with {@code requestId}. */
    public record Request(int requestId, String action, String json) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(MaidLink.id("request"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, Request> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Request::requestId,
                PacketCodecs.string(64), Request::action,
                PacketCodecs.string(4_096), Request::json,
                Request::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Server to client: the answer to a request. On failure {@code json} holds {"error": key}. */
    public record Response(int requestId, boolean ok, String json) implements CustomPayload {
        public static final Id<Response> ID = new Id<>(MaidLink.id("response"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, Response> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Response::requestId,
                PacketCodecs.BOOL, Response::ok,
                PacketCodecs.string(65_536), Response::json,
                Response::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Response.ID, Response.CODEC);
    }
}
