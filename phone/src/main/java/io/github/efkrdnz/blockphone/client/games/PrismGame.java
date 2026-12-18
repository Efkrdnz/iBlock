package io.github.efkrdnz.blockphone.client.games;

import java.util.Random;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;

import static io.github.efkrdnz.blockphone.client.games.PrismBoard.SIZE;

final class PrismGame extends ArcadeScreen {
    private static final int[] PALETTE = {
            0xFF36DEBD, 0xFFFFA63A, 0xFFB887FF, 0xFFFF658B, 0xFF4EA8FF, 0xFFDCED55
    };
    private final Random random = new Random();
    private PrismBoard board;
    private int cell, left, top, trayY, trayH;
    private int selected = -1;
    private int palette, feedbackTicks, gained;
    private long burst;
    private boolean dragging;

    PrismGame(Screen parent) {
        super("prism", parent, 0xFF6952CD);
    }

    @Override
    protected void init() {
        super.init();
        cancel();
        cell = Math.min((fieldW - 8) / SIZE, (fieldH - 20) / 11);
        left = fieldX + (fieldW - SIZE * cell) / 2;
        top = fieldY + (fieldH - SIZE * cell) / 5;
        trayY = top + SIZE * cell + 15;
        trayH = Math.min(4 * cell, fieldY + fieldH - trayY - 3);
    }

    @Override
    void reset() {
        board = new PrismBoard(random);
        cancel();
        palette = 0;
        feedbackTicks = 0;
        burst = 0;
    }

    private void cancel() {
        selected = -1;
        dragging = false;
    }

    private int tint(int slot) {
        return PALETTE[(slot + palette) % PALETTE.length];
    }

    @Override
    void step() {
        if (feedbackTicks > 0) feedbackTicks--;
    }

    private int slotAt(double x, double y) {
        if (y < trayY || y >= trayY + trayH || x < fieldX || x >= fieldX + fieldW) return -1;
        return (int) ((x - fieldX) * 3 / fieldW);
    }

    @Override
    boolean click(double x, double y) {
        int slot = slotAt(x, y);
        if (slot >= 0 && board.playable(slot)) {
            selected = slot;
            dragging = true;
        } else if (selected >= 0) {
            drop(x, y);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button != 0 || !dragging) return super.mouseReleased(x, y, button);
        dragging = false;
        // A tap selects the piece for a second tap, including on the handheld mirror.
        if (state != State.PLAYING) cancel();
        else if (slotAt(x, y) != selected) drop(x, y);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        boolean handled = super.keyPressed(key, scan, modifiers);
        if (state != State.PLAYING) cancel();
        return handled;
    }

    @Override
    public void removed() {
        cancel();
        super.removed();
    }

    private int anchor(double cursor, int origin, int span) {
        return (int) Math.floor((cursor - origin) / cell - (span - 1) * 0.5);
    }

    private void drop(double x, double y) {
        var piece = board.piece(selected);
        int before = board.score();
        var clear = board.place(selected, anchor(x, left, piece.width()), anchor(y, top, piece.height()), tint(selected));
        cancel();
        if (clear == null) return;
        score = board.score();
        gained = score - before;
        burst = clear.cells();
        feedbackTicks = burst == 0 ? 30 : 60;
        if (board.piece(0) != null && board.piece(1) != null && board.piece(2) != null) {
            palette = (palette + 3) % PALETTE.length;
        }
        if (board.over()) gameOver();
        else if (burst != 0) sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), Math.min(2F, 1 + board.combo() * 0.12F));
        else sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.2F);
    }

    @Override
    void draw(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fillGradient(fieldX, fieldY, fieldX + fieldW, fieldY + fieldH, 0xFF312458, 0xFF14162E);
        int edge = SIZE * cell;
        ctx.fill(left - 2, top - 2, left + edge + 2, top + edge + 3, 0xFF0D1027);
        var piece = selected < 0 ? null : board.piece(selected);
        long target = piece == null ? 0 : board.target(selected,
                anchor(mouseX, left, piece.width()), anchor(mouseY, top, piece.height()));
        boolean fits = board.fits(target);
        long glow = fits ? board.preview(target).cells() : 0;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int px = left + x * cell, py = top + y * cell;
                long bit = PrismBoard.bit(x, y);
                int color = board.color(x, y);
                if (color == 0) {
                    int shade = (x / 4 + y / 4) % 2 == 0 ? 0xFF282D50 : 0xFF222645;
                    ctx.fill(px, py, px + cell - 1, py + cell - 1, shade);
                } else tile(ctx, px, py, cell, color);
                if ((bit & target) != 0) {
                    if (fits) tile(ctx, px, py, cell, tint(selected));
                    ctx.fill(px, py, px + cell - 1, py + cell - 1, fits ? 0x55FFFFFF : 0xBBF23759);
                }
                if ((bit & glow) != 0) ctx.fill(px, py, px + cell - 1, py + cell - 1, 0x88FFFFCD);
                if ((bit & burst) != 0 && feedbackTicks > 42) {
                    int inset = (60 - feedbackTicks) * cell / 36;
                    ctx.fill(px + inset, py + inset, px + cell - inset, py + cell - inset, 0xEEFFF6BA);
                }
            }
        }
        String label = selected >= 0 ? "Place tile" : "Drag a tile";
        if (feedbackTicks > 0) {
            label = (board.combo() > 0 ? "Combo x" + board.combo() + "  " : "") + "+" + gained;
        }
        if (textRenderer.getWidth(label) <= fieldW) {
            ctx.drawText(textRenderer, label, fieldX + (fieldW - textRenderer.getWidth(label)) / 2, trayY - 11,
                    feedbackTicks > 0 ? 0xFFFFE496 : 0xFFD6D3FF, false);
        }
        for (int slot = 0; slot < 3; slot++) {
            int start = fieldX + fieldW * slot / 3 + 2;
            int end = fieldX + fieldW * (slot + 1) / 3 - 2;
            var p = board.piece(slot);
            boolean active = slot == selected || slotAt(mouseX, mouseY) == slot;
            ctx.fill(start, trayY, end, trayY + trayH, active && p != null ? 0xFF494673 : 0xFF292948);
            if (p == null) continue;
            int color = board.playable(slot) ? tint(slot) : 0xFF595B77;
            int size = Math.min(cell * 2 / 3, Math.min((end - start - 2) / p.width(), (trayH - 2) / p.height()));
            drawPiece(ctx, p, (start + end) / 2, trayY + trayH / 2, size, color);
            if (active) ctx.fill(start, trayY + trayH - 2, end, trayY + trayH, color);
        }
        if (piece != null && target == 0 && (dragging || mouseY < trayY)) {
            drawPiece(ctx, piece, mouseX, mouseY, cell, tint(selected));
        }
    }

    private static void drawPiece(DrawContext ctx, PrismBoard.Piece piece, int cx, int cy, int size, int color) {
        int x0 = cx - piece.width() * size / 2;
        int y0 = cy - piece.height() * size / 2;
        for (int y = 0; y < piece.height(); y++) {
            for (int x = 0; x < piece.width(); x++) {
                if ((piece.mask() & PrismBoard.bit(x, y)) != 0) tile(ctx, x0 + x * size, y0 + y * size, size, color);
            }
        }
    }

    private static void tile(DrawContext ctx, int x, int y, int size, int color) {
        int right = x + size - 1, bottom = y + size - 1;
        ctx.fill(x, y, right, bottom, color);
        if (size < 5) return;
        int bevel = Math.max(1, size / 6);
        ctx.fill(x, y, right, y + bevel, 0x77FFFFFF);
        ctx.fill(x, y + bevel, x + 1, bottom, 0x44FFFFFF);
        ctx.fill(x, bottom - bevel, right, bottom, 0x550F1340);
        ctx.fill(right - 1, y, right, bottom, 0x330F1340);
        if (size >= 10) ctx.fill(x + bevel, y + bevel, x + 2 * bevel, y + 2 * bevel, 0x99FFFFFF);
    }
}
