package io.github.efkrdnz.blocksocial.voice;

/** Shared limits and stereo placement of one phone relative to a listener. */
public final class SpeakerSound {
    public static final int RANGE = 10;
    public static final int MAX_LISTENERS = 8;
    public static final int FRAME_BYTES = 4 + VoiceFormat.FRAME / 2;

    private SpeakerSound() {}

    public static boolean inRange(double squaredDistance) {
        return squaredDistance >= 0 && squaredDistance < RANGE * RANGE;
    }

    public static boolean valid(byte[] data) {
        return data != null && data.length == FRAME_BYTES && (data[2] & 255) <= 88 && data[3] == 0;
    }

    public record Stereo(float left, float right) {}

    public static Stereo gains(double x, double y, double z, float yaw, float volume) {
        double distance = Math.sqrt(x * x + y * y + z * z);
        double angle = Math.toRadians(yaw);
        // At yaw 0 the listener faces south, with west to their right.
        double pan = -(x * Math.cos(angle) + z * Math.sin(angle)) / Math.max(1, Math.hypot(x, z));
        double gain = Math.clamp(volume, 0F, 1F) * Math.max(0, 1 - distance / RANGE);
        return new Stereo((float) (gain * (1 - 0.8 * Math.max(0, pan))),
                (float) (gain * (1 + 0.8 * Math.min(0, pan))));
    }
}
