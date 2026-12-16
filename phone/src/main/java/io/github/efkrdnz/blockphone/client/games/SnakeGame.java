package io.github.efkrdnz.blockphone.client.games;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;

/**
 * Snake on a grass field: eat apples to grow, and do not run into the fence or yourself.
 * Arrow keys or WASD steer; a click turns towards where you clicked.
 */
class SnakeGame extends ArcadeScreen {
    private static final int COLS = 12;
    private static final int GRASS = 0xFF5E9C3A;
    private static final int GRASS_DARK = 0xFF578F36;

    private final Random random = new Random();
    private final Deque<int[]> body = new ArrayDeque<>();
    private final Deque<int[]> turns = new ArrayDeque<>();
    private int rows;
    private int dx = 1;
    private int dy;
    private int appleX;
    private int appleY;
    private double untilMove;

    SnakeGame(Screen parent) {
        super("snake", parent, 0xFF3F8F3F);
    }

    @Override
    void reset() {
        rows = Math.max(10, Math.round(COLS * fieldH / (float) Math.max(1, fieldW)));
        body.clear();
        turns.clear();
        int y = rows / 2;
        for (int i = 0; i < 3; i++) {
            body.addLast(new int[] {4 - i, y});
        }
        dx = 1;
        dy = 0;
        untilMove = interval();
        placeApple();
    }

    /** Seconds between moves: faster as the snake grows. */
    private double interval() {
        return Math.max(0.065, 0.17 - body.size() * 0.004);
    }

    private void placeApple() {
        for (int tries = 0; tries < 1000; tries++) {
            int x = random.nextInt(COLS);
            int y = random.nextInt(rows);
            if (body.stream().noneMatch(p -> p[0] == x && p[1] == y)) {
                appleX = x;
                appleY = y;
                return;
            }
        }
    }

    @Override
    void direction(int nx, int ny) {
        int[] last = turns.isEmpty() ? new int[] {dx, dy} : turns.peekLast();
        // No turning straight back, and at most two turns queued between moves.
        if ((nx != -last[0] || ny != -last[1]) && (nx != last[0] || ny != last[1]) && turns.size() < 2) {
            turns.addLast(new int[] {nx, ny});
        }
    }

    @Override
    boolean click(double x, double y) {
        int[] head = body.peekFirst();
        double cell = cell();
        double hx = originX() + (head[0] + 0.5) * cell;
        double hy = originY() + (head[1] + 0.5) * cell;
        // Turn the way the click is, across the way the snake goes.
        if (dx != 0) {
            direction(0, y < hy ? -1 : 1);
        } else {
            direction(x < hx ? -1 : 1, 0);
        }
        return true;
    }

    @Override
    void step() {
        untilMove -= STEP;
        if (untilMove > 0) {
            return;
        }
        untilMove += interval();
        if (!turns.isEmpty()) {
            int[] turn = turns.pollFirst();
            dx = turn[0];
            dy = turn[1];
        }
        int[] head = body.peekFirst();
        int nx = head[0] + dx;
        int ny = head[1] + dy;
        boolean eats = nx == appleX && ny == appleY;
        if (!eats) {
            body.pollLast();
        }
        if (nx < 0 || ny < 0 || nx >= COLS || ny >= rows || body.stream().anyMatch(p -> p[0] == nx && p[1] == ny)) {
            gameOver();
            return;
        }
        body.addFirst(new int[] {nx, ny});
        if (eats) {
            score++;
            sound(SoundEvents.ENTITY_GENERIC_EAT, 1.2F);
            placeApple();
        }
    }

    private double cell() {
        return Math.min(fieldW / (double) COLS, fieldH / (double) rows);
    }

    private double originX() {
        return fieldX + (fieldW - COLS * cell()) / 2;
    }

    private double originY() {
        return fieldY + (fieldH - rows * cell()) / 2;
    }

    @Override
    void draw(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fill(fieldX, fieldY, fieldX + fieldW, fieldY + fieldH, 0xFF6B4A2B);
        double cell = cell();
        double ox = originX();
        double oy = originY();
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < COLS; x++) {
                rect(ctx, ox, oy, cell, x, y, 0, (x + y) % 2 == 0 ? GRASS : GRASS_DARK);
            }
        }
        // The apple: red with a leaf.
        rect(ctx, ox, oy, cell, appleX, appleY, cell * 0.15, 0xFFD02828);
        int lx = (int) (ox + appleX * cell + cell * 0.5);
        int ly = (int) (oy + appleY * cell + cell * 0.1);
        ctx.fill(lx, ly, lx + Math.max(1, (int) (cell * 0.25)), ly + Math.max(1, (int) (cell * 0.15)), 0xFF2F8F2F);
        int i = 0;
        for (int[] p : body) {
            int color = i == 0 ? 0xFF2A5FB0 : i % 2 == 0 ? 0xFF3A78D0 : 0xFF3470C4;
            rect(ctx, ox, oy, cell, p[0], p[1], cell * 0.06, color);
            if (i == 0) {
                // Eyes, looking the way it goes.
                int ex = (int) (ox + p[0] * cell + cell / 2 + dx * cell * 0.2);
                int ey = (int) (oy + p[1] * cell + cell / 2 + dy * cell * 0.2);
                int s = Math.max(1, (int) (cell * 0.15));
                int ax = dy != 0 ? (int) (cell * 0.2) : 0;
                int ay = dx != 0 ? (int) (cell * 0.2) : 0;
                ctx.fill(ex - ax - s / 2, ey - ay - s / 2, ex - ax - s / 2 + s, ey - ay - s / 2 + s, 0xFFFFFFFF);
                ctx.fill(ex + ax - s / 2, ey + ay - s / 2, ex + ax - s / 2 + s, ey + ay - s / 2 + s, 0xFFFFFFFF);
            }
            i++;
        }
    }

    private static void rect(DrawContext ctx, double ox, double oy, double cell, int x, int y, double inset, int color) {
        int x0 = (int) Math.round(ox + x * cell + inset);
        int y0 = (int) Math.round(oy + y * cell + inset);
        int x1 = (int) Math.round(ox + (x + 1) * cell - inset);
        int y1 = (int) Math.round(oy + (y + 1) * cell - inset);
        ctx.fill(x0, y0, Math.max(x0 + 1, x1), Math.max(y0 + 1, y1), color);
    }
}
