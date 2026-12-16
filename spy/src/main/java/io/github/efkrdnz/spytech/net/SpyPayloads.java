package io.github.efkrdnz.spytech.net;

import io.github.efkrdnz.spytech.SpyTech;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Network messages between GhostNet and the server. */
public final class SpyPayloads {
    private SpyPayloads() {
    }

    /** Client to server: do something ({@code action}) and answer with {@code requestId}. */
    public record Request(int requestId, String action, String json) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(SpyTech.id("request"));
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
        public static final Id<Response> ID = new Id<>(SpyTech.id("response"));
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

    /** Server to client, unasked: a hack started, ended, or someone is hacking you. */
    public record Event(String type, String json) implements CustomPayload {
        public static final Id<Event> ID = new Id<>(SpyTech.id("event"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, Event> CODEC = PacketCodec.tuple(
                PacketCodecs.string(64), Event::type,
                PacketCodecs.string(8_192), Event::json,
                Event::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Response.ID, Response.CODEC);
        PayloadTypeRegistry.playS2C().register(Event.ID, Event.CODEC);
    }
}
