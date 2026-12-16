package io.github.efkrdnz.blocksocial.client.ui;

import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** A text field with a send button, along the bottom of a phone screen. */
public final class InputBar {
    public static final int HEIGHT = 18;
    private static final int SKY_HEIGHT = 24;
    public final TextFieldWidget field;
    public final PixelButton send;
    /** Optional attachment menu button to the left of the field. */
    @Nullable
    public final PixelButton attach;

    public InputBar(TextRenderer font, int left, int right, int bottom, int maxLength, Text placeholder) {
        this(font, left, right, bottom, maxLength, placeholder, false);
    }

    public InputBar(TextRenderer font, int left, int right, int bottom, int maxLength, Text placeholder, boolean withAttach) {
        if (withAttach && PhoneAppearance.modern()) {
            attach = new PixelButton(left + 4, bottom - 21, 18, 18);
            send = new PixelButton(right - 21, bottom - 20, 16, 16);
            field = SocialStyle.field(font, left + 28, bottom - 18, right - left - 47, 12, placeholder, false);
            field.setMaxLength(maxLength);
            field.setPlaceholder(placeholder);
            return;
        }
        int sendWidth = 14;
        int fieldLeft = left + 3 + (withAttach ? sendWidth + 3 : 0);
        field = SocialStyle.field(font, fieldLeft, bottom - 15, right - fieldLeft - sendWidth - 5, 12, placeholder);
        field.setMaxLength(maxLength);
        field.setPlaceholder(placeholder);
        send = new PixelButton(right - sendWidth - 3, bottom - 15, sendWidth, 12);
        attach = withAttach ? new PixelButton(left + 3, bottom - 15, sendWidth, 12) : null;
    }

    public int height() {
        return attach != null && PhoneAppearance.modern() ? SKY_HEIGHT : HEIGHT;
    }

    /** The text and voice controls share one outline. The field itself only paints the text and caret. */
    public void drawMessage(DrawContext ctx, int left, int right, int bottom, int mouseX, int mouseY,
                            boolean sending, boolean microphone) {
        var colors = ModernUi.colors();
        int bg = ModernUi.dark() ? colors.bg() : colors.card();
        ctx.fill(left, bottom - SKY_HEIGHT, right, bottom, bg);
        int y = bottom - 21;
        int grey = ModernUi.dark() ? 0xFF303138 : 0xFFECECF0;
        ModernUi.round(ctx, left + 4, y, 18, 18, 9, !sending && attach.contains(mouseX, mouseY) ? colors.hover() : grey);
        SkySocialGlyphs.PLUS.draw(ctx, left + 8, y + 4, 10, sending ? colors.muted() : colors.ink());
        int x = left + 25;
        ModernUi.stroke(ctx, x, y, right - x - 4, 18, 9, ModernUi.dark() ? 0xFF484951 : 0xFFD4D5DB);
        int sx = send.x();
        int sy = send.y();
        boolean hover = send.contains(mouseX, mouseY);
        if (sending) {
            for (int i = 0; i < 3; i++) ModernUi.round(ctx, sx + 3 + 4 * i, sy + 7, 2, 2, 1, colors.muted());
        } else if (microphone) {
            SkySocialGlyphs.MICROPHONE.draw(ctx, sx + 2, sy + 2, 12, hover ? colors.blue() : colors.muted());
        } else if (!field.getText().isBlank()) {
            ModernUi.round(ctx, sx + 1, sy + 1, 14, 14, 7, hover ? ModernUi.ACTION : 0xFF0079F4);
            SkySocialGlyphs.SEND.draw(ctx, sx + 3, sy + 3, 10, 0xFFFFFFFF);
        }
    }

    public void draw(DrawContext ctx, TextRenderer font, int left, int right, int bottom, int accent, int mouseX, int mouseY) {
        draw(ctx, font, left, right, bottom, accent, mouseX, mouseY, false);
    }

    public void draw(DrawContext ctx, TextRenderer font, int left, int right, int bottom, int accent, int mouseX, int mouseY,
                     boolean sending) {
        if (PhoneAppearance.modern()) {
            ctx.fill(left, bottom - HEIGHT, right, bottom, ModernUi.colors().bg());
            ctx.fill(left, bottom - HEIGHT, right, bottom - HEIGHT + 1, ModernUi.colors().line());
            if (attach != null) {
                ModernUi.round(ctx, attach.x(), attach.y(), 14, 12, 6,
                        !sending && attach.contains(mouseX, mouseY) ? ModernUi.colors().hover() : ModernUi.colors().tint());
                SocialIcons.draw(ctx, SocialIcons.PLUS, attach.x() + 4, attach.y() + 3, sending ? ModernUi.colors().muted() : ModernUi.colors().blue(), 0);
            }
            int sx = send.x() + 7;
            int sy = send.y() + 6;
            ModernUi.round(ctx, sx - 6, sy - 6, 12, 12, 6,
                    sending ? ModernUi.colors().muted() : send.contains(mouseX, mouseY) ? 0xFF0549B5 : ModernUi.ACTION);
            if (sending) {
                ctx.drawText(font, "...", sx - 3, sy - 5, ModernUi.colors().card(), false);
            } else {
                ctx.fill(sx - 1, sy - 3, sx + 1, sy + 4, SocialScreen.TEXT);
                for (int i = 0; i < 3; i++) {
                    ctx.fill(sx - 2 - i, sy - 2 + i, sx + 2 + i, sy - 1 + i, SocialScreen.TEXT);
                }
            }
            return;
        }
        ctx.fill(left, bottom - HEIGHT, right, bottom, 0xFF101018);
        ctx.fill(left, bottom - HEIGHT, right, bottom - HEIGHT + 1, 0x30FFFFFF);
        send.draw(ctx, font, Text.literal(sending ? "..." : ">"), sending ? 0xFF505060 : accent,
                sending ? -1 : mouseX, mouseY);
        if (attach != null) {
            attach.draw(ctx, font, Text.empty(), 0xFF3A3A48, sending ? -1 : mouseX, mouseY);
            SocialIcons.draw(ctx, SocialIcons.PLUS, attach.x() + 4, attach.y() + 3, sending ? SocialScreen.MUTED : 0xFFE8E8F0, 0);
        }
    }

    /** A little picture (frame, sun and hill), 8 wide and 8 tall. */
    public static void drawPicture(DrawContext ctx, int x, int y, int color) {
        ctx.fill(x, y, x + 8, y + 1, color);
        ctx.fill(x, y + 7, x + 8, y + 8, color);
        ctx.fill(x, y, x + 1, y + 8, color);
        ctx.fill(x + 7, y, x + 8, y + 8, color);
        ctx.fill(x + 5, y + 2, x + 6, y + 3, 0xFFF0D050);
        ctx.fill(x + 2, y + 5, x + 3, y + 7, color);
        ctx.fill(x + 3, y + 4, x + 5, y + 7, color);
        ctx.fill(x + 5, y + 5, x + 7, y + 7, color);
    }
}
