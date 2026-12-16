package io.github.efkrdnz.blockphone.client.notes;

import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.handheld.HandCursor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

/** Notes in hand: Up and Down pick a note, Enter reads it (Up and Down scroll), Backspace goes back. */
public class NotesHandheldView implements HandheldView {
    private static final int HEADER = 12;
    private static final int ROW = 20;

    private final List<Note> notes = NoteStore.sorted();
    private int selected;
    private int listScroll;
    /** The note being read, or null on the list. */
    private Note reading;
    private List<OrderedText> lines = List.of();
    private int lineScroll;

    @Override
    public boolean onPointerClick(double x, double y, int width, int height) {
        if (reading != null && PhoneAppearance.modern() && y >= 0 && y < HEADER && x >= 0 && x < 36) {
            return onNavigate(PhoneNav.BACK);
        }
        if (reading != null || y < HEADER) return false;
        int row = (int) (y - HEADER) / ROW;
        if (row >= (height - HEADER) / ROW || listScroll + row >= notes.size()) return false;
        selected = listScroll + row;
        return onNavigate(PhoneNav.SELECT);
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        if (reading != null) {
            switch (nav) {
                case UP -> lineScroll = Math.max(0, lineScroll - 3);
                case DOWN -> lineScroll += 3;
                case BACK -> reading = null;
                default -> {
                }
            }
            return true;
        }
        if (notes.isEmpty()) {
            return false;
        }
        switch (nav) {
            case UP -> selected = Math.max(0, selected - 1);
            case DOWN -> selected = Math.min(notes.size() - 1, selected + 1);
            case SELECT -> {
                reading = notes.get(selected);
                lines = List.of();
                lineScroll = 0;
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void render(DrawContext ctx, int width, int height) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        boolean sky = PhoneAppearance.modern();
        if (sky) ctx.fill(0, 0, width, height, SkyNotes.paper());
        else ctx.fill(0, 0, width, HEADER, NotesScreen.ACCENT);
        if (reading != null) {
            renderNote(ctx, font, width, height);
            return;
        }
        if (sky) SkyNotes.heading(ctx, font, "Notes", 5, 2, width - 10);
        else ctx.drawText(font, Text.translatable("app.blockphone.notes"), 3, 2, 0xFFFFFFFF, true);
        if (notes.isEmpty()) {
            int y = 40;
            for (OrderedText line : font.wrapLines(Text.translatable("notes.blockphone.empty_hand"), width - 8)) {
                ctx.drawText(font, line, (width - font.getWidth(line)) / 2, y, sky ? SkyNotes.secondary() : 0xFFA0A0B0, false);
                y += 10;
            }
            return;
        }
        int visibleRows = (height - HEADER) / ROW;
        if (selected < listScroll) {
            listScroll = selected;
        } else if (selected >= listScroll + visibleRows) {
            listScroll = selected - visibleRows + 1;
        }
        for (int i = listScroll; i < notes.size() && i < listScroll + visibleRows; i++) {
            Note note = notes.get(i);
            int y = HEADER + (i - listScroll) * ROW;
            boolean hover = HandCursor.over(0, y, width, ROW);
            if (sky) {
                if (i == selected || hover) ModernUi.round(ctx, 2, y, width - 4, ROW, 4, SkyNotes.selected());
                if (note.pinned) ctx.fill(4, y + 4, 6, y + 16, SkyNotes.accent());
                SkyNotes.summary(ctx, font, note, 8, y + 1, width - 12, 9);
                ctx.fill(8, y + ROW - 1, width - 3, y + ROW, ModernUi.colors().line());
                continue;
            }
            if (i == selected || hover) {
                ctx.fill(0, y, width, y + ROW, hover ? 0xFF50506A : 0xFF34344A);
                ctx.fill(0, y, 2, y + ROW, NotesScreen.ACCENT);
            }
            int x = note.pinned ? 9 : 4;
            if (note.pinned) {
                ctx.fill(3, y + 4, 6, y + 7, NotesScreen.ACCENT);
                ctx.fill(4, y + 7, 5, y + 10, NotesScreen.ACCENT);
            }
            ctx.drawText(font, font.trimToWidth(note.title(), width - x - 3), x, y + 2, 0xFFFFFFFF, false);
            ctx.drawText(font, font.trimToWidth(NoteTime.format(note.edited), width - x - 3), x, y + 11, 0xFF9090A0, false);
            ctx.fill(2, y + ROW - 1, width - 2, y + ROW, 0x20FFFFFF);
        }
    }

    private void renderNote(DrawContext ctx, TextRenderer font, int width, int height) {
        boolean sky = PhoneAppearance.modern();
        if (sky) ctx.drawText(font, "< Notes", 3, 2, SkyNotes.accent(), false);
        else ctx.drawText(font, font.trimToWidth(reading.title(), width - 6), 3, 2, 0xFFFFFFFF, true);
        if (lines.isEmpty()) {
            List<OrderedText> wrapped = new ArrayList<>();
            for (String paragraph : reading.text.split("\n", -1)) {
                if (paragraph.isEmpty()) {
                    wrapped.add(OrderedText.EMPTY);
                } else {
                    wrapped.addAll(font.wrapLines(Text.literal(paragraph), width - 6));
                }
            }
            lines = wrapped;
        }
        int visible = (height - HEADER - 4) / 9;
        lineScroll = Math.min(lineScroll, Math.max(0, lines.size() - visible));
        int y = HEADER + 3;
        for (int i = lineScroll; i < lines.size() && i < lineScroll + visible; i++) {
            ctx.drawText(font, lines.get(i), 3, y, sky ? SkyNotes.ink() : 0xFFE8E8F0, false);
            y += 9;
        }
        if (lines.size() > visible) {
            int track = height - HEADER - 4;
            int thumb = Math.max(6, track * visible / lines.size());
            int ty = HEADER + 2 + (track - thumb) * lineScroll / Math.max(1, lines.size() - visible);
            ctx.fill(width - 2, ty, width - 1, ty + thumb, sky ? SkyNotes.secondary() : 0x80FFFFFF);
        }
    }
}
