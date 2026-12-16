package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockcasino.game.Cards;
import io.github.efkrdnz.blockcasino.game.Shoe;
import io.github.efkrdnz.blockcasino.server.CasinoServer;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.film.Film;
import io.github.efkrdnz.film.Scenes;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;

/** Development only: films BlockCasino's clips. FILM_CLIP picks one (C1 by default). */
public class CasinoFilm implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Film.start("CasinoFilm", Scenes.SEED, true, GameMode.SURVIVAL, Difficulty.PEACEFUL, Scenes::calmRules);
        switch (System.getenv().getOrDefault("FILM_CLIP", "C1")) {
            default -> c1();
        }
    }

    /** Where a point of the casino's canvas is on screen. */
    private static double[] canvas(MinecraftClient client, double x, double y) {
        Object screen = client.currentScreen;
        float scale = (float) Film.invoke(screen, "scale", new Class<?>[0]);
        float left = (float) Film.invoke(screen, "canvasX", new Class<?>[0]);
        float top = (float) Film.invoke(screen, "canvasY", new Class<?>[0]);
        return new double[] {left + x * scale, top + y * scale};
    }

    private static void tapCanvas(double x, double y, int moveTicks) {
        Film.moveTo(c -> canvas(c, x, y), moveTicks);
        Film.waitTicks(2);
        Film.tap();
    }

    /** C1: a hand of blackjack against the villager dealer, who busts. */
    private static void c1() {
        Scenes.setUp(6000L);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            BankServer.change(server, player.getUuid(), 500, "deposit", "", "");
            player.getInventory().setStack(0, new ItemStack(PhoneItems.PHONE));
            // K 7 against a 6; hit a 4 to make 21; the dealer turns over a 7 and draws a 10.
            CasinoServer.stackShoe(player.getUuid(), Shoe.stacked(Cards.of(13, Cards.SPADES), Cards.of(6, Cards.HEARTS),
                    Cards.of(7, Cards.DIAMONDS), Cards.of(7, Cards.CLUBS), Cards.of(4, Cards.CLUBS),
                    Cards.of(10, Cards.HEARTS)));
        });
        Film.waitTicks(60);
        Film.run(() -> MinecraftClient.getInstance().setScreen(new CasinoScreen(new PhoneHomeScreen())));
        Film.waitTicks(50);
        Film.moveTo(c -> canvas(c, 214, 190), 0);
        Film.showPointer(true);
        Film.record("C1");
        Film.waitTicks(10);
        tapCanvas(122, 114, 12);   // the blackjack table
        Film.waitTicks(18);
        tapCanvas(318, 211, 10);   // clear the bet
        Film.waitTicks(4);
        tapCanvas(64, 211, 10);    // 25
        Film.waitTicks(4);
        tapCanvas(64, 211, 2);     // and 25 more
        Film.waitTicks(6);
        tapCanvas(386, 211, 14);   // Deal
        Film.waitTicks(48);
        tapCanvas(142, 211, 12);   // Hit: 21
        Film.waitTicks(80);
        Film.quit();
    }
}
