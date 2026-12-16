package io.github.efkrdnz.blockphone.client.api;

import io.github.efkrdnz.blockphone.BlockPhone;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/**
 * A hand view redrawn every frame at three times the phone's pixels, for moving pictures
 * such as a camera's viewfinder ({@link PhoneLens#draw}) or a video call. Draw in
 * {@link #paint} in the phone's own pixels (90 by 150, or 150 by 90 sideways); pictures
 * drawn there keep their full detail. The status bar is hidden.
 */
public abstract class LiveHandheldView implements HandheldView {
    /** How many texture pixels each phone pixel has. */
    public static final int SCALE = 3;
    public static final Identifier TEXTURE = BlockPhone.id("live_screen");

    /**
     * Draws the whole screen, in phone pixels.
     *
     * @param width  90 upright, 150 sideways
     * @param height 150 upright, 90 sideways
     */
    public abstract void paint(DrawContext ctx, int width, int height);

    @Override
    public final void render(DrawContext ctx, int width, int height) {
        // Drawn by paint, every frame, onto the live texture instead.
    }

    @Override
    public ScreenImage screenImage() {
        boolean side = landscape();
        int w = side ? 150 : 90;
        int h = side ? 90 : 150;
        return new ScreenImage(TEXTURE, w * SCALE, h * SCALE, true);
    }
}
