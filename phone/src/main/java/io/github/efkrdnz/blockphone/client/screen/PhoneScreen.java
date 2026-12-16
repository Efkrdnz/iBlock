package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.handheld.HandCursor;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/**
 * Base class for every screen shown on the phone: draws the body, the screen and
 * the status bar, and handles the home button. Subclasses draw in
 * {@link #renderContent}; widgets they add are drawn on top of it.
 */
public abstract class PhoneScreen extends Screen {
    @Nullable
    protected final Screen parent;
    protected PhoneFrame frame;
    /** Being drawn small onto the phone in hand, not on the big phone. */
    private boolean mirroring;
    /** The home button was pressed: closing goes to the home screen. */
    private boolean goingHome;
    private long appearedAt;

    protected PhoneScreen(Text title, @Nullable Screen parent) {
        super(title);
        this.parent = parent;
    }

    @Override
    protected void init() {
        textRenderer = PhoneFonts.ui(client.textRenderer);
        frame = PhoneFrame.centered(width, height);
        appearedAt = Util.getMeasuringTimeMs();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        try (var ignored = PhoneFonts.scope()) {
            super.render(ctx, mouseX, mouseY, delta);
        }
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (!isLifted() && !mirroring) {
            super.renderBackground(ctx, mouseX, mouseY, delta);
            frame.drawBody(ctx, frame.isOverHomeButton(mouseX, mouseY));
        } else {
            frame.drawHomeButton(ctx, frame.isOverHomeButton(mouseX, mouseY));
        }
        // Lifted, the phone in hand is the body, with the world clear behind it.
        ctx.enableScissor(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom());
        renderScreenBackground(ctx);
        renderContent(ctx, mouseX, mouseY, delta);
        if (frame.modern() && !mirroring) {
            long elapsed = Util.getMeasuringTimeMs() - appearedAt;
            if (elapsed < 130) {
                int alpha = (int) (60 * (130 - elapsed) / 130);
                ctx.fill(frame.screenLeft(), frame.contentTop(), frame.screenRight(), frame.screenBottom(),
                        alpha << 24 | 0x00DFEEFF);
            }
        }
        if (frame.modern() && this instanceof PhoneHomeScreen) {
            StatusBar.drawHome(ctx, textRenderer, frame.screenLeft(), frame.screenTop(), frame.screenWidth(),
                    frame.contentTop() - frame.screenTop());
        } else {
            StatusBar.draw(ctx, textRenderer, frame, darkStatusBar());
        }
        frame.drawCorners(ctx);
        ctx.disableScissor();
    }

    /** Where the phone is on screen; null before the screen is first shown. */
    public @Nullable PhoneFrame frame() {
        return frame;
    }

    /**
     * Draws this screen for the phone in hand (see {@code ScreenMirrorView}): as on the big phone,
     * without the world's blur or the phone's body, and with the mouse far away.
     */
    public void renderMirror(DrawContext ctx, float delta) {
        renderMirror(ctx, -10000, -10000, delta);
    }

    /** Mirror hover uses the exact same window coordinates as clicks and wheel input. */
    public void renderMirror(DrawContext ctx, int x, int y, float delta) {
        mirroring = true;
        try {
            render(ctx, x, y, delta);
        } finally {
            mirroring = false;
        }
    }

    /** Whether the phone in hand is up at the face, around this screen. */
    protected boolean isLifted() {
        return frame.lifted() && HandheldPhone.canLift();
    }

    /** Immersive apps may request a dark Sky status strip independently of the system setting. */
    protected boolean darkStatusBar() {
        return false;
    }

    /** Background of the phone screen; the wallpaper unless an app overrides it. */
    protected void renderScreenBackground(DrawContext ctx) {
        frame.drawWallpaper(ctx);
    }

    /** Draws the app, clipped to the phone screen, below the status bar. */
    protected abstract void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta);

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && frame.isOverHomeButton(mouseX, mouseY)) {
            PhoneSounds.click();
            onHomeButton();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /**
     * The home button leaves the app for the home screen, on the big phone and the phone in hand
     * alike; on the home screen it puts the phone away.
     */
    protected void onHomeButton() {
        if (this instanceof PhoneHomeScreen) {
            close();
            return;
        }
        goingHome = true;
        close();
        if (client != null && client.currentScreen == this) {
            goingHome = false; // The app asked to stay (unsaved work, say).
        }
    }

    /**
     * Escape: back a page within the app; from the app's first page, the phone goes down with the
     * app still open in hand (when the phone is held). Apps that override this and stay open on
     * their first press (to ask about unsaved work) call it to really close.
     */
    @Override
    public void close() {
        if (client == null) {
            return;
        }
        boolean holding = HandheldPhone.isHolding(client.player);
        if (goingHome) {
            HandheldPhone.leaveApp();
            client.setScreen(home());
        } else if (holding && (parent == null || parent instanceof PhoneHomeScreen || (HandheldPhone.isMirroring(this) && !HandCursor.dispatching()))) {
            client.setScreen(null);
        } else {
            client.setScreen(parent);
        }
    }

    /** The screen this one came from; null for the first screen. */
    public @Nullable Screen parent() {
        return parent;
    }

    /** Transient prompts may opt out of being reopened on the hand display after dismissal. */
    public boolean canMirrorOnClose() {
        return true;
    }

    /** The home screen this screen came from, or a new one. */
    private Screen home() {
        Screen screen = this;
        for (int i = 0; screen != null && i < 32; i++) {
            if (screen instanceof PhoneHomeScreen) {
                return screen;
            }
            screen = screen instanceof PhoneScreen phoneScreen ? phoneScreen.parent : null;
        }
        return new PhoneHomeScreen();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
