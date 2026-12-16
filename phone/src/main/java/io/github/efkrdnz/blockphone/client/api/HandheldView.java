package io.github.efkrdnz.blockphone.client.api;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * An app as shown on the phone in the player's hand, driven by arrow keys instead of
 * the mouse. Apps without one show their big-phone screen, small and live, on the phone in
 * hand; right-click (or Enter) opens it on the big phone to use it.
 *
 * <p>Views are drawn into a small pixel-sized texture 20 times a second, so draw at
 * 1:1 pixels and keep it simple. Scissor (clipping) does not work here.
 */
public interface HandheldView {
    /**
     * Draws the view below the status bar.
     *
     * @param width  width in pixels
     * @param height height in pixels
     */
    void render(DrawContext ctx, int width, int height);

    /**
     * Handles a button. Return false to let the phone handle it: {@link PhoneNav#BACK}
     * then closes the app.
     */
    default boolean onNavigate(PhoneNav nav) {
        return false;
    }

    /**
     * A tap while the hand pointer modifier is held. Coordinates match render(), or paint()
     * for live views. Older views retain Enter semantics. Return true for a handled tap.
     */
    default boolean onPointerClick(double x, double y, int width, int height) {
        return onNavigate(PhoneNav.SELECT);
    }

    /**
     * Mouse-wheel input in the same coordinate space. Return false for the Up/Down fallback.
     * The phone consumes the wheel even when the view cannot scroll.
     */
    default boolean onPointerScroll(double x, double y, int width, int height, double horizontal, double vertical) {
        return false;
    }

    /** Called every client tick while the view is open. */
    default void tick() {
    }

    /** Called when the view is closed, to free textures and the like. */
    default void onClose() {
    }

    /**
     * Whether the phone is held sideways for this view. {@link #render} then gets a wide area
     * (the screen's height by its width) and the status bar is hidden.
     */
    default boolean landscape() {
        return false;
    }

    /**
     * A picture shown over the whole screen at its own resolution instead of {@link #render},
     * such as a video; null to draw with {@link #render}. It is fitted inside the screen, upright
     * or sideways as {@link #landscape} says, and the status bar is hidden.
     */
    default @Nullable ScreenImage screenImage() {
        return null;
    }

    /**
     * The screen to open when the phone is opened (right-click) while this view shows, so you
     * carry on in the full app; null opens the home screen as usual.
     */
    default @Nullable Screen openFullScreen(Screen home) {
        return null;
    }
}
