package io.github.efkrdnz.blockphone.client.notes;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** The Notes app: pinned notes first, then the most recently edited; a search box; + for a new note. */
public class NotesScreen extends ScrollingAppScreen {
    public static final int ACCENT = 0xFFD9A62E;
    private static final int ROW = 26;
    private static final int SEARCH = 18;

    private TextFieldWidget search;
    private String query = "";

    public NotesScreen(Screen parent) {
        super(Text.translatable("app.blockphone.notes"), parent, ACCENT);

    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        clearTitleButtons();
        if (!frame.modern()) addTitleButton(NoteIcons.PLUS, () -> client.setScreen(new NoteEditorScreen(this, NoteStore.create(), true)));
        search = new TextFieldWidget(textRenderer, frame.screenLeft() + 4, appTop() + 3, frame.screenWidth() - 8, 12,
                Text.translatable("notes.blockphone.search"));
        search.setPlaceholder(Text.translatable("notes.blockphone.search").copy().withColor(frame.modern() ? ModernUi.colors().muted() : MUTED));
        if (frame.modern()) {
            search.setDrawsBackground(false);
            search.setX(frame.screenLeft() + 19);
            search.setY(scrollBottom() + 7);
            search.setWidth(Math.max(12, frame.screenWidth() - 60));
            search.setPlaceholder(Text.empty());
            search.setEditableColor(ModernUi.colors().ink());
        }
        search.setText(query);
        search.setChangedListener(value -> {
            query = value;
            scroll = 0;
        });
        addDrawableChild(search);
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mx, int my) {
        if (frame.modern()) {
            renderSkyBar(ctx, mx, my);
        }
    }

    @Override
    protected int scrollTop() {
        return frame.modern() ? frame.contentTop() : appTop() + SEARCH;
    }

    @Override
    protected int scrollBottom() {
        return frame.screenBottom() - (frame.modern() ? 24 : 0);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        List<Note> notes = NoteStore.search(query);
        if (frame.modern()) return renderSkyList(ctx, left, top, width, mouseX, mouseY, notes);
        if (notes.isEmpty()) {
            Text empty = Text.translatable(query.isBlank() ? "notes.blockphone.empty" : "notes.blockphone.no_results");
            return drawCentered(ctx, empty, top + 20) + 30;
        }
        int y = top;
        for (Note note : notes) {
            if (visible(y, ROW)) {
                boolean hover = hovered(left, y, width, ROW, mouseX, mouseY);
                if (frame.modern()) ModernUi.round(ctx, left + 2, y + 1, width - 4, ROW - 2, 7, hover ? ModernUi.colors().tint() : ModernUi.colors().card());
                else ctx.fill(left + 2, y + 1, left + width - 2, y + ROW - 1, hover ? 0xFF2A2A36 : CARD);
                int textX = left + 6;
                if (note.pinned) {
                    drawPattern(ctx, NoteIcons.PIN, left + 4, y + 4, ACCENT);
                    textX = left + 14;
                }
                String date = NoteTime.format(note.edited);
                int dateW = textRenderer.getWidth(date);
                int titleW = width - (textX - left) - dateW - 10;
                ctx.drawText(textRenderer, textRenderer.trimToWidth(note.title(), titleW), textX, y + 4, frame.modern() ? ModernUi.colors().ink() : TEXT, false);
                ctx.drawText(textRenderer, date, left + width - dateW - 5, y + 4, frame.modern() ? ModernUi.colors().muted() : MUTED, false);
                String preview = note.preview();
                if (!preview.isEmpty()) {
                    ctx.drawText(textRenderer, textRenderer.trimToWidth(preview, width - (textX - left) - 6), textX, y + 14, frame.modern() ? ModernUi.colors().muted() : MUTED, false);
                }
                hit(left, y, width, ROW, () -> client.setScreen(new NoteEditorScreen(this, note, false)));
            }
            y += ROW;
        }
        return y - top + 4;
    }

    private void renderSkyBar(DrawContext ctx, int mx, int my) {
        int x = frame.screenLeft() + 5, y = scrollBottom() + 2;
        int w = frame.screenWidth() - 32;
        ctx.fill(frame.screenLeft(), scrollBottom(), frame.screenRight(), frame.screenBottom(), SkyNotes.listBackground());
        ModernUi.round(ctx, x, y, w, 18, 9, SkyNotes.listCard());
        ModernUi.stroke(ctx, x, y, w, 18, 9, search.isFocused() ? SkyNotes.accent() : ModernUi.colors().line());
        drawPattern(ctx, SkyNotes.SEARCH, x + 5, y + 5, SkyNotes.secondary());
        if (query.isEmpty() && !search.isFocused()) {
            ctx.drawText(textRenderer, "Search", search.getX(), search.getY(), SkyNotes.secondary(), false);
        }
        if (!query.isEmpty()) {
            int clear = x + w - 14;
            drawPattern(ctx, new String[]{"o...o", ".o.o.", "..o..", ".o.o.", "o...o"}, clear + 4, y + 6, SkyNotes.secondary());
            hit(clear, y, 14, 18, () -> {
                search.setText("");
                setFocused(search);
            });
        }
        int compose = frame.screenRight() - 23;
        ModernUi.round(ctx, compose, y, 18, 18, 9, hovered(compose, y, 18, 18, mx, my) ? 0xFFFFDF74 : SkyNotes.GOLD);
        drawPattern(ctx, SkyNotes.COMPOSE, compose + 5, y + 5, 0xFF221B0A);
        hit(compose, y, 18, 18, () -> {
            search.setText("");
            scroll = 0;
            client.setScreen(new NoteEditorScreen(this, NoteStore.create(), true));
        });
    }

    private int renderSkyList(DrawContext ctx, int left, int top, int width, int mx, int my, List<Note> notes) {
        ctx.fill(left, scrollTop(), left + width, scrollBottom(), SkyNotes.listBackground());
        int x = left + 5, w = width - 10, y = top + 4;
        var matrices = ctx.getMatrices();
        matrices.push();
        matrices.translate(x + 2, y, 0);
        matrices.scale(1.45F, 1.45F, 1);
        SkyNotes.heading(ctx, textRenderer, title.getString(), 0, 0, (int) ((w - 4) / 1.45F));
        matrices.pop();
        y += 17;
        if (notes.isEmpty()) {
            Text message = Text.literal(query.isBlank() ? "No Notes" : "No Results");
            for (var line : textRenderer.wrapLines(message, w - 4)) {
                ctx.drawText(textRenderer, line, left + (width - textRenderer.getWidth(line)) / 2, y + 12, SkyNotes.secondary(), false);
                y += 10;
            }
            return y - top + 18;
        }
        for (int i = 0; i < notes.size(); i++) {
            Note note = notes.get(i);
            boolean first = i == 0 || notes.get(i - 1).pinned != note.pinned;
            boolean last = i + 1 == notes.size() || notes.get(i + 1).pinned != note.pinned;
            if (first && notes.get(0).pinned) {
                SkyNotes.heading(ctx, textRenderer, note.pinned ? "Pinned" : "Other", x + 2, y + 2, w - 4);
                y += 14;
            }
            if (visible(y, ROW)) {
                int color = hovered(x, y, w, ROW, mx, my) ? SkyNotes.selected() : SkyNotes.listCard();
                ModernUi.round(ctx, x, y, w, ROW, 7, color);
                if (!first) ctx.fill(x, y, x + w, y + 7, color);
                if (!last) {
                    ctx.fill(x, y + ROW - 7, x + w, y + ROW, color);
                    ctx.fill(x + 7, y + ROW - 1, x + w, y + ROW, ModernUi.colors().line());
                }
                SkyNotes.summary(ctx, textRenderer, note, x + 6, y + 4, w - 12, 10);
                hit(x, y, w, ROW, () -> client.setScreen(new NoteEditorScreen(this, note, false)));
            }
            y += ROW + (last ? 4 : 0);
        }
        return y - top;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (search != null && !search.isMouseOver(mouseX, mouseY)) {
            search.setFocused(false);
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
