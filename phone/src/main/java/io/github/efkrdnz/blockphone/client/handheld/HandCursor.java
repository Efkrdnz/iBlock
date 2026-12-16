package io.github.efkrdnz.blockphone.client.handheld;

import io.github.efkrdnz.blockphone.client.screen.LandscapeGameScreen;
import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.LiveHandheldView;
import io.github.efkrdnz.blockphone.client.camera.CameraMode;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Hand;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** Routes a held modifier to the local phone only. Never unlocks or warps the system cursor. */
public final class HandCursor {
    static final HandPointer POSITION = new HandPointer();
    private static KeyBinding key;
    private static Hand hand;
    private static int slot;
    private static boolean dispatching;
    @Nullable
    private static Screen requestedViewer;
    @Nullable
    private static Screen handViewer;

    private HandCursor() {
    }

    static void init() {
        key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.blockphone.hand.pointer",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CameraMode.KEY_CATEGORY));
    }

    public static boolean active() {
        if (key == null || !key.isPressed()) {
            stop();
            return false;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (!client.isWindowFocused() || client.currentScreen != null || client.getOverlay() != null
                || !client.mouse.isCursorLocked() || !HandheldPhone.canLift() || HandheldPhone.isLifting()) {
            if (hand != null) cancel();
            return false;
        }
        Hand current = HandheldPhone.activeHand(client.player);
        int selected = current == Hand.MAIN_HAND ? client.player.getInventory().selectedSlot : -1;
        if (hand != null && (current != hand || slot != selected)) {
            cancel();
            return false;
        }
        if (hand == null) {
            hand = current;
            slot = selected;
            HandheldPhone.cancelSelection();
            if (PhoneAppearance.modern()) POSITION.constrainToGlass();
        }
        POSITION.orient(!HandheldPhone.aimPainted() && HandheldPhone.isLandscape());
        return true;
    }

    private static void stop() {
        if (hand != null) {
            hand = null;
            POSITION.clearWheel();
        }
    }

    public static void cancel() {
        stop();
        if (key != null) key.setPressed(false);
        POSITION.cancel();
    }

    static void tick() {
        while (key.wasPressed()) {
            // A hold, never a toggle. Do not queue key presses across menus.
        }
        POSITION.tick(active());
    }

    public static void move(double dx, double dy) {
        POSITION.move(dx * 0.25, dy * 0.25);
        if (PhoneAppearance.modern()) POSITION.constrainToGlass();
    }

    private static int inset(@Nullable HandheldView view) {
        return view != null && (view instanceof LiveHandheldView || view.landscape() || view.screenImage() != null) ? 0 : HandheldStatusBar.HEIGHT;
    }

    /** For the hover feedback of native hand views, in their render coordinates. */
    public static boolean over(double x, double y, double width, double height) {
        if (!active()) return false;
        double px = POSITION.x(), py = POSITION.y() - inset(HandheldPhone.view());
        return px >= x && py >= y && px < x + width && py < y + height;
    }

    /** Swallow the matching release even if Alt was released before the mouse. */
    public static boolean button(int button, int action) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT && button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return false;
        if (action == GLFW.GLFW_RELEASE) return POSITION.release(button);
        if (action != GLFW.GLFW_PRESS || !active()) return false;
        POSITION.take(button);
        // An add-on can temporarily replace the screen with a read-only aiming overlay.
        if (HandheldPhone.aimPainted()) return true;
        dispatching = true;
        try {
            HandheldView view = HandheldPhone.view();
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                if (view instanceof ScreenMirrorView mirror && mirror.screen().frame() != null) {
                    mirror.screen().close();
                } else {
                    HandheldPhone.navigate(MinecraftClient.getInstance(), PhoneNav.BACK);
                }
            } else {
                int inset = inset(view);
                double x = POSITION.x(), y = POSITION.y() - inset;
                int w = POSITION.width(), h = POSITION.height() - inset;
                if (y < 0) return true;
                if (view == null) {
                    HandheldPhone.HOME.click(x, y, w, h);
                } else if (view.onPointerClick(x, y, w, h)) {
                    if (!(view instanceof ScreenMirrorView)) HandheldPhone.click(MinecraftClient.getInstance(), 1.6F);
                }
            }
        } finally {
            dispatching = false;
        }
        return true;
    }

    /** Consume every wheel event during capture, including at boundaries and over empty areas. */
    public static void scroll(double horizontal, double vertical) {
        if (HandheldPhone.aimPainted()) return;
        HandheldView view = HandheldPhone.view();
        int inset = inset(view);
        double x = POSITION.x(), y = POSITION.y() - inset;
        int w = POSITION.width(), h = POSITION.height() - inset;
        if (y < 0) return;
        dispatching = true;
        try {
            if (view != null && view.onPointerScroll(x, y, w, h, horizontal, vertical)) return;
            int steps = POSITION.steps(vertical);
            if (view == null) {
                HandheldPhone.HOME.scroll(steps, w, h);
            } else {
                for (int i = 0; i < Math.abs(steps) && view == HandheldPhone.view(); i++) {
                    if (!view.onNavigate(steps > 0 ? PhoneNav.UP : PhoneNav.DOWN)) break;
                }
            }
        } finally {
            dispatching = false;
        }
    }

    public static boolean dispatching() {
        return dispatching;
    }

    static void openViewer(Screen next) {
        if (dispatching && !(next instanceof PhoneScreen)) requestedViewer = next;
        try {
            MinecraftClient client = MinecraftClient.getInstance();
            client.setScreen(next);
            if (next == requestedViewer && client.currentScreen == next) handViewer = next;
        } finally {
            requestedViewer = null;
        }
    }

    /** Screen navigation caused synchronously by a tap stays in the hand. */
    static boolean redirect(@Nullable Screen next) {
        // Lift games even on an Alt tap. Keep the app's existing mirror alive underneath.
        if (next instanceof LandscapeGameScreen) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.currentScreen instanceof LandscapeGameScreen game && game.returnsToHand(next)) {
            mc.setScreen(null);
            return true;
        }
        if (handViewer != null) {
            MinecraftClient client = MinecraftClient.getInstance();
            boolean returning = client.currentScreen == handViewer && next instanceof PhoneScreen
                    && HandheldPhone.isMirroring(next) && HandheldPhone.isHolding(client.player);
            handViewer = null;
            if (returning) {
                // Let vanilla close the full-window feed. Its parent is still live in the hand.
                client.setScreen(null);
                return true;
            }
        }
        if (!dispatching || (next != null && next == requestedViewer)) return false;
        if (next == null || next instanceof PhoneHomeScreen) {
            HandheldPhone.leaveApp();
        } else if (next instanceof PhoneScreen phone) {
            HandheldPhone.showScreen(phone);
        } else {
            // A non-phone screen cannot be mirrored. Leave it to the normal full-size controls.
            return true;
        }
        POSITION.clearWheel();
        return true;
    }
}
