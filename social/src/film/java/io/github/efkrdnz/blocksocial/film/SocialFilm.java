package io.github.efkrdnz.blocksocial.film;

import io.github.efkrdnz.blockphone.client.photo.PhotoFilter;
import io.github.efkrdnz.blockphone.client.photo.PhotoMetadata;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blocksocial.client.blockgram.FeedScreen;
import io.github.efkrdnz.film.Film;
import io.github.efkrdnz.film.PhoneSteps;
import io.github.efkrdnz.film.Scenes;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import org.lwjgl.glfw.GLFW;

/**
 * Development only: films BlockSocial's clips. Two clients take part: Alice (FILM_ROLE unset)
 * hosts the world and opens it to LAN, Bob (FILM_ROLE=bob) joins it. Each records its own
 * display; the two videos are put side by side afterwards.
 */
public class SocialFilm implements ClientModInitializer {
    private static final int PORT = 25599;
    /** FILM_PART=late films only S5 and S6, to try them out quickly. */
    private static final boolean LATE = "late".equals(System.getenv("FILM_PART"));
    private static final boolean VIDEO = "video".equals(System.getenv("FILM_PART"));
    /** FILM_PART=lift: Bob watches Alice lift her phone up to her face (other players see the arm up). */
    private static final boolean LIFT = "lift".equals(System.getenv("FILM_PART"));
    /** FILM_PART=links: Alice makes a site and sends its link to Bob, who taps it (and a web link). */
    private static final boolean LINKS = "links".equals(System.getenv("FILM_PART"));

    @Override
    public void onInitializeClient() {
        boolean bob = "bob".equals(System.getenv("FILM_ROLE"));
        // No microphone here: voice messages record a made-up voice instead.
        System.setProperty("blockphone.video.fakeMic", "true");
        String clip = System.getenv().getOrDefault("FILM_CLIP", "S1");
        clearPhotos();
        if (bob) {
            Film.join("localhost:" + PORT);
            switch (clip) {
                default -> s1Bob();
            }
        } else {
            Film.start("SocialFilm", Scenes.SEED, false, GameMode.SURVIVAL, Difficulty.PEACEFUL, Scenes::calmRules);
            switch (clip) {
                default -> s1Alice();
            }
        }
    }

    /** Each run starts with an empty gallery, so the photo taken for the clip comes first. */
    private static void clearPhotos() {
        Path dir = PhotoStorage.photosDir();
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var files = Files.list(dir)) {
            for (Path file : files.toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    // ---- S1: Alice posts a photo, Bob likes it, Alice sees the like ----

    private static void s1Alice() {
        Scenes.setUp(6000L);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            Scenes.toVillageStreet(server, player);
            player.getInventory().clear();
            player.getInventory().setStack(0, new ItemStack(PhoneItems.PHONE));
            player.getInventory().selectedSlot = 0;
            // Villagers wander into the shot; send them away.
            var world = server.getOverworld();
            for (var v : world.getEntitiesByClass(net.minecraft.entity.passive.MerchantEntity.class,
                    new net.minecraft.util.math.Box(player.getBlockPos()).expand(64), e -> true)) {
                v.discard();
            }
        });
        Film.waitUntil(() -> Scenes.streetStart != null, 6000);
        Scenes.waitForWorld();
        // A photo of the village for the post, taken without the HUD or the phone in hand.
        Film.look(() -> Scenes.streetDir.asRotation() + 8F, 2, 10);
        Film.run(() -> MinecraftClient.getInstance().options.hudHidden = true);
        Film.waitTicks(4);
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            PhotoStorage.save(ScreenshotRecorder.takeScreenshot(c.getFramebuffer()), PhotoFilter.NONE,
                    PhotoMetadata.capture(c, PhotoFilter.NONE, false, 1F)).join();
        });
        Film.run(() -> MinecraftClient.getInstance().options.hudHidden = false);
        Film.look(() -> Scenes.streetDir.asRotation(), 8, 10);
        // Open to LAN; Bob joins and is put a few steps up the street, facing Alice.
        Film.server(server -> {
            server.openToLan(GameMode.SURVIVAL, false, PORT);
        });
        Film.signal("lan");
        Film.waitUntil(() -> MinecraftClient.getInstance().getServer().getPlayerManager().getCurrentPlayerCount() > 1, 6000);
        Film.server(server -> {
            List<ServerPlayerEntity> players = server.getPlayerManager().getPlayerList();
            ServerPlayerEntity alice = players.get(0);
            ServerPlayerEntity bob = players.get(1);
            BlockPos at = Scenes.streetBlock.offset(Scenes.streetDir, 6).up();
            Vec3d feet = Vec3d.ofBottomCenter(at);
            bob.getInventory().clear();
            bob.getInventory().setStack(0, new ItemStack(PhoneItems.PHONE));
            bob.getInventory().selectedSlot = 0;
            bob.networkHandler.requestTeleport(feet.x, feet.y, feet.z, Scenes.streetDir.getOpposite().asRotation(), 8);
            alice.getInventory().selectedSlot = 0;
        });
        Film.waitSignal("ready", 3000);
        if (VIDEO) {
            s7Alice();
            return;
        }
        if (LIFT) {
            liftAlice();
            return;
        }
        if (LINKS) {
            linksAlice();
            return;
        }
        if (LATE) {
            s5Alice();
            s6Alice();
            Film.waitTicks(10);
            Film.quit();
            return;
        }
        Film.signal("go");
        Film.record("S1");
        Film.waitTicks(20);
        // Blockgram: + picks a photo from the gallery, a caption, post.
        Film.run(() -> MinecraftClient.getInstance().setScreen(new FeedScreen(null)));
        Film.waitTicks(14);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.75}, 0);
        Film.showPointer(true);
        Film.moveTo(c -> {
            var frame = PhoneSteps.frame(c);
            return new double[] {frame.screenRight() - 12 + 3.5, frame.contentTop() + 3 + 3.5};
        }, 10);
        Film.waitTicks(3);
        Film.tap();
        Film.waitTicks(10);
        Film.moveTo(c -> {
            Object gallery = c.currentScreen;
            int x = (int) Film.invoke(gallery, "cellX", new Class<?>[] {int.class}, 0);
            int y = (int) Film.invoke(gallery, "cellY", new Class<?>[] {int.class}, 0);
            int size = (int) Film.invoke(gallery, "cellSize", new Class<?>[0]);
            return new double[] {x + size / 2.0, y + size / 2.0};
        }, 8);
        Film.waitTicks(3);
        Film.tap();
        Film.waitTicks(10);
        Film.showPointer(false);
        Film.type("New house!", 2);
        Film.waitTicks(8);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen instanceof FeedScreen, 200);
        Film.signal("posted");
        // Bob likes it: open the feed again and the heart shows 1.
        Film.waitSignal("liked", 1200);
        Film.waitTicks(10);
        Film.run(() -> MinecraftClient.getInstance().setScreen(new FeedScreen(null)));
        Film.waitTicks(50);
        Film.stopRecording();
        Film.signal("done1");
        Film.waitTicks(20);
        s2Alice();
        s3Alice();
        s4Alice();
        s5Alice();
        s6Alice();
        Film.waitTicks(10);
        Film.quit();
    }

    private static void s1Bob() {
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            c.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
            c.options.getViewDistance().setValue(8);
        });
        Film.waitTicks(40);
        Scenes.waitForWorld();
        Film.signal("ready");
        if (VIDEO) {
            s7Bob();
            return;
        }
        if (LIFT) {
            liftBob();
            return;
        }
        if (LINKS) {
            linksBob();
            return;
        }
        if (LATE) {
            bobPrepares();
            Film.waitSignal("done6", 6000);
            Film.waitTicks(5);
            Film.quit();
            return;
        }
        Film.waitSignal("go", 3000);
        Film.record("S1b");
        Film.waitSignal("posted", 2400);
        Film.waitTicks(12);
        // The new post is at the top of Bob's feed; a tap on the photo likes it.
        Film.run(() -> MinecraftClient.getInstance().setScreen(new FeedScreen(null)));
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen instanceof FeedScreen feed
                && !((List<?>) Film.fieldOf(feed, "posts")).isEmpty(), 200);
        Film.waitTicks(16);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.8}, 0);
        Film.showPointer(true);
        Film.moveTo(c -> {
            var frame = PhoneSteps.frame(c);
            int top = (int) Film.invoke(c.currentScreen, "scrollTop", new Class<?>[0]);
            return new double[] {(frame.screenLeft() + frame.screenRight()) / 2.0, top + 3 + 12 + 30};
        }, 10);
        Film.waitTicks(3);
        Film.tap();
        Film.waitTicks(6);
        Film.signal("liked");
        Film.showPointer(false);
        Film.waitSignal("done1", 600);
        Film.stopRecording();
        s2Bob();
        s3Bob();
        s4Bob();
        Film.waitSignal("done4", 1200);
        bobPrepares();
        Film.waitSignal("done6", 6000);
        Film.waitTicks(5);
        Film.quit();
    }

    // ---- shared helpers ----

    private static String bobId;
    private static String aliceId;

    /** Where a tap area of a social screen is: the biggest one in the list, or the lowest one. */
    private static double[] hitCenter(MinecraftClient client, boolean lowest) {
        List<?> hits = (List<?>) Film.fieldOf(client.currentScreen, "hits");
        double[] best = null;
        double bestScore = -1;
        for (Object hit : hits) {
            int x = (int) Film.fieldOf(hit, "x");
            int y = (int) Film.fieldOf(hit, "y");
            int w = (int) Film.fieldOf(hit, "w");
            int h = (int) Film.fieldOf(hit, "h");
            boolean scrolled = (boolean) Film.fieldOf(hit, "scrolled");
            if (!scrolled) {
                continue;
            }
            double score = lowest ? y : w * h;
            if (score > bestScore) {
                bestScore = score;
                best = new double[] {x + w / 2.0, y + h / 2.0};
            }
        }
        return best != null ? best : new double[] {client.getWindow().getScaledWidth() / 2.0, client.getWindow().getScaledHeight() / 2.0};
    }

    /** The middle of one of the chat's input bar buttons ("send" or "attach"). */
    private static double[] inputButton(MinecraftClient client, String which) {
        Object input = Film.fieldOf(client.currentScreen, "input");
        Object button = Film.fieldOf(input, which);
        return Film.center(button);
    }

    private static double[] titleButton(MinecraftClient client) {
        var frame = PhoneSteps.frame(client);
        return new double[] {frame.screenRight() - 12 + 3.5, frame.contentTop() + 3 + 3.5};
    }

    private static void pointerFrom(double fx, double fy) {
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * fx, c.getWindow().getScaledHeight() * fy}, 0);
        Film.showPointer(true);
    }

    private static void startClip(String id, boolean bob, String go) {
        if (bob) {
            Film.waitSignal(go, 2400);
        } else {
            Film.signal(go);
        }
        Film.record(bob ? id + "b" : id);
    }

    // ---- S2: Alice texts Bob and sends a photo; Bob gets the pop-up and opens the photo ----

    private static void s2Alice() {
        Film.run(() -> bobId = MinecraftClient.getInstance().getServer().getPlayerManager()
                .getPlayer("Bob").getUuidAsString());
        Film.run(() -> MinecraftClient.getInstance().setScreen(null));
        startClip("S2", false, "go2");
        Film.waitTicks(15);
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                new io.github.efkrdnz.blocksocial.client.messages.ChatScreen(null, bobId, "Bob")));
        Film.waitTicks(15);
        Film.type("look at this", 2);
        Film.waitTicks(6);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(12);
        pointerFrom(0.6, 0.8);
        Film.moveTo(c -> inputButton(c, "attach"), 10);
        Film.waitTicks(3);
        Film.tap();
        Film.waitTicks(10);
        Film.moveTo(c -> {
            Object gallery = c.currentScreen;
            int x = (int) Film.invoke(gallery, "cellX", new Class<?>[] {int.class}, 0);
            int y = (int) Film.invoke(gallery, "cellY", new Class<?>[] {int.class}, 0);
            int size = (int) Film.invoke(gallery, "cellSize", new Class<?>[0]);
            return new double[] {x + size / 2.0, y + size / 2.0};
        }, 8);
        Film.waitTicks(3);
        Film.tap();
        Film.showPointer(false);
        Film.waitTicks(30);
        Film.signal("sent2");
        Film.waitSignal("done2", 1200);
        Film.stopRecording();
    }

    private static void s2Bob() {
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            aliceId = c.getNetworkHandler().getPlayerListEntry("Alice").getProfile().getId().toString();
            c.setScreen(null);
        });
        Film.run(() -> Film.clearToasts = false);
        startClip("S2", true, "go2");
        Film.waitSignal("sent2", 1200);
        Film.waitTicks(30);
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                new io.github.efkrdnz.blocksocial.client.messages.MessagesScreen(null)));
        Film.waitTicks(20);
        pointerFrom(0.6, 0.8);
        Film.moveTo(c -> hitCenter(c, false), 10);
        Film.waitTicks(3);
        Film.tap();
        Film.waitTicks(25);
        Film.moveTo(c -> hitCenter(c, false), 10);
        Film.waitTicks(3);
        Film.tap();
        Film.showPointer(false);
        Film.waitTicks(40);
        Film.signal("done2");
        Film.stopRecording();
        // Back to the chat for the next clip.
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                new io.github.efkrdnz.blocksocial.client.messages.ChatScreen(null, aliceId, "Alice")));
    }

    // ---- S3: Alice holds the mic and sends a voice message; Bob plays it ----

    private static void s3Alice() {
        Film.waitTicks(20);
        startClip("S3", false, "go3");
        Film.waitTicks(15);
        pointerFrom(0.6, 0.8);
        Film.moveTo(c -> inputButton(c, "send"), 10);
        Film.waitTicks(4);
        Film.drag(0, 0, 50);
        Film.showPointer(false);
        Film.waitTicks(20);
        Film.signal("sent3");
        Film.waitSignal("done3", 1200);
        Film.stopRecording();
    }

    private static void s3Bob() {
        startClip("S3", true, "go3");
        Film.waitSignal("sent3", 1200);
        Film.waitTicks(15);
        pointerFrom(0.6, 0.85);
        Film.moveTo(c -> hitCenter(c, true), 10);
        Film.waitTicks(3);
        Film.tap();
        Film.showPointer(false);
        Film.waitTicks(60);
        Film.signal("done3");
        Film.stopRecording();
        // Put the phone away for the call.
        Film.run(() -> MinecraftClient.getInstance().setScreen(null));
    }

    // ---- S4: Alice calls; Bob, walking with the phone away, answers with Y and keeps walking ----

    private static void s4Alice() {
        Film.waitTicks(25);
        // Bob walks down the street from where Alice stood; she steps aside.
        Film.server(server -> {
            var players = server.getPlayerManager();
            ServerPlayerEntity alice = players.getPlayer("Alice");
            ServerPlayerEntity bob = players.getPlayer("Bob");
            Vec3d start = Scenes.streetStart;
            Vec3d aside = Vec3d.ofBottomCenter(Scenes.streetBlock.offset(Scenes.streetDir.rotateYClockwise(), 3).up());
            alice.networkHandler.requestTeleport(aside.x, aside.y, aside.z, alice.getYaw(), alice.getPitch());
            bob.networkHandler.requestTeleport(start.x, start.y, start.z, Scenes.streetDir.asRotation(), 8);
        });
        Film.waitTicks(40);
        startClip("S4", false, "go4");
        Film.waitTicks(15);
        pointerFrom(0.6, 0.5);
        Film.moveTo(SocialFilm::titleButton, 10);
        Film.waitTicks(3);
        Film.tap();
        Film.showPointer(false);
        Film.waitSignal("done4", 1200);
        Film.stopRecording();
        Film.run(io.github.efkrdnz.blocksocial.client.call.Calls::hangUp);
    }

    private static void s4Bob() {
        startClip("S4", true, "go4");
        Film.hold(o -> o.forwardKey, true);
        Film.waitUntil(() -> io.github.efkrdnz.blocksocial.client.call.Calls.state()
                == io.github.efkrdnz.blocksocial.client.call.Calls.State.INCOMING, 400);
        Film.waitTicks(30);
        Film.key(GLFW.GLFW_KEY_Y);
        Film.waitTicks(50);
        Film.hold(o -> o.forwardKey, false);
        Film.waitTicks(15);
        Film.signal("done4");
        Film.stopRecording();
    }

    // ---- S7: a video call; Alice shrinks it to a little window and walks on ----

    private static void s7Alice() {
        Film.run(() -> bobId = MinecraftClient.getInstance().getServer().getPlayerManager()
                .getPlayer("Bob").getUuidAsString());
        Film.server(server -> {
            var players = server.getPlayerManager();
            ServerPlayerEntity alice = players.getPlayer("Alice");
            alice.getInventory().offHand.set(0, new ItemStack(net.minecraft.item.Items.TORCH));
        });
        Film.waitTicks(20);
        startClip("S7", false, "go7");
        Film.waitTicks(15);
        Film.run(() -> io.github.efkrdnz.blocksocial.client.call.Calls.call(bobId, "Bob", true));
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                new io.github.efkrdnz.blocksocial.client.call.CallScreen(null)));
        Film.waitUntil(() -> io.github.efkrdnz.blocksocial.client.call.Calls.state()
                == io.github.efkrdnz.blocksocial.client.call.Calls.State.ACTIVE, 600);
        Film.waitTicks(90);
        // Shrink it: the call goes on in the corner while she plays.
        pointerFrom(0.6, 0.5);
        Film.moveTo(c -> {
            var frame = PhoneSteps.frame(c);
            return new double[] {frame.screenLeft() + 9, frame.contentTop() + 10};
        }, 10);
        Film.waitTicks(3);
        Film.tap();
        Film.showPointer(false);
        Film.waitTicks(20);
        Film.look(() -> Scenes.streetDir.asRotation() - 40, 4, 30);
        Film.hold(o -> o.forwardKey, true);
        Film.waitTicks(30);
        Film.hold(o -> o.forwardKey, false);
        Film.look(() -> Scenes.streetDir.asRotation() + 160, 6, 30);
        Film.waitTicks(40);
        Film.signal("shrunk7");
        Film.waitSignal("done7", 1200);
        Film.waitTicks(20);
        Film.stopRecording();
        Film.run(io.github.efkrdnz.blocksocial.client.call.Calls::hangUp);
        Film.waitTicks(10);
        Film.quit();
    }

    private static void s7Bob() {
        startClip("S7", true, "go7");
        Film.waitUntil(() -> io.github.efkrdnz.blocksocial.client.call.Calls.state()
                == io.github.efkrdnz.blocksocial.client.call.Calls.State.INCOMING, 400);
        Film.waitTicks(30);
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                new io.github.efkrdnz.blocksocial.client.call.CallScreen(null)));
        Film.waitTicks(20);
        Film.key(GLFW.GLFW_KEY_Y);
        Film.waitSignal("shrunk7", 1200);
        Film.waitTicks(30);
        Film.run(io.github.efkrdnz.blocksocial.client.call.VideoCall::flip);
        Film.waitTicks(60);
        Film.signal("done7");
        Film.waitTicks(30);
        Film.stopRecording();
        Film.quit();
    }

    // ---- Lift: Alice puts her phone up to her face and down again, Bob watches ----

    private static void liftAlice() {
        Film.look(() -> Scenes.streetDir.asRotation(), 10, 10);
        startClip("L1", false, "goLift");
        Film.waitTicks(30);
        Film.run(io.github.efkrdnz.blockphone.client.BlockPhoneClient::openPhone);
        Film.waitTicks(60);
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(30);
        Film.run(io.github.efkrdnz.blockphone.client.BlockPhoneClient::openPhone);
        Film.waitTicks(40);
        Film.signal("doneLift");
        Film.waitTicks(10);
        Film.stopRecording();
        Film.quit();
    }

    private static void liftBob() {
        startClip("L1", true, "goLift");
        Film.waitSignal("doneLift", 1200);
        Film.stopRecording();
        Film.quit();
    }

    // ---- Links: Alice shares her BlockWeb page with Bob; Bob taps it, then a web link ----

    private static void linksAlice() {
        Film.run(() -> bobId = MinecraftClient.getInstance().getServer().getPlayerManager()
                .getPlayer("Bob").getUuidAsString());
        // The site, made straight away (S5 films making one by hand).
        Film.run(() -> {
            com.google.gson.JsonObject args = new com.google.gson.JsonObject();
            args.addProperty("address", "bakery");
            args.addProperty("title", "Alice's Bakery");
            args.addProperty("color", 2);
            io.github.efkrdnz.blocksocial.client.net.SocialClient.request("web_create", args).thenRun(() -> {
                com.google.gson.JsonObject page = new com.google.gson.JsonObject();
                page.addProperty("address", "bakery");
                page.addProperty("page", "home");
                page.addProperty("markup", "# Alice's Bakery\nFresh bread every morning by the well.\n## Menu\n- Bread: 2 emeralds\n- Cake: 5 emeralds");
                io.github.efkrdnz.blocksocial.client.net.SocialClient.request("web_save_page", page);
            });
        });
        Film.waitTicks(20);
        Film.run(io.github.efkrdnz.blockphone.client.BlockPhoneClient::openPhone);
        Film.waitTicks(15);
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                new io.github.efkrdnz.blocksocial.client.web.WebPageScreen(MinecraftClient.getInstance().currentScreen, "bakery", "home")));
        Film.waitTicks(20);
        startClip("W1", false, "goLinks");
        Film.waitTicks(15);
        pointerFrom(0.6, 0.8);
        // Share: the first button of the title bar.
        tapAt(c -> hitAt(c, false, 0), 10);
        Film.waitTicks(25);
        Film.run(() -> System.out.println("FILM LINKS picker " + MinecraftClient.getInstance().currentScreen.getClass().getSimpleName()));
        tapAt(c -> hitAt(c, true, 0), 10);
        Film.waitTicks(12);
        Film.run(() -> System.out.println("FILM LINKS chat " + MinecraftClient.getInstance().currentScreen.getClass().getSimpleName()));
        Film.showPointer(false);
        Film.type(" come visit!", 2);
        Film.waitTicks(6);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(10);
        Film.type("menu also at www.example.com", 1);
        Film.waitTicks(6);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(10);
        // Where the bakery is: a spot up the street, as coordinates.
        Film.run(() -> {
            BlockPos at = Scenes.streetBlock.offset(Scenes.streetDir, 18).up();
            ((net.minecraft.client.gui.widget.TextFieldWidget) Film.fieldOf(Film.fieldOf(
                    MinecraftClient.getInstance().currentScreen, "input"), "field"))
                    .setText("" + at.getX() + " " + at.getY() + " " + at.getZ());
        });
        Film.waitTicks(15);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(30);
        Film.signal("sentLinks");
        Film.waitSignal("doneLinks", 2400);
        Film.stopRecording();
        Film.quit();
    }

    private static void linksBob() {
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            aliceId = c.getNetworkHandler().getPlayerListEntry("Alice").getProfile().getId().toString();
            c.setScreen(null);
        });
        startClip("W1", true, "goLinks");
        Film.waitSignal("sentLinks", 2400);
        Film.waitTicks(10);
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                new io.github.efkrdnz.blocksocial.client.messages.ChatScreen(null, aliceId, "Alice")));
        Film.waitTicks(30);
        pointerFrom(0.6, 0.8);
        // The links are the last tap areas of the conversation: the site, the web address, the spot.
        tapAt(c -> lastHit(c, 2), 10);
        Film.waitTicks(40);
        Film.run(() -> System.out.println("FILM LINKS bob opened " + MinecraftClient.getInstance().currentScreen.getClass().getSimpleName()
                + " " + Film.fieldOf(MinecraftClient.getInstance().currentScreen, "address")));
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(15);
        tapAt(c -> lastHit(c, 1), 10);
        Film.waitTicks(40);
        Film.run(() -> System.out.println("FILM LINKS bob opened " + MinecraftClient.getInstance().currentScreen.getClass().getSimpleName()));
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(15);
        tapAt(c -> lastHit(c, 0), 10);
        Film.waitTicks(50);
        Film.run(() -> System.out.println("FILM LINKS bob opened " + MinecraftClient.getInstance().currentScreen.getClass().getSimpleName()
                + " target " + java.util.Arrays.toString((int[]) Film.fieldOf(MinecraftClient.getInstance().currentScreen, "target"))));
        Film.showPointer(false);
        Film.signal("doneLinks");
        Film.stopRecording();
        Film.quit();
    }

    /** The middle of the n-th last tap area that scrolls. */
    private static double[] lastHit(MinecraftClient client, int fromEnd) {
        List<Object> scrolled = new java.util.ArrayList<>();
        for (Object hit : (List<?>) Film.fieldOf(client.currentScreen, "hits")) {
            if ((boolean) Film.fieldOf(hit, "scrolled")) {
                scrolled.add(hit);
            }
        }
        Object hit = scrolled.get(scrolled.size() - 1 - fromEnd);
        int x = (int) Film.fieldOf(hit, "x");
        int y = (int) Film.fieldOf(hit, "y");
        int w = (int) Film.fieldOf(hit, "w");
        int h = (int) Film.fieldOf(hit, "h");
        return new double[] {x + w / 2.0, y + h / 2.0};
    }

    /** The middle of the n-th tap area (in drawing order) that scrolls, or that stays put. */
    private static double[] hitAt(MinecraftClient client, boolean scrolled, int n) {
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
        System.out.println("FILM no tap area " + n + " (scrolled " + scrolled + ") on " + client.currentScreen.getClass().getSimpleName()
                + ", " + seen + " found");
        return new double[] {client.getWindow().getScaledWidth() / 2.0, client.getWindow().getScaledHeight() / 2.0};
    }

    private static void tapAt(java.util.function.Function<MinecraftClient, double[]> where, int ticks) {
        Film.moveTo(where, ticks);
        Film.waitTicks(3);
        Film.tap();
    }

    private static void typeLines(String... lines) {
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                Film.key(GLFW.GLFW_KEY_ENTER);
                Film.waitTicks(2);
            }
            Film.type(lines[i], 1);
        }
    }

    // ---- S5: Alice makes a BlockWeb site: address, colour, a heading, a line and a list; publish ----

    private static void s5Alice() {
        Film.waitTicks(20);
        Film.run(() -> MinecraftClient.getInstance().setScreen(null));
        Film.waitTicks(10);
        Film.record("S5");
        Film.waitTicks(10);
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                new io.github.efkrdnz.blocksocial.client.web.WebHomeScreen(null)));
        // The phone lifts to the face first, so the screen shows a few ticks later.
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen != null
                && (boolean) Film.fieldOf(MinecraftClient.getInstance().currentScreen, "loaded"), 200);
        Film.waitTicks(15);
        pointerFrom(0.6, 0.8);
        tapAt(c -> hitAt(c, true, 0), 10);
        Film.waitTicks(8);
        Film.showPointer(false);
        Film.type("bakery", 2);
        Film.waitTicks(4);
        Film.showPointer(true);
        tapAt(c -> Film.center(Film.fieldOf(c.currentScreen, "titleField")), 8);
        Film.waitTicks(3);
        Film.showPointer(false);
        Film.type("Alice's Bakery", 1);
        Film.waitTicks(4);
        Film.showPointer(true);
        tapAt(c -> hitAt(c, false, 4), 8);
        Film.waitTicks(6);
        tapAt(c -> Film.center(Film.fieldOf(c.currentScreen, "create")), 8);
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen
                instanceof io.github.efkrdnz.blocksocial.client.web.WebPageScreen, 200);
        Film.waitTicks(15);
        // The pencil: edit the home page (after the share and gear buttons).
        tapAt(c -> hitAt(c, false, 2), 10);
        Film.waitTicks(8);
        Film.showPointer(false);
        // Clear the starter text and write the page.
        Film.run(() -> ((net.minecraft.client.gui.widget.EditBoxWidget) Film.fieldOf(
                MinecraftClient.getInstance().currentScreen, "box")).setText(""));
        Film.waitTicks(8);
        typeLines("# Alice's Bakery", "Fresh bread every morning by the well.", "## Menu", "- Bread: 2 emeralds",
                "- Cake: 5 emeralds", "- Cookies: 1 emerald");
        Film.waitTicks(8);
        Film.showPointer(true);
        tapAt(c -> Film.center(Film.fieldOf(c.currentScreen, "save")), 10);
        Film.showPointer(false);
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen
                instanceof io.github.efkrdnz.blocksocial.client.web.WebPageScreen, 200);
        Film.waitTicks(55);
        Film.stopRecording();
        Film.signal("done5");
    }

    // ---- S6: Alice taps Bob's name on his post, sees his profile, follows him, then the Following tab ----

    private static void s6Alice() {
        Film.waitSignal("bobposted", 1200);
        Film.run(() -> MinecraftClient.getInstance().setScreen(null));
        Film.waitTicks(10);
        Film.record("S6");
        Film.waitTicks(10);
        Film.run(() -> MinecraftClient.getInstance().setScreen(new FeedScreen(null)));
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen instanceof FeedScreen feed
                && !((List<?>) Film.fieldOf(feed, "posts")).isEmpty(), 200);
        Film.waitTicks(15);
        pointerFrom(0.6, 0.8);
        tapAt(c -> hitAt(c, true, 0), 10);
        Film.waitTicks(30);
        // Follow (after the followers / following counts).
        tapAt(c -> hitAt(c, true, 2), 10);
        Film.waitTicks(25);
        // Back to the feed, then its Following tab.
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            c.setScreen((net.minecraft.client.gui.screen.Screen) Film.fieldOf(c.currentScreen, "parent"));
        });
        Film.waitTicks(12);
        tapAt(c -> hitAt(c, false, 3), 10);
        Film.showPointer(false);
        Film.waitTicks(45);
        Film.stopRecording();
        Film.signal("done6");
    }

    /** Off camera: Bob writes a bio and posts a photo of where he is, so his profile has something on it. */
    private static void bobPrepares() {
        Film.run(() -> MinecraftClient.getInstance().options.hudHidden = true);
        Film.look(() -> MinecraftClient.getInstance().player.getYaw() + 150F, 2, 10);
        Film.waitTicks(4);
        Film.then(c -> {
            Path photo = PhotoStorage.save(ScreenshotRecorder.takeScreenshot(c.getFramebuffer()), PhotoFilter.NONE,
                    PhotoMetadata.capture(c, PhotoFilter.NONE, false, 1F)).join();
            c.options.hudHidden = false;
            var bio = new com.google.gson.JsonObject();
            bio.addProperty("bio", "Farmer and fisher. Best wheat in the village.");
            io.github.efkrdnz.blocksocial.client.net.SocialClient.request("set_bio", bio);
            byte[] png = io.github.efkrdnz.blocksocial.client.blockgram.ComposeScreen.encode(photo);
            var post = new com.google.gson.JsonObject();
            post.addProperty("upload", io.github.efkrdnz.blocksocial.client.net.SocialClient.upload(png));
            post.addProperty("caption", "Harvest day");
            post.add("details", new com.google.gson.JsonObject());
            io.github.efkrdnz.blocksocial.client.net.SocialClient.request("post", post)
                    .whenComplete((json, error) -> {
                        System.out.println("FILM bob posted " + (error == null ? "ok" : error));
                        Film.signalNow("bobposted");
                    });
            return true;
        });
    }
}
