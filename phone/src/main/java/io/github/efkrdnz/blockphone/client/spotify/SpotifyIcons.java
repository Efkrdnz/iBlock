package io.github.efkrdnz.blockphone.client.spotify;

import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import net.minecraft.client.gui.DrawContext;

/** Pixel icons for the Spotify app; 'o' is a lit pixel. */
public final class SpotifyIcons {
    public static final int GREEN = 0xFF1DB954;

    public static final String[] PLAY = {
            "o......",
            "ooo....",
            "ooooo..",
            "ooooooo",
            "ooooo..",
            "ooo....",
            "o......",
    };
    public static final String[] PAUSE = {
            "oo...oo",
            "oo...oo",
            "oo...oo",
            "oo...oo",
            "oo...oo",
            "oo...oo",
            "oo...oo",
    };
    public static final String[] NEXT = {
            "o....o.",
            "oo...o.",
            "ooo..o.",
            "oooo.o.",
            "ooo..o.",
            "oo...o.",
            "o....o.",
    };
    public static final String[] PREVIOUS = {
            ".o....o",
            ".o...oo",
            ".o..ooo",
            ".o.oooo",
            ".o..ooo",
            ".o...oo",
            ".o....o",
    };
    public static final String[] SHUFFLE = {
            ".....o.",
            "oo..ooo",
            "..oo.o.",
            "...o...",
            "..oo.o.",
            "oo..ooo",
            ".....o.",
    };
    public static final String[] REPEAT = {
            "....o..",
            "oooooo.",
            "o...o..",
            "o.....o",
            "..o...o",
            ".oooooo",
            "..o....",
    };
    public static final String[] REPEAT_ONE = {
            "....o..",
            "oooooo.",
            "o..oo..",
            "o...o.o",
            "..o.o.o",
            ".oooooo",
            "..o....",
    };
    public static final String[] HEART = {
            ".oo.oo.",
            "ooooooo",
            "ooooooo",
            "ooooooo",
            ".ooooo.",
            "..ooo..",
            "...o...",
    };
    public static final String[] HEART_EMPTY = {
            ".oo.oo.",
            "o..o..o",
            "o.....o",
            "o.....o",
            ".o...o.",
            "..o.o..",
            "...o...",
    };
    public static final String[] SEARCH = {
            ".ooo...",
            "o...o..",
            "o...o..",
            "o...o..",
            ".oooo..",
            ".....o.",
            "......o",
    };
    public static final String[] LIBRARY = {
            "o.o.o..",
            "o.o.o..",
            "o.o..o.",
            "o.o..o.",
            "o.o...o",
            "o.o...o",
            "o.o...o",
    };
    public static final String[] DEVICE = {
            "ooooooo",
            "o.....o",
            "o.....o",
            "o.....o",
            "ooooooo",
            "...o...",
            ".ooooo.",
    };
    public static final String[] SPEAKER = {
            "...o...",
            "..oo..o",
            "oooo.o.",
            "oooo.o.",
            "oooo.o.",
            "..oo..o",
            "...o...",
    };
    public static final String[] PHONE = {
            ".ooooo.",
            ".o...o.",
            ".o...o.",
            ".o...o.",
            ".o...o.",
            ".ooooo.",
            ".oo.oo.",
    };
    public static final String[] NOTE = {
            ".oooooo",
            ".o....o",
            ".o....o",
            ".o....o",
            "oo...oo",
            "oo...oo",
            ".......",
    };
    public static final String[] GEAR = {
            "...o...",
            ".ooooo.",
            ".o...o.",
            "oo.o.oo",
            ".o...o.",
            ".ooooo.",
            "...o...",
    };

    private SpotifyIcons() {
    }

    public static void draw(DrawContext ctx, String[] icon, int x, int y, int color) {
        ScrollingAppScreen.drawPattern(ctx, icon, x, y, color);
    }

    /** The icon for a device type from Spotify ("Computer", "Smartphone", "Speaker"...). */
    public static String[] device(String type) {
        return switch (type.toLowerCase()) {
            case "smartphone", "tablet" -> PHONE;
            case "computer" -> DEVICE;
            default -> SPEAKER;
        };
    }
}
