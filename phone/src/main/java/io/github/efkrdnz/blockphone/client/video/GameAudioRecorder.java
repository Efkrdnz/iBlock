package io.github.efkrdnz.blockphone.client.video;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.mixin.client.SoundManagerAccessor;
import io.github.efkrdnz.blockphone.mixin.client.SoundSystemAccessor;
import io.github.efkrdnz.blockphone.mixin.client.SourceManagerAccessor;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.Channel;
import net.minecraft.client.sound.OggAudioStream;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.Source;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Records the game's own sounds for a video.
 *
 * <p>Minecraft plays sounds through OpenAL straight to the speakers, with nothing to
 * listen in on. So this opens a second OpenAL device of the "loopback" kind, which mixes
 * into memory instead of a speaker, and copies every playing sound onto it: the same
 * sound file, position, volume, pitch, distance falloff and listener, read from the
 * game's own sources many times a second. OpenAL then mixes it exactly as it does for
 * the player, and the result is written as 48 kHz stereo PCM.
 *
 * <p>Everything OpenAL here happens on this recorder's own thread, with its own context
 * set just for that thread, so the game's sound context is never switched.
 */
public final class GameAudioRecorder {
    static final int RATE = 48000;
    private static final int AL_SOURCE_DISTANCE_MODEL = 0x200;
    private static final int AL_DISTANCE_MODEL = 0xD000;
    private static final int STEP_MS = 10;

    /** When each streamed sound started, by OpenAL source, kept by {@code SourceMixin}. */
    private static final Map<Integer, Long> STREAM_STARTS = new ConcurrentHashMap<>();

    /** Implemented by {@code SourceMixin}: an OpenAL source's name. */
    public interface SourcePointer {
        int blockphone$pointer();
    }

    /** A playing sound, as seen on the render thread. */
    private record Playing(SoundInstance instance, Identifier file, boolean streamed, boolean loops, int pointer) {
    }

    /** What the game's source is doing, read from OpenAL. */
    private record State(int state, float gain, float pitch, float x, float y, float z, boolean relative, int model,
                         float rolloff, float reference, float max, float seconds) {
    }

    /** One copied sound on the loopback device. */
    private static final class Mirror {
        final Playing playing;
        final int source;
        boolean started;
        final long firstSeen = System.nanoTime();

        Mirror(Playing playing, int source) {
            this.playing = playing;
            this.source = source;
        }
    }

    private record Decoded(ByteBuffer pcm, int format, int rate, double seconds) {
    }

    private final Path file;
    private final long startedAt = System.nanoTime();
    private volatile List<Playing> playing = List.of();
    private volatile boolean running = true;
    private volatile float level;
    private final Thread thread;
    private final CompletableFuture<Boolean> opened = new CompletableFuture<>();
    private final Map<Identifier, CompletableFuture<Decoded>> decoding = new ConcurrentHashMap<>();

    // Recorder thread only.
    private long device;
    private long context;
    private final Map<Identifier, Integer> buffers = new HashMap<>();
    private final Map<Identifier, Double> lengths = new HashMap<>();
    private final Map<SoundInstance, Mirror> mirrors = new IdentityHashMap<>();

    private GameAudioRecorder(Path file) {
        this.file = file;
        this.thread = new Thread(this::run, "BlockPhone game sound");
        thread.setDaemon(true);
    }

    /** Starts recording game sound into {@code file}, or returns null if it cannot. Render thread. */
    @Nullable
    static GameAudioRecorder start(Path file) {
        GameAudioRecorder recorder = new GameAudioRecorder(file);
        recorder.snapshot();
        recorder.thread.start();
        try {
            if (recorder.opened.get(5, java.util.concurrent.TimeUnit.SECONDS) == Boolean.TRUE) {
                return recorder;
            }
        } catch (Exception e) {
            BlockPhone.LOGGER.warn("Could not record game sound", e);
        }
        return null;
    }

    public static void streamStarted(int pointer) {
        STREAM_STARTS.put(pointer, System.nanoTime());
    }

    /** Notes what is playing. Called every frame on the render thread while filming. */
    void snapshot() {
        MinecraftClient client = MinecraftClient.getInstance();
        Map<SoundInstance, Channel.SourceManager> sources =
                ((SoundSystemAccessor) ((SoundManagerAccessor) client.getSoundManager()).blockphone$soundSystem()).blockphone$sources();
        List<Playing> now = new ArrayList<>(sources.size());
        for (Map.Entry<SoundInstance, Channel.SourceManager> entry : sources.entrySet()) {
            SoundInstance instance = entry.getKey();
            Source source = ((SourceManagerAccessor) entry.getValue()).blockphone$source();
            if (source == null || instance.getSound() == null) {
                continue;
            }
            boolean loops = instance.isRepeatable() && instance.getRepeatDelay() == 0;
            now.add(new Playing(instance, instance.getSound().getLocation(), instance.getSound().isStreamed(), loops,
                    ((SourcePointer) source).blockphone$pointer()));
        }
        playing = now;
    }

    float level() {
        return level;
    }

    /** Stops and waits for the file to be complete. */
    void stop() {
        running = false;
        try {
            thread.join(3000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- the recorder thread ----

    private void run() {
        if (!open()) {
            opened.complete(false);
            return;
        }
        opened.complete(true);
        long rendered = 0;
        ByteBuffer out = MemoryUtil.memAlloc(RATE / 10 * 4).order(ByteOrder.LITTLE_ENDIAN);
        byte[] chunk = new byte[out.capacity()];
        try (OutputStream stream = Files.newOutputStream(file)) {
            while (running) {
                follow();
                long due = (System.nanoTime() - startedAt) * RATE / 1_000_000_000L;
                while (rendered < due) {
                    int frames = (int) Math.min(due - rendered, RATE / 10);
                    out.clear();
                    SOFTLoopback.alcRenderSamplesSOFT(device, out, frames);
                    int bytes = frames * 4;
                    out.get(0, chunk, 0, bytes);
                    stream.write(chunk, 0, bytes);
                    rendered += frames;
                    int peak = 0;
                    for (int i = 0; i < frames * 2; i++) {
                        peak = Math.max(peak, Math.abs(out.getShort(i * 2)));
                    }
                    level = peak / 32768F;
                }
                Thread.sleep(STEP_MS);
            }
        } catch (Exception e) {
            BlockPhone.LOGGER.warn("Game sound recording stopped", e);
        } finally {
            MemoryUtil.memFree(out);
            close();
        }
    }

    private boolean open() {
        try {
            device = SOFTLoopback.alcLoopbackOpenDeviceSOFT((CharSequence) null);
            if (device == 0) {
                BlockPhone.LOGGER.warn("OpenAL has no loopback device: no game sound in videos");
                return false;
            }
            if (!SOFTLoopback.alcIsRenderFormatSupportedSOFT(device, RATE, SOFTLoopback.ALC_STEREO_SOFT, SOFTLoopback.ALC_SHORT_SOFT)) {
                BlockPhone.LOGGER.warn("OpenAL cannot render 48 kHz stereo: no game sound in videos");
                ALC10.alcCloseDevice(device);
                device = 0;
                return false;
            }
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var attributes = stack.ints(
                        SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, SOFTLoopback.ALC_STEREO_SOFT,
                        SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_SHORT_SOFT,
                        ALC10.ALC_FREQUENCY, RATE,
                        0);
                context = ALC10.alcCreateContext(device, attributes);
            }
            if (context == 0 || !EXTThreadLocalContext.alcSetThreadContext(context)) {
                BlockPhone.LOGGER.warn("Could not make an OpenAL context for game sound");
                close();
                return false;
            }
            // Minecraft gives each source its own falloff, as it does here.
            AL10.alEnable(AL_SOURCE_DISTANCE_MODEL);
            return true;
        } catch (Throwable e) {
            BlockPhone.LOGGER.warn("Could not record game sound", e);
            return false;
        }
    }

    private void close() {
        if (context != 0) {
            EXTThreadLocalContext.alcSetThreadContext(context);
            for (Mirror mirror : mirrors.values()) {
                AL10.alSourceStop(mirror.source);
                AL10.alDeleteSources(mirror.source);
            }
            mirrors.clear();
            for (int buffer : buffers.values()) {
                AL10.alDeleteBuffers(buffer);
            }
            buffers.clear();
            EXTThreadLocalContext.alcSetThreadContext(0);
            ALC10.alcDestroyContext(context);
            context = 0;
        }
        if (device != 0) {
            ALC10.alcCloseDevice(device);
            device = 0;
        }
        // Decoded sound is ordinary Java memory (Minecraft's decoder makes it that way).
        decoding.clear();
    }

    /** Copies what the game's sources are doing onto ours. */
    private void follow() {
        List<Playing> now = playing;
        // Read the game's sources in the game's context, set for this thread only for a moment.
        EXTThreadLocalContext.alcSetThreadContext(0);
        long game = ALC10.alcGetCurrentContext();
        float[] listener = new float[10];
        Map<SoundInstance, State> states = new IdentityHashMap<>();
        if (game != 0 && EXTThreadLocalContext.alcSetThreadContext(game)) {
            float[] v = new float[6];
            AL10.alGetListenerfv(AL10.AL_POSITION, v);
            System.arraycopy(v, 0, listener, 0, 3);
            AL10.alGetListenerfv(AL10.AL_ORIENTATION, v);
            System.arraycopy(v, 0, listener, 3, 6);
            listener[9] = AL10.alGetListenerf(AL10.AL_GAIN);
            for (Playing p : now) {
                if (AL10.alIsSource(p.pointer())) {
                    states.put(p.instance(), read(p.pointer()));
                }
            }
        }
        EXTThreadLocalContext.alcSetThreadContext(context);
        if (game == 0) {
            // Sound is off (or the game has no sound device): record silence.
            for (Mirror mirror : mirrors.values()) {
                AL10.alSourceStop(mirror.source);
            }
            return;
        }

        AL10.alListener3f(AL10.AL_POSITION, listener[0], listener[1], listener[2]);
        AL10.alListenerfv(AL10.AL_ORIENTATION, new float[] {listener[3], listener[4], listener[5], listener[6], listener[7], listener[8]});
        AL10.alListenerf(AL10.AL_GAIN, listener[9]);

        // Sounds that ended in the game end here too.
        mirrors.entrySet().removeIf(entry -> {
            if (!states.containsKey(entry.getKey())) {
                AL10.alSourceStop(entry.getValue().source);
                AL10.alDeleteSources(entry.getValue().source);
                return true;
            }
            return false;
        });

        for (Playing p : now) {
            State state = states.get(p.instance());
            if (state == null) {
                continue;
            }
            Mirror mirror = mirrors.get(p.instance());
            if (mirror == null) {
                int source = AL10.alGenSources();
                if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                    continue; // Out of sources: skip this one.
                }
                mirror = new Mirror(p, source);
                mirrors.put(p.instance(), mirror);
            }
            apply(mirror, state);
        }
    }

    private static State read(int s) {
        float[] pos = new float[3];
        AL10.alGetSourcefv(s, AL10.AL_POSITION, pos);
        return new State(AL10.alGetSourcei(s, AL10.AL_SOURCE_STATE), AL10.alGetSourcef(s, AL10.AL_GAIN),
                AL10.alGetSourcef(s, AL10.AL_PITCH), pos[0], pos[1], pos[2],
                AL10.alGetSourcei(s, AL10.AL_SOURCE_RELATIVE) != 0, AL10.alGetSourcei(s, AL_DISTANCE_MODEL),
                AL10.alGetSourcef(s, AL10.AL_ROLLOFF_FACTOR), AL10.alGetSourcef(s, AL10.AL_REFERENCE_DISTANCE),
                AL10.alGetSourcef(s, AL10.AL_MAX_DISTANCE), AL10.alGetSourcef(s, 0x1024 /* AL_SEC_OFFSET */));
    }

    private void apply(Mirror mirror, State state) {
        int s = mirror.source;
        AL10.alSourcef(s, AL10.AL_GAIN, state.gain());
        AL10.alSourcef(s, AL10.AL_PITCH, state.pitch());
        AL10.alSource3f(s, AL10.AL_POSITION, state.x(), state.y(), state.z());
        AL10.alSourcei(s, AL10.AL_SOURCE_RELATIVE, state.relative() ? 1 : 0);
        AL10.alSourcei(s, AL_DISTANCE_MODEL, state.model());
        AL10.alSourcef(s, AL10.AL_ROLLOFF_FACTOR, state.rolloff());
        AL10.alSourcef(s, AL10.AL_REFERENCE_DISTANCE, state.reference());
        AL10.alSourcef(s, AL10.AL_MAX_DISTANCE, state.max());

        if (!mirror.started) {
            Integer buffer = buffer(mirror.playing.file());
            if (buffer == null) {
                return; // Still decoding: start once it is ready, at the right place.
            }
            AL10.alSourcei(s, AL10.AL_BUFFER, buffer);
            AL10.alSourcei(s, AL10.AL_LOOPING, mirror.playing.loops() ? 1 : 0);
            double offset;
            if (mirror.playing.streamed()) {
                // The game streams these in pieces, so its own offset means nothing: use the
                // time since the stream began.
                Long began = STREAM_STARTS.get(mirror.playing.pointer());
                long since = began != null ? began : mirror.firstSeen;
                offset = (System.nanoTime() - since) / 1e9 * state.pitch();
                double length = lengths.getOrDefault(mirror.playing.file(), 0.0);
                if (length > 0) {
                    offset = mirror.playing.loops() ? offset % length : Math.min(offset, length);
                }
            } else {
                offset = state.seconds();
            }
            AL10.alSourcef(s, 0x1024 /* AL_SEC_OFFSET */, (float) offset);
            mirror.started = true;
        }
        int ours = AL10.alGetSourcei(s, AL10.AL_SOURCE_STATE);
        switch (state.state()) {
            case AL10.AL_PLAYING -> {
                if (ours != AL10.AL_PLAYING && ours != AL10.AL_STOPPED) {
                    AL10.alSourcePlay(s);
                }
            }
            case AL10.AL_PAUSED -> {
                if (ours == AL10.AL_PLAYING) {
                    AL10.alSourcePause(s);
                }
            }
            case AL10.AL_STOPPED -> {
                if (ours == AL10.AL_PLAYING) {
                    AL10.alSourceStop(s);
                }
            }
            default -> {
            }
        }
    }

    /** The OpenAL buffer with {@code file}'s sound, or null while it is being decoded. */
    @Nullable
    private Integer buffer(Identifier file) {
        Integer buffer = buffers.get(file);
        if (buffer != null) {
            return buffer;
        }
        CompletableFuture<Decoded> future = decoding.computeIfAbsent(file, f -> CompletableFuture.supplyAsync(() -> decode(f),
                Util.getIoWorkerExecutor()));
        if (!future.isDone()) {
            return null;
        }
        Decoded decoded = future.getNow(null);
        decoding.remove(file);
        int id = AL10.alGenBuffers();
        if (decoded != null) {
            AL10.alBufferData(id, decoded.format(), decoded.pcm(), decoded.rate());
            lengths.put(file, decoded.seconds());
        }
        buffers.put(file, id);
        return id;
    }

    /** Reads a sound file the way Minecraft does (16-bit PCM, its own rate and channels). */
    @Nullable
    private static Decoded decode(Identifier file) {
        try (InputStream in = MinecraftClient.getInstance().getResourceManager().open(file);
             OggAudioStream ogg = new OggAudioStream(in)) {
            ByteBuffer pcm = ogg.readAll();
            AudioFormat format = ogg.getFormat();
            int channels = format.getChannels();
            int alFormat = channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
            int rate = (int) format.getSampleRate();
            double seconds = pcm.remaining() / 2.0 / channels / rate;
            return new Decoded(pcm, alFormat, rate, seconds);
        } catch (IOException e) {
            BlockPhone.LOGGER.debug("Could not read {} for the video's sound", file, e);
            return null;
        }
    }
}
