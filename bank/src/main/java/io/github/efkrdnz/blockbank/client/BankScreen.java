package io.github.efkrdnz.blockbank.client;

import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;

/** The Bank app: your balance, Send, how to pay villagers, and the statement. Updates live. */
public class BankScreen extends ScrollingAppScreen {
    public static final int ACCENT = 0xFF1F8A5B;
    private static final int CARD_HEIGHT = 46;
    private static final ItemStack EMERALD = new ItemStack(Items.EMERALD);
    private static final String[] REFRESH = {
            "..ooo.o",
            ".o...oo",
            "o...ooo",
            "o......",
            "o.....o",
            ".o...o.",
            "..ooo..",
    };

    private Text status;

    public BankScreen(Screen parent) {
        super(Text.translatable("app.blockbank.bank"), parent, ACCENT);
        addTitleButton(REFRESH, this::load);
    }

    @Override
    protected void init() {
        super.init();
        load();
    }

    private void load() {
        if (!BankClient.available()) {
            return;
        }
        if (!BankClient.known()) {
            status = Text.translatable("bank.blockbank.loading");
        }
        BankClient.refresh().whenComplete((json, error) -> status = error == null ? null : BankException.describe(error));
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected int titleLeftInset() {
        return frame.modern() ? 14 : 0;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (frame.modern()) ModernIcons.title(ctx, BankClient.APP, titleX(), titleY());
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        if (!BankClient.available()) {
            return drawCentered(ctx, Text.translatable("bank.blockbank.unavailable"), top + 30) + 30;
        }
        int y = top + 4;
        // Balance card.
        int cardLeft = left + 4;
        int cardWidth = width - 8;
        if (frame.modern()) {
            balanceCard(ctx, cardLeft, y, cardWidth, CARD_HEIGHT);
        } else {
            ctx.fill(cardLeft, y, cardLeft + cardWidth, y + CARD_HEIGHT, 0xFF17583D);
            ctx.fill(cardLeft, y, cardLeft + cardWidth, y + 1, 0x30FFFFFF);
        }
        ctx.drawText(textRenderer, Text.translatable("bank.blockbank.balance"), cardLeft + 5, y + 5, 0xFFB8E8CC, false);
        String amount = BankClient.known() ? Money.number(BankClient.balance()) : "...";
        ctx.drawItem(EMERALD, cardLeft + 4, y + 17);
        int scale = textRenderer.getWidth(amount) * 2 <= cardWidth - 28 ? 2 : 1;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(cardLeft + 23, y + (scale == 2 ? 18 : 22), 0);
        ctx.getMatrices().scale(scale, scale, 1);
        ctx.drawText(textRenderer, amount, 0, 0, 0xFFFFFFFF, true);
        ctx.getMatrices().pop();
        ctx.drawText(textRenderer, Text.translatable("bank.blockbank.emeralds"), cardLeft + 5, y + CARD_HEIGHT - 10, 0xFFB8E8CC, false);
        y += CARD_HEIGHT + 5;

        // Send.
        PixelButton send = new PixelButton(left + 4, y, width - 8, 14);
        send.draw(ctx, textRenderer, Text.translatable("bank.blockbank.send"), ACCENT, hovered(send, mouseX, mouseY) ? mouseX : -1, mouseY);
        hit(send.x(), send.y(), send.width(), send.height(), () -> client.setScreen(new RecipientScreen(this)));
        y += 18;

        // How to pay at villagers.
        y += drawWrapped(ctx, Text.translatable("bank.blockbank.pay_hint"), left + 5, y + 2, width - 10, frame.modern() ? ModernUi.colors().muted() : MUTED) + 6;

        y += drawHeading(ctx, Text.translatable("bank.blockbank.activity"), left + 4, y);
        List<JsonObject> history = BankClient.history();
        for (JsonObject tx : history) {
            if (visible(y, Statement.ROW)) {
                Statement.draw(ctx, textRenderer, tx, left, y, width, TEXT, MUTED);
            }
            y += Statement.ROW;
        }
        if (status != null) {
            y += drawCentered(ctx, status, y + 6) + 10;
        } else if (history.isEmpty()) {
            y += drawCentered(ctx, Text.translatable("bank.blockbank.no_activity"), y + 6) + 10;
        }
        return y - top + 4;
    }

    static void balanceCard(DrawContext ctx, int x, int y, int w, int h) {
        ModernUi.round(ctx, x, y, w, h, 7, 0xFF065755);
        int d = h - 6;
        ModernUi.round(ctx, x + w - d - 3, y + 3, d, d, d / 2, 0xFF096762);
        ModernUi.stroke(ctx, x + w - d - 11, y + 3, d, d, d / 2, 0xFF25857B);
        ModernUi.stroke(ctx, x, y, w, h, 7, 0xFF148574);
    }

    static void drawField(DrawContext ctx, TextFieldWidget field) {
        int x = field.getX() - 4;
        int y = field.getY() - 2;
        int width = field.getWidth() + 8;
        ModernUi.round(ctx, x, y, width, 13, 4, ModernUi.colors().card());
        int accent = ModernUi.dark() ? 0xFF51D9BC : 0xFF138579;
        ModernUi.stroke(ctx, x, y, width, 13, 4, field.isFocused() ? accent : ModernUi.colors().line());
    }

    static int accountTint() {
        return ModernUi.dark() ? 0xFF113834 : 0xFFD8F6EE;
    }

    static int statusInk(int color) {
        if (color == Money.MINUS) return ModernUi.dark() ? 0xFFFF93A5 : 0xFFB33347;
        if (color == Money.PLUS) return ModernUi.dark() ? 0xFF66E4B9 : 0xFF006853;
        return ModernUi.colors().muted();
    }

    private boolean hovered(PixelButton button, int mouseX, int mouseY) {
        return hovered(button.x(), button.y(), button.width(), button.height(), mouseX, mouseY);
    }
}
