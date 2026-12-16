package io.github.efkrdnz.blockbank.client;

import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/**
 * The cash machine's screen, drawn as a phone-sized terminal: pay emeralds (and emerald blocks)
 * into your account, or take emeralds out.
 */
public class AtmScreen extends AppScreen {
    public static final int ACCENT = 0xFF2C5D8A;
    private final BlockPos pos;
    private TextFieldWidget amountField;
    private String amountText = "";
    private PixelButton deposit;
    private PixelButton withdraw;
    private PixelButton depositAll;
    private Text status;
    private int statusColor = ScrollingAppScreen.MUTED;
    private boolean busy;

    public AtmScreen(BlockPos pos) {
        super(Text.translatable("block.blockbank.atm"), null, ACCENT);
        this.pos = pos;
    }

    @Override
    protected void init() {
        super.init();
        int left = frame.screenLeft() + 4;
        int width = frame.screenWidth() - 8;
        int top = appTop();
        amountField = new TextFieldWidget(textRenderer, left, top + 46, width, 12, Text.translatable("bank.blockbank.amount"));
        amountField.setMaxLength(9);
        amountField.setPlaceholder(Text.translatable("bank.blockbank.amount"));
        amountField.setTextPredicate(text -> text.chars().allMatch(Character::isDigit));
        amountField.setText(amountText);
        amountField.setChangedListener(text -> amountText = text);
        if (frame.modern()) {
            amountField.setDrawsBackground(false);
            amountField.setEditableColor(ModernUi.colors().ink());
            amountField.setDimensionsAndPosition(width - 8, 10, left + 4, amountField.getY() + 2);
        }
        addDrawableChild(amountField);
        setInitialFocus(amountField);
        int half = (width - 3) / 2;
        deposit = new PixelButton(left, top + 63, half, 14);
        withdraw = new PixelButton(left + width - half, top + 63, half, 14);
        depositAll = new PixelButton(left, top + 80, width, 14);
        if (BankClient.available()) {
            BankClient.refresh();
        }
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
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (frame.modern()) ModernIcons.title(ctx, BankClient.APP, titleX(), titleY());
        int left = frame.screenLeft() + 4;
        int width = frame.screenWidth() - 8;
        int top = appTop();
        boolean sky = frame.modern();
        int muted = sky ? ModernUi.colors().muted() : ScrollingAppScreen.MUTED;
        int ink = sky ? ModernUi.colors().ink() : ScrollingAppScreen.TEXT;
        if (sky) {
            ModernUi.round(ctx, left - 2, top + 2, width + 4, 27, 5, BankScreen.accountTint());
            BankScreen.drawField(ctx, amountField);
        }
        if (!BankClient.available()) {
            int y = top + 20;
            for (var line : textRenderer.wrapLines(Text.translatable("bank.blockbank.unavailable"), width)) {
                ctx.drawText(textRenderer, line, left, y, muted, false);
                y += 10;
            }
            return;
        }
        ctx.drawText(textRenderer, Text.translatable("bank.blockbank.balance"), left, top + 5, muted, false);
        String balance = BankClient.known() ? Money.number(BankClient.balance()) : "...";
        ctx.drawText(textRenderer, balance, left + width - textRenderer.getWidth(balance), top + 5, ink, false);
        ctx.drawText(textRenderer, Text.translatable("bank.blockbank.cash"), left, top + 17, muted, false);
        String cash = Money.number(cash());
        ctx.drawText(textRenderer, cash, left + width - textRenderer.getWidth(cash), top + 17, ink, false);
        ctx.drawText(textRenderer, Text.translatable("bank.blockbank.amount"), left, top + 36, ink, false);
        int color = busy ? 0xFF4A4A58 : ACCENT;
        deposit.draw(ctx, textRenderer, Text.translatable("bank.blockbank.deposit"), color, mouseX, mouseY);
        withdraw.draw(ctx, textRenderer, Text.translatable("bank.blockbank.withdraw"), color, mouseX, mouseY);
        depositAll.draw(ctx, textRenderer, Text.translatable("bank.blockbank.deposit_all"), color, mouseX, mouseY);
        if (status != null) {
            int y = top + 100;
            for (var line : textRenderer.wrapLines(status, width)) {
                ctx.drawText(textRenderer, line, left, y, sky ? BankScreen.statusInk(statusColor) : statusColor, false);
                y += 10;
            }
        }
    }

    /** Emeralds the player carries, counting emerald blocks as 9. */
    private long cash() {
        if (client == null || client.player == null) {
            return 0;
        }
        PlayerInventory inventory = client.player.getInventory();
        long total = 0;
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            if (stack.isOf(Items.EMERALD)) {
                total += stack.getCount();
            } else if (stack.isOf(Items.EMERALD_BLOCK)) {
                total += 9L * stack.getCount();
            }
        }
        return total;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && BankClient.available()) {
            String op = deposit.contains(mouseX, mouseY) ? "deposit"
                    : withdraw.contains(mouseX, mouseY) ? "withdraw"
                    : depositAll.contains(mouseX, mouseY) ? "deposit_all" : null;
            if (op != null) {
                PhoneSounds.click();
                run(op);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void run(String op) {
        if (busy) {
            return;
        }
        JsonObject args = new JsonObject();
        args.addProperty("x", pos.getX());
        args.addProperty("y", pos.getY());
        args.addProperty("z", pos.getZ());
        args.addProperty("op", op);
        if (!op.equals("deposit_all")) {
            long amount = Money.parse(amountText);
            if (amount < 0) {
                fail(Text.translatable("bank.blockbank.error.bad_amount"));
                return;
            }
            args.addProperty("amount", amount);
        }
        busy = true;
        status = null;
        BankClient.request("atm", args).whenComplete((json, error) -> {
            busy = false;
            if (error != null) {
                fail(BankException.describe(error));
                return;
            }
            BankClient.takeBalance(json);
            Text moved = Money.text(json.get("moved").getAsLong());
            status = Text.translatable(op.equals("withdraw") ? "bank.blockbank.withdrew" : "bank.blockbank.deposited", moved);
            statusColor = Money.PLUS;
            amountText = "";
            amountField.setText("");
        });
    }

    private void fail(Text message) {
        status = message;
        statusColor = Money.MINUS;
    }

    @Override
    public void tick() {
        // Walking away closes the machine, like a container.
        if (client != null && client.player != null
                && client.player.getPos().squaredDistanceTo(pos.toCenterPos()) > 8 * 8) {
            close();
        }
    }
}
