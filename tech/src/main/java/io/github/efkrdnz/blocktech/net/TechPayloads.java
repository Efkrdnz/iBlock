package io.github.efkrdnz.blocktech.net;

import io.github.efkrdnz.blocktech.BlockTech;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Network messages between the Cameras and Print apps and the server. */
public final class TechPayloads {
    /** Bytes in one printed map: 128 × 128 map colours. */
    public static final int TILE_BYTES = 128 * 128;
    /** Largest print: 2 × 2 maps. */
    public static final int MAX_TILES = 4;

    private TechPayloads() {
    }

    /** Client to server: do something ({@code action}) and answer with {@code requestId}. */
    public record Request(int requestId, String action, String json) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(BlockTech.id("request"));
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
        public static final Id<Response> ID = new Id<>(BlockTech.id("response"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, Response> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Response::requestId,
                PacketCodecs.BOOL, Response::ok,
                PacketCodecs.string(131_072), Response::json,
                Response::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Server to client, unasked: a camera saw movement. */
    public record Event(String type, String json) implements CustomPayload {
        public static final Id<Event> ID = new Id<>(BlockTech.id("event"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, Event> CODEC = PacketCodec.tuple(
                PacketCodecs.string(64), Event::type,
                PacketCodecs.string(8_192), Event::json,
                Event::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Client to server: one map's worth of a picture to print, sent before the "print" request. */
    public record PrintTile(int job, int index, byte[] colors) implements CustomPayload {
        public static final Id<PrintTile> ID = new Id<>(BlockTech.id("print_tile"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, PrintTile> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, PrintTile::job,
                PacketCodecs.VAR_INT, PrintTile::index,
                PacketCodecs.byteArray(TILE_BYTES), PrintTile::colors,
                PrintTile::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playC2S().register(PrintTile.ID, PrintTile.CODEC);
        PayloadTypeRegistry.playS2C().register(Response.ID, Response.CODEC);
        PayloadTypeRegistry.playS2C().register(Event.ID, Event.CODEC);
    }
}
