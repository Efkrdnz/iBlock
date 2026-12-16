package io.github.efkrdnz.film;

import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.PhoneFrame;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

/** Development only: script steps for the phone, shared by every mod's clips. */
public final class PhoneSteps {
    private PhoneSteps() {
    }

    /** The frame of the open phone screen. */
    public static PhoneFrame frame(MinecraftClient client) {
        try {
            var field = PhoneScreen.class.getDeclaredField("frame");
            field.setAccessible(true);
            return (PhoneFrame) field.get(client.currentScreen);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    /** Moves the finger to the phone's home button and taps it. */
    public static void tapHome(int ticks) {
        Film.moveTo(c -> new double[] {frame(c).homeButtonX() + 5, frame(c).homeButtonY() + 5}, ticks);
        Film.waitTicks(3);
        Film.tap();
    }

    /** Arrow keys on the phone in hand until the app with this id path is selected, a few ticks apart. */
    public static void selectInHand(String appPath) {
        Film.then(new KeysToApp(appPath));
    }

    private static final class KeysToApp implements Film.Step {
        private final String path;
        private int index = -1;
        private int pressed;
        private int wait;

        KeysToApp(String path) {
            this.path = path;
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean tick(MinecraftClient client) {
            if (index < 0) {
                List<PhoneApp> apps = (List<PhoneApp>) Film.invoke(HandheldPhone.class, "apps", new Class<?>[0]);
                index = 0;
                for (int i = 0; i < apps.size(); i++) {
                    if (apps.get(i).id().getPath().equals(path)) {
                        index = i;
                    }
                }
            }
            int downs = index / 3;
            int rights = index % 3;
            if (pressed >= downs + rights) {
                return true;
            }
            if (wait-- > 0) {
                return false;
            }
            wait = 6;
            int key = pressed < downs ? GLFW.GLFW_KEY_DOWN : GLFW.GLFW_KEY_RIGHT;
            long window = client.getWindow().getHandle();
            client.keyboard.onKey(window, key, 0, GLFW.GLFW_PRESS, 0);
            client.keyboard.onKey(window, key, 0, GLFW.GLFW_RELEASE, 0);
            pressed++;
            return false;
        }
    }

    /**
     * The middle of the n-th tap area (in drawing order) of a phone app screen that keeps them in
     * a "hits" list (scrolling app screens, social screens): those that scroll, or those that stay put.
     */
    public static double[] hit(MinecraftClient client, boolean scrolled, int n) {
        int seen = 0;
        for (Object hit : (List<?>) Film.fieldOf(client.currentScreen, "hits")) {
            if ((boolean) Film.fieldOf(hit, "scrolled") != scrolled) {
                continue;
            }
            if (seen++ == n) {
                int x = (int) Film.fieldOf(hit, "x");
                int y = (int) Film.fieldOf(hit, "y");
                int w = (int) Film.fieldOf(hit, "w");
                int h = (int) Film.fieldOf(hit, "h");
                return new double[] {x + w / 2.0, y + h / 2.0};
            }
        }
        System.out.println("FILM no tap area " + n + " (scrolled " + scrolled + ") on "
                + client.currentScreen.getClass().getSimpleName() + ", " + seen + " found");
        return new double[] {client.getWindow().getScaledWidth() / 2.0, client.getWindow().getScaledHeight() / 2.0};
    }

    /** The n-th title bar button, counted from the right. */
    public static double[] titleButton(MinecraftClient client, int n) {
        PhoneFrame frame = frame(client);
        return new double[] {frame.screenRight() - 12 - 12 * n + 3.5, frame.contentTop() + 3 + 3.5};
    }

    /** Moves the finger to a point, waits a moment and taps. */
    public static void tapAt(java.util.function.Function<MinecraftClient, double[]> where, int ticks) {
        Film.moveTo(where, ticks);
        Film.waitTicks(3);
        Film.tap();
    }

    /** The newest photo saved by {@link #takePhoto()}. */
    public static volatile java.nio.file.Path lastPhoto;

    /** Saves what the player sees, without the HUD or hand, to the phone's gallery. */
    public static void takePhoto() {
        Film.run(() -> MinecraftClient.getInstance().options.hudHidden = true);
        Film.waitTicks(4);
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            var filter = io.github.efkrdnz.blockphone.client.photo.PhotoFilter.NONE;
            lastPhoto = io.github.efkrdnz.blockphone.client.photo.PhotoStorage.save(
                    net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(c.getFramebuffer()), filter,
                    io.github.efkrdnz.blockphone.client.photo.PhotoMetadata.capture(c, filter, false, 1F)).join();
            c.options.hudHidden = false;
        });
    }
}
