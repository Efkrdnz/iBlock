package io.github.efkrdnz.blockphone.client.notes;

import io.github.efkrdnz.blockphone.client.screen.PhoneTextArea;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import io.github.efkrdnz.blockphone.net.NotePayloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.component.type.WritableBookContentComponent;
import net.minecraft.component.type.WrittenBookContentComponent;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

/**
 * Writing a note. Saved as you type (every few seconds) and when you leave. The title bar
 * has delete (tap twice), make a written book, and pin.
 */
public class NoteEditorScreen extends ScrollingAppScreen {
    private static final int BAR = 12;
    private static final int SAVE_TICKS = 60;
    /** Size of a written book page, as the book screen lays it out. */
    private static final int BOOK_WIDTH = 114;
    private static final int BOOK_LINES = 14;

    private final Note note;
    private final boolean isNew;
    private PhoneTextArea box;
    private boolean dirty;
    private int ticksSinceEdit;
    private int deleteArmed;
    private Text status;
    private int statusTicks;

    public NoteEditorScreen(Screen parent, Note note, boolean isNew) {
        super(Text.translatable("notes.blockphone.note"), parent, NotesScreen.ACCENT);
        this.note = note;
        this.isNew = isNew;
    }

    private void togglePin() {
        note.pinned = !note.pinned;
        showStatus(Text.translatable(note.pinned ? "notes.blockphone.pinned" : "notes.blockphone.unpinned"));
        dirty = true;
    }

    @Override
    protected void init() {
        super.init();
        int top = appTop() + 2;
        clearTitleButtons();
        if (frame.modern()) {
            top = frame.contentTop() + 30;
            box = new PhoneTextArea(textRenderer, frame.screenLeft() + 3, top, frame.screenWidth() - 6,
                    frame.screenBottom() - 23 - top, Text.literal("Title")) {
                @Override protected void drawBox(DrawContext ctx) {}

                // Vanilla owns selection, wrapping, keyboard shortcuts and cursor positioning.
                // Tint just its white glyphs and caret on light paper.
                @Override protected void renderContents(DrawContext ctx, int mx, int my, float delta) {
                    if (ModernUi.dark()) {
                        super.renderContents(ctx, mx, my, delta);
                        return;
                    }
                    ctx.draw();
                    float[] old = RenderSystem.getShaderColor().clone();
                    RenderSystem.setShaderColor(.10F, .10F, .12F, 1);
                    try {
                        super.renderContents(ctx, mx, my, delta);
                        ctx.draw();
                    } finally {
                        RenderSystem.setShaderColor(old[0], old[1], old[2], old[3]);
                    }
                }

                @Override protected void renderOverlay(DrawContext ctx) {
                    int max = getMaxScrollY();
                    if (max <= 0) return;
                    int h = getHeight(), size = Math.max(7, h * h / (h + max));
                    int y = getY() + (int) ((h - size) * getScrollY() / max);
                    ctx.fill(getX() + getWidth() - 1, y, getX() + getWidth(), y + size, SkyNotes.secondary());
                }
            };
        } else {
            addTitleButton(NoteIcons.TRASH, this::delete);
            addTitleButton(NoteIcons.BOOK, this::exportBook);
            addTitleButton(NoteIcons.PIN, this::togglePin);
            box = new PhoneTextArea(textRenderer, frame.screenLeft() + 2, top, frame.screenWidth() - 4, frame.screenBottom() - BAR - top - 1,
                    Text.translatable("notes.blockphone.placeholder"));
        }
        box.setMaxLength(NoteStore.MAX_LENGTH);
        box.setText(note.text);
        box.setChangeListener(text -> {
            if (!text.equals(note.text)) {
                note.text = text;
                note.edited = System.currentTimeMillis();
                dirty = true;
                ticksSinceEdit = 0;
            }
        });
        addDrawableChild(box);
        setInitialFocus(box);
    }

    @Override
    public void tick() {
        if (dirty && ++ticksSinceEdit >= SAVE_TICKS) {
            NoteStore.save();
            dirty = false;
        }
        if (deleteArmed > 0) {
            deleteArmed--;
        }
        if (statusTicks > 0) {
            statusTicks--;
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        return 0;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (frame.modern()) {
            renderPaper(ctx, mouseX, mouseY);
            return;
        }
        int barTop = frame.screenBottom() - BAR;
        ctx.fill(frame.screenLeft(), barTop, frame.screenRight(), frame.screenBottom(), 0xFF101018);
        Text text;
        int color = MUTED;
        if (deleteArmed > 0) {
            text = Text.translatable("notes.blockphone.delete_confirm");
            color = 0xFFE06060;
        } else if (statusTicks > 0 && status != null) {
            text = status;
            color = TEXT;
        } else {
            text = Text.translatable("notes.blockphone.count", note.words(), note.text.length(), NoteStore.MAX_LENGTH);
        }
        String line = textRenderer.trimToWidth(text, frame.screenWidth() - 8).getString();
        ctx.drawText(textRenderer, line, frame.screenLeft() + 4, barTop + 2, color, false);
        if (note.pinned) {
            drawPattern(ctx, NoteIcons.PIN, frame.screenLeft() + textRenderer.getWidth(title) + 8, frame.contentTop() + 3, 0xFFFFF0C0);
        }
    }

    private void renderPaper(DrawContext ctx, int mx, int my) {
        int x = frame.screenLeft(), r = frame.screenRight(), y = frame.contentTop(), b = frame.screenBottom();
        ctx.fill(x, y, r, b, SkyNotes.paper());
        ModernUi.round(ctx, x + 5, y + 2, 43, 16, 8, SkyNotes.group());
        drawPattern(ctx, new String[]{"...o", "..o.", ".o..", "o...", ".o..", "..o.", "...o"}, x + 10, y + 6, SkyNotes.ink());
        ctx.drawText(textRenderer, "Notes", x + 17, y + 6, SkyNotes.ink(), false);
        hit(x + 4, y, 45, 19, () -> client.setScreen(parent));
        ModernUi.round(ctx, r - 22, y + 2, 16, 16, 8, SkyNotes.GOLD);
        drawPattern(ctx, SkyNotes.DONE, r - 18, y + 6, 0xFF221B0A);
        hit(r - 24, y, 20, 19, () -> client.setScreen(parent));
        String label = deleteArmed > 0 ? "Tap again to delete" :
                statusTicks > 0 ? status.getString() : NoteTime.format(note.edited);
        label = textRenderer.trimToWidth(label, frame.screenWidth() - 10);
        ctx.drawText(textRenderer, label, (x + r - textRenderer.getWidth(label)) / 2, y + 21,
                deleteArmed > 0 ? 0xFFE04040 : SkyNotes.secondary(), false);

        int row = b - 21;
        ModernUi.round(ctx, x + 5, row, 57, 17, 8, SkyNotes.group());
        tool(ctx, x + 6, row, NoteIcons.PIN, note.pinned, this::togglePin, mx, my);
        tool(ctx, x + 25, row, NoteIcons.BOOK, false, this::exportBook, mx, my);
        tool(ctx, x + 44, row, NoteIcons.TRASH, deleteArmed > 0, this::delete, mx, my);
        String count = note.text.length() + "/" + NoteStore.MAX_LENGTH;
        if (textRenderer.getWidth(note.words() + "w  " + count) <= r - x - 72) count = note.words() + "w  " + count;
        ctx.drawText(textRenderer, count, r - 6 - textRenderer.getWidth(count), row + 5, SkyNotes.secondary(), false);
    }

    private void tool(DrawContext ctx, int x, int y, String[] icon, boolean active, Runnable action, int mx, int my) {
        if (active || hovered(x, y, 17, 17, mx, my)) ModernUi.round(ctx, x, y, 17, 17, 8, SkyNotes.selected());
        drawPattern(ctx, icon, x + 5, y + 5, icon == NoteIcons.TRASH ? 0xFFE04040 : active ? SkyNotes.accent() : SkyNotes.ink());
        hit(x, y, 17, 17, action);
    }

    private void showStatus(Text text) {
        status = text;
        statusTicks = 60;
    }

    private void delete() {
        if (deleteArmed > 0) {
            NoteStore.delete(note);
            deleteArmed = 0;
            dirty = false;
            client.setScreen(parent);
        } else {
            deleteArmed = 60;
        }
    }

    private void exportBook() {
        if (note.text.isBlank()) {
            showStatus(Text.translatable("notes.blockphone.book.empty"));
            return;
        }
        if (client.getNetworkHandler() == null || !ClientPlayNetworking.canSend(NotePayloads.ExportBook.ID)) {
            showStatus(Text.translatable("notes.blockphone.book.unavailable"));
            return;
        }
        List<String> pages = pages(textRenderer, note.text);
        if (pages.size() > WritableBookContentComponent.MAX_PAGE_COUNT) {
            showStatus(Text.translatable("notes.blockphone.book.too_long"));
            return;
        }
        String title = note.title();
        if (title.length() > WrittenBookContentComponent.MAX_TITLE_LENGTH) {
            title = title.substring(0, WrittenBookContentComponent.MAX_TITLE_LENGTH).strip();
        }
        ClientPlayNetworking.send(new NotePayloads.ExportBook(title, pages));
        showStatus(Text.translatable("notes.blockphone.book.sent"));
    }

    /** Splits text into book pages the way a written book lays out lines. */
    static List<String> pages(TextRenderer font, String text) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            for (StringVisitable line : font.getTextHandler().wrapLines(paragraph, BOOK_WIDTH, Style.EMPTY)) {
                lines.add(line.getString());
            }
        }
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isBlank()) {
            lines.remove(lines.size() - 1);
        }
        List<String> pages = new ArrayList<>();
        for (int i = 0; i < lines.size(); i += BOOK_LINES) {
            String page = String.join("\n", lines.subList(i, Math.min(lines.size(), i + BOOK_LINES)));
            pages.add(page.length() > WritableBookContentComponent.MAX_PAGE_LENGTH
                    ? page.substring(0, WritableBookContentComponent.MAX_PAGE_LENGTH) : page);
        }
        return pages;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return box.isMouseOver(mouseX, mouseY) && box.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void removed() {
        if (isNew || note.text.isBlank()) {
            NoteStore.removeIfEmpty(note);
        }
        if (dirty) {
            NoteStore.save();
            dirty = false;
        }
    }
}
