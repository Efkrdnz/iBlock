package io.github.efkrdnz.blockbank.film;

import io.github.efkrdnz.blockbank.block.BankBlocks;
import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.film.Film;
import io.github.efkrdnz.film.PhoneSteps;
import io.github.efkrdnz.film.Scenes;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import org.lwjgl.glfw.GLFW;

/** Development only: films BlockBank's clips. FILM_CLIP picks one (B1 by default). */
public class BankFilm implements ClientModInitializer {
    private static final UUID ALEX = UUID.nameUUIDFromBytes("Alex".getBytes());
    private static volatile BlockPos atm;

    @Override
    public void onInitializeClient() {
        Film.start("BankFilm", Scenes.SEED, false, GameMode.SURVIVAL, Difficulty.PEACEFUL, Scenes::calmRules);
        switch (System.getenv().getOrDefault("FILM_CLIP", "B1")) {
            default -> b1();
        }
    }

    /** B1: paying all your emeralds in at an ATM in the village, then the balance on the phone in hand. */
    private static void b1() {
        Scenes.setUp(6000L);
        Film.server(server -> {
            var player = server.getPlayerManager().getPlayerList().get(0);
            Scenes.toVillageStreet(server, player);
            BankData data = BankData.get(server);
            data.names.put(ALEX, "Alex");
            data.markDirty();
            BankServer.change(server, player.getUuid(), 120, "deposit", "", "");
            BankServer.change(server, player.getUuid(), 20, "received", "Alex", "for the iron");
            var inv = player.getInventory();
            inv.clear();
            inv.setStack(0, new ItemStack(PhoneItems.PHONE));
            inv.setStack(1, new ItemStack(Items.EMERALD, 41));
            inv.setStack(2, new ItemStack(Items.EMERALD_BLOCK, 3));
            inv.setStack(3, new ItemStack(Items.IRON_PICKAXE));
            inv.setStack(4, new ItemStack(Items.BREAD, 9));
            inv.selectedSlot = 1;
            // The ATM stands on the street, three blocks ahead.
            BlockPos street = Scenes.streetBlock.up();
            atm = street.offset(Scenes.streetDir, 3);
            player.getServerWorld().setBlockState(atm, BankBlocks.ATM.getDefaultState()
                    .with(HorizontalFacingBlock.FACING, Scenes.streetDir.getOpposite()));
        });
        Film.waitUntil(() -> Scenes.streetStart != null && atm != null, 6000);
        Scenes.waitForWorld();
        Film.look(() -> Scenes.streetDir.asRotation(), 28F, 1);
        Film.key(GLFW.GLFW_KEY_2);
        Film.waitTicks(5);
        Film.record("B1");
        Film.waitTicks(15);
        // Right-click the ATM.
        Film.run(() -> {
            MinecraftClient c = MinecraftClient.getInstance();
            BlockHitResult hit = new BlockHitResult(atm.toCenterPos().offset(Scenes.streetDir.getOpposite(), 0.5),
                    Scenes.streetDir.getOpposite(), atm, false);
            c.interactionManager.interactBlock(c.player, Hand.MAIN_HAND, hit);
            c.player.swingHand(Hand.MAIN_HAND);
        });
        Film.waitTicks(15);
        Film.moveTo(c -> {
            double[] p = Film.center(Film.fieldOf(c.currentScreen, "depositAll"));
            return new double[] {p[0] + 30, p[1] + 40};
        }, 0);
        Film.showPointer(true);
        Film.waitTicks(4);
        Film.tapOn("depositAll", 12);
        Film.waitTicks(35);
        Film.showPointer(false);
        Film.key(GLFW.GLFW_KEY_ESCAPE);
        Film.waitTicks(8);
        // Take the phone out: its Bank app shows the new balance in hand.
        Film.key(GLFW.GLFW_KEY_1);
        Film.waitTicks(14);
        PhoneSteps.selectInHand("bank");
        Film.waitTicks(8);
        Film.key(GLFW.GLFW_KEY_ENTER);
        Film.waitTicks(50);
        Film.quit();
    }
}
