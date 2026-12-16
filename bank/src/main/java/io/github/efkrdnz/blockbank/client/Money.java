package io.github.efkrdnz.blockbank.client;

import net.minecraft.text.Text;

/** How amounts of emeralds are written. */
public final class Money {
    public static final int PLUS = 0xFF5FD38A;
    public static final int MINUS = 0xFFE07A6E;

    private Money() {
    }

    /** "1 emerald", "1,250 emeralds". */
    public static Text text(long amount) {
        return Math.abs(amount) == 1 ? Text.translatable("bank.blockbank.money.one")
                : Text.translatable("bank.blockbank.money", number(amount));
    }

    /** "+5" or "-12": for statements. */
    public static Text signed(long amount) {
        return Text.literal((amount > 0 ? "+" : amount < 0 ? "-" : "") + number(Math.abs(amount)));
    }

    public static String number(long amount) {
        return String.format(java.util.Locale.ROOT, "%,d", amount);
    }

    /** Parses what the player typed; -1 if it isn't a positive whole number. */
    public static long parse(String typed) {
        String digits = typed.replace(",", "").replace(" ", "").strip();
        if (digits.isEmpty() || digits.length() > 9) {
            return -1;
        }
        for (int i = 0; i < digits.length(); i++) {
            if (!Character.isDigit(digits.charAt(i))) {
                return -1;
            }
        }
        long value = Long.parseLong(digits);
        return value > 0 ? value : -1;
    }
}
