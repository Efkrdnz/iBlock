package io.github.efkrdnz.blocksocial.net;

import io.github.efkrdnz.blocksocial.BlockSocial;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/**
 * Network messages between the phone and the Minecraft server. Requests and responses
 * carry small JSON objects; photos travel separately in binary chunks, because a
 * client may send at most 32 KB per packet.
 */
public final class SocialPayloads {
    /** Bytes per upload chunk, under the 32 KB client packet limit. */
    public static final int UPLOAD_CHUNK = 30_000;
    /** Bytes per image download chunk, under the 1 MB server packet limit. */
    public static final int DOWNLOAD_CHUNK = 250_000;

    private SocialPayloads() {
    }

    /** Client to server: do something ({@code action}) and answer with {@code requestId}. */
    public record Request(int requestId, String action, String json) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(BlockSocial.id("request"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, Request> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Request::requestId,
                PacketCodecs.string(64), Request::action,
                PacketCodecs.string(16_384), Request::json,
                Request::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Server to client: the answer to a request. On failure {@code json} holds {"error": key}. */
    public record Response(int requestId, boolean ok, String json) implements CustomPayload {
        public static final Id<Response> ID = new Id<>(BlockSocial.id("response"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, Response> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Response::requestId,
                PacketCodecs.BOOL, Response::ok,
                PacketCodecs.string(262_144), Response::json,
                Response::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Server to client, unasked: a new message, a like, a comment... */
    public record Event(String type, String json) implements CustomPayload {
        public static final Id<Event> ID = new Id<>(BlockSocial.id("event"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, Event> CODEC = PacketCodec.tuple(
                PacketCodecs.string(64), Event::type,
                PacketCodecs.string(32_768), Event::json,
                Event::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Client to server: one piece of a photo being uploaded for a post. */
    public record UploadChunk(int uploadId, int index, int total, byte[] data) implements CustomPayload {
        public static final Id<UploadChunk> ID = new Id<>(BlockSocial.id("upload_chunk"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, UploadChunk> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, UploadChunk::uploadId,
                PacketCodecs.VAR_INT, UploadChunk::index,
                PacketCodecs.VAR_INT, UploadChunk::total,
                PacketCodecs.byteArray(UPLOAD_CHUNK), UploadChunk::data,
                UploadChunk::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Server to client: one piece of a post's photo. */
    public record ImageChunk(String imageId, int index, int total, byte[] data) implements CustomPayload {
        public static final Id<ImageChunk> ID = new Id<>(BlockSocial.id("image_chunk"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, ImageChunk> CODEC = PacketCodec.tuple(
                PacketCodecs.string(64), ImageChunk::imageId,
                PacketCodecs.VAR_INT, ImageChunk::index,
                PacketCodecs.VAR_INT, ImageChunk::total,
                PacketCodecs.byteArray(DOWNLOAD_CHUNK), ImageChunk::data,
                ImageChunk::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Both ways: one piece of a call's sound (see VoiceFormat#encodeFrame), numbered in order. */
    public record CallAudio(int seq, byte[] data) implements CustomPayload {
        public static final Id<CallAudio> ID = new Id<>(BlockSocial.id("call_audio"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, CallAudio> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, CallAudio::seq,
                PacketCodecs.byteArray(1024), CallAudio::data,
                CallAudio::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Replaces a private C2S frame only while the microphone owner explicitly consents. */
    public record SpeakerVoice(long call, long ticket, int seq, byte[] data) implements CustomPayload {
        public static final Id<SpeakerVoice> ID = new Id<>(BlockSocial.id("speaker_voice"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, SpeakerVoice> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_LONG, SpeakerVoice::call,
                PacketCodecs.VAR_LONG, SpeakerVoice::ticket,
                PacketCodecs.VAR_INT, SpeakerVoice::seq,
                PacketCodecs.byteArray(1024), SpeakerVoice::data,
                SpeakerVoice::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** S2C only, anchored at the phone owner's entity. Empty data stops that stream. */
    public record SpeakerAudio(long call, int phone, int seq, byte[] data) implements CustomPayload {
        public static final Id<SpeakerAudio> ID = new Id<>(BlockSocial.id("speaker_audio"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, SpeakerAudio> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_LONG, SpeakerAudio::call,
                PacketCodecs.VAR_INT, SpeakerAudio::phone,
                PacketCodecs.VAR_INT, SpeakerAudio::seq,
                PacketCodecs.byteArray(1024), SpeakerAudio::data,
                SpeakerAudio::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** Both ways: one frame of a video call, a small JPEG picture, numbered in order. */
    public record CallVideo(int seq, byte[] jpeg) implements CustomPayload {
        public static final int MAX_BYTES = 30000;
        public static final Id<CallVideo> ID = new Id<>(BlockSocial.id("call_video"));
        public static final PacketCodec<io.netty.buffer.ByteBuf, CallVideo> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, CallVideo::seq,
                PacketCodecs.byteArray(MAX_BYTES), CallVideo::jpeg,
                CallVideo::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(CallVideo.ID, CallVideo.CODEC);
        PayloadTypeRegistry.playS2C().register(CallVideo.ID, CallVideo.CODEC);
        PayloadTypeRegistry.playC2S().register(CallAudio.ID, CallAudio.CODEC);
        PayloadTypeRegistry.playS2C().register(CallAudio.ID, CallAudio.CODEC);
        PayloadTypeRegistry.playC2S().register(SpeakerVoice.ID, SpeakerVoice.CODEC);
        PayloadTypeRegistry.playS2C().register(SpeakerAudio.ID, SpeakerAudio.CODEC);
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playC2S().register(UploadChunk.ID, UploadChunk.CODEC);
        PayloadTypeRegistry.playS2C().register(Response.ID, Response.CODEC);
        PayloadTypeRegistry.playS2C().register(Event.ID, Event.CODEC);
        PayloadTypeRegistry.playS2C().register(ImageChunk.ID, ImageChunk.CODEC);
    }
}
