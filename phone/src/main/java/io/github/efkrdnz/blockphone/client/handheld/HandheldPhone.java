package io.github.efkrdnz.blockphone.client.handheld;

import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.LiveHandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import io.github.efkrdnz.blockphone.client.camera.CameraMode;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.net.PhoneUpPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.client.util.InputUtil;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import io.github.efkrdnz.blockphone.client.api.ScreenImage;
import net.minecraft.util.math.RotationAxis;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The phone in the player's hand, GTA style. While a phone is held it is up in front of
 * the player with a live screen (so the Maps app works as a minimap): the arrow keys move
 * around, Enter opens, and Backspace goes back. Holding Enter on an app picks it up to move
 * it with the arrows. The player keeps moving and looking around
 * the whole time. Right-click opens the big phone screen instead.
 */
public final class HandheldPhone {
    /** Ticks to bring the phone up after switching to it. */
    private static final float RAISE_TICKS = 4.0F;

    private static final Map<PhoneNav, KeyBinding> KEYS = new EnumMap<>(PhoneNav.class);
    /** Ticks Enter is held on an app to pick it up and move it. */
    private static final int HOLD_TO_MOVE_TICKS = 12;

    private static boolean raised;
    private static float raise;
    private static float lastRaise;
    /** How far the phone has turned sideways, 0 upright to 1 landscape. */
    private static float turn;
    private static float lastTurn;
    private static final int TURN_TICKS = 6;
    static final HandheldHome HOME = new HandheldHome();
    @Nullable
    private static HandheldView view;
    /** Ticks Enter has been held on the home screen; -1 when not waiting for a release. */
    private static int selectHeld = -1;

    /** The app whose view the phone in hand shows; null on the home screen or for a shown screen. */
    @Nullable
    private static PhoneApp viewApp;
    /** Which app each opened screen belongs to. */
    private static final Map<Screen, PhoneApp> LAUNCHED = new WeakHashMap<>();
    /** The screen open last tick, to see the big phone being put away. */
    @Nullable
    private static Screen lastScreen;

    /** Ticks to lift the phone to the face for the big phone screen. */
    private static final float LIFT_TICKS = 4.0F;
    private static float lift;
    private static float lastLift;
    /** A phone screen waiting for the phone to reach the face before it opens. */
    @Nullable
    private static Screen pendingScreen;
    private static boolean openingPending;
    /** What the server was last told: phone up or not. */
    private static boolean sentUp;

    private HandheldPhone() {
    }

    public static void init() {
        HandCursor.init();
        key(PhoneNav.UP, "up", GLFW.GLFW_KEY_UP);
        key(PhoneNav.DOWN, "down", GLFW.GLFW_KEY_DOWN);
        key(PhoneNav.LEFT, "left", GLFW.GLFW_KEY_LEFT);
        key(PhoneNav.RIGHT, "right", GLFW.GLFW_KEY_RIGHT);
        key(PhoneNav.SELECT, "select", GLFW.GLFW_KEY_ENTER);
        key(PhoneNav.BACK, "back", GLFW.GLFW_KEY_BACKSPACE);
        ClientTickEvents.END_CLIENT_TICK.register(HandheldPhone::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            HandCursor.cancel();
            closeView();
            HOME.stopMoving();
            HOME.folder.close();
            selectHeld = -1;
            lastScreen = null;
            LAUNCHED.clear();
            raised = false;
            raise = lastRaise = 0;
            lift = lastLift = 0;
            pendingScreen = null;
            sentUp = false;
            OtherPhones.clear();
        }));
    }

    private static void key(PhoneNav nav, String name, int defaultKey) {
        KEYS.put(nav, KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.blockphone.hand." + name, InputUtil.Type.KEYSYM, defaultKey, CameraMode.KEY_CATEGORY)));
    }

    public static KeyBinding key(PhoneNav nav) {
        return KEYS.get(nav);
    }

    /** Whether the player holds a phone in either hand. */
    public static boolean isHolding(@Nullable ClientPlayerEntity player) {
        return player != null && (player.getMainHandStack().isOf(PhoneItems.PHONE) || player.getOffHandStack().isOf(PhoneItems.PHONE));
    }

    /** The hand whose phone is raised: the main hand if it holds one. */
    public static Hand activeHand(PlayerEntity player) {
        return player.getMainHandStack().isOf(PhoneItems.PHONE) ? Hand.MAIN_HAND : Hand.OFF_HAND;
    }

    public static boolean isRaised() {
        return raised;
    }

    /** How far the phone is raised, 0 (at the side) to 1 (in front of the face), smoothed. */
    public static float raiseAmount(float tickDelta) {
        float t = MathHelper.lerp(tickDelta, lastRaise, raise);
        return t * t * (3 - 2 * t);
    }

    private static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        boolean holding = isHolding(player);
        boolean canUse = holding && client.currentScreen == null && pendingScreen == null;
        // Holding the phone means holding it up; it comes up as you switch to it.
        raised = holding;
        HandCursor.tick();
        for (PhoneNav nav : PhoneNav.values()) {
            KeyBinding key = KEYS.get(nav);
            while (key.wasPressed()) {
                if (!canUse || pendingScreen != null || client.currentScreen != null) {
                    continue;
                }
                if (nav == PhoneNav.SELECT && view == null && !HOME.isMoving()) {
                    // On the home screen Enter opens on release, or picks the app up if held.
                    if (selectHeld < 0) {
                        selectHeld = 0;
                    }
                } else {
                    navigate(client, nav);
                }
            }
        }
        if (selectHeld >= 0) {
            if (!canUse || view != null) {
                selectHeld = -1;
            } else if (KEYS.get(PhoneNav.SELECT).isPressed()) {
                if (!HOME.folder.active() && ++selectHeld >= HOLD_TO_MOVE_TICKS) {
                    selectHeld = -1;
                    if (HOME.startMoving()) {
                        click(client, 0.8F);
                    }
                }
            } else {
                selectHeld = -1;
                click(client, 1.6F);
                openApp(client, HOME.folder.active() ? HOME.folder.take() : HOME.selectedApp());
            }
        }
        if (!canUse) {
            HOME.folder.close();
            HOME.stopMoving();
        }

        lastRaise = raise;
        float step = 1.0F / RAISE_TICKS;
        raise = MathHelper.clamp(raise + (raised ? step : -step), 0.0F, 1.0F);
        lastTurn = turn;
        float turnStep = 1.0F / TURN_TICKS;
        turn = MathHelper.clamp(turn + (isLandscape() ? turnStep : -turnStep), 0.0F, 1.0F);

        tickLift(client);
        if (lastScreen instanceof PhoneScreen && client.currentScreen == null && holding) {
            phoneClosed(lastScreen);
        }
        lastScreen = client.currentScreen;

        if (holding) {
            if (view != null) {
                view.tick();
            }
            HandheldScreenTexture.draw(client, HandheldPhone::paint);
        }
    }

    /**
     * Whether the phone in hand can be lifted to the face for the big phone: it is held, and the
     * player sees their hands (first person, HUD on, awake, not a spectator).
     */
    public static boolean canLift() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        return isHolding(player) && client.options.getPerspective().isFirstPerson() && !client.options.hudHidden
                && !player.isSleeping() && !player.isSpectator();
    }

    /** How far the phone is lifted to the face, 0 to 1, eased. */
    public static float liftAmount(float tickDelta) {
        float t = MathHelper.lerp(tickDelta, lastLift, lift);
        return t * t * (3 - 2 * t);
    }

    /** Whether the phone is (or is going) up at the face: the HUD hides meanwhile. */
    public static boolean isLifting() {
        return lift > 0 || lastLift > 0 || pendingScreen != null;
    }

    /**
     * Called as a screen is about to open. A phone screen opened from the game waits while the
     * phone comes up to the face, then opens on it; returns true when it waits.
     */
    public static boolean holdBackScreen(@Nullable Screen screen) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (HandCursor.redirect(screen)) return true;
        if (screen != null) HandCursor.cancel();
        if (openingPending || !(screen instanceof PhoneScreen) || client.currentScreen != null || !canLift() || lift >= 1) {
            if (screen == null || client.currentScreen == null) {
                pendingScreen = null;
            }
            return false;
        }
        pendingScreen = screen;
        return true;
    }

    private static void tickLift(MinecraftClient client) {
        boolean liftable = canLift();
        if (pendingScreen != null && (!liftable || client.currentScreen != null)) {
            pendingScreen = null;
        }
        boolean up = liftable && (pendingScreen != null || client.currentScreen instanceof PhoneScreen);
        lastLift = lift;
        lift = MathHelper.clamp(lift + (up ? 1 : -1) / LIFT_TICKS, 0.0F, 1.0F);
        if (pendingScreen != null && lift >= 1) {
            Screen screen = pendingScreen;
            pendingScreen = null;
            openingPending = true;
            try {
                client.setScreen(screen);
            } finally {
                openingPending = false;
            }
        }
        if (up != sentUp && ClientPlayNetworking.canSend(PhoneUpPayloads.PhoneUp.ID)) {
            sentUp = up;
            ClientPlayNetworking.send(new PhoneUpPayloads.PhoneUp(up));
        }
    }

    static void cancelSelection() {
        HOME.stopMoving();
        selectHeld = -1;
    }

    static void navigate(MinecraftClient client, PhoneNav nav) {
        if (nav == PhoneNav.BACK) {
            selectHeld = -1;
        }
        if (view != null) {
            if (view.onNavigate(nav)) {
                click(client, 1.6F);
            } else if (nav == PhoneNav.BACK) {
                closeView();
                click(client, 1.6F);
            }
            return;
        }
        if (HOME.folder.active()) {
            if (nav == PhoneNav.BACK) HOME.folder.close();
            else if (nav == PhoneNav.SELECT) openApp(client, HOME.folder.take());
            else HOME.folder.move(nav);
            click(client, 1.6F);
            return;
        }
        // A short Select opens on release in tick(). Here Select or Back puts an app down.
        if (HOME.isMoving() && (nav == PhoneNav.SELECT || nav == PhoneNav.BACK)) {
            HOME.stopMoving();
            click(client, 1.6F);
        } else if (nav != PhoneNav.BACK && HOME.move(nav)) {
            click(client, 1.6F);
        }
    }

    static void openApp(MinecraftClient client, @Nullable PhoneApp app) {
        if (app == null) {
            return;
        }
        if (app == HomeLayout.FOLDER) {
            HOME.folder.open();
            return;
        }
        if (app.isGame() && !HomeLayout.canLaunch(app)) return;
        HandheldView handheld = app.createHandheldView();
        if (handheld != null) {
            closeView();
            view = handheld;
            viewApp = app;
            return;
        }
        // No hand view: the app's big-phone screen, small and live in the hand. Right-click
        // (or Enter) lifts the phone to use it.
        Screen screen = launch(app, new PhoneHomeScreen());
        if (screen instanceof PhoneScreen phoneScreen) {
            closeView();
            view = new ScreenMirrorView(phoneScreen);
            viewApp = app;
        } else {
            client.setScreen(screen);
        }
    }

    private static void closeView() {
        HandCursor.POSITION.clearWheel();
        if (view != null) {
            view.onClose();
            view = null;
        }
        viewApp = null;
    }

    /**
     * Opens an app's big-phone screen: from the home screen, or for the phone in hand. Every app
     * opened goes through here, so the phone knows which app each screen belongs to, and the big
     * phone and the phone in hand show the same app.
     */
    public static Screen launch(PhoneApp app, Screen home) {
        if (app.isGame() && !HomeLayout.canLaunch(app)) return home;
        HomeLayout.focus(app);
        Screen screen = app.open(home);
        if (screen != null) {
            LAUNCHED.put(screen, app);
        }
        return screen;
    }

    /** The app a phone screen belongs to: the one launched at it or at a screen it came from. */
    private static @Nullable PhoneApp appOf(@Nullable Screen screen) {
        for (int i = 0; screen != null && i < 32; i++) {
            PhoneApp app = LAUNCHED.get(screen);
            if (app != null) {
                return app;
            }
            screen = screen instanceof PhoneScreen phoneScreen ? phoneScreen.parent() : null;
        }
        return null;
    }

    /**
     * Explicitly open a dedicated, non-phone viewer (for example a camera feed) after a tap.
     * Ordinary phone pages stay on the hand display when the pointer is held.
     */
    public static void openViewer(Screen screen) {
        HandCursor.openViewer(screen);
    }

    /** Leaves the open app (the home button on the big phone): the phone in hand goes home too. */
    public static void leaveApp() {
        closeView();
    }

    /**
     * The big phone was put away (to the game, with the phone held): the phone in hand carries on
     * with what it showed. On the home screen, home; in an app with a hand view, that view; in any
     * other screen, that very screen, small and live.
     */
    private static void phoneClosed(Screen closed) {
        if (closed instanceof PhoneScreen phone && !phone.canMirrorOnClose()) {
            if (isMirroring(closed)) closeView();
            return;
        }
        if (closed instanceof PhoneHomeScreen) {
            closeView();
            return;
        }
        if (isMirroring(closed)) {
            return;
        }
        PhoneApp app = appOf(closed);
        if (app != null && app == viewApp && view != null && !(view instanceof ScreenMirrorView)) {
            return; // The hand already shows this app.
        }
        HandheldView handheld = app == null ? null : app.createHandheldView();
        if (handheld != null) {
            closeView();
            view = handheld;
            viewApp = app;
        } else if (closed instanceof PhoneScreen phoneScreen) {
            closeView();
            view = new ScreenMirrorView(phoneScreen);
            viewApp = app;
        }
    }

    /**
     * Before the world is drawn each frame: redraws the screen of a {@link LiveHandheldView}
     * (a camera's viewfinder, a video call), which changes every frame.
     */
    public static void paintLive() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (view instanceof LiveHandheldView live && isHolding(client.player)) {
            // A mirrored UI changes at most twenty times a second. Keep the last copy on the GPU
            // between updates. Direct live sources (camera, video calls) still paint every frame.
            if (live instanceof ScreenMirrorView mirror && !mirror.redraw(client)) return;
            if (view == live) LiveScreenTexture.paint(client, live);
        }
    }

    /**
     * Shows a big-phone screen on the phone in hand, small and live, as an app without a hand view
     * shows: right-click or Enter lifts the phone to use it, and Escape there puts it back.
     */
    public static void showScreen(PhoneScreen screen) {
        if (!isMirroring(screen)) {
            closeView();
            view = new ScreenMirrorView(screen);
            viewApp = appOf(screen);
        }
    }

    /** Takes a screen shown by {@link #showScreen} off the phone in hand, back to the home screen. */
    public static void stopShowing(Screen screen) {
        if (isMirroring(screen)) {
            closeView();
        }
    }

    /** Whether this screen is the app shown on the phone in hand (opened there, used on the big phone). */
    public static boolean isMirroring(Screen screen) {
        return view instanceof ScreenMirrorView mirror && mirror.screen() == screen;
    }

    /** Whether the open view wants the phone sideways. */
    public static boolean isLandscape() {
        return view != null && view.landscape();
    }

    /** How far the phone has turned sideways, eased, for drawing. */
    public static float turnAmount(float tickDelta) {
        float t = MathHelper.lerp(tickDelta, lastTurn, turn);
        return t * t * (3 - 2 * t);
    }

    /** The open view's picture for the whole screen, if it has one. */
    public static @Nullable ScreenImage screenImage() {
        return view == null ? null : view.screenImage();
    }

    /** Shows a view on the phone in hand, as if its app had been opened there. */
    public static void show(HandheldView newView) {
        closeView();
        view = newView;
    }

    /** The open view, or null on the home screen. */
    public static @Nullable HandheldView view() {
        return view;
    }

    /** The open view's class, or null on the home screen. */
    public static @Nullable Class<? extends HandheldView> viewType() {
        return view == null ? null : view.getClass();
    }

    /** The screen to open when the phone is opened now: the open view's app, if it asks for that. */
    public static @Nullable Screen fullScreenFor(Screen home) {
        if (view == null || !isHolding(MinecraftClient.getInstance().player)) {
            return null;
        }
        Screen screen = view.openFullScreen(home);
        if (screen == null && viewApp != null) {
            // A hand view with no screen of its own: its app, as from the home screen.
            screen = launch(viewApp, home);
        } else if (screen != null && viewApp != null) {
            // Custom full screens also need their owner when Escape lowers the phone again.
            LAUNCHED.put(screen, viewApp);
        }
        return screen;
    }

    /** True while an add-on paints the phone's screen because you're pointing it at something. */
    private static boolean aimPainted;

    static boolean aimPainted() {
        return aimPainted;
    }

    private static void paint(DrawContext ctx) {
        int w = HandheldScreenTexture.WIDTH;
        int h = HandheldScreenTexture.HEIGHT;
        MinecraftClient client = MinecraftClient.getInstance();
        aimPainted = client.player != null && io.github.efkrdnz.blockphone.client.api.PhoneAim.paintScreen(client.player, ctx, w, h);
        if (aimPainted) {
            return;
        }
        if (view != null && view.screenImage() != null) {
            ctx.fill(0, 0, w, h, 0xFF000000);
            return; // Drawn straight onto the phone, at its own resolution.
        }
        if (view != null && view.landscape()) {
            ctx.fill(0, 0, w, h, 0xFF000000);
            // Sideways: draw on a wide area turned to fit the upright texture; the phone model
            // is turned the other way, so it reads upright.
            ctx.getMatrices().push();
            ctx.getMatrices().translate(w, 0, 0);
            ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(90));
            view.render(ctx, h, w);
            ctx.getMatrices().pop();
            return;
        }
        int bar = HandheldStatusBar.HEIGHT;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, bar, 0);
        if (view != null) {
            ctx.fill(0, 0, w, h - bar, 0xFF15151C);
            view.render(ctx, w, h - bar);
        } else {
            HOME.render(ctx, w, h - bar);
        }
        ctx.getMatrices().pop();
        HandheldStatusBar.draw(ctx, w, view == null);
    }

    static void click(MinecraftClient client, float pitch) {
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.25F));
    }

    static List<PhoneApp> apps() {
        return HomeLayout.forLauncher(PhoneApps.home());
    }
}
