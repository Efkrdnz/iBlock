package io.github.efkrdnz.blockcasino.client;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockcasino.game.Cards;
import io.github.efkrdnz.blockcasino.game.Deck;
import io.github.efkrdnz.blockcasino.game.Shoe;
import io.github.efkrdnz.blockcasino.server.CasinoServer;
import io.github.efkrdnz.blockcasino.server.Rooms;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import org.lwjgl.glfw.GLFW;

/**
 * Development only: a scripted tour of BlockCasino that clicks through the real screens, saves
 * screenshots in casino/build/demo/screenshots, then quits. ./gradlew :casino:runDemo
 */
public class CasinoDemo implements ClientModInitializer {
    private static final String WORLD = "CasinoDemo" + System.currentTimeMillis();
    private boolean started;
    private int tick = -1;
    private CasinoScreen casino;

    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if ((screen instanceof TitleScreen || screen instanceof AccessibilityOnboardingScreen) && !started) {
                started = true;
                client.options.onboardAccessibility = false;
                client.options.pauseOnLostFocus = false;
                LevelInfo info = new LevelInfo(WORLD, GameMode.CREATIVE, false, Difficulty.PEACEFUL, true,
                        new GameRules(), DataConfiguration.SAFE_MODE);
                client.createIntegratedServerLoader().createAndStart(WORLD, info, new GeneratorOptions(42L, false, false),
                        registries -> registries.get(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .createDimensionsRegistryHolder(),
                        new TitleScreen());
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void click(double x, double y) {
        casino.clickCanvas(x, y, 0);
        casino.releaseCanvas(x, y, 0);
    }

    private void tick(MinecraftClient client) {
        if (client.player == null || client.getServer() == null) {
            return;
        }
        tick++;
        client.getToastManager().clear();
        MinecraftServer server = client.getServer();
        UUID self = client.player.getUuid();
        switch (tick) {
            case 30 -> client.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
            case 40 -> server.execute(() -> setUpWorld(server, self));
            case 80 -> client.setScreen(new PhoneHomeScreen());
            case 95 -> shot(client, "1_home");
            case 100 -> {
                casino = new CasinoScreen(new PhoneHomeScreen());
                client.setScreen(casino);
            }
            case 104 -> shot(client, "2_opening");
            case 130 -> shot(client, "3_lobby");
            // Blackjack: clear the bet, put 25 + 25 on, deal.
            case 135 -> click(122, 114);
            case 145 -> click(318, 211);
            case 147 -> click(64, 211);
            case 149 -> click(64, 211);
            case 155 -> shot(client, "4_blackjack_bet");
            case 160 -> click(386, 211);
            // The dealer's hands, frame by frame through the first cards.
            case 162 -> shot(client, "5a_deal");
            case 163 -> shot(client, "5b_deal");
            case 164 -> shot(client, "5c_deal");
            case 165 -> shot(client, "5d_deal");
            case 167 -> shot(client, "5e_deal");
            case 170 -> shot(client, "5f_deal");
            case 177 -> shot(client, "5_blackjack_dealing");
            case 200 -> shot(client, "6_blackjack_play");
            // Hit: a 4 makes 21; the dealer turns over a 7 and draws a 10.
            case 205 -> click(106, 211);
            case 222 -> shot(client, "7_blackjack_dealer");
            case 270 -> shot(client, "8_blackjack_result");
            // Roulette: 25 on 17, red and the second dozen; 5 on 20 and 14; spin. The wheel says 17.
            case 275 -> casino.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            case 280 -> click(306, 114);
            case 285 -> click(264, 148);
            case 287 -> click(294, 64);
            case 289 -> click(286, 120);
            case 291 -> click(302, 104);
            case 293 -> click(240, 148);
            case 295 -> click(310, 66);
            case 297 -> click(278, 66);
            // Drag a 25 onto the corner of 17, 18, 20 and 21.
            case 298 -> casino.clickCanvas(264, 148, 0);
            case 300 -> casino.pointCanvas(290, 90);
            case 301 -> casino.pointCanvas(302, 56);
            case 303 -> shot(client, "9b_roulette_drag");
            case 305 -> casino.releaseCanvas(302, 56, 0);
            case 307 -> shot(client, "9_roulette_bets");
            case 310 -> click(372, 173);
            case 335 -> shot(client, "10_roulette_spinning");
            case 430 -> shot(client, "11_roulette_result");
            // Tables with friends. Alex invites us to roulette; Sam and Riley have a blackjack table.
            case 432 -> server.execute(() -> setUpFriends(server, self));
            case 435 -> casino.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            case 445 -> shot(client, "13_lobby_friends");
            case 450 -> click(214, 174);
            case 465 -> shot(client, "14_rooms");
            case 466 -> click(114, 176);
            case 468 -> shot(client, "14b_rooms_private");
            case 469 -> click(48, 176);
            case 470 -> click(388, 87);
            case 475 -> server.execute(() -> {
                friend("room_act", sam, "action", "bet", "bet", 50);
                friend("room_act", riley, "action", "bet", "bet", 25);
            });
            case 485 -> click(318, 211);
            case 487 -> click(64, 211);
            case 489 -> click(64, 211);
            case 492 -> shot(client, "15_table_bets");
            case 495 -> click(386, 211);
            case 520 -> shot(client, "16_table_dealing");
            // The dealer shows an ace: Sam says no to insurance, Riley takes it, and so do we not.
            case 545 -> server.execute(() -> {
                friend("room_act", sam, "action", "insure", "take", false);
                friend("room_act", riley, "action", "insure", "take", true);
            });
            case 560 -> shot(client, "16b_table_insurance");
            case 562 -> click(360, 211);
            case 570 -> server.execute(() -> friend("room_act", sam, "action", "hit"));
            case 582 -> shot(client, "17_table_turns");
            case 585 -> server.execute(() -> friend("room_act", riley, "action", "stand"));
            case 597 -> shot(client, "18_table_your_turn");
            // Our eights: split, double the first into 21, stand on 17.
            case 600 -> click(322, 211);
            case 614 -> shot(client, "18b_table_split");
            case 616 -> click(250, 211);
            case 640 -> click(178, 211);
            case 690 -> shot(client, "19_table_result");
            // Up from the table, and over to Alex's wheel.
            case 695 -> casino.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            case 710 -> click(388, 63);
            case 715 -> server.execute(() -> {
                friend("room_act", alex, "action", "bet", "kind", "BLACK", "amount", 50);
                friend("room_act", alex, "action", "bet", "kind", "STRAIGHT", "n", 17, "amount", 10);
                friend("room_act", jo, "action", "bet", "kind", "ODD", "amount", 20);
                friend("room_act", jo, "action", "bet", "kind", "STRAIGHT", "n", 20, "amount", 5);
                friend("room_act", jo, "action", "bet", "kind", "DOZEN", "n", 2, "amount", 25);
            });
            case 720 -> click(264, 148);
            case 722 -> click(294, 66);
            case 725 -> click(286, 120);
            case 728 -> click(270, 104);
            case 737 -> shot(client, "20_roulette_room");
            case 740 -> click(27, 11);
            case 753 -> shot(client, "21_invite");
            case 757 -> casino.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            case 760 -> server.execute(() -> friend("room_act", alex, "action", "spin"));
            case 785 -> shot(client, "22_roulette_room_spinning");
            case 875 -> shot(client, "23_roulette_room_result");
            // Poker: Mia's table, with Leo and Kai. We get pocket kings.
            case 876 -> server.execute(() -> setUpPoker(server));
            case 878 -> casino.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            case 895 -> shot(client, "24_rooms_poker");
            case 900 -> click(388, 87);
            case 909 -> server.execute(() -> {
                friend("room_act", mia, "action", "buyin", "amount", 200);
                friend("room_act", leo, "action", "buyin", "amount", 150);
                friend("room_act", kai, "action", "buyin", "amount", 120);
            });
            case 911 -> shot(client, "25_poker_buy_in");
            case 913 -> click(379, 211);
            case 1030 -> shot(client, "26_poker_your_turn");
            case 1035 -> click(307, 211);
            case 1040 -> server.execute(() -> {
                friend("room_act", mia, "action", "call");
                friend("room_act", leo, "action", "call");
                friend("room_act", kai, "action", "fold");
            });
            case 1075 -> server.execute(() -> friend("room_act", leo, "action", "check"));
            case 1085 -> shot(client, "27_poker_flop");
            case 1090 -> click(267, 211);
            case 1095 -> server.execute(() -> {
                friend("room_act", mia, "action", "fold");
                friend("room_act", leo, "action", "call");
            });
            case 1115 -> server.execute(() -> friend("room_act", leo, "action", "check"));
            case 1120 -> click(89, 211);
            case 1140 -> server.execute(() -> friend("room_act", leo, "action", "raise", "to", 10));
            case 1150 -> shot(client, "28_poker_river");
            case 1155 -> click(89, 211);
            case 1195 -> shot(client, "29_poker_showdown");
            case 1215 -> shot(client, "30_poker_pot");
            // Back at the solo table: eights against an ace. Take insurance, split, double the first.
            case 1217 -> casino.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            case 1221 -> casino.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            case 1223 -> server.execute(() -> CasinoServer.stackShoe(self, Shoe.stacked(Cards.of(8, Cards.SPADES),
                    Cards.of(1, Cards.HEARTS), Cards.of(8, Cards.DIAMONDS), Cards.of(9, Cards.CLUBS), Cards.of(3, Cards.CLUBS),
                    Cards.of(10, Cards.DIAMONDS), Cards.of(13, Cards.SPADES))));
            case 1226 -> click(122, 114);
            case 1236 -> click(386, 211);
            case 1276 -> shot(client, "31_blackjack_insurance");
            case 1278 -> click(282, 211);
            case 1282 -> shot(client, "32_blackjack_eights");
            case 1284 -> click(322, 211);
            case 1298 -> shot(client, "33_blackjack_split");
            case 1300 -> click(250, 211);
            case 1322 -> shot(client, "34_blackjack_second_hand");
            case 1324 -> click(178, 211);
            case 1350 -> shot(client, "35_blackjack_split_dealer");
            case 1375 -> shot(client, "36_blackjack_split_result");
            case 1380 -> {
                client.setScreen(null);
                client.player.getInventory().selectedSlot = 0;
                HandheldPhone.show(new CasinoHandheldView());
            }
            case 1420 -> shot(client, "12_in_hand");
            case 1430 -> client.scheduleStop();
            default -> {
            }
        }
    }

    private void setUpWorld(MinecraftServer server, UUID self) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(self);
        BankServer.change(server, self, 500, "deposit", "", "");
        player.getInventory().setStack(0, new ItemStack(PhoneItems.PHONE));
        player.getServerWorld().setTimeOfDay(6000);
        // A hand worth showing: K 7 against a 6, hit to 21, the dealer busts.
        CasinoServer.stackShoe(self, Shoe.stacked(Cards.of(13, Cards.SPADES), Cards.of(6, Cards.HEARTS),
                Cards.of(7, Cards.DIAMONDS), Cards.of(7, Cards.CLUBS), Cards.of(4, Cards.CLUBS), Cards.of(10, Cards.HEARTS)));
        CasinoServer.wheel = () -> 17;
    }

    private FakePlayer alex;
    private FakePlayer sam;
    private FakePlayer riley;
    private FakePlayer jo;

    private void setUpFriends(MinecraftServer server, UUID self) {
        BankData.get(server).names.put(self, server.getPlayerManager().getPlayer(self).getGameProfile().getName());
        alex = fake(server, "Alex");
        sam = fake(server, "Sam");
        riley = fake(server, "Riley");
        jo = fake(server, "Jo");
        int roulette = friend("room_create", alex, "game", "roulette", "open", false).get("id").getAsInt();
        friend("room_invite", alex, "to", self.toString());
        friend("room_invite", alex, "to", jo.getUuidAsString());
        friend("room_join", jo, "id", roulette);
        int blackjack = friend("room_create", sam, "game", "blackjack", "open", true).get("id").getAsInt();
        friend("room_join", riley, "id", blackjack);
        // Sam 9 7 and hits a 5; Riley K 8 stands; we get 8 8 and split: a 3 then a 10 on the
        // first (doubled), a 9 on the second. The dealer has A 6 and stands.
        Rooms.stackShoe(sam.getUuid(), Shoe.stacked(Cards.of(9, Cards.SPADES), Cards.of(13, Cards.DIAMONDS),
                Cards.of(8, Cards.HEARTS), Cards.of(1, Cards.CLUBS), Cards.of(7, Cards.HEARTS), Cards.of(8, Cards.CLUBS),
                Cards.of(8, Cards.SPADES), Cards.of(6, Cards.DIAMONDS), Cards.of(5, Cards.CLUBS), Cards.of(3, Cards.DIAMONDS),
                Cards.of(10, Cards.SPADES), Cards.of(9, Cards.HEARTS)));
    }

    private FakePlayer mia;
    private FakePlayer leo;
    private FakePlayer kai;

    private void setUpPoker(MinecraftServer server) {
        mia = fake(server, "Mia");
        leo = fake(server, "Leo");
        kai = fake(server, "Kai");
        int id = friend("room_create", mia, "game", "poker", "open", true).get("id").getAsInt();
        friend("room_join", leo, "id", id);
        friend("room_join", kai, "id", id);
        // Dealt from Leo in the small blind: Leo 9 8 of clubs, Kai A 7, us K K, Mia Q J of diamonds.
        // The board K 9 4, 2, 9 gives us kings full and Leo three nines.
        Rooms.stackDeck(mia.getUuid(), Deck.stacked(Cards.of(9, Cards.CLUBS), Cards.of(1, Cards.DIAMONDS),
                Cards.of(13, Cards.HEARTS), Cards.of(12, Cards.DIAMONDS), Cards.of(8, Cards.CLUBS), Cards.of(7, Cards.SPADES),
                Cards.of(13, Cards.SPADES), Cards.of(11, Cards.DIAMONDS), Cards.of(13, Cards.DIAMONDS), Cards.of(9, Cards.DIAMONDS),
                Cards.of(4, Cards.CLUBS), Cards.of(2, Cards.HEARTS), Cards.of(9, Cards.SPADES)));
    }

    private static FakePlayer fake(MinecraftServer server, String name) {
        FakePlayer player = FakePlayer.get(server.getOverworld(), new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
        BankServer.change(server, player.getUuid(), 1_000, "deposit", "", "");
        BankData.get(server).names.put(player.getUuid(), name);
        return player;
    }

    /** A friend does something at the casino, as their app would ask. */
    private static JsonObject friend(String action, ServerPlayerEntity player, Object... args) {
        JsonObject json = new JsonObject();
        for (int i = 0; i < args.length; i += 2) {
            if (args[i + 1] instanceof Number number) {
                json.addProperty((String) args[i], number);
            } else if (args[i + 1] instanceof Boolean bool) {
                json.addProperty((String) args[i], bool);
            } else {
                json.addProperty((String) args[i], String.valueOf(args[i + 1]));
            }
        }
        CasinoServer.forgetCooldowns(player.getUuid());
        try {
            return CasinoServer.dispatch(player, action, json);
        } catch (CasinoServer.Refused e) {
            System.out.println("DEMO refused " + action + ": " + e.getMessage());
            return new JsonObject();
        }
    }

    private static void shot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(),
                message -> System.out.println("DEMO " + message.getString()));
    }
}
