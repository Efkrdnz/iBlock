package io.github.efkrdnz.film;

import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import org.lwjgl.glfw.GLFW;

/**
 * Development only: films short clips of the game for the mod pages. A clip is a script of
 * steps, run one after another on the client tick: waits, actions, pointer moves and taps,
 * typing, turning the player. The screen is recorded with FFmpeg's x11grab (the game runs
 * under Xvfb), and a round "finger" is drawn where the pointer taps, as in phone screen
 * recordings.
 */
public final class Film {
    private static final Deque<Step> STEPS = new ArrayDeque<>();
    private static Step current;
    private static Process recorder;
    private static long recordingStart;
    private static boolean worldStarted;
    private static boolean inWorld;
    /** Tutorial and recipe pop-ups are cleared until a clip wants its own notifications to show. */
    public static volatile boolean clearToasts = true;

    private Film() {
    }

    /** A step of the script: returns true when it is done. */
    public interface Step {
        boolean tick(MinecraftClient client);
    }

    // ---- set-up ----

    /** Creates and opens a new world from the title screen, then runs the script once the player is in. */
    public static void start(String name, long seed, boolean flat, GameMode mode, Difficulty difficulty,
            Consumer<GameRules> rules) {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if ((screen instanceof TitleScreen || screen instanceof AccessibilityOnboardingScreen) && !worldStarted) {
                worldStarted = true;
                client.options.onboardAccessibility = false;
                client.options.pauseOnLostFocus = false;
                GameRules gameRules = new GameRules();
                rules.accept(gameRules);
                String world = name + System.currentTimeMillis();
                LevelInfo info = new LevelInfo(world, mode, false, difficulty, true, gameRules,
                        DataConfiguration.SAFE_MODE);
                client.createIntegratedServerLoader().createAndStart(world, info,
                        new GeneratorOptions(seed, true, false),
                        registries -> registries.get(RegistryKeys.WORLD_PRESET)
                                .getOrThrow(flat ? WorldPresets.FLAT : WorldPresets.DEFAULT)
                                .createDimensionsRegistryHolder(),
                        new TitleScreen());
            }
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> Pointer.draw(ctx));
        });
        HudRenderCallback.EVENT.register((ctx, counter) -> {
            if (MinecraftClient.getInstance().currentScreen == null) {
                Pointer.draw(ctx);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(Film::tick);
        // Finish the video file even if the game stops in the middle of a clip.
        Runtime.getRuntime().addShutdownHook(new Thread(Film::stopRecordingNow));
    }

    /**
     * For a second player: joins the game another film client opened to LAN (once that one has
     * signalled "lan"), then runs the script once the player is in.
     */
    public static void join(String address) {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if ((screen instanceof TitleScreen || screen instanceof AccessibilityOnboardingScreen) && !worldStarted) {
                worldStarted = true;
                client.options.onboardAccessibility = false;
                client.options.pauseOnLostFocus = false;
                Thread waiter = new Thread(() -> {
                    while (!signalled("lan")) {
                        try {
                            Thread.sleep(250);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                    client.execute(() -> net.minecraft.client.gui.screen.multiplayer.ConnectScreen.connect(
                            new TitleScreen(), client, net.minecraft.client.network.ServerAddress.parse(address),
                            new net.minecraft.client.network.ServerInfo("Film", address,
                                    net.minecraft.client.network.ServerInfo.ServerType.LAN),
                            false, null));
                }, "Film join");
                waiter.setDaemon(true);
                waiter.start();
            }
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> Pointer.draw(ctx));
        });
        HudRenderCallback.EVENT.register((ctx, counter) -> {
            if (MinecraftClient.getInstance().currentScreen == null) {
                Pointer.draw(ctx);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(Film::tick);
        Runtime.getRuntime().addShutdownHook(new Thread(Film::stopRecordingNow));
    }

    // ---- two clients: signals through files in FILM_OUT ----

    private static Path signalFile(String name) {
        return Path.of(System.getenv().getOrDefault("FILM_OUT", "film-out")).resolve("sync-" + name);
    }

    static boolean signalled(String name) {
        return Files.exists(signalFile(name));
    }

    /** Tells the other film client that this point was reached. */
    public static void signal(String name) {
        run(() -> signalNow(name));
    }

    /** {@link #signal} right away, from inside a step or a callback. */
    public static void signalNow(String name) {
        try {
            Files.createDirectories(signalFile(name).getParent());
            Files.writeString(signalFile(name), Long.toString(System.currentTimeMillis()));
            System.out.println("FILM signal " + name);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** Waits until the other film client signals this. */
    public static void waitSignal(String name, int timeoutTicks) {
        waitUntil(() -> signalled(name), timeoutTicks);
    }

    private static void tick(MinecraftClient client) {
        if (client.player == null) {
            return;
        }
        // Start once the world has finished loading (no loading screen left).
        if (!inWorld) {
            if (client.currentScreen != null) {
                return;
            }
            inWorld = true;
        }
        if (clearToasts) {
            client.getToastManager().clear();
        }
        while (true) {
            if (current == null) {
                current = STEPS.poll();
                if (current == null) {
                    return;
                }
            }
            if (!current.tick(client)) {
                return;
            }
            current = null;
        }
    }

    // ---- script steps ----

    public static void then(Step step) {
        STEPS.add(step);
    }

    public static void run(Runnable action) {
        then(c -> {
            action.run();
            return true;
        });
    }

    public static void server(Consumer<MinecraftServer> action) {
        then(c -> {
            MinecraftServer server = c.getServer();
            server.execute(() -> action.accept(server));
            return true;
        });
    }

    public static void waitTicks(int ticks) {
        int[] left = {ticks};
        then(c -> --left[0] <= 0);
    }

    public static void waitUntil(BooleanSupplier condition, int timeoutTicks) {
        int[] left = {timeoutTicks};
        then(c -> condition.getAsBoolean() || --left[0] <= 0);
    }

    public static void log(String message) {
        run(() -> System.out.println("FILM " + message));
    }

    /** Turns the player to a direction over some ticks (drawing smooths between ticks). */
    public static void look(float yaw, float pitch, int ticks) {
        look(() -> yaw, pitch, ticks);
    }

    /** Like {@link #look(float, float, int)}, with the direction worked out when the step runs. */
    public static void look(java.util.function.Supplier<Float> yawNow, float pitch, int ticks) {
        float[] target = new float[1];
        float[] from = new float[2];
        int[] t = {0};
        then(c -> {
            if (t[0] == 0) {
                from[0] = c.player.getYaw();
                from[1] = c.player.getPitch();
                target[0] = yawNow.get();
            }
            t[0]++;
            float k = ease(Math.min(1F, t[0] / (float) Math.max(1, ticks)));
            c.player.setYaw(from[0] + MathHelper.wrapDegrees(target[0] - from[0]) * k);
            c.player.setPitch(MathHelper.lerp(k, from[1], pitch));
            c.player.setHeadYaw(c.player.getYaw());
            return t[0] >= ticks;
        });
    }

    /** Holds a key binding down (or lets it go), e.g. {@code hold(o -> o.forwardKey, true)} to walk. */
    public static void hold(java.util.function.Function<net.minecraft.client.option.GameOptions,
            net.minecraft.client.option.KeyBinding> key, boolean down) {
        run(() -> key.apply(MinecraftClient.getInstance().options).setPressed(down));
    }

    /** Presses and lets go of a keyboard key, as if typed on the real keyboard. */
    public static void key(int glfwKey) {
        then(c -> {
            long window = c.getWindow().getHandle();
            int scan = GLFW.glfwGetKeyScancode(glfwKey);
            c.keyboard.onKey(window, glfwKey, scan, GLFW.GLFW_PRESS, 0);
            c.keyboard.onKey(window, glfwKey, scan, GLFW.GLFW_RELEASE, 0);
            return true;
        });
    }

    /** Types text one character every few ticks. */
    public static void type(String text, int ticksPerChar) {
        int[] i = {0};
        int[] wait = {0};
        then(c -> {
            if (wait[0]-- > 0) {
                return false;
            }
            wait[0] = ticksPerChar - 1;
            char ch = text.charAt(i[0]++);
            invoke(c.keyboard, "onChar", new Class<?>[] {long.class, int.class, int.class},
                    c.getWindow().getHandle(), (int) ch, 0);
            return i[0] >= text.length();
        });
    }

    /** Moves the finger to a point on screen (GUI coordinates) over some ticks. */
    public static void moveTo(double x, double y, int ticks) {
        then(c -> {
            Pointer.moveTo(x, y, ticks * 50L);
            return true;
        });
        waitTicks(ticks);
    }

    /** Moves the finger to a point worked out when this step runs (for layouts known only then). */
    public static void moveTo(java.util.function.Function<MinecraftClient, double[]> target, int ticks) {
        then(c -> {
            double[] p = target.apply(c);
            Pointer.moveTo(p[0], p[1], ticks * 50L);
            return true;
        });
        waitTicks(ticks);
    }

    /** The middle of a button or widget the open screen keeps in a field, for {@link #moveTo}. */
    public static java.util.function.Function<MinecraftClient, double[]> at(String field) {
        return c -> center(fieldOf(c.currentScreen, field));
    }

    /** Moves the finger to a screen's button over some ticks and taps it. */
    public static void tapOn(String field, int ticks) {
        moveTo(at(field), ticks);
        waitTicks(3);
        tap();
    }

    public static Object fieldOf(Object target, String name) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                var f = type.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException e) {
                // Look in the superclass.
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        }
        throw new IllegalArgumentException("No field " + name + " in " + target.getClass());
    }

    /** The middle of a widget: anything with x/y/width/height accessors (records, vanilla widgets). */
    public static double[] center(Object widget) {
        if (widget instanceof net.minecraft.client.gui.widget.ClickableWidget w) {
            return new double[] {w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0};
        }
        try {
            Class<?> type = widget.getClass();
            int x = (int) type.getMethod("x").invoke(widget);
            int y = (int) type.getMethod("y").invoke(widget);
            int w = (int) type.getMethod("width").invoke(widget);
            int h = (int) type.getMethod("height").invoke(widget);
            return new double[] {x + w / 2.0, y + h / 2.0};
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    public static void showPointer(boolean show) {
        run(() -> Pointer.visible = show);
    }

    /** Taps where the finger is: a real left click there. */
    public static void tap() {
        int[] t = {0};
        then(c -> {
            long window = c.getWindow().getHandle();
            if (t[0] == 0) {
                Pointer.syncCursor();
                Pointer.press();
                mouseButton(c, window, GLFW.GLFW_PRESS);
            } else if (t[0] == 2) {
                mouseButton(c, window, GLFW.GLFW_RELEASE);
            }
            return ++t[0] > 2;
        });
    }

    /** Presses where the finger is, drags it by (dx, dy) over some ticks, and lets go. */
    public static void drag(double dx, double dy, int ticks) {
        double[] from = new double[2];
        int[] t = {0};
        then(c -> {
            long window = c.getWindow().getHandle();
            if (t[0] == 0) {
                double[] p = Pointer.position();
                from[0] = p[0];
                from[1] = p[1];
                Pointer.syncCursor();
                mouseButton(c, window, GLFW.GLFW_PRESS);
                Pointer.moveTo(from[0] + dx, from[1] + dy, ticks * 50L);
            }
            if (t[0] >= ticks) {
                Pointer.syncCursor();
                mouseButton(c, window, GLFW.GLFW_RELEASE);
                return true;
            }
            t[0]++;
            return false;
        });
    }

    /**
     * Presses at the first point, drags through the others (GUI coordinates, worked out when the
     * step starts) a few ticks apart, and lets go: for drawing.
     */
    public static void dragPath(java.util.function.Function<MinecraftClient, double[][]> points, int ticksPerPoint) {
        double[][][] path = new double[1][][];
        int[] t = {0};
        then(c -> {
            long window = c.getWindow().getHandle();
            if (path[0] == null) {
                path[0] = points.apply(c);
                Pointer.moveTo(path[0][0][0], path[0][0][1], 0);
                Pointer.syncCursor();
                mouseButton(c, window, GLFW.GLFW_PRESS);
                return false;
            }
            int index = 1 + t[0] / ticksPerPoint;
            if (t[0] % ticksPerPoint == 0 && index < path[0].length) {
                Pointer.moveTo(path[0][index][0], path[0][index][1], ticksPerPoint * 50L);
            }
            t[0]++;
            if (index >= path[0].length) {
                Pointer.syncCursor();
                mouseButton(c, window, GLFW.GLFW_RELEASE);
                return true;
            }
            return false;
        });
    }

    private static Step pendingDrag;

    /** Starts a drag from inside a running step (when the amount is only known then). */
    public static void dragNow(double dx, double dy, int ticks) {
        Deque<Step> saved = new ArrayDeque<>(STEPS);
        STEPS.clear();
        drag(dx, dy, ticks);
        pendingDrag = STEPS.poll();
        STEPS.addAll(saved);
    }

    /** Runs the drag started with {@link #dragNow}; true once it is over. */
    public static boolean dragDone() {
        return pendingDrag == null || pendingDrag.tick(MinecraftClient.getInstance());
    }

    /** Scrolls the mouse wheel where the finger is. */
    public static void scroll(double amount) {
        run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            Pointer.syncCursor();
            invoke(c.mouse, "onMouseScroll", new Class<?>[] {long.class, double.class, double.class},
                    c.getWindow().getHandle(), 0.0, amount);
        });
    }

    private static void mouseButton(MinecraftClient c, long window, int action) {
        invoke(c.mouse, "onMouseButton", new Class<?>[] {long.class, int.class, int.class, int.class},
                window, GLFW.GLFW_MOUSE_BUTTON_LEFT, action, 0);
    }

    // ---- recording ----

    /** Starts recording the screen to FILM_OUT/<id>.mp4. */
    public static void record(String id) {
        run(() -> startRecording(id));
    }

    public static void stopRecording() {
        run(Film::stopRecordingNow);
    }

    /** Logs how far into the recording this moment is, for cutting the clip afterwards. */
    public static void mark(String name) {
        run(() -> System.out.println("FILM mark " + name + " " + (System.currentTimeMillis() - recordingStart)));
    }

    public static void quit() {
        run(() -> {
            stopRecordingNow();
            MinecraftClient.getInstance().scheduleStop();
        });
    }

    private static void startRecording(String id) {
        try {
            MinecraftClient c = MinecraftClient.getInstance();
            Path dir = Path.of(System.getenv().getOrDefault("FILM_OUT", "film-out"));
            Files.createDirectories(dir);
            String display = System.getenv().getOrDefault("DISPLAY", ":99");
            recorder = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-f", "x11grab",
                    "-framerate", "30", "-draw_mouse", "0",
                    "-video_size", c.getWindow().getWidth() + "x" + c.getWindow().getHeight(),
                    "-i", display, "-c:v", "libx264", "-preset", "ultrafast", "-crf", "8",
                    "-pix_fmt", "yuv444p", dir.resolve(id + ".mp4").toString())
                    .redirectErrorStream(true)
                    .redirectOutput(dir.resolve(id + ".ffmpeg.log").toFile())
                    .start();
            recordingStart = System.currentTimeMillis();
            System.out.println("FILM recording " + id + " at " + recordingStart);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void stopRecordingNow() {
        if (recorder == null) {
            return;
        }
        try {
            OutputStream in = recorder.getOutputStream();
            in.write('q');
            in.flush();
            recorder.waitFor(20, java.util.concurrent.TimeUnit.SECONDS);
            System.out.println("FILM stopped at " + System.currentTimeMillis());
        } catch (Exception e) {
            recorder.destroy();
        }
        recorder = null;
    }

    // ---- helpers ----

    public static float ease(float t) {
        return t * t * (3 - 2 * t);
    }

    public static Object invoke(Object target, String name, Class<?>[] types, Object... args) {
        try {
            Class<?> type = target instanceof Class<?> cls ? cls : target.getClass();
            Method m = null;
            for (Class<?> t = type; t != null && m == null; t = t.getSuperclass()) {
                try {
                    m = t.getDeclaredMethod(name, types);
                } catch (NoSuchMethodException e) {
                    // Look in the superclass.
                }
            }
            if (m == null) {
                throw new NoSuchMethodException(type.getName() + "." + name);
            }
            m.setAccessible(true);
            return m.invoke(target instanceof Class<?> ? null : target, args);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    /** The finger: a soft white dot that shrinks and rings when it taps. */
    public static final class Pointer {
        private static final Identifier DOT = Identifier.of("film", "dot");
        private static final Identifier RING = Identifier.of("film", "ring");
        static boolean visible;
        private static double fromX;
        private static double fromY;
        private static double toX;
        private static double toY;
        private static long moveStart;
        private static long moveMs = 1;
        private static long pressAt = -10_000;
        private static boolean textures;

        static void moveTo(double x, double y, long ms) {
            double[] now = position();
            // A jump (no time given) lands at once, so a press in the same tick is at the new place.
            fromX = ms <= 0 ? x : now[0];
            fromY = ms <= 0 ? y : now[1];
            toX = x;
            toY = y;
            moveStart = System.currentTimeMillis();
            moveMs = Math.max(1, ms);
        }

        static void press() {
            pressAt = System.currentTimeMillis();
        }

        static double[] position() {
            float k = ease((float) Math.min(1.0, (System.currentTimeMillis() - moveStart) / (double) moveMs));
            return new double[] {MathHelper.lerp(k, fromX, toX), MathHelper.lerp(k, fromY, toY)};
        }

        /** Puts the real mouse where the finger is, so hover and clicks land there. */
        static void syncCursor() {
            MinecraftClient c = MinecraftClient.getInstance();
            if (c.currentScreen == null) {
                return;
            }
            double[] p = position();
            double scale = c.getWindow().getScaleFactor();
            // Move the real pointer too, so the window's own pointer events agree with ours.
            GLFW.glfwSetCursorPos(c.getWindow().getHandle(), p[0] * scale, p[1] * scale);
            invoke(c.mouse, "onCursorPos", new Class<?>[] {long.class, double.class, double.class},
                    c.getWindow().getHandle(), p[0] * scale, p[1] * scale);
        }

        static void draw(DrawContext ctx) {
            if (!visible) {
                return;
            }
            syncCursor();
            makeTextures();
            double[] p = position();
            long since = System.currentTimeMillis() - pressAt;
            float pressed = since < 250 ? 1F - Math.abs(since - 125) / 125F : 0F;
            int size = Math.round(14 - 4 * pressed);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            ctx.getMatrices().push();
            ctx.getMatrices().translate(0, 0, 500);
            ctx.setShaderColor(1F, 1F, 1F, 0.75F);
            ctx.drawTexture(DOT, (int) Math.round(p[0] - size / 2.0), (int) Math.round(p[1] - size / 2.0),
                    size, size, 0, 0, 64, 64, 64, 64);
            if (since < 500) {
                float k = since / 500F;
                int ring = Math.round(14 + 22 * k);
                ctx.setShaderColor(1F, 1F, 1F, 0.8F * (1 - k));
                ctx.drawTexture(RING, (int) Math.round(p[0] - ring / 2.0), (int) Math.round(p[1] - ring / 2.0),
                        ring, ring, 0, 0, 64, 64, 64, 64);
            }
            ctx.setShaderColor(1F, 1F, 1F, 1F);
            ctx.getMatrices().pop();
        }

        private static void makeTextures() {
            if (textures) {
                return;
            }
            textures = true;
            NativeImage dot = new NativeImage(64, 64, true);
            NativeImage ring = new NativeImage(64, 64, true);
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    double d = Math.hypot(x - 31.5, y - 31.5);
                    // Dot: white with a soft grey edge, so it shows on light and dark screens.
                    double a = MathHelper.clamp(31 - d, 0, 1);
                    int shade = d > 26 ? 0x60 : 0xFF;
                    dot.setColor(x, y, ((int) (a * 255) << 24) | (shade << 16) | (shade << 8) | shade);
                    double r = MathHelper.clamp(1.6 - Math.abs(d - 28.5), 0, 1);
                    ring.setColor(x, y, ((int) (r * 255) << 24) | 0xFFFFFF);
                }
            }
            MinecraftClient c = MinecraftClient.getInstance();
            c.getTextureManager().registerTexture(DOT, new NativeImageBackedTexture(dot));
            c.getTextureManager().registerTexture(RING, new NativeImageBackedTexture(ring));
        }
    }
}
