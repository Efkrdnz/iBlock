package io.github.efkrdnz.blockphone.example;

import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import io.github.efkrdnz.blockphone.client.games.ArcadeApps;
import io.github.efkrdnz.blockphone.client.screen.GamesFolder;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.Text;

public final class GamesCheck {
    private static int checks;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        // Isolate the standalone loader and never use the player's profile.
        var loader = FabricLoader.getInstance();
        var dir = loader.getClass().getDeclaredField("configDir");
        dir.setAccessible(true);
        dir.set(loader, Files.createTempDirectory(Path.of("."), "games-check-"));
        ArcadeApps.register();
        new ExampleApp().onInitializeClient();
        PhoneApp normal = PhoneApps.get(ExampleApp.APP_ID);
        PhoneApp game = PhoneApps.get(ExampleApp.id("timing"));
        var folder = new GamesFolder();
        check(!normal.isGame() && game.isGame(), "opt in");
        check(PhoneApps.get(HomeLayout.FOLDER.id()) == null, "no folder app");
        check(PhoneApps.home().equals(List.of(HomeLayout.FOLDER, normal)), "only folder and Pinger");
        check(HomeLayout.catalog().offHome().equals(List.of(game)), "Get before play");
        check(!HomeLayout.canLaunch(game), "no launch before install");
        var home = new PhoneHomeScreen();
        List<String> classes = List.of("SnakeGame", "BrickBreakerGame", "StackGame",
                "ChessGame", "PebbleGame", "PrismGame");
        check(HomeLayout.games().size() == classes.size(), "bundled games");
        for (int i = 0; i < classes.size(); i++) {
            folder.open();
            for (int n = 0; n < i; n++) folder.move(PhoneNav.RIGHT);
            check(folder.take().open(home).getClass().getSimpleName().equals(classes.get(i)), classes.get(i));
        }
        HomeLayout.add(game);
        HomeLayout.add(game);
        for (String os : List.of("blockphone:iblock", "blockphone:sky")) {
            PhoneSettings.get().operatingSystem = os;
            var tiles = HomeLayout.forLauncher(PhoneApps.home());
            check(tiles.equals(List.of(HomeLayout.FOLDER, normal)), "no duplicate " + os);
            check(HomeLayout.games().size() == classes.size() + 1, "installed once");
            for (int column = 0; column < 3; column++) {
                String expected = classes.get(column + 3);
                folder.open();
                PhoneApp small = folder.click(19 + column * 26, 83, 90, 140);
                folder.open();
                PhoneApp large = folder.click(38 + column * 52, 126, 180, 200);
                check(small == large && large.open(home).getClass().getSimpleName().equals(expected),
                        expected + " on both grids " + os);
            }
            folder.open();
            folder.click(72, 102, 90, 140);
            PhoneApp selected = folder.click(19, 57, 90, 140);
            check(selected == game && selected.open(home) instanceof TimingScreen, "hand grid " + os);
            folder.open();
            folder.click(142, 158, 180, 200);
            check(folder.click(38, 74, 180, 200) == game, "big grid " + os);
            folder.open();
            check(folder.click(0, 0, 90, 140) == null && !folder.active(), "dismiss");
            check(normal.open(home) instanceof PingerScreen, "normal launch");
        }
        HomeLayout.remove(game);
        check(!HomeLayout.games().contains(game) && !HomeLayout.canLaunch(game), "removed");
        boolean[] eligible = {true};
        PhoneApp locked = PhoneApps.builder(ExampleApp.id("locked"), Text.literal("Locked"), game.icon())
                .game().available(() -> eligible[0]).screen(TimingScreen::new).register();
        HomeLayout.add(locked);
        check(HomeLayout.canLaunch(locked), "eligible");
        eligible[0] = false;
        check(!HomeLayout.canLaunch(locked) && !HomeLayout.games().contains(locked), "revoked");
        eligible[0] = true;
        check(HomeLayout.games().contains(locked), "restored");
        for (PhoneApp app : HomeLayout.games()) HomeLayout.remove(app);
        check(PhoneApps.home().equals(List.of(normal)), "hide empty folder");
        HomeLayout.add(game);
        check(HomeLayout.games().equals(List.of(game)), "reinstall");
        HomeLayout.move(HomeLayout.FOLDER, 1);
        check(PhoneApps.home().equals(List.of(normal, HomeLayout.FOLDER)), "folder reorder");
        for (int i = 0; i < 6; i++) {
            var extra = PhoneApps.builder(ExampleApp.id("extra" + i), Text.literal("Extra"), game.icon())
                    .game().screen(TimingScreen::new).register();
            HomeLayout.add(extra);
        }
        folder.open();
        folder.page(1);
        check(folder.take() == PhoneApps.get(ExampleApp.id("extra5")), "second page");
        var profile = PhoneSettings.get();
        profile.home.clear();
        profile.known.clear();
        profile.known.add("blockphone:games");
        check(HomeLayout.games().isEmpty(), "respect legacy removal");
        profile.home.clear();
        profile.home.add("blockphone:games");
        profile.known.clear();
        profile.known.add("blockphone:games");
        check(HomeLayout.games().size() == classes.size() && PhoneApps.home().getFirst() == HomeLayout.FOLDER, "upgrade");
        System.out.println("Games checks passed: " + checks);
    }
}
