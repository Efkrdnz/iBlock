package io.github.efkrdnz.film;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.LinkedBlockingQueue;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.tutorial.TutorialStep;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import org.lwjgl.glfw.GLFW;

/**
 * Development only: a film client with the phone and every add-on that is driven from outside,
 * one text command per line over a local socket (FILM_CTL is the port). devtools/film/show.py
 * sends the commands, so a showcase clip is a short script and two clients (FILM_ROLE=bob joins
 * the first one's LAN game) can be kept in step. Positions are in window pixels.
 */
public final class ShowFilm implements ClientModInitializer {
    private static final LinkedBlockingQueue<String> LINES = new LinkedBlockingQueue<>();
    private static volatile PrintWriter out;
    private static boolean busy;
    private static boolean started;

    @Override
    public void onInitializeClient() {
        System.setProperty("blockphone.video.fakeMic", "true");
        boolean bob = "bob".equals(System.getenv("FILM_ROLE"));
        int port = Integer.parseInt(System.getenv().getOrDefault("FILM_CTL", bob ? "7702" : "7701"));
        Thread listener = new Thread(() -> listen(port), "Film control");
        listener.setDaemon(true);
        listener.start();
        if (bob) {
            Film.join("localhost:" + System.getenv().getOrDefault("FILM_LAN", "25599"));
        } else {
            host();
        }
        ClientTickEvents.END_CLIENT_TICK.register(ShowFilm::tick);
    }

    /** Opens the world FILM_WORLD (made on the first run, reused after), then runs the commands. */
    private static void host() {
        String world = System.getenv().getOrDefault("FILM_WORLD", "Showcase");
        boolean flat = "flat".equals(System.getenv("FILM_TERRAIN"));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> Film.Pointer.draw(ctx));
        });
        HudRenderCallback.EVENT.register((ctx, counter) -> {
            if (MinecraftClient.getInstance().currentScreen == null) {
                Film.Pointer.draw(ctx);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if ((client.currentScreen instanceof TitleScreen || client.currentScreen instanceof AccessibilityOnboardingScreen) && !started
                    && client.getOverlay() == null) {
                started = true;
                client.options.onboardAccessibility = false;
                client.options.pauseOnLostFocus = false;
                if (client.getLevelStorage().levelExists(world)) {
                    client.createIntegratedServerLoader().start(world, () -> { });
                } else {
                    GameRules rules = new GameRules();
                    Scenes.calmRules(rules);
                    rules.get(GameRules.DO_MOB_SPAWNING).set(false, null);
                    LevelInfo info = new LevelInfo(world, GameMode.CREATIVE, false, Difficulty.PEACEFUL, true, rules,
                            DataConfiguration.SAFE_MODE);
                    client.createIntegratedServerLoader().createAndStart(world, info,
                            new GeneratorOptions(Scenes.SEED, true, false),
                            registries -> registries.get(RegistryKeys.WORLD_PRESET)
                                    .getOrThrow(flat ? WorldPresets.FLAT : WorldPresets.DEFAULT)
                                    .createDimensionsRegistryHolder(),
                            new TitleScreen());
                }
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            try {
                Film.invoke(Film.class, "tick", new Class<?>[] {MinecraftClient.class}, c);
            } catch (RuntimeException e) {
                // A step that fails is dropped (and reported), so one bad command does not end the session.
                e.printStackTrace();
                try {
                    var current = Film.class.getDeclaredField("current");
                    current.setAccessible(true);
                    current.set(null, null);
                } catch (ReflectiveOperationException ignored) {
                    // Nothing more to do.
                }
                reply("error " + e.getCause());
                busy = false;
            }
        });
    }

    private static void listen(int port) {
        try (ServerSocket server = new ServerSocket(port, 4, InetAddress.getLoopbackAddress())) {
            while (true) {
                Socket socket = server.accept();
                out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                String line;
                while ((line = in.readLine()) != null) {
                    LINES.add(line);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void reply(String text) {
        PrintWriter w = out;
        if (w != null) {
            w.println(text.replace('\n', ' '));
        }
    }

    /** The headless film machine has no sound card; a real one does, so hide that warning. */
    private static void quietCallWarnings() {
        try {
            Object audio = Class.forName("io.github.efkrdnz.blocksocial.client.call.Calls")
                    .getMethod("audio").invoke(null);
            if (audio != null) {
                for (String name : new String[] {"noMic", "noSpeaker"}) {
                    java.lang.reflect.Field field = audio.getClass().getDeclaredField(name);
                    field.setAccessible(true);
                    field.setBoolean(audio, false);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // no social mod, or no call
        }
    }

    private static boolean firewallBot;
    private static int botCooldown;
    private static int botIndex = -1;
    private static long botSeenAt;

    private static Object read(Object target, String name) throws ReflectiveOperationException {
        java.lang.reflect.Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static Object call(Object target, String name, Class<?>[] types, Object... args) throws ReflectiveOperationException {
        java.lang.reflect.Method method = target.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    /** Plays the firewall mini-game the way a careful player would: reads the screen, then clicks or presses. */
    private static void playFirewall(MinecraftClient client) {
        if (!firewallBot || client.currentScreen == null
                || !client.currentScreen.getClass().getSimpleName().equals("FirewallScreen")) {
            botIndex = -1;
            return;
        }
        if (botCooldown > 0) {
            botCooldown--;
            return;
        }
        Object screen = client.currentScreen;
        try {
            int ms = (int) call(screen, "ms", new Class<?>[0]);
            if (read(screen, "result") != null || ms < 2_300) {
                return;
            }
            Object filter = read(screen, "filter");
            Object trace = read(screen, "trace");
            Object sweep = read(screen, "sweep");
            if (filter != null) {
                Object play = read(screen, "filterPlay");
                int index = (int) read(play, "index");
                if (index != botIndex) {
                    botIndex = index;
                    botSeenAt = System.currentTimeMillis();
                    return;
                }
                java.util.List<?> packets = (java.util.List<?>) read(filter, "packets");
                if (index >= packets.size() || System.currentTimeMillis() - botSeenAt < 800) {
                    return;
                }
                Object packet = packets.get(index);
                boolean bad = (boolean) packet.getClass().getMethod("bad").invoke(packet);
                Film.key(bad ? GLFW.GLFW_KEY_D : GLFW.GLFW_KEY_A);
                botCooldown = 12;
            } else if (trace != null) {
                Object play = read(screen, "tracePlay");
                boolean[] blocked = (boolean[]) read(play, "blocked");
                int[] ruleAt = (int[]) read(play, "ruleAt");
                int[] cut = (int[]) trace.getClass().getMethod("solve").invoke(trace);
                for (int n : cut) {
                    if (!blocked[n] && ruleAt[n] <= 0) {
                        int x = (int) call(screen, "nodeX", new Class<?>[] {int.class}, n);
                        int y = (int) call(screen, "nodeY", new Class<?>[] {int.class}, n);
                        Film.moveTo(x, y, 6);
                        Film.waitTicks(2);
                        Film.tap();
                        botCooldown = 16;
                        return;
                    }
                }
            } else if (sweep != null) {
                Object play = read(screen, "sweepPlay");
                java.util.List<?> opens = (java.util.List<?>) read(sweep, "opens");
                for (int i = 0; i < opens.size(); i++) {
                    Object open = opens.get(i);
                    int at = (int) open.getClass().getMethod("at").invoke(open);
                    int port = (int) open.getClass().getMethod("port").invoke(open);
                    boolean up = (boolean) sweep.getClass().getMethod("open", play.getClass(), int.class, int.class)
                            .invoke(sweep, play, i, ms);
                    if (up && ms - at > 350) {
                        int x = (int) call(screen, "portX", new Class<?>[] {int.class}, port);
                        int y = (int) call(screen, "portY", new Class<?>[] {int.class}, port);
                        Film.moveTo(x, y, 5);
                        Film.waitTicks(2);
                        Film.tap();
                        botCooldown = 12;
                        return;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.out.println("[show] firewall bot: " + e);
            firewallBot = false;
        }
    }

    private static void tick(MinecraftClient client) {
        quietCallWarnings();
        playFirewall(client);
        if (busy || client.player == null) {
            return;
        }
        String line = LINES.poll();
        if (line == null) {
            return;
        }
        busy = true;
        String[] answer = {"ok"};
        try {
            command(line.strip(), answer);
        } catch (RuntimeException e) {
            e.printStackTrace();
            answer[0] = "error " + e;
        }
        Film.run(() -> {
            busy = false;
            reply(answer[0]);
        });
    }

    private static double px(MinecraftClient c, String v) {
        return Double.parseDouble(v) / c.getWindow().getScaleFactor();
    }

    private static void command(String line, String[] answer) {
        MinecraftClient c = MinecraftClient.getInstance();
        int space = line.indexOf(' ');
        String name = space < 0 ? line : line.substring(0, space);
        String rest = space < 0 ? "" : line.substring(space + 1);
        String[] a = rest.isEmpty() ? new String[0] : rest.split(" +");
        switch (name) {
            case "wait" -> Film.waitTicks(Integer.parseInt(a[0]));
            case "move" -> Film.moveTo(px(c, a[0]), px(c, a[1]), a.length > 2 ? Integer.parseInt(a[2]) : 8);
            case "tap" -> {
                Film.moveTo(px(c, a[0]), px(c, a[1]), a.length > 2 ? Integer.parseInt(a[2]) : 8);
                Film.waitTicks(3);
                Film.tap();
            }
            case "rtap" -> {
                Film.moveTo(px(c, a[0]), px(c, a[1]), a.length > 2 ? Integer.parseInt(a[2]) : 8);
                Film.waitTicks(3);
                button(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_PRESS);
                Film.waitTicks(2);
                button(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_RELEASE);
            }
            case "press" -> button(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS);
            case "release" -> button(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE);
            case "drag" -> {
                Film.moveTo(px(c, a[0]), px(c, a[1]), 6);
                Film.waitTicks(2);
                Film.drag(px(c, a[2]) - px(c, a[0]), px(c, a[3]) - px(c, a[1]), a.length > 4 ? Integer.parseInt(a[4]) : 10);
            }
            case "path" -> {
                int per = Integer.parseInt(a[0]);
                double[][] points = new double[a.length - 1][];
                for (int i = 1; i < a.length; i++) {
                    String[] xy = a[i].split(",");
                    points[i - 1] = new double[] {px(c, xy[0]), px(c, xy[1])};
                }
                Film.moveTo(points[0][0], points[0][1], 6);
                Film.dragPath(client -> points, per);
            }
            case "scroll" -> Film.scroll(Double.parseDouble(a[0]));
            case "type" -> Film.type(rest, 2);
            case "paste" -> Film.type(rest, 1);
            case "key" -> {
                int key = glfw(a[0]);
                int mods = a.length > 1 ? Integer.parseInt(a[1]) : 0;
                Film.run(() -> key(key, GLFW.GLFW_PRESS, mods));
                Film.waitTicks(a.length > 2 ? Integer.parseInt(a[2]) : 1);
                Film.run(() -> key(key, GLFW.GLFW_RELEASE, mods));
            }
            case "keydown" -> Film.run(() -> key(glfw(a[0]), GLFW.GLFW_PRESS, 0));
            case "keyup" -> Film.run(() -> key(glfw(a[0]), GLFW.GLFW_RELEASE, 0));
            case "hold" -> Film.run(() -> binding(a[0]).setPressed(!"0".equals(a[1])));
            case "look" -> Film.look(Float.parseFloat(a[0]), Float.parseFloat(a[1]), a.length > 2 ? Integer.parseInt(a[2]) : 10);
            case "lookat" -> {
                double x = Double.parseDouble(a[0]);
                double y = Double.parseDouble(a[1]);
                double z = Double.parseDouble(a[2]);
                var eye = c.player.getEyePos();
                double dx = x - eye.x;
                double dy = y - eye.y;
                double dz = z - eye.z;
                Film.look((float) Math.toDegrees(Math.atan2(-dx, dz)),
                        (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))), a.length > 3 ? Integer.parseInt(a[3]) : 10);
            }
            case "cmd" -> Film.run(() -> c.player.networkHandler.sendChatCommand(rest.startsWith("/") ? rest.substring(1) : rest));
            case "scmd" -> Film.server(server -> server.getCommandManager().executeWithPrefix(
                    server.getCommandSource().withSilent(), rest));
            case "lan" -> {
                Film.server(server -> server.openToLan(GameMode.CREATIVE, true, Integer.parseInt(a[0])));
                Film.waitTicks(10);
                Film.signal("lan");
            }
            case "pointer" -> Film.showPointer(!"0".equals(a[0]));
            case "toasts" -> Film.run(() -> Film.clearToasts = "0".equals(a[0]));
            case "hud" -> Film.run(() -> c.options.hudHidden = "0".equals(a[0]));
            case "slot" -> Film.run(() -> c.player.getInventory().selectedSlot = Integer.parseInt(a[0]));
            case "fwbot" -> firewallBot = !"0".equals(a[0]);
            case "bind" -> Film.run(() -> {
                for (KeyBinding binding : c.options.allKeys) {
                    if (binding.getTranslationKey().equals(a[0])) {
                        binding.setBoundKey("none".equals(a[1]) ? net.minecraft.client.util.InputUtil.UNKNOWN_KEY
                                : net.minecraft.client.util.InputUtil.Type.KEYSYM.createFromCode(glfw(a[1])));
                    }
                }
                KeyBinding.updateKeysByCode();
            });
            case "unjail" -> Film.run(() -> {
                var server = c.getServer();
                server.execute(() -> {
                    try {
                        Class<?> jail = Class.forName("io.github.efkrdnz.spytech.server.Jailbreak");
                        jail.getMethod("reset", net.minecraft.server.MinecraftServer.class).invoke(null, server);
                        var sync = jail.getDeclaredMethod("sync",
                                net.minecraft.server.network.ServerPlayerEntity.class, boolean.class);
                        sync.setAccessible(true);
                        for (var player : server.getPlayerManager().getPlayerList()) {
                            sync.invoke(null, player, false);
                        }
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                });
            });
            case "calm" -> Film.run(() -> {
                c.getTutorialManager().setStep(TutorialStep.NONE);
                c.options.getViewDistance().setValue(a.length > 0 ? Integer.parseInt(a[0]) : 8);
                c.options.pauseOnLostFocus = false;
                c.options.getGraphicsMode().setValue(net.minecraft.client.option.GraphicsMode.FAST);
                c.options.getCloudRenderMode().setValue(net.minecraft.client.option.CloudRenderMode.OFF);
                c.options.getAo().setValue(false);
                c.options.getEntityShadows().setValue(false);
                c.options.getBiomeBlendRadius().setValue(0);
                c.options.getSimulationDistance().setValue(5);
                c.options.getMaxFps().setValue(30);
                c.options.getEnableVsync().setValue(false);
                c.options.getFov().setValue(a.length > 1 ? Integer.parseInt(a[1]) : 70);
                c.worldRenderer.reload();
            });
            case "reset!" -> Film.run(() -> {
                c.setScreen(null);
                io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.leaveApp();
                var apps = io.github.efkrdnz.blockphone.client.app.HomeLayout.apps();
                io.github.efkrdnz.blockphone.client.app.HomeLayout.select(apps, 0);
                c.player.getInventory().selectedSlot = 0;
                for (KeyBinding k : c.options.allKeys) {
                    k.setPressed(false);
                }
            });
            case "os" -> Film.run(() -> io.github.efkrdnz.blockphone.client.api.PhoneAppearance.setModern("sky".equals(a[0])));
            case "dark" -> Film.run(() -> io.github.efkrdnz.blockphone.client.settings.PhoneSettings.setDarkMode(!"0".equals(a[0])));
            case "factory" -> Film.run(() -> {
                io.github.efkrdnz.blockphone.client.settings.PhoneSettings.get().home = null;
                io.github.efkrdnz.blockphone.client.settings.PhoneSettings.save();
            });
            case "app" -> Film.run(() -> {
                var app = io.github.efkrdnz.blockphone.client.api.PhoneApps.get(net.minecraft.util.Identifier.of(a[0]));
                if (app == null) {
                    answer[0] = "error no app " + a[0];
                    return;
                }
                c.setScreen(io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.launch(app,
                        new io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen()));
            });
            case "home" -> Film.run(() -> c.setScreen(new io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen()));
            case "close" -> Film.run(() -> c.setScreen(null));
            case "photo" -> PhoneSteps.takePhoto();
            case "terrain" -> Film.waitUntil(() -> c.worldRenderer.isTerrainRenderComplete(), 1200);
            case "info" -> Film.run(() -> answer[0] = "ok screen=" + (c.currentScreen == null ? "none"
                    : c.currentScreen.getClass().getName()) + " pos=" + String.format("%.2f,%.2f,%.2f", c.player.getX(),
                    c.player.getY(), c.player.getZ()) + " yaw=" + MathHelper.wrapDegrees(c.player.getYaw()) + " pitch="
                    + c.player.getPitch() + " scale=" + c.getWindow().getScaleFactor() + " fps=" + c.getCurrentFps());
            case "quit" -> Film.run(c::scheduleStop);
            default -> answer[0] = "error unknown command " + name;
        }
    }

    private static int glfw(String name) {
        try {
            return GLFW.class.getField("GLFW_KEY_" + name.toUpperCase()).getInt(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("No key " + name);
        }
    }

    private static void key(int key, int action, int mods) {
        MinecraftClient c = MinecraftClient.getInstance();
        c.keyboard.onKey(c.getWindow().getHandle(), key, GLFW.glfwGetKeyScancode(key), action, mods);
    }

    private static void button(int button, int action) {
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            Film.Pointer.syncCursor();
            Film.invoke(c.mouse, "onMouseButton", new Class<?>[] {long.class, int.class, int.class, int.class},
                    c.getWindow().getHandle(), button, action, 0);
        });
    }

    private static KeyBinding binding(String name) {
        var o = MinecraftClient.getInstance().options;
        return switch (name) {
            case "forward" -> o.forwardKey;
            case "back" -> o.backKey;
            case "left" -> o.leftKey;
            case "right" -> o.rightKey;
            case "jump" -> o.jumpKey;
            case "sneak" -> o.sneakKey;
            case "sprint" -> o.sprintKey;
            case "use" -> o.useKey;
            case "attack" -> o.attackKey;
            default -> throw new IllegalArgumentException("No key binding " + name);
        };
    }
}
