package io.github.efkrdnz.blockbank.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** One line of the statement: what it was, when, and the amount in green or red. */
public final class Statement {
    public static final int ROW = 22;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM");

    private Statement() {
    }

    public static Text title(JsonObject tx) {
        String party = tx.get("party").getAsString();
        return switch (tx.get("kind").getAsString()) {
            case "deposit" -> Text.translatable("bank.blockbank.tx.deposit");
            case "withdraw" -> Text.translatable("bank.blockbank.tx.withdraw");
            case "sent" -> Text.translatable("bank.blockbank.tx.sent", party);
            case "received" -> Text.translatable("bank.blockbank.tx.received", party);
            case "villager" -> party.isEmpty() ? Text.translatable("bank.blockbank.tx.villager_unknown")
                    : Text.translatable("bank.blockbank.tx.villager", party);
            case "admin" -> Text.translatable("bank.blockbank.tx.admin");
            default -> Text.literal(party);
        };
    }

    /** The note if there is one, else when it happened. */
    public static Text detail(JsonObject tx) {
        String note = tx.get("note").getAsString();
        return note.isEmpty() ? ago(tx.get("time").getAsLong()) : Text.literal("\"" + note + "\"");
    }

    public static void draw(DrawContext ctx, TextRenderer font, JsonObject tx, int left, int y, int width, int text, int muted) {
        long amount = tx.get("amount").getAsLong();
        Text value = Money.signed(amount);
        int valueWidth = font.getWidth(value);
        if (PhoneAppearance.modern()) {
            int color = BankScreen.statusInk(amount >= 0 ? Money.PLUS : Money.MINUS);
            ModernUi.round(ctx, left + 2, y, width - 4, ROW - 1, 4, ModernUi.colors().card());
            ModernUi.round(ctx, left + 4, y + 4, 2, ROW - 9, 1, color);
            ctx.drawText(font, value, left + width - 6 - valueWidth, y + 2, color, false);
            ctx.drawText(font, PhoneText.fit(font, title(tx).getString(), width - 17 - valueWidth),
                    left + 9, y + 2, ModernUi.colors().ink(), false);
            ctx.drawText(font, PhoneText.fit(font, detail(tx).getString(), width - 14),
                    left + 9, y + 11, ModernUi.colors().muted(), false);
            return;
        }
        ctx.drawText(font, value, left + width - 4 - valueWidth, y + 3, amount >= 0 ? Money.PLUS : Money.MINUS, false);
        int room = width - 12 - valueWidth;
        ctx.drawText(font, fit(font, title(tx).getString(), room), left + 4, y + 3, text, false);
        ctx.drawText(font, fit(font, detail(tx).getString(), width - 8), left + 4, y + 12, muted, false);
        ctx.fill(left + 4, y + ROW - 1, left + width - 4, y + ROW, 0x18FFFFFF);
    }

    /** Cuts text to a width, ending in "..." if it was too long. */
    public static String fit(TextRenderer font, String text, int width) {
        if (font.getWidth(text) <= width) {
            return text;
        }
        return font.trimToWidth(text, Math.max(0, width - font.getWidth("..."))) + "...";
    }

    /** Short age, such as "now", "5m ago", "3h ago", then the date. */
    public static Text ago(long millis) {
        long seconds = Math.max(0, (System.currentTimeMillis() - millis) / 1000);
        if (seconds < 60) {
            return Text.translatable("bank.blockbank.time.now");
        }
        if (seconds < 3600) {
            return Text.translatable("bank.blockbank.time.minutes", seconds / 60);
        }
        if (seconds < 86400) {
            return Text.translatable("bank.blockbank.time.hours", seconds / 3600);
        }
        if (seconds < 7 * 86400) {
            return Text.translatable("bank.blockbank.time.days", seconds / 86400);
        }
        return Text.literal(DATE.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())));
    }
}
