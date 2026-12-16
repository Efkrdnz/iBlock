package io.github.efkrdnz.blockphone.client.notes;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Shared Notes palette and two-line summaries for the phone and the held reader. */
final class SkyNotes {
    static final int GOLD = 0xFFFFCC26;
    static final String[] COMPOSE = {".....oo", "oooo.oo", "o...oo.", "o..oo.o", "o.oo..o", "o.....o", "ooooooo"};
    static final String[] SEARCH = {".ooo...", "o...o..", "o...o..", "o...o..", ".oooo..", ".....o.", "......o"};
    static final String[] DONE = {".......", "......o", ".....oo", "o...oo.", "oo.oo..", ".ooo...", "..o...."};
    private SkyNotes() {}

    static int paper() { return ModernUi.dark() ? 0xFF0A0A0B : 0xFFFFFFFF; }
    static int group() { return ModernUi.dark() ? 0xFF1C1C1E : 0xFFF2F2F7; }
    static int listBackground() { return ModernUi.dark() ? paper() : group(); }
    static int listCard() { return ModernUi.dark() ? group() : paper(); }
    static int ink() { return ModernUi.dark() ? 0xFFF8F8FA : 0xFF171719; }
    static int secondary() { return ModernUi.dark() ? 0xFFB5B5BB : 0xFF626269; }
    static int accent() { return ModernUi.dark() ? GOLD : 0xFF8B5900; }
    static int selected() { return ModernUi.dark() ? 0xFF463A18 : 0xFFFFF0BB; }

    static void heading(DrawContext ctx, TextRenderer font, String title, int x, int y, int width) {
        Text bold = Text.literal(title).formatted(Formatting.BOLD);
        if (font.getWidth(bold) > width) {
            Text dots = Text.literal("…").formatted(Formatting.BOLD);
            String prefix = font.trimToWidth(bold, width - font.getWidth(dots)).getString();
            bold = Text.literal(prefix.stripTrailing() + "…").formatted(Formatting.BOLD);
        }
        ctx.drawText(font, bold, x, y, ink(), false);
    }

    static void summary(DrawContext ctx, TextRenderer font, Note note, int x, int y, int width, int spacing) {
        heading(ctx, font, note.title(), x, y, width);
        String date = NoteTime.format(note.edited);
        String subtitle = date + "  " + note.preview();
        if (font.getWidth(subtitle) > width) {
            subtitle = font.trimToWidth(subtitle, width - font.getWidth("…")).stripTrailing() + "…";
        }
        ctx.drawText(font, subtitle, x, y + spacing, secondary(), false);
    }
}
