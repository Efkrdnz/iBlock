package io.github.efkrdnz.blockphone.client.photo;

import net.minecraft.text.Text;

/**
 * Colour filters for the camera. {@link #apply} is the exact filter baked into the
 * saved photo; {@link #previewTint} is a cheap overlay that approximates it in the
 * viewfinder.
 */
public enum PhotoFilter {
    NONE("none", 0),
    VIVID("vivid", 0),
    MONO("mono", 0x50808080),
    SEPIA("sepia", 0x40704214),
    WARM("warm", 0x30FF8800),
    COOL("cool", 0x300066FF);

    private final String key;
    private final int previewTint;

    PhotoFilter(String key, int previewTint) {
        this.key = key;
        this.previewTint = previewTint;
    }

    public String key() {
        return key;
    }

    public Text displayName() {
        return Text.translatable("filter.blockphone." + key);
    }

    /** ARGB colour drawn over the viewfinder, or 0 for none. */
    public int previewTint() {
        return previewTint;
    }

    public PhotoFilter next() {
        PhotoFilter[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static PhotoFilter byKey(String key) {
        for (PhotoFilter filter : values()) {
            if (filter.key.equals(key)) {
                return filter;
            }
        }
        return NONE;
    }

    /**
     * Filters one pixel in NativeImage's format (red in the lowest byte, alpha in the
     * highest). The result is always fully opaque.
     */
    public int apply(int abgr) {
        int r = abgr & 0xFF;
        int g = (abgr >> 8) & 0xFF;
        int b = (abgr >> 16) & 0xFF;
        float luma = 0.299F * r + 0.587F * g + 0.114F * b;
        float nr = r;
        float ng = g;
        float nb = b;
        switch (this) {
            case NONE -> {
            }
            case VIVID -> {
                nr = luma + (r - luma) * 1.45F;
                ng = luma + (g - luma) * 1.45F;
                nb = luma + (b - luma) * 1.45F;
            }
            case MONO -> {
                nr = luma;
                ng = luma;
                nb = luma;
            }
            case SEPIA -> {
                nr = 0.393F * r + 0.769F * g + 0.189F * b;
                ng = 0.349F * r + 0.686F * g + 0.168F * b;
                nb = 0.272F * r + 0.534F * g + 0.131F * b;
            }
            case WARM -> {
                nr = r * 1.10F + 12;
                ng = g * 1.02F + 4;
                nb = b * 0.85F;
            }
            case COOL -> {
                nr = r * 0.88F;
                ng = g * 1.00F + 4;
                nb = b * 1.10F + 14;
            }
        }
        return 0xFF000000 | (clamp(nb) << 16) | (clamp(ng) << 8) | clamp(nr);
    }

    private static int clamp(float value) {
        return Math.max(0, Math.min(255, Math.round(value)));
    }
}
