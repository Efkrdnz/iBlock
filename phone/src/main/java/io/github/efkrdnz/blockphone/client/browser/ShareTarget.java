package io.github.efkrdnz.blockphone.client.browser;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Sites a photo or video from the gallery can be posted to through the Browser. Each opens
 * on the computer version of the site, as only that takes video uploads, at the page to
 * post from.
 */
public enum ShareTarget {
    INSTAGRAM("Instagram", "Insta", "https://www.instagram.com/", 0xFFC0407A, true),
    TIKTOK("TikTok", "TikTok", "https://www.tiktok.com/tiktokstudio/upload", 0xFF202028, false);

    private final String label;
    private final String shortLabel;
    private final String url;
    private final int color;
    /** Whether it is offered for photos; every site takes videos. */
    private final boolean photos;

    ShareTarget(String label, String shortLabel, String url, int color, boolean photos) {
        this.photos = photos;
        this.label = label;
        this.shortLabel = shortLabel;
        this.url = url;
        this.color = color;
    }

    public String label() {
        return label;
    }

    /** For buttons on the phone's small screen. */
    public String shortLabel() {
        return shortLabel;
    }

    public String url() {
        return url;
    }

    public int color() {
        return color;
    }

    /** The sites offered for a video, or for a photo. */
    public static List<ShareTarget> forKind(boolean video) {
        return Arrays.stream(values()).filter(t -> video || t.photos).toList();
    }

    /** The key of the hint shown over the page until the file is handed over; %s is "video" or "photo". */
    public String hintKey() {
        return "browser.blockphone.share_hint." + name().toLowerCase(Locale.ROOT);
    }
}
