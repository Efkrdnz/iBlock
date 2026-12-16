package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.wallpaper.Wallpapers;
import net.minecraft.client.gui.DrawContext;

/**
 * Size and position of the phone on screen, plus drawing of its case.
 *
 * <p>When the player holds the phone in first person, the phone in their hand is lifted up to
 * the face instead ({@code lifted}): its screen lands exactly on this frame's screen, so only the
 * screen is drawn here and the 3D phone and the arm holding it are the body.
 */
public record PhoneFrame(int x, int y, int width, int height, boolean lifted, boolean modern, boolean landscape) {
    public PhoneFrame(int x, int y, int width, int height, boolean lifted, boolean modern) {
        this(x, y, width, height, lifted, modern, false);
    }

    /** Rotate the complete case around its centre. App coordinates remain upright. */
    public PhoneFrame sideways(int guiWidth, int guiHeight) {
        return new PhoneFrame((guiWidth - height) / 2, (guiHeight - width) / 2,
                height, width, lifted, modern, true);
    }

    private PhoneFrame upright() {
        return new PhoneFrame(0, 0, height, width, lifted, modern);
    }

    private void drawSideways(DrawContext ctx, boolean hovered, boolean homeOnly) {
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x, y + height, 0);
        ctx.getMatrices().multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(-90));
        if (homeOnly) upright().drawHomeButton(ctx, hovered);
        else upright().drawBody(ctx, hovered);
        ctx.getMatrices().pop();
    }

    public static final int BEZEL = 7;
    public static final int TOP_BEZEL = 16;
    public static final int BOTTOM_BEZEL = 20;
    public static final int STATUS_BAR = 11;
    private static final int SKY_SIDE = 5;
    private static final int SKY_TOP = 5;
    private static final int SKY_BOTTOM = 9;
    private static final int SKY_BODY = 0xFF101827;

    private static final int OUTLINE = 0xFF0B0B10;
    private static final int BODY = 0xFF34343F;
    private static final int BODY_LIGHT = 0xFF4C4C5A;
    private static final int BODY_DARK = 0xFF22222A;
    private static final int SCREEN_EDGE = 0xFF050508;

    /** Model of the phone in hand, in its screen pixels: the screen and the bezels around it. */
    public static final int MODEL_SCREEN_WIDTH = 90;
    public static final int MODEL_SCREEN_HEIGHT = 150;
    public static final int MODEL_TOP = 12;
    public static final int MODEL_BOTTOM = 14;

    public PhoneFrame(int x, int y, int width, int height) {
        this(x, y, width, height, false);
    }

    public PhoneFrame(int x, int y, int width, int height, boolean lifted) {
        this(x, y, width, height, lifted, PhoneAppearance.modern());
    }

    /** Keep the classic apps' working width, using the extra height for Sky. */
    private static PhoneFrame sky(int guiWidth, int guiHeight, boolean lifted) {
        int displayH = Math.max(100, Math.min(304, guiHeight - 26));
        int classicWidth = Math.max(120, Math.min(260, guiHeight - 12)) * 3 / 5 - 2 * BEZEL;
        int displayW = Math.max(classicWidth, Math.max(126, displayH * 8 / 15));
        int w = Math.min(displayW + SKY_SIDE * 2, guiWidth - 4);
        int h = displayH + SKY_TOP + SKY_BOTTOM;
        return new PhoneFrame((guiWidth - w) / 2, (guiHeight - h) / 2, w, h, lifted, true);
    }

    /**
     * The phone, as large as fits the window: the phone in hand lifted to the face when it can
     * be, else a flat phone keeping a 3:5 shape.
     */
    public static PhoneFrame centered(int screenWidth, int screenHeight) {
        if (HandheldPhone.canLift()) {
            return lifted(screenWidth, screenHeight);
        }
        if (PhoneAppearance.modern()) {
            return sky(screenWidth, screenHeight, false);
        }
        int height = Math.max(120, Math.min(260, screenHeight - 12));
        int width = height * 3 / 5;
        return new PhoneFrame((screenWidth - width) / 2, (screenHeight - height) / 2, width, height);
    }

    /**
     * Where the phone in hand ends up when lifted: its screen exactly the model's 3:5, as large
     * as lets the whole phone fit the window, with the phone (not the screen) in the middle.
     */
    public static PhoneFrame lifted(int screenWidth, int screenHeight) {
        if (PhoneAppearance.modern()) {
            return sky(screenWidth, screenHeight, true);
        }
        float bodyPerScreen = (MODEL_SCREEN_HEIGHT + MODEL_TOP + MODEL_BOTTOM) / (float) MODEL_SCREEN_HEIGHT;
        int screenH = (int) Math.min(224, (screenHeight - 8) / bodyPerScreen);
        screenH = Math.max(100, screenH - screenH % 5);
        int screenW = screenH * MODEL_SCREEN_WIDTH / MODEL_SCREEN_HEIGHT;
        float pixel = screenH / (float) MODEL_SCREEN_HEIGHT;
        // The bezel is deeper below the screen than above it.
        int screenTop = Math.round(screenHeight / 2F - screenH / 2F - (MODEL_BOTTOM - MODEL_TOP) / 2F * pixel);
        int screenLeft = (screenWidth - screenW) / 2;
        return new PhoneFrame(screenLeft - BEZEL, screenTop - TOP_BEZEL, screenW + 2 * BEZEL,
                screenH + TOP_BEZEL + BOTTOM_BEZEL, true);
    }

    /** Keep the 5:3 practice display centred with room for the rotated case. */
    public static PhoneFrame landscape(int width, int height) {
        boolean sky = PhoneAppearance.modern();
        int w = Math.min(420, Math.min((width - 12) * 150 / (sky ? 164 : 178), (height - 12) * 150 / 102));
        w -= w % 5;
        int h = w * 3 / 5;
        int side = sky ? SKY_SIDE : BEZEL;
        int top = sky ? SKY_TOP : TOP_BEZEL;
        int bottom = sky ? SKY_BOTTOM : BOTTOM_BEZEL;
        return new PhoneFrame((width - w) / 2 - top, (height - h) / 2 - side,
                w + top + bottom, h + 2 * side, HandheldPhone.canLift(), sky, true);
    }

    public int screenLeft() {
        if (landscape) return x + (modern ? SKY_TOP : TOP_BEZEL);
        return x + (modern ? SKY_SIDE : BEZEL);
    }

    public int screenRight() {
        if (landscape) return x + width - (modern ? SKY_BOTTOM : BOTTOM_BEZEL);
        return x + width - (modern ? SKY_SIDE : BEZEL);
    }

    public int screenTop() {
        if (landscape) return y + (modern ? SKY_SIDE : BEZEL);
        return y + (modern ? SKY_TOP : TOP_BEZEL);
    }

    public int screenBottom() {
        if (landscape) return y + height - (modern ? SKY_SIDE : BEZEL);
        return y + height - (modern ? SKY_BOTTOM : BOTTOM_BEZEL);
    }

    public int screenWidth() {
        return screenRight() - screenLeft();
    }

    /** Top of the area below the status bar, where apps draw. */
    public int contentTop() {
        return screenTop() + (modern ? 16 : STATUS_BAR);
    }

    public int homeButtonX() {
        return x + width / 2 - 5;
    }

    public int homeButtonY() {
        return screenBottom() + 5;
    }

    public boolean isOverHomeButton(double mouseX, double mouseY) {
        if (landscape) return upright().isOverHomeButton(y + height - mouseY, mouseX - x);
        if (modern) {
            int center = x + width / 2;
            return mouseX >= center - 26 && mouseX < center + 26
                    && mouseY >= screenBottom() && mouseY < screenBottom() + SKY_BOTTOM;
        }
        return mouseX >= homeButtonX() - 2 && mouseX < homeButtonX() + 12
                && mouseY >= homeButtonY() - 2 && mouseY < homeButtonY() + 12;
    }

    public void drawBody(DrawContext ctx, boolean homeHovered) {
        if (landscape) {
            drawSideways(ctx, homeHovered, false);
            return;
        }
        if (modern) {
            ModernUi.round(ctx, x, y, width, height, 11, 0xFF5D7392);
            ModernUi.round(ctx, x + 1, y + 1, width - 2, height - 2, 10, SKY_BODY);
            ModernUi.round(ctx, x - 1, y + height / 4, 2, 20, 1, 0xFF7D94AE);
            ModernUi.round(ctx, x + width - 1, y + height / 3, 2, 27, 1, 0xFF7D94AE);
            drawHomeButton(ctx, homeHovered);
            return;
        }
        int x2 = x + width;
        int y2 = y + height;

        // Outline with cut corners for a rounded pixel look.
        ctx.fill(x + 2, y, x2 - 2, y2, OUTLINE);
        ctx.fill(x + 1, y + 1, x2 - 1, y2 - 1, OUTLINE);
        ctx.fill(x, y + 2, x2, y2 - 2, OUTLINE);

        // Body with a light top-left edge and a dark bottom-right edge.
        ctx.fill(x + 2, y + 1, x2 - 2, y2 - 1, BODY);
        ctx.fill(x + 1, y + 2, x2 - 1, y2 - 2, BODY);
        ctx.fill(x + 2, y + 1, x2 - 2, y + 2, BODY_LIGHT);
        ctx.fill(x + 1, y + 2, x + 2, y2 - 2, BODY_LIGHT);
        ctx.fill(x + 2, y2 - 2, x2 - 2, y2 - 1, BODY_DARK);
        ctx.fill(x2 - 2, y + 2, x2 - 1, y2 - 2, BODY_DARK);

        // Speaker slot and front camera.
        int mid = x + width / 2;
        ctx.fill(mid - 10, y + 7, mid + 10, y + 9, OUTLINE);
        ctx.fill(mid + 14, y + 6, mid + 17, y + 9, OUTLINE);
        ctx.fill(mid + 15, y + 7, mid + 16, y + 8, 0xFF2A3A6A);

        // Screen.
        ctx.fill(screenLeft() - 1, screenTop() - 1, screenRight() + 1, screenBottom() + 1, SCREEN_EDGE);

        drawHomeButton(ctx, homeHovered);
    }

    /** The home button below the screen. */
    public void drawHomeButton(DrawContext ctx, boolean homeHovered) {
        if (landscape) {
            drawSideways(ctx, homeHovered, true);
            return;
        }
        if (modern) {
            int w = homeHovered && PixelButton.pointerDown() ? 34 : homeHovered ? 46 : 40;
            ModernUi.round(ctx, x + (width - w) / 2, screenBottom() + 2, w, 3, 1,
                    homeHovered ? 0xFF91CCFF : 0xFFEAF1FF);
            // Finish the case before the phone display's scissor is enabled.
            ModernUi.finishLayer(ctx);
            return;
        }
        int hx = homeButtonX();
        int hy = homeButtonY();
        boolean pressed = homeHovered && PixelButton.pointerDown();
        int face = homeHovered && !pressed ? BODY_LIGHT : BODY_DARK;
        ctx.fill(hx, hy, hx + 10, hy + 10, OUTLINE);
        ctx.fill(hx + 1, hy + 1, hx + 9, hy + 9, face);
        int markY = hy + (pressed ? 4 : 3);
        ctx.fill(hx + 3, markY, hx + 7, markY + 4, homeHovered ? 0xFFFFFFFF : 0xFF9A9AAD);
        ctx.fill(hx + 4, markY + 1, hx + 6, markY + 3, face);
    }

    /** Trim the rectangular GUI to the inside corners of the Sky case. */
    public void drawCorners(DrawContext ctx) {
        if (!modern) {
            return;
        }
        ModernUi.corners(ctx, screenLeft(), screenTop(), screenWidth(), screenBottom() - screenTop(), 6, SKY_BODY);
        ModernUi.finishLayer(ctx);
    }

    /** Fills the screen with the player's wallpaper. */
    public void drawWallpaper(DrawContext ctx) {
        Wallpapers.draw(ctx, screenLeft(), screenTop(), screenWidth(), screenBottom() - screenTop());
    }
}
