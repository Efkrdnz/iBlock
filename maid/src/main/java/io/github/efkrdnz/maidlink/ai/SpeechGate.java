package io.github.efkrdnz.maidlink.ai;

/**
 * Tells when you start and stop talking, from how loud the microphone is: so a call with a
 * maid works without a push-to-talk key. It is fed the loudness (RMS, 0 to 1) of each short
 * piece of sound. Speech starts when it is clearly louder than the room for a moment, and
 * ends after a pause. The room's own noise (fans, hum) is learned as it goes, so quiet
 * microphones and noisy rooms both work. Times are in milliseconds.
 */
public final class SpeechGate {
    /** Speech must be at least this loud, however quiet the room. */
    public static final float MIN_START = 0.010F;
    public static final float MIN_KEEP = 0.006F;
    /** How many times the room's noise counts as speech, and as still speaking. */
    public static final float START_OVER_NOISE = 3.0F;
    public static final float KEEP_OVER_NOISE = 1.8F;
    public static final int START_MS = 100;
    /** A gap this short between loud pieces doesn't stop speech from starting. */
    public static final int GAP_MS = 80;
    public static final int PAUSE_MS = 900;
    /** Shorter speech is a cough or a click: thrown away. */
    public static final int SHORTEST_MS = 400;
    /** Longer speech is cut here and sent. */
    public static final int LONGEST_MS = 20_000;
    /** At first, only listen to the room, to learn its noise. */
    public static final int WARMUP_MS = 500;
    /** How much sound before speech starts to keep, so the first word isn't clipped. */
    public static final int LEAD_MS = 300;

    public enum Event {
        /** Nothing to do. */
        NONE,
        /** Speech has started. */
        STARTED,
        /** Speech has ended: send it (from {@link #from()} to {@link #to()}). */
        ENDED,
        /** It was too short: throw it away. */
        DROPPED
    }

    private float noise = -1;
    private long firstAt = -1;
    private double talkLevels;
    private int talkPieces;
    private long loudSince = -1;
    private long lastLoudBefore = -1;
    private long startedAt = -1;
    private long lastLoud = -1;
    private long from;
    private long to;

    /** Whether you're talking now. */
    public boolean talking() {
        return startedAt >= 0;
    }

    /** The room's noise, as learned so far. */
    public float noise() {
        return Math.max(0, noise);
    }

    /** How loud speech must be to start now. */
    public float startLevel() {
        return Math.max(MIN_START, noise() * START_OVER_NOISE);
    }

    /** Where the speech to send starts. */
    public long from() {
        return from;
    }

    /** Where it ends. */
    public long to() {
        return to;
    }

    /** How loud ({@code level}, RMS 0 to 1) it is at {@code at} ms. */
    public Event feed(float level, long at) {
        if (firstAt < 0) {
            firstAt = at;
        }
        if (at - firstAt < WARMUP_MS) {
            // Learning the room: an average of what it sounds like.
            noise = noise < 0 ? level : noise + (level - noise) * 0.2F;
            return Event.NONE;
        }
        if (startedAt < 0) {
            float start = startLevel();
            if (level >= start) {
                if (loudSince < 0 || at - lastLoudBefore > GAP_MS) {
                    loudSince = at;
                }
                lastLoudBefore = at;
                if (at - loudSince >= START_MS) {
                    startedAt = loudSince;
                    lastLoud = at;
                    return Event.STARTED;
                }
            } else {
                if (loudSince >= 0 && at - lastLoudBefore > GAP_MS) {
                    loudSince = -1;
                }
                // Learn the room: quickly at first, then slowly; never from speech.
                noise = noise < 0 ? level : noise + (level - noise) * (level < noise ? 0.05F : 0.01F);
            }
            return Event.NONE;
        }
        float keep = Math.max(MIN_KEEP, noise() * KEEP_OVER_NOISE);
        if (level >= keep) {
            lastLoud = at;
        }
        talkLevels += level;
        talkPieces++;
        boolean paused = at - lastLoud >= PAUSE_MS;
        if (paused || at - startedAt >= LONGEST_MS) {
            from = Math.max(0, startedAt - LEAD_MS);
            to = paused ? lastLoud + 200 : at;
            long length = lastLoud - startedAt;
            if (!paused) {
                // Twenty seconds without a pause is more likely a noisy room than a speech: learn it.
                noise = Math.max(noise(), (float) (talkLevels / Math.max(1, talkPieces)) * 0.9F);
            }
            reset();
            return length < SHORTEST_MS && paused ? Event.DROPPED : Event.ENDED;
        }
        return Event.NONE;
    }

    /** Forgets any speech under way (but not the room's noise). */
    public void reset() {
        loudSince = -1;
        lastLoudBefore = -1;
        startedAt = -1;
        lastLoud = -1;
        talkLevels = 0;
        talkPieces = 0;
    }
}
