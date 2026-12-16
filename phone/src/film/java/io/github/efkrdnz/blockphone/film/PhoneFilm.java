package io.github.efkrdnz.blockphone.film;

import io.github.efkrdnz.blockphone.client.BlockPhoneClient;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.film.Film;
import io.github.efkrdnz.film.PhoneSteps;
import io.github.efkrdnz.film.Scenes;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import org.lwjgl.glfw.GLFW;

/** Development only: films BlockPhone's clips. FILM_CLIP picks one (P1 by default). */
public class PhoneFilm implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Film.start("PhoneFilm", Scenes.SEED, false, GameMode.SURVIVAL, Difficulty.PEACEFUL, Scenes::calmRules);
        switch (System.getenv().getOrDefault("FILM_CLIP", "P1")) {
            case "SCOUT" -> scout();
            case "P2" -> p2();
            case "P3" -> p3();
            case "P9" -> p9();
            case "P10" -> p10();
            case "P11" -> p11();
            case "P13" -> p13();
            case "SYNC" -> sync();
            case "FAR" -> far();
            case "P5" -> p5();
            case "P7" -> p7();
            case "P8" -> p8();
            default -> p1();
        }
    }

    /** Shows where the street walk would start for FILM_SEED: films one second there and quits. */
    private static void scout() {
        Scenes.setUp(1000L);
        Film.server(server -> Scenes.toVillageStreet(server, server.getPlayerManager().getPlayerList().get(0)));
        Film.waitUntil(() -> Scenes.streetStart != null, 6000);
        Scenes.waitForWorld();
        Film.record("SCOUT_" + Scenes.SEED);
        Film.waitTicks(20);
        Film.quit();
    }

    /** P1: walking down a village street with the live minimap in hand, then the big phone. */
    private static void p1() {
        Scenes.setUp(1000L);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            var inv = player.getInventory();
            inv.clear();
            inv.setStack(0, new ItemStack(PhoneItems.PHONE));
            inv.setStack(1, new ItemStack(Items.IRON_SWORD));
            inv.setStack(2, new ItemStack(Items.IRON_PICKAXE));
            inv.setStack(3, new ItemStack(Items.BREAD, 12));
            inv.setStack(4, new ItemStack(Items.TORCH, 32));
            inv.selectedSlot = 0;
            Scenes.toVillageStreet(server, player);
        });
        Film.waitUntil(() -> Scenes.streetStart != null, 6000);
        Scenes.waitForWorld();
        Film.record("P1");
        Film.waitTicks(15);
        // On the phone in hand: arrow keys to Maps, then Enter opens the live minimap.
        PhoneSteps.selectInHand("maps");
        Film.waitTicks(8);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(15);
        Film.hold(o -> o.forwardKey, true);
        Film.waitUntil(() -> MinecraftClient.getInstance().player.getPos().distanceTo(Scenes.streetStart)
                >= Math.min(Scenes.streetLength - 2, 18), 110);
        Film.hold(o -> o.forwardKey, false);
        Film.waitTicks(10);
        // Right-click: the big phone opens on the full map.
        Film.run(BlockPhoneClient::openPhone);
        Film.waitTicks(25);
        Film.moveTo(c -> new double[] {PhoneSteps.frame(c).x() + PhoneSteps.frame(c).width() * 0.8,
                PhoneSteps.frame(c).y() + PhoneSteps.frame(c).height() * 0.55}, 0);
        Film.showPointer(true);
        Film.waitTicks(4);
        PhoneSteps.tapHome(14);
        Film.waitTicks(35);
        Film.quit();
    }

    // ---- P2, P9, P3: the camera ----

    /** The phone in hand, then Enter on Camera: its viewfinder on the phone's screen. */
    private static void openCamera() {
        PhoneSteps.selectInHand("camera");
        Film.waitTicks(10);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitUntil(io.github.efkrdnz.blockphone.client.camera.CameraMode::isActive, 100);
    }

    /** The shutter: Enter on the phone in hand. */
    private static void shoot() {
        Film.key(GLFW.GLFW_KEY_ENTER);
    }

    /** Taps the first picture of the gallery open now. */
    private static void tapFirstInGallery(int ticks) {
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen
                instanceof io.github.efkrdnz.blockphone.client.gallery.GalleryScreen, 100);
        Film.waitTicks(8);
        tapFirstCell(ticks);
        Film.waitTicks(6);
        // Once more if the first tap landed while the gallery was still loading.
        Film.then(c -> {
            if (c.currentScreen instanceof io.github.efkrdnz.blockphone.client.gallery.GalleryScreen) {
                System.out.println("FILM gallery tap again");
                tapFirstCell(4);
            }
            return true;
        });
    }

    private static void tapFirstCell(int ticks) {
        PhoneSteps.tapAt(c -> {
            Object gallery = c.currentScreen;
            int x = (int) Film.invoke(gallery, "cellX", new Class<?>[] {int.class}, 0);
            int y = (int) Film.invoke(gallery, "cellY", new Class<?>[] {int.class}, 0);
            int size = (int) Film.invoke(gallery, "cellSize", new Class<?>[0]);
            return new double[] {x + size / 2.0, y + size / 2.0};
        }, ticks);
    }

    /** A villager standing still on the street ahead, looking back at you. */
    private static void villagerAhead(net.minecraft.server.MinecraftServer server, double ahead, double aside) {
        var world = server.getOverworld();
        var dir = Scenes.streetDir;
        var side = dir.rotateYClockwise();
        for (var v : world.getEntitiesByClass(net.minecraft.entity.passive.MerchantEntity.class,
                new net.minecraft.util.math.Box(Scenes.streetBlock).expand(40), e -> true)) {
            v.discard();
        }
        var at = Scenes.streetStart.add(dir.getOffsetX() * ahead + side.getOffsetX() * aside, 0,
                dir.getOffsetZ() * ahead + side.getOffsetZ() * aside);
        var villager = net.minecraft.entity.EntityType.VILLAGER.create(world);
        float yaw = dir.getOpposite().asRotation();
        villager.refreshPositionAndAngles(at.x, Math.floor(Scenes.streetStart.y), at.z, yaw, 0);
        villager.setHeadYaw(yaw);
        villager.setBodyYaw(yaw);
        villager.setAiDisabled(true);
        villager.setVillagerData(villager.getVillagerData()
                .withType(net.minecraft.village.VillagerType.PLAINS)
                .withProfession(net.minecraft.village.VillagerProfession.FARMER).withLevel(2));
        world.spawnEntity(villager);
    }

    private static void streetScene(long time, java.util.function.Consumer<net.minecraft.server.MinecraftServer> extra) {
        Scenes.setUp(time);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            giveBasics(player);
            Scenes.toVillageStreet(server, player);
        });
        Film.waitUntil(() -> Scenes.streetStart != null, 6000);
        Film.server(extra::accept);
        Scenes.waitForWorld();
        Film.look(() -> Scenes.streetDir.asRotation(), 4, 1);
        Film.waitTicks(10);
    }

    /** P2: raise the camera, zoom in on a villager, try two filters, shoot, then the photo in the Gallery. */
    private static void p2() {
        streetScene(12100L, server -> villagerAhead(server, 9, 0));
        Film.record("P2");
        Film.waitTicks(12);
        openCamera();
        Film.waitTicks(12);
        for (int i = 0; i < 6; i++) {
            Film.key(GLFW.GLFW_KEY_UP);
            Film.waitTicks(3);
        }
        Film.waitTicks(10);
        Film.key(GLFW.GLFW_KEY_V);
        Film.waitTicks(16);
        Film.key(GLFW.GLFW_KEY_V);
        Film.waitTicks(16);
        shoot();
        Film.waitTicks(22);
        Film.key(GLFW.GLFW_KEY_G);
        Film.waitTicks(15);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.75}, 0);
        Film.showPointer(true);
        tapFirstInGallery(10);
        Film.showPointer(false);
        Film.waitTicks(40);
        Film.quit();
    }

    /** P9: selfie mode, the arm held out, turning to frame the village behind you, shoot, see it. */
    private static void p9() {
        streetScene(2000L, server -> villagerAhead(server, -5, 1.5));
        Film.record("P9");
        Film.waitTicks(12);
        openCamera();
        Film.waitTicks(12);
        Film.key(GLFW.GLFW_KEY_R);
        Film.waitTicks(15);
        Film.look(() -> Scenes.streetDir.asRotation() - 35, 0, 25);
        Film.waitTicks(6);
        Film.look(() -> Scenes.streetDir.asRotation() + 25, -6, 30);
        Film.waitTicks(6);
        Film.look(() -> Scenes.streetDir.asRotation() + 8, 8, 15);
        Film.waitTicks(10);
        shoot();
        Film.waitTicks(22);
        Film.key(GLFW.GLFW_KEY_G);
        Film.waitTicks(15);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.75}, 0);
        Film.showPointer(true);
        tapFirstInGallery(10);
        Film.showPointer(false);
        Film.waitTicks(40);
        Film.quit();
    }

    /** P3: B for upright video, film a horse galloping up the street, stop, and play it in the Gallery. */
    private static void p3() {
        net.minecraft.entity.passive.HorseEntity[] horse = {null};
        streetScene(3000L, server -> { });
        // Once the world is loaded: a horse spawned earlier can be lost in a chunk reload.
        Film.server(server -> {
            var world = server.getOverworld();
            for (var v : world.getEntitiesByClass(net.minecraft.entity.passive.MerchantEntity.class,
                    new net.minecraft.util.math.Box(Scenes.streetBlock).expand(40), e -> true)) {
                v.discard();
            }
            var start = horseAt(13, -1.6);
            var h = net.minecraft.entity.EntityType.HORSE.create(world);
            h.refreshPositionAndAngles(start.x, start.y, start.z, Scenes.streetDir.getOpposite().asRotation(), 0);
            h.setVariant(net.minecraft.entity.passive.HorseColor.CHESTNUT);
            h.setAiDisabled(true);
            boolean spawned = world.spawnEntity(h);
            horse[0] = h;
            System.out.println("FILM horse spawned " + spawned + " at " + h.getPos());
        });
        Film.waitTicks(20);
        Film.record("P3");
        Film.waitTicks(12);
        openCamera();
        Film.waitTicks(10);
        Film.key(GLFW.GLFW_KEY_B);
        Film.waitTicks(20);
        shoot();
        Film.waitTicks(4);
        // The horse gallops up the street and past on the left; the camera follows it.
        int steps = 48;
        Film.look(() -> Scenes.streetDir.asRotation() - 6, 6, 4);
        Film.look(() -> Scenes.streetDir.asRotation() - 14, 12, steps);
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            Film.server(server -> {
                var at = horseAt(13 - 8.5 * t, -1.6 - 1.2 * t);
                // Look it up again: the chunk may have reloaded since, making a new horse object.
                if (!(server.getOverworld().getEntity(horse[0].getUuid()) instanceof net.minecraft.entity.passive.HorseEntity h)) {
                    System.out.println("FILM horse lost");
                    return;
                }
                float yaw = (float) Math.toDegrees(Math.atan2(-(at.x - h.getX()), at.z - h.getZ()));
                h.setYaw(yaw);
                h.setBodyYaw(yaw);
                h.setHeadYaw(yaw);
                h.updatePositionAndAngles(at.x, at.y, at.z, yaw, 0);
            });
            Film.waitTicks(1);
        }
        Film.waitTicks(8);
        shoot();
        Film.waitTicks(20);
        Film.key(GLFW.GLFW_KEY_G);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.75}, 0);
        Film.showPointer(true);
        tapFirstInGallery(10);
        Film.showPointer(false);
        Film.waitTicks(90);
        Film.quit();
    }

    private static void state(String step) {
        Film.run(() -> {
            var screen = MinecraftClient.getInstance().currentScreen;
            var view = io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.view();
            System.out.println("FILM SYNC " + step + ": screen=" + (screen == null ? "-" : screen.getClass().getSimpleName())
                    + " hand=" + (view == null ? "home" : view.getClass().getSimpleName()));
        });
    }

    private static void openBig() {
        Film.run(io.github.efkrdnz.blockphone.client.BlockPhoneClient::openPhone);
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen != null, 60);
        Film.waitTicks(15);
    }

    /** Checks that the big phone and the phone in hand show the same app, through every way between them. */
    /** The camera looking far away, from high up: left-click photos, held zoom, a video, then the big phone. */
    private static void far() {
        streetScene(6000L, server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            player.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
            player.getAbilities().flying = true;
            player.sendAbilitiesUpdate();
            player.networkHandler.requestTeleport(player.getX(), player.getY() + 30, player.getZ(), player.getYaw(), 0);
        });
        Film.run(() -> MinecraftClient.getInstance().options.getViewDistance().setValue(12));
        Film.waitTicks(200);
        Film.record("FAR");
        openCamera();
        Film.waitTicks(30);
        farState("open");
        Film.tap();
        Film.waitTicks(20);
        farState("left-click photo");
        Film.run(() -> io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.key(
                io.github.efkrdnz.blockphone.client.api.PhoneNav.UP).setPressed(true));
        Film.waitTicks(24);
        Film.run(() -> io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.key(
                io.github.efkrdnz.blockphone.client.api.PhoneNav.UP).setPressed(false));
        Film.waitTicks(15);
        farState("held up");
        Film.tap();
        Film.waitTicks(20);
        farState("zoomed photo");
        Film.key(GLFW.GLFW_KEY_B);
        Film.waitTicks(10);
        Film.tap();
        Film.look(() -> Scenes.streetDir.asRotation() + 60, 2, 60);
        Film.tap();
        Film.waitTicks(40);
        farState("video");
        Film.key(GLFW.GLFW_KEY_B);
        Film.waitTicks(10);
        // The big phone: drag on the picture to aim, tap it to shoot.
        Film.run(io.github.efkrdnz.blockphone.client.BlockPhoneClient::openPhone);
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen
                instanceof io.github.efkrdnz.blockphone.client.camera.CameraScreen, 60);
        Film.waitTicks(15);
        Film.moveTo(c -> {
            var f = PhoneSteps.frame(c);
            return new double[] {f.screenLeft() + f.screenWidth() / 2.0, (f.contentTop() + f.screenBottom()) / 2.0};
        }, 0);
        Film.showPointer(true);
        farState("big phone");
        Film.drag(-60, 0, 30);
        Film.waitTicks(10);
        farState("dragged");
        Film.tap();
        Film.waitTicks(20);
        farState("tapped picture");
        Film.showPointer(false);
        Film.waitTicks(10);
        Film.stopRecording();
        Film.quit();
    }

    private static void farState(String step) {
        Film.run(() -> {
            var p = MinecraftClient.getInstance().player;
            int photos = io.github.efkrdnz.blockphone.client.photo.PhotoStorage.list(
                    io.github.efkrdnz.blockphone.client.photo.PhotoStorage.photosDir()).size();
            System.out.println("FILM FAR " + step + ": photos=" + photos + " zoom=" + io.github.efkrdnz.blockphone.client.api.PhoneLens.zoom()
                    + " yaw=" + Math.round(p.getYaw()) + " screen=" + (MinecraftClient.getInstance().currentScreen == null ? "-"
                    : MinecraftClient.getInstance().currentScreen.getClass().getSimpleName()));
        });
    }

    private static void sync() {
        streetScene(6000L, server -> { });
        Film.record("SYNC");
        PhoneSteps.selectInHand("notes");
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(10);
        state("1 notes in hand");
        openBig();
        state("2 right-click: notes big");
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(15);
        state("3 esc: notes in hand");
        openBig();
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.5, c.getWindow().getScaledHeight() * 0.7}, 0);
        Film.showPointer(true);
        PhoneSteps.tapHome(8);
        Film.waitTicks(15);
        state("4 home button: home big");
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(15);
        state("5 esc: home in hand");
        openBig();
        // Games: third row, middle.
        PhoneSteps.tapAt(c -> {
            var f = PhoneSteps.frame(c);
            return new double[] {f.screenLeft() + f.screenWidth() * 0.5, f.contentTop() + 18 + 2 * 48};
        }, 10);
        Film.waitTicks(20);
        state("6 tap games: games big");
        Film.showPointer(false);
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(20);
        state("7 esc: games in hand");
        openBig();
        state("8 right-click: games big");
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(15);
        Film.key(GLFW.GLFW_KEY_BACKSPACE);
        Film.waitTicks(15);
        state("9 backspace: home in hand");
        openBig();
        state("10 right-click: home big");
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(15);
        Film.quit();
    }

    /** P13: an app with no hand view (Games) shows small in hand; Enter lifts it to play, Escape puts it back. */
    private static void p13() {
        streetScene(6000L, server -> { });
        Film.record("P13");
        Film.waitTicks(15);
        PhoneSteps.selectInHand("games");
        Film.waitTicks(8);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(50);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen
                instanceof io.github.efkrdnz.blockphone.client.screen.PhoneScreen, 60);
        Film.waitTicks(40);
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(40);
        Film.key(GLFW.GLFW_KEY_BACKSPACE);
        Film.waitTicks(25);
        Film.quit();
    }

    /** P11: right-click lifts the phone in hand up to the face, and it becomes the big phone. */
    private static void p11() {
        streetScene(6000L, server -> villagerAhead(server, 7, 1));
        Film.record("P11");
        Film.waitTicks(20);
        Film.run(io.github.efkrdnz.blockphone.client.BlockPhoneClient::openPhone);
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen
                instanceof io.github.efkrdnz.blockphone.client.screen.PhoneScreen, 60);
        Film.waitTicks(25);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.75}, 0);
        Film.showPointer(true);
        // The first app on the home screen, then home.
        PhoneSteps.tapAt(c -> {
            var f = PhoneSteps.frame(c);
            return new double[] {f.screenLeft() + f.screenWidth() * 0.17, f.contentTop() + 18};
        }, 12);
        Film.waitTicks(30);
        PhoneSteps.tapHome(10);
        Film.waitTicks(20);
        Film.showPointer(false);
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(25);
        Film.quit();
    }

    /**
     * P10: the camera in one hand and a torch in the other, walking while it films; then
     * right-click for the big camera, flip to the front camera and sideways with its buttons.
     */
    private static void p10() {
        streetScene(13200L, server -> {
            villagerAhead(server, 9, 0);
            var player = server.getPlayerManager().getPlayerList().get(0);
            player.getInventory().offHand.set(0, new ItemStack(net.minecraft.item.Items.TORCH));
        });
        Film.record("P10");
        Film.waitTicks(12);
        openCamera();
        Film.waitTicks(15);
        Film.key(GLFW.GLFW_KEY_B);
        Film.waitTicks(15);
        shoot();
        Film.hold(o -> o.forwardKey, true);
        Film.look(() -> Scenes.streetDir.asRotation() - 25, 0, 30);
        Film.look(() -> Scenes.streetDir.asRotation() + 10, -4, 30);
        Film.hold(o -> o.forwardKey, false);
        shoot();
        Film.waitTicks(25);
        Film.run(io.github.efkrdnz.blockphone.client.BlockPhoneClient::openPhone);
        Film.waitUntil(() -> MinecraftClient.getInstance().currentScreen
                instanceof io.github.efkrdnz.blockphone.client.camera.CameraScreen, 60);
        Film.waitTicks(15);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.75}, 0);
        Film.showPointer(true);
        // The flip button, bottom right of the phone's screen.
        PhoneSteps.tapAt(c -> {
            var f = PhoneSteps.frame(c);
            double s = f.screenWidth() / 90.0;
            return new double[] {f.screenLeft() + 79 * s, f.screenBottom() - 8 * s};
        }, 12);
        Film.waitTicks(30);
        // PHOTO, then the 9:16 button turns it sideways.
        PhoneSteps.tapAt(c -> {
            var f = PhoneSteps.frame(c);
            int cx = f.screenLeft() + f.screenWidth() / 2;
            double s = f.screenWidth() / 90.0;
            return new double[] {cx - 6 * s, f.screenBottom() - 19 * s};
        }, 10);
        Film.waitTicks(12);
        Film.key(GLFW.GLFW_KEY_O);
        Film.waitTicks(25);
        Film.key(GLFW.GLFW_KEY_SPACE);
        Film.waitTicks(25);
        Film.showPointer(false);
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(30);
        Film.look(() -> Scenes.streetDir.asRotation() + 40, 0, 30);
        Film.waitTicks(20);
        Film.quit();
    }

    /** A point on the street: blocks ahead of the start, and to the right (negative: left). */
    private static net.minecraft.util.math.Vec3d horseAt(double ahead, double aside) {
        var dir = Scenes.streetDir;
        var side = dir.rotateYClockwise();
        return Scenes.streetStart.add(dir.getOffsetX() * ahead + side.getOffsetX() * aside, 0,
                dir.getOffsetZ() * ahead + side.getOffsetZ() * aside).withAxis(net.minecraft.util.math.Direction.Axis.Y,
                Math.floor(Scenes.streetStart.y));
    }

    private static void giveBasics(net.minecraft.server.network.ServerPlayerEntity player) {
        var inv = player.getInventory();
        inv.clear();
        inv.setStack(0, new ItemStack(PhoneItems.PHONE));
        inv.selectedSlot = 0;
    }

    // ---- P5: paint on a sunset photo: a smiling sun, an orange sky, save ----

    /** The middle of the n-th button of the paint screen (top bar, tools, then the 16 colours). */
    private static double[] paintButton(MinecraftClient c, int n) {
        Object hit = ((java.util.List<?>) Film.fieldOf(c.currentScreen, "hits")).get(n);
        return Film.center(Film.fieldOf(hit, "box"));
    }

    /** A point of the picture (fractions of its width and height) on screen. */
    private static double[] onPicture(MinecraftClient c, double fx, double fy) {
        Object screen = c.currentScreen;
        Object canvas = Film.fieldOf(screen, "canvas");
        int w = (int) Film.fieldOf(canvas, "width");
        int h = (int) Film.fieldOf(canvas, "height");
        double s = (double) Film.invoke(screen, "scale", new Class<?>[0]);
        double x = (double) Film.invoke(screen, "pictureX", new Class<?>[0]);
        double y = (double) Film.invoke(screen, "pictureY", new Class<?>[0]);
        return new double[] {x + fx * w * s, y + fy * h * s};
    }

    /** Points on a circle round (cx, cy) on the picture, from one angle to another (degrees, 0 = right, 90 = down). */
    private static double[][] arc(MinecraftClient c, double cx, double cy, double r, double from, double to, int n) {
        Object canvas = Film.fieldOf(c.currentScreen, "canvas");
        double aspect = (int) Film.fieldOf(canvas, "width") / (double) (int) Film.fieldOf(canvas, "height");
        double[][] points = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(from + (to - from) * i / n);
            points[i] = onPicture(c, cx + r * Math.cos(a) / aspect, cy + r * Math.sin(a));
        }
        return points;
    }

    private static void p5() {
        Scenes.setUp(12600L);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            giveBasics(player);
            Scenes.toVillageStreet(server, player);
        });
        Film.waitUntil(() -> Scenes.streetStart != null, 6000);
        Scenes.waitForWorld();
        Film.look(() -> Scenes.streetDir.asRotation(), -6, 10);
        PhoneSteps.takePhoto();
        Film.record("P5");
        Film.waitTicks(10);
        Film.run(() -> MinecraftClient.getInstance().setScreen(
                io.github.efkrdnz.blockphone.client.paint.PaintScreen.photo(null, PhoneSteps.lastPhoto)));
        Film.waitUntil(() -> Film.fieldOf(MinecraftClient.getInstance().currentScreen, "canvas") != null, 200);
        Film.waitTicks(12);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.7}, 0);
        Film.showPointer(true);
        // Big: the picture over the whole window.
        PhoneSteps.tapAt(c -> paintButton(c, 1), 8);
        Film.waitTicks(10);
        // A thick yellow sun, up in the sky on the right.
        PhoneSteps.tapAt(c -> paintButton(c, 8), 8);
        Film.waitTicks(3);
        PhoneSteps.tapAt(c -> paintButton(c, 8), 3);
        Film.waitTicks(3);
        PhoneSteps.tapAt(c -> paintButton(c, 9 + 7), 8);
        Film.waitTicks(4);
        Film.dragPath(c -> arc(c, 0.76, 0.22, 0.12, -90, 270, 24), 1);
        Film.waitTicks(6);
        // A face, in black and a thinner brush.
        PhoneSteps.tapAt(c -> paintButton(c, 9 + 3), 8);
        Film.waitTicks(3);
        PhoneSteps.tapAt(c -> paintButton(c, 7), 4);
        Film.waitTicks(3);
        PhoneSteps.tapAt(c -> onPicture(c, 0.76 - 0.022, 0.19), 8);
        Film.waitTicks(3);
        PhoneSteps.tapAt(c -> onPicture(c, 0.76 + 0.022, 0.19), 4);
        Film.waitTicks(3);
        Film.dragPath(c -> arc(c, 0.76, 0.22, 0.06, 20, 160, 8), 1);
        Film.waitTicks(6);
        // The bucket fills the sky orange.
        PhoneSteps.tapAt(c -> paintButton(c, 5), 8);
        Film.waitTicks(3);
        PhoneSteps.tapAt(c -> paintButton(c, 9 + 6), 6);
        Film.waitTicks(3);
        PhoneSteps.tapAt(c -> onPicture(c, 0.3, 0.06), 8);
        Film.waitTicks(10);
        PhoneSteps.tapAt(c -> paintButton(c, 2), 10);
        Film.showPointer(false);
        Film.waitTicks(40);
        Film.quit();
    }

    // ---- P7: the flashlight in a dark cave at night ----

    private static void p7() {
        Scenes.setUp(18000L);
        Film.run(() -> MinecraftClient.getInstance().options.getGamma().setValue(0.0));
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            giveBasics(player);
            player.getInventory().setStack(1, new ItemStack(Items.IRON_PICKAXE));
            player.getInventory().setStack(2, new ItemStack(Items.TORCH, 16));
            buildCave(server.getOverworld(), player);
        });
        Film.waitTicks(40);
        Scenes.waitForWorld();
        Film.record("P7");
        Film.waitTicks(30);
        PhoneSteps.selectInHand("flashlight");
        Film.waitTicks(10);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(15);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(20);
        Film.hold(o -> o.forwardKey, true);
        Film.waitTicks(28);
        Film.hold(o -> o.forwardKey, false);
        Film.look(-50F, 10, 25);
        Film.waitTicks(8);
        Film.look(45F, 25, 35);
        Film.waitTicks(8);
        Film.look(5F, -15, 25);
        Film.waitTicks(20);
        Film.quit();
    }

    /** A dark stone tunnel deep underground, with ores in the walls and a wider cave at the end. */
    private static void buildCave(net.minecraft.server.world.ServerWorld world, net.minecraft.server.network.ServerPlayerEntity player) {
        net.minecraft.util.math.BlockPos base = new net.minecraft.util.math.BlockPos(player.getBlockX(), 20, player.getBlockZ());
        var random = net.minecraft.util.math.random.Random.create(7);
        for (var p : net.minecraft.util.math.BlockPos.iterate(base.add(-7, -2, -3), base.add(7, 7, 26))) {
            world.setBlockState(p, net.minecraft.block.Blocks.STONE.getDefaultState(), 2);
        }
        for (var p : net.minecraft.util.math.BlockPos.iterate(base.add(-1, 0, 0), base.add(1, 2, 24))) {
            world.setBlockState(p, net.minecraft.block.Blocks.AIR.getDefaultState(), 2);
        }
        for (var p : net.minecraft.util.math.BlockPos.iterate(base.add(-5, 0, 12), base.add(5, 4, 24))) {
            int dx = p.getX() - base.getX();
            int dy = p.getY() - base.getY();
            int dz = p.getZ() - base.getZ();
            // A rounded cave: less room at the edges and up high.
            if (Math.abs(dx) + Math.max(0, dy - 1) * 2 + Math.max(0, Math.abs(dz - 18) - 4) <= 6) {
                world.setBlockState(p, net.minecraft.block.Blocks.AIR.getDefaultState(), 2);
            }
        }
        // Ores, gravel and tuff on the walls, floor and ceiling.
        net.minecraft.block.BlockState[] wall = {
                net.minecraft.block.Blocks.COAL_ORE.getDefaultState(), net.minecraft.block.Blocks.IRON_ORE.getDefaultState(),
                net.minecraft.block.Blocks.COPPER_ORE.getDefaultState(), net.minecraft.block.Blocks.GRAVEL.getDefaultState(),
                net.minecraft.block.Blocks.ANDESITE.getDefaultState(), net.minecraft.block.Blocks.TUFF.getDefaultState(),
                net.minecraft.block.Blocks.LAPIS_ORE.getDefaultState()};
        for (var p : net.minecraft.util.math.BlockPos.iterate(base.add(-6, -1, -1), base.add(6, 5, 25))) {
            if (world.getBlockState(p).isOf(net.minecraft.block.Blocks.STONE) && random.nextInt(9) == 0) {
                boolean open = false;
                for (var d : net.minecraft.util.math.Direction.values()) {
                    open |= world.getBlockState(p.offset(d)).isAir();
                }
                if (open) {
                    world.setBlockState(p, wall[random.nextInt(wall.length)], 2);
                }
            }
        }
        world.setBlockState(base.add(-3, 0, 21), net.minecraft.block.Blocks.DIAMOND_ORE.getDefaultState(), 2);
        world.setBlockState(base.add(-4, 1, 20), net.minecraft.block.Blocks.DIAMOND_ORE.getDefaultState(), 2);
        world.setBlockState(base.add(2, 0, 22), net.minecraft.block.Blocks.CHEST.getDefaultState(), 2);
        world.setBlockState(base.add(1, 0, 6), net.minecraft.block.Blocks.COBWEB.getDefaultState(), 2);
        world.setBlockState(base.add(-1, 2, 10), net.minecraft.block.Blocks.COBWEB.getDefaultState(), 2);
        player.networkHandler.requestTeleport(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0, 5);
    }

    // ---- P8: a note: write it, pin it, turn it into a book ----

    private static void p8() {
        Scenes.setUp(6000L);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            giveBasics(player);
            player.getInventory().setStack(8, new ItemStack(Items.BOOK, 3));
            Scenes.toVillageStreet(server, player);
        });
        Film.waitUntil(() -> Scenes.streetStart != null, 6000);
        Scenes.waitForWorld();
        Film.record("P8");
        Film.waitTicks(10);
        Film.run(() -> MinecraftClient.getInstance().setScreen(new io.github.efkrdnz.blockphone.client.notes.NotesScreen(null)));
        Film.waitTicks(12);
        Film.moveTo(c -> new double[] {c.getWindow().getScaledWidth() * 0.6, c.getWindow().getScaledHeight() * 0.7}, 0);
        Film.showPointer(true);
        PhoneSteps.tapAt(c -> PhoneSteps.titleButton(c, 0), 10);
        Film.waitTicks(8);
        Film.showPointer(false);
        String[] lines = {"Base to-do", "- 12 iron for the hopper", "- Find diamonds below y -50", "- Build a bridge to the village",
                "- Feed the cats!"};
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                Film.key(GLFW.GLFW_KEY_ENTER);
                Film.waitTicks(2);
            }
            Film.type(lines[i], 1);
        }
        Film.waitTicks(8);
        Film.showPointer(true);
        // Pin it, then make it a written book.
        PhoneSteps.tapAt(c -> PhoneSteps.titleButton(c, 2), 10);
        Film.waitTicks(14);
        PhoneSteps.tapAt(c -> PhoneSteps.titleButton(c, 1), 8);
        Film.waitTicks(22);
        Film.showPointer(false);
        // The book is in the hotbar: hold it and read it.
        Film.run(() -> MinecraftClient.getInstance().setScreen(null));
        Film.waitTicks(10);
        Film.key(GLFW.GLFW_KEY_2);
        Film.waitTicks(15);
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            ItemStack book = c.player.getInventory().getStack(1);
            c.setScreen(new net.minecraft.client.gui.screen.ingame.BookScreen(
                    net.minecraft.client.gui.screen.ingame.BookScreen.Contents.create(book)));
        });
        Film.waitTicks(50);
        Film.quit();
    }
}
