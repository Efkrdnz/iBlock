package io.github.efkrdnz.maidlink.client.messages;

import io.github.efkrdnz.blocksocial.client.api.PhoneCalls;
import io.github.efkrdnz.blocksocial.client.voice.VoicePlayer;
import io.github.efkrdnz.maidlink.MaidLink;
import io.github.efkrdnz.maidlink.ai.AiException;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import io.github.efkrdnz.maidlink.ai.SpeechClient;
import io.github.efkrdnz.maidlink.ai.SpeechGate;
import io.github.efkrdnz.maidlink.client.MaidChats;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Talking with a maid on a call, out loud. While she listens, the microphone is open; when you
 * stop talking, what you said is written out and sent to her, as if you'd typed it. Her
 * replies are spoken in a voice of her own. It takes turns, as on a walkie-talkie: she doesn't
 * listen while she's thinking or speaking, so she won't hear herself through your speakers.
 *
 * <p>All of it goes from your computer to the AI service with your own key, like her chat.
 */
public final class MaidVoice {
    /** The voice player's id for her speech. */
    private static final String VOICE_ID = "maidlink:voice";
    /** After a failure, wait this long before listening again. */
    private static final long RETRY_MS = 4000;
    /** Sound kept from before speech starts, in 20 ms pieces. */
    private static final int LEAD_FRAMES = SpeechGate.LEAD_MS / 20 + 2;

    @Nullable
    private static String peer;
    @Nullable
    private static MaidMic mic;
    private static final SpeechGate gate = new SpeechGate();
    /** The sound being listened to, 20 ms a piece; the first piece is at {@link #heardFrom} ms. */
    private static final java.util.ArrayList<short[]> heard = new java.util.ArrayList<>();
    private static long heardFrom;
    /** Milliseconds of sound taken from the microphone this call. */
    private static long clock;
    private static boolean listeningNow;
    private static float inputLevel;

    /** An in-call meter only. No separate capture or transcription request. */
    public static float inputLevel() {
        return listeningNow ? inputLevel : -1;
    }
    private static boolean noMicrophone;
    private static boolean transcribing;
    /** Her reply being turned into speech: its text, until it starts playing. */
    @Nullable
    private static String preparing;
    /** The last reply handled, by its time. */
    private static long handledReplyAt;
    @Nullable
    private static short[] playing;
    @Nullable
    private static Text problem;
    private static long quietUntil;
    /** Bumped on every call, so late answers from an old one are ignored. */
    private static int generation;

    private MaidVoice() {
    }

    /** Whether you can talk to maids out loud: a Gemini or OpenAI key, and voice not off. */
    public static boolean available() {
        return AiSettings.get().speechProvider() != null;
    }

    /** Whether she hears you on the call with {@code peer}. */
    public static boolean hears(String peer) {
        return available() && !noMicrophone;
    }

    /** True while her microphone is open and she's waiting for you to speak. */
    public static boolean waitingForYou(String callPeer) {
        return callPeer.equals(peer) && listeningNow && !gate.talking();
    }

    /** True while you're talking to her. */
    public static boolean listening(String callPeer) {
        return callPeer.equals(peer) && gate.talking();
    }

    /** True while what you said is being written out. */
    public static boolean transcribing(String callPeer) {
        return callPeer.equals(peer) && transcribing;
    }

    /** True while her answer is being turned into speech: its subtitle waits for her voice. */
    public static boolean preparing(String callPeer) {
        return callPeer.equals(peer) && preparing != null;
    }

    /** True while her voice is playing. */
    public static boolean speaking(String callPeer) {
        return callPeer.equals(peer) && playing != null;
    }

    /** What went wrong with her ears or voice, if anything: shown as a subtitle. */
    @Nullable
    public static Text problem(String callPeer) {
        return callPeer.equals(peer) ? problem : null;
    }

    /** 0 to 1: how loud she is right now. */
    public static float level(String callPeer) {
        short[] pcm = playing;
        if (!callPeer.equals(peer) || pcm == null) {
            return 0;
        }
        float at = VoicePlayer.progress(VOICE_ID);
        if (at < 0) {
            return 0;
        }
        int middle = (int) (at * pcm.length);
        int peak = 0;
        for (int i = Math.max(0, middle - 800); i < Math.min(pcm.length, middle + 800); i++) {
            peak = Math.max(peak, Math.abs(pcm[i]));
        }
        return Math.min(1F, peak / 16000F);
    }

    private static String callInput = "";

    /** The call with {@code callPeer} was answered. */
    static void start(String callPeer, long since) {
        stop();
        peer = callPeer;
        generation++;
        handledReplyAt = since;
        noMicrophone = false;
        clock = 0;
        callInput = AiSettings.get().microphone;
        if (available()) {
            mic = new MaidMic(callInput);
        }
    }

    /** The call is over. */
    static void stop() {
        if (mic != null) {
            mic.close();
            mic = null;
        }
        heard.clear();
        listeningNow = false;
        if (playing != null || preparing != null) {
            VoicePlayer.stop();
        }
        gate.reset();
        peer = null;
        transcribing = false;
        preparing = null;
        playing = null;
        problem = null;
        generation++;
    }

    /** Every client tick while a call with a maid is on. */
    static void tick(MaidChats.Conversation chat) {
        String callPeer = peer;
        if (callPeer == null) {
            return;
        }
        SpeechClient speech = SpeechClient.of(AiSettings.get());
        if (speech == null) {
            if (mic != null) {
                mic.close();
                mic = null;
            }
            closeMicrophone();
            return;
        }
        speakNewReply(chat, speech, callPeer);
        if (playing != null && !VoicePlayer.isPlaying(VOICE_ID)) {
            playing = null;
        }
        if (mic == null) {
            mic = new MaidMic(callInput); // Voice was turned on during the call.
        }
        if (mic.failed()) {
            closeMicrophone();
            if (mic.opened() && !callInput.isEmpty()) {
                // A selected line failed mid-call. Never combine samples from different inputs.
                mic.close();
                callInput = "";
                mic = new MaidMic(callInput);
                problem = Text.translatable("maidlink.voice.input_fallback");
                return;
            }
            if (!noMicrophone) {
                noMicrophone = true;
                problem = Text.translatable("maidlink.voice.no_mic");
            }
            return;
        }
        boolean listen = !PhoneCalls.muted() && !transcribing && preparing == null && playing == null
                && !chat.waiting && System.currentTimeMillis() >= quietUntil && mic.opened();
        if (!listen) {
            // The microphone stays open, but what it hears now is thrown away.
            mic.skip();
            closeMicrophone();
            return;
        }
        listeningNow = true;
        inputLevel = 0;
        for (short[] frame = mic.next(); frame != null; frame = mic.next()) {
            if (heard.isEmpty()) {
                heardFrom = clock;
            }
            heard.add(frame);
            clock += 20;
            float level = MaidMic.loudness(frame);
            inputLevel = Math.max(inputLevel, level);
            SpeechGate.Event event = gate.feed(level, clock);
            switch (event) {
                case STARTED -> problem = null;
                case ENDED -> {
                    short[] said = slice(gate.from(), gate.to());
                    heard.clear();
                    MaidLink.LOGGER.info("MaidLink: heard {} ms of speech (room noise {})", said.length * 1000L / MaidMic.RATE,
                            String.format(java.util.Locale.ROOT, "%.4f", gate.noise()));
                    if (said.length > MaidMic.RATE / 4) {
                        send(chat, speech, callPeer, said);
                        mic.skip();
                        return;
                    }
                }
                case DROPPED -> heard.clear();
                case NONE -> {
                }
            }
            if (!gate.talking() && heard.size() > LEAD_FRAMES) {
                heard.subList(0, heard.size() - LEAD_FRAMES).clear();
                heardFrom = clock - LEAD_FRAMES * 20L;
            }
        }
    }

    /** The sound heard from {@code from} to {@code to} ms. */
    private static short[] slice(long from, long to) {
        int first = (int) Math.max(0, (from - heardFrom) / 20);
        int last = (int) Math.min(heard.size(), (to - heardFrom + 19) / 20);
        short[] out = new short[Math.max(0, last - first) * MaidMic.FRAME];
        for (int i = first; i < last; i++) {
            System.arraycopy(heard.get(i), 0, out, (i - first) * MaidMic.FRAME, MaidMic.FRAME);
        }
        return out;
    }

    private static void closeMicrophone() {
        heard.clear();
        listeningNow = false;
        gate.reset();
    }

    /** What you said, written out, then sent to her. */
    private static void send(MaidChats.Conversation chat, SpeechClient speech, String callPeer, short[] pcm) {
        transcribing = true;
        int asked = generation;
        MinecraftClient client = MinecraftClient.getInstance();
        speech.transcribe(pcm).whenComplete((text, error) -> client.execute(() -> {
            if (asked != generation) {
                return;
            }
            transcribing = false;
            if (error != null) {
                failed("maidlink.voice.ears_failed", error);
                return;
            }
            String said = SpeechClient.cleanTranscript(text);
            if (!said.isEmpty() && PhoneCalls.talkingWith(callPeer)) {
                MaidChats.send(chat, said, true);
            }
        }));
    }

    /** Speaks her newest reply, once. */
    private static void speakNewReply(MaidChats.Conversation chat, SpeechClient speech, String callPeer) {
        if (chat.lastReplyAt <= handledReplyAt || chat.lastReply.isBlank()) {
            return;
        }
        handledReplyAt = chat.lastReplyAt;
        String text = chat.lastReply;
        String words = SpeechClient.sayable(text);
        if (words.isEmpty()) {
            return;
        }
        preparing = text;
        int asked = generation;
        MinecraftClient client = MinecraftClient.getInstance();
        speech.speak(words, speech.voiceFor(callPeer.substring(MaidPhoneCalls.PREFIX.length())))
                .whenComplete((pcm, error) -> client.execute(() -> {
                    if (asked != generation) {
                        return;
                    }
                    preparing = null;
                    if (error != null) {
                        failed("maidlink.voice.voice_failed", error);
                        return;
                    }
                    if (pcm.length == 0 || !PhoneCalls.talkingWith(callPeer)) {
                        return;
                    }
                    // Her reply's subtitle shows from now, as she starts to speak.
                    chat.lastReplyAt = System.currentTimeMillis();
                    handledReplyAt = chat.lastReplyAt;
                    playing = pcm;
                    VoicePlayer.play(VOICE_ID, pcm);
                }));
    }

    private static void failed(String key, Throwable error) {
        AiException e = AiException.of(error);
        MaidLink.LOGGER.warn("MaidLink speech request failed: {}", e.getMessage());
        String code = key.equals("maidlink.voice.ears_failed") && e.code.equals("bad_model")
                ? "listen_model" : e.code;
        problem = Text.translatable(key, Text.translatable("maidlink.error.ai." + code));
        quietUntil = System.currentTimeMillis() + RETRY_MS;
    }
}
