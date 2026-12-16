package io.github.efkrdnz.blocksocial.client.ui;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Compact controls shared by the Sky day and night palettes. */
public final class SocialStyle {
    public static final int GREEN = 0xFF168557;
    public static final int RED = 0xFFC32942;

    private SocialStyle() {
    }

    public static int successInk() {
        return ModernUi.dark() ? 0xFF63DBA3 : GREEN;
    }

    public static int errorInk() {
        return ModernUi.dark() ? 0xFFFF91A2 : RED;
    }

    public static TextFieldWidget field(TextRenderer font, int x, int y, int width, int height, Text label) {
        return field(font, x, y, width, height, label, true);
    }

    static TextFieldWidget field(TextRenderer font, int x, int y, int width, int height, Text label, boolean border) {
        if (!PhoneAppearance.modern()) {
            return new TextFieldWidget(font, x, y, width, height, label);
        }
        TextFieldWidget field = new TextFieldWidget(font, x + 4, y + 2, width - 8, height - 2, label) {
            private Text hint;
            private int hintColor;

            @Override
            public void setPlaceholder(Text placeholder) {
                hint = placeholder;
                hintColor = ModernUi.colors().muted();
                super.setPlaceholder(hint == null ? null : hint.copy().withColor(hintColor & 0xFFFFFF));
            }

            @Override
            public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
                var palette = ModernUi.colors();
                setEditableColor(palette.ink());
                setUneditableColor(palette.muted());
                if (hint != null && hintColor != palette.muted()) {
                    setPlaceholder(hint);
                }
                if (border) {
                    int left = getX() - 4;
                    int top = getY() - 2;
                    ModernUi.round(ctx, left, top, getWidth() + 8, getHeight() + 2, 6, palette.card());
                    ModernUi.stroke(ctx, left, top, getWidth() + 8, getHeight() + 2, 6,
                            isFocused() ? (ModernUi.dark() ? palette.blue() : 0xFF8CB6F7) : palette.line());
                }
                if (!border && hint != null && isFocused() && getText().isEmpty()) {
                    ctx.drawText(font, PhoneText.fit(font, hint.getString(), getWidth() - 2),
                            getX() + 2, getY(), palette.muted(), false);
                    if ((net.minecraft.util.Util.getMeasuringTimeMs() / 500) % 2 == 0) {
                        ctx.fill(getX(), getY() - 1, getX() + 1, getY() + 9, palette.blue());
                    }
                    return;
                }
                super.renderWidget(ctx, mouseX, mouseY, delta);
            }
        };
        field.setDrawsBackground(false);
        return field;
    }

    public static void segment(DrawContext ctx, TextRenderer font, Text label, int x, int y, int width,
                               boolean selected, boolean hover) {
        ModernUi.round(ctx, x + 2, y, width - 4, 12, 6,
                selected ? ModernUi.ACTION : hover ? ModernUi.colors().hover() : ModernUi.colors().tint());
        PhoneText.drawCenteredFitted(ctx, font, label, x + width / 2, y + 2, width - 10,
                selected ? 0xFFFFFFFF : ModernUi.colors().blue(), false);
    }

    /** Cover the corners after a photo or skin has rendered, without a second texture pass. */
    public static void corners(DrawContext ctx, int x, int y, int w, int h, int radius, int background) {
        if (PhoneAppearance.modern()) {
            ModernUi.corners(ctx, x, y, w, h, radius, background);
            return;
        }
        int r = Math.min(radius, Math.min(w, h) / 2);
        for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            int inset = r - (int) Math.round(Math.sqrt(r * r - dy * dy));
            if (inset == 0) {
                break;
            }
            ctx.fill(x, y + i, x + inset, y + i + 1, background);
            ctx.fill(x + w - inset, y + i, x + w, y + i + 1, background);
            ctx.fill(x, y + h - i - 1, x + inset, y + h - i, background);
            ctx.fill(x + w - inset, y + h - i - 1, x + w, y + h - i, background);
        }
    }
}
