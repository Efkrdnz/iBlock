package io.github.efkrdnz.blockphone.client.api;

import net.minecraft.util.Identifier;

/**
 * A texture for the whole screen of the phone in hand (see {@link HandheldView#screenImage}),
 * with its size in pixels. Its rows run from the top down, as in an ordinary texture, unless
 * {@code bottomUp} says they run from the bottom up, as in a frame buffer's texture.
 */
public record ScreenImage(Identifier texture, int width, int height, boolean bottomUp) {
    public ScreenImage(Identifier texture, int width, int height) {
        this(texture, width, height, false);
    }
}
