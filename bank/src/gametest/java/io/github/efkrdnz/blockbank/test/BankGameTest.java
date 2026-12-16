package io.github.efkrdnz.blockbank.test;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.github.efkrdnz.blockbank.block.BankBlocks;
import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.MerchantScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;

/** Runs on a real server: ./gradlew :bank:runGametest */
public class BankGameTest implements FabricGameTest {
    private static FakePlayer player(TestContext ctx, String name) {
        return FakePlayer.get(ctx.getWorld(), new GameProfile(UUID.randomUUID(), name));
    }

    private static void setBalance(TestContext ctx, ServerPlayerEntity player, long balance) {
        long now = BankData.get(ctx.getWorld().getServer()).balance(player.getUuid());
        BankServer.change(ctx.getWorld().getServer(), player.getUuid(), balance - now, "admin", "", "");
    }

    private static long balance(TestContext ctx, ServerPlayerEntity player) {
        return BankData.get(ctx.getWorld().getServer()).balance(player.getUuid());
    }

    private static int count(ServerPlayerEntity player, Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (stack.isOf(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static MerchantScreenHandler trade(TestContext ctx, ServerPlayerEntity player, TradeOffer... offers) {
        VillagerEntity villager = ctx.spawnEntity(EntityType.VILLAGER, 1, 2, 1);
        // A villager without a job has an empty trade list; give it ours.
        TradeOfferList list = villager.getOffers();
        list.clear();
        list.addAll(java.util.List.of(offers));
        villager.setCustomer(player);
        return new MerchantScreenHandler(1, player.getInventory(), villager);
    }

    private static TradeOffer bread() {
        return new TradeOffer(new TradedItem(Items.EMERALD, 5), new ItemStack(Items.BREAD, 3), 100, 1, 0.05f);
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void phonePaysVillagerFromAccount(TestContext ctx) {
        FakePlayer player = player(ctx, "Buyer");
        setBalance(ctx, player, 12);
        MerchantScreenHandler handler = trade(ctx, player, bread());

        handler.getSlot(0).setStack(new ItemStack(PhoneItems.PHONE));
        ctx.assertTrue(handler.getSlot(2).getStack().isOf(Items.BREAD), "phone with 12 in the bank should offer the bread");

        handler.quickMove(player, 2);
        ctx.assertEquals(7L, balance(ctx, player), "one trade takes 5 emeralds from the account");
        ctx.assertEquals(3, count(player, Items.BREAD), "the bread arrives in the inventory");
        ctx.assertTrue(handler.getSlot(0).getStack().isOf(PhoneItems.PHONE), "the phone stays in the slot");

        handler.quickMove(player, 2);
        ctx.assertEquals(2L, balance(ctx, player), "second trade takes 5 more");
        ctx.assertTrue(handler.getSlot(2).getStack().isEmpty(), "2 emeralds left can't buy another");
        ctx.assertEquals(6, count(player, Items.BREAD), "two trades of bread");

        BankData.Account account = BankData.get(ctx.getWorld().getServer()).account(player.getUuid());
        BankData.Transaction last = account.history.get(account.history.size() - 1);
        ctx.assertEquals("villager", last.kind(), "the statement shows a trade");
        ctx.assertEquals(-5L, last.amount(), "for 5 emeralds");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void phoneCantPayWithoutMoney(TestContext ctx) {
        FakePlayer player = player(ctx, "Broke");
        setBalance(ctx, player, 4);
        MerchantScreenHandler handler = trade(ctx, player, bread());
        handler.getSlot(0).setStack(new ItemStack(PhoneItems.PHONE));
        ctx.assertTrue(handler.getSlot(2).getStack().isEmpty(), "4 emeralds can't pay for 5");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void phoneOnlyPaysForEmeralds(TestContext ctx) {
        FakePlayer player = player(ctx, "Farmer");
        setBalance(ctx, player, 100);
        TradeOffer wheat = new TradeOffer(new TradedItem(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 100, 1, 0.05f);
        MerchantScreenHandler handler = trade(ctx, player, wheat);
        handler.getSlot(0).setStack(new ItemStack(PhoneItems.PHONE));
        ctx.assertTrue(handler.getSlot(2).getStack().isEmpty(), "a phone is not wheat");
        ctx.assertEquals(100L, balance(ctx, player), "nothing charged");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void phonePaysWithSecondItem(TestContext ctx) {
        FakePlayer player = player(ctx, "Reader");
        setBalance(ctx, player, 30);
        // Like the librarian's enchanted book: emeralds and a book.
        TradeOffer book = new TradeOffer(new TradedItem(Items.EMERALD, 10), java.util.Optional.of(new TradedItem(Items.BOOK)),
                new ItemStack(Items.ENCHANTED_BOOK), 100, 1, 0.05f);
        MerchantScreenHandler handler = trade(ctx, player, book);
        handler.getSlot(0).setStack(new ItemStack(PhoneItems.PHONE));
        ctx.assertTrue(handler.getSlot(2).getStack().isEmpty(), "the book is missing");
        handler.getSlot(1).setStack(new ItemStack(Items.BOOK, 2));
        ctx.assertTrue(handler.getSlot(2).getStack().isOf(Items.ENCHANTED_BOOK), "phone + book buys it");
        handler.quickMove(player, 2);
        ctx.assertEquals(20L, balance(ctx, player), "10 emeralds from the account");
        ctx.assertEquals(1, handler.getSlot(1).getStack().getCount(), "one book used");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void pickingAnotherTradeKeepsThePhone(TestContext ctx) {
        FakePlayer player = player(ctx, "Browser");
        setBalance(ctx, player, 50);
        player.getInventory().insertStack(new ItemStack(Items.EMERALD, 10));
        TradeOffer arrows = new TradeOffer(new TradedItem(Items.EMERALD, 1), new ItemStack(Items.ARROW, 16), 100, 1, 0.05f);
        MerchantScreenHandler handler = trade(ctx, player, bread(), arrows);
        handler.getSlot(0).setStack(new ItemStack(PhoneItems.PHONE));
        handler.setRecipeIndex(1);
        handler.switchTo(1);
        ctx.assertTrue(handler.getSlot(0).getStack().isOf(PhoneItems.PHONE), "the phone is back in the slot");
        ctx.assertEquals(10, count(player, Items.EMERALD), "the emeralds stay in the inventory");
        ctx.assertTrue(handler.getSlot(2).getStack().isOf(Items.ARROW), "the arrows are on offer");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void atmPaysInAndOut(TestContext ctx) {
        FakePlayer player = player(ctx, "Saver");
        setBalance(ctx, player, 0);
        BlockPos atm = new BlockPos(2, 1, 2);
        ctx.setBlockState(atm, BankBlocks.ATM);
        BlockPos abs = ctx.getAbsolutePos(atm);
        Vec3d standing = Vec3d.ofCenter(abs).add(1.5, 0, 0);
        player.setPosition(standing);
        player.getInventory().insertStack(new ItemStack(Items.EMERALD, 3));
        player.getInventory().insertStack(new ItemStack(Items.EMERALD_BLOCK, 1));

        atm(ctx, player, abs, "deposit", 5);
        ctx.assertEquals(5L, balance(ctx, player), "paid in 5");
        ctx.assertEquals(7, count(player, Items.EMERALD), "3 loose + a block broken into 9, minus 5... leaves 7 loose");
        ctx.assertEquals(0, count(player, Items.EMERALD_BLOCK), "the block was broken");

        atm(ctx, player, abs, "withdraw", 4);
        ctx.assertEquals(1L, balance(ctx, player), "took out 4");
        ctx.assertEquals(11, count(player, Items.EMERALD), "4 more in the pocket");

        atm(ctx, player, abs, "deposit_all", 0);
        ctx.assertEquals(12L, balance(ctx, player), "paid in everything");
        ctx.assertEquals(0, count(player, Items.EMERALD), "pockets empty");

        refused(ctx, () -> atm(ctx, player, abs, "withdraw", 13), "insufficient");
        player.setPosition(standing.add(20, 0, 0));
        refused(ctx, () -> atm(ctx, player, abs, "withdraw", 1), "no_atm");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sendMoneyToAnotherPlayer(TestContext ctx) {
        FakePlayer alice = player(ctx, "Alice");
        FakePlayer bob = player(ctx, "Bob");
        BankData data = BankData.get(ctx.getWorld().getServer());
        data.names.put(alice.getUuid(), "Alice");
        data.names.put(bob.getUuid(), "Bob");
        setBalance(ctx, alice, 10);
        setBalance(ctx, bob, 0);

        send(alice, bob, 4, "for the wheat");
        ctx.assertEquals(6L, balance(ctx, alice), "Alice paid 4");
        ctx.assertEquals(4L, balance(ctx, bob), "Bob got 4");
        BankData.Transaction got = data.account(bob.getUuid()).history.getLast();
        ctx.assertEquals("received", got.kind(), "Bob's statement");
        ctx.assertEquals("Alice", got.party(), "from Alice");
        ctx.assertEquals("for the wheat", got.note(), "with the note");

        refused(ctx, () -> send(alice, bob, 7, ""), "insufficient");
        refused(ctx, () -> send(alice, alice, 1, ""), "self");
        refused(ctx, () -> send(alice, bob, 0, ""), "bad_amount");
        ctx.assertEquals(6L, balance(ctx, alice), "refused transfers change nothing");
        ctx.complete();
    }

    private static void atm(TestContext ctx, ServerPlayerEntity player, BlockPos pos, String op, long amount) {
        JsonObject args = new JsonObject();
        args.addProperty("x", pos.getX());
        args.addProperty("y", pos.getY());
        args.addProperty("z", pos.getZ());
        args.addProperty("op", op);
        args.addProperty("amount", amount);
        BankServer.forgetCooldowns(player.getUuid());
        BankServer.dispatch(player, "atm", args);
    }

    private static void send(ServerPlayerEntity from, ServerPlayerEntity to, long amount, String note) {
        JsonObject args = new JsonObject();
        args.addProperty("to", to.getUuidAsString());
        args.addProperty("amount", amount);
        args.addProperty("note", note);
        BankServer.forgetCooldowns(from.getUuid());
        BankServer.dispatch(from, "send", args);
    }

    private static void refused(TestContext ctx, Runnable action, String key) {
        try {
            action.run();
        } catch (BankServer.Refused e) {
            ctx.assertEquals(key, e.getMessage(), "refused for the right reason");
            return;
        }
        throw new AssertionError("expected the bank to refuse with " + key);
    }
}
