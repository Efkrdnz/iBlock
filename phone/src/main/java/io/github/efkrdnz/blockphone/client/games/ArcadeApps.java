package io.github.efkrdnz.blockphone.client.games;

import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Keep the original score keys as the app paths. */
public final class ArcadeApps {
    private record Game(String key, Function<Screen, Screen> open) {
        Identifier id() {
            return Identifier.of("blockphone", key);
        }
    }

    private static final List<Game> GAMES = List.of(
            new Game("snake", SnakeGame::new),
            new Game("bricks", BrickBreakerGame::new),
            new Game("stack", StackGame::new),
            new Game("chess", ChessGame::new),
            new Game("pebble", PebbleGame::new),
            new Game("prism", PrismGame::new));

    private ArcadeApps() {
    }

    public static boolean builtIn(Identifier id) {
        return GAMES.stream().anyMatch(game -> game.id().equals(id));
    }

    public static void register() {
        for (Game game : GAMES) {
            String title = "games.blockphone." + game.key();
            PhoneApps.builder(game.id(), Text.translatable(title),
                            Identifier.of("blockphone", "textures/gui/app/" + game.key() + ".png"))
                    .game()
                    .description(Text.translatable(title + ".how"))
                    .screen(game.open())
                    .register();
        }
    }
}
