package io.github.efkrdnz.blockbank.pay;

import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.village.Merchant;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradedItem;
import org.jetbrains.annotations.Nullable;

/**
 * Paying villagers with the phone. A phone in a trade slot counts as the emeralds that slot
 * asks for, as long as the trading player's account holds enough; when the trade is taken the
 * emeralds come out of the account instead of the slot.
 *
 * <p>{@link TradeOffer} does not know who is trading, so the merchant inventory and the output
 * slot say so through {@link #enter} and {@link #exit} around the vanilla code that checks and
 * takes the payment. The server and the client each keep their own (thread-local) stack: the
 * client only predicts the result slot from the balance its phone last heard, the server
 * decides and charges.
 */
public final class PhonePay {
    /** The balance the client's phone knows. Set by the client entrypoint. */
    public static LongSupplier clientBalance = () -> 0;

    private static final ThreadLocal<Deque<Trader>> TRADERS = ThreadLocal.withInitial(ArrayDeque::new);

    private record Trader(@Nullable PlayerEntity player, @Nullable Merchant merchant) {
    }

    private PhonePay() {
    }

    public static boolean isPhone(ItemStack stack) {
        return stack.isOf(PhoneItems.PHONE);
    }

    public static void enter(@Nullable PlayerEntity player, @Nullable Merchant merchant) {
        TRADERS.get().push(new Trader(player, merchant));
    }

    public static void exit() {
        Deque<Trader> stack = TRADERS.get();
        if (!stack.isEmpty()) {
            stack.pop();
        }
    }

    @Nullable
    private static Trader current() {
        Trader trader = TRADERS.get().peek();
        return trader == null || trader.player() == null ? null : trader;
    }

    /** Whether the phone logic applies to these slots: someone is trading and a phone is in one. */
    public static boolean applies(ItemStack first, ItemStack second) {
        return current() != null && (isPhone(first) || isPhone(second));
    }

    /**
     * Emeralds the phone pays when these slots buy this offer, or -1 if the slots don't
     * buy it at all (wrong items, too few, or a phone where something other than emeralds is asked).
     */
    public static long price(TradeOffer offer, ItemStack first, ItemStack second) {
        long firstCost = slotCost(offer.getFirstBuyItem(), offer.getDisplayedFirstBuyItem().getCount(), first);
        if (firstCost < 0) {
            return -1;
        }
        long secondCost;
        if (offer.getSecondBuyItem().isPresent()) {
            secondCost = slotCost(offer.getSecondBuyItem().get(), offer.getDisplayedSecondBuyItem().getCount(), second);
        } else {
            secondCost = second.isEmpty() ? 0 : -1;
        }
        return secondCost < 0 ? -1 : firstCost + secondCost;
    }

    private static long slotCost(TradedItem wanted, int count, ItemStack given) {
        if (isPhone(given)) {
            return wanted.item().value() == Items.EMERALD ? count : -1;
        }
        return wanted.matches(given) && given.getCount() >= count ? 0 : -1;
    }

    /** Whether the current trader's account holds {@code price} emeralds. */
    public static boolean canAfford(long price) {
        Trader trader = current();
        if (trader == null) {
            return false;
        }
        PlayerEntity player = trader.player();
        if (player.getWorld().isClient()) {
            return clientBalance.getAsLong() >= price;
        }
        return player instanceof ServerPlayerEntity server
                && BankData.get(server.getServer()).balance(server.getUuid()) >= price;
    }

    /** Takes the payment from the current trader's account (server only). Returns false if it couldn't. */
    public static boolean charge(long price) {
        Trader trader = current();
        if (trader == null) {
            return false;
        }
        if (trader.player() instanceof ServerPlayerEntity server) {
            return price == 0 || BankServer.payMerchant(server, price, merchantName(trader.merchant()));
        }
        // The client only predicts; the server sends the real slots back.
        return true;
    }

    private static String merchantName(@Nullable Merchant merchant) {
        return merchant instanceof Entity entity ? entity.getDisplayName().getString() : "";
    }
}
