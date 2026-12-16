package io.github.efkrdnz.blockphone.client.games;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

/**
 * Brick Breaker with a wall of ores: bounce the ball off the paddle to break them all. The
 * mouse or the left and right keys move the paddle; three balls a game, and each cleared
 * wall comes back faster.
 */
class BrickBreakerGame extends ArcadeScreen {
    /** The game is worked out on a field this wide, whatever size it is drawn. */
    private static final double W = 120;
    private static final int COLS = 8;
    private static final int ROWS = 6;
    private static final double BRICK_H = 5;
    private static final double BRICKS_TOP = 10;
    private static final double PADDLE_W = 22;
    private static final double PADDLE_H = 3;
    private static final double BALL = 2.4;
    /** Ore colours, top row first, with how much each is worth. */
    private static final int[][] ORES = {
        {0xFF4AEDD9, 0xFF2BA89A, 50}, {0xFF17DD62, 0xFF0E9A44, 40}, {0xFFFCEE4B, 0xFFC9A923, 30},
        {0xFFE02020, 0xFF9A1414, 20}, {0xFFD8AF93, 0xFF9A7A62, 10}, {0xFF7D7D7D, 0xFF5A5A5A, 10},
    };

    private double h;
    private final boolean[][] bricks = new boolean[ROWS][COLS];
    private double paddleX;
    private double ballX;
    private double ballY;
    private double vx;
    private double vy;
    private double speed;
    private boolean stuck;
    private int balls;
    private int wall;
    private double lastMouseX = Double.NaN;

    BrickBreakerGame(Screen parent) {
        super("bricks", parent, 0xFF5A5A70);
    }

    @Override
    void reset() {
        h = W * fieldH / Math.max(1, fieldW);
        balls = 3;
        wall = 0;
        speed = 70;
        newWall();
    }

    private void newWall() {
        for (boolean[] row : bricks) {
            java.util.Arrays.fill(row, true);
        }
        paddleX = W / 2;
        serve();
    }

    private void serve() {
        stuck = true;
        ballX = paddleX;
        ballY = h - 8 - BALL;
    }

    private double paddleY() {
        return h - 8;
    }

    @Override
    void action() {
        if (stuck) {
            stuck = false;
            double angle = Math.toRadians(-60 - Math.random() * 60);
            vx = Math.cos(angle) * speed;
            vy = Math.sin(angle) * speed;
        }
    }

    @Override
    boolean click(double x, double y) {
        action();
        return true;
    }

    @Override
    void step() {
        // Paddle: follows the mouse when it moves over the field, else the keys.
        double scale = fieldW / W;
        if (client != null) {
            double mx = client.mouse.getX() * client.getWindow().getScaledWidth() / client.getWindow().getWidth();
            if (mx != lastMouseX) {
                lastMouseX = mx;
                if (mx >= fieldX && mx < fieldX + fieldW) {
                    paddleX = (mx - fieldX) / scale;
                }
            }
        }
        if (held(GLFW.GLFW_KEY_LEFT) || held(GLFW.GLFW_KEY_A)) {
            paddleX -= 110 * STEP;
        }
        if (held(GLFW.GLFW_KEY_RIGHT) || held(GLFW.GLFW_KEY_D)) {
            paddleX += 110 * STEP;
        }
        paddleX = MathHelper.clamp(paddleX, PADDLE_W / 2, W - PADDLE_W / 2);
        if (stuck) {
            ballX = paddleX;
            return;
        }
        ballX += vx * STEP;
        ballY += vy * STEP;
        if (ballX < BALL / 2) {
            ballX = BALL / 2;
            vx = Math.abs(vx);
        } else if (ballX > W - BALL / 2) {
            ballX = W - BALL / 2;
            vx = -Math.abs(vx);
        }
        if (ballY < BALL / 2) {
            ballY = BALL / 2;
            vy = Math.abs(vy);
        }
        // The paddle: where it is hit sets the angle, as in most of these games.
        double py = paddleY();
        if (vy > 0 && ballY + BALL / 2 >= py && ballY + BALL / 2 <= py + PADDLE_H + 2
                && Math.abs(ballX - paddleX) <= PADDLE_W / 2 + BALL / 2) {
            double hit = MathHelper.clamp((ballX - paddleX) / (PADDLE_W / 2), -1, 1);
            double angle = Math.toRadians(-90 + hit * 60);
            vx = Math.cos(angle) * speed;
            vy = Math.sin(angle) * speed;
            ballY = py - BALL / 2;
            sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.4F);
        }
        hitBricks();
        if (ballY > h + 4) {
            balls--;
            if (balls <= 0) {
                gameOver();
            } else {
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 1.0F);
                serve();
            }
        }
    }

    private double brickW() {
        return W / COLS;
    }

    private void hitBricks() {
        double bw = brickW();
        int col = (int) Math.floor(ballX / bw);
        int row = (int) Math.floor((ballY - BRICKS_TOP) / BRICK_H);
        if (row < 0 || row >= ROWS || col < 0 || col >= COLS || !bricks[row][col]) {
            return;
        }
        bricks[row][col] = false;
        score += ORES[row][2] / 10;
        sound(SoundEvents.BLOCK_STONE_BREAK, 1.0F + row * 0.08F);
        // Bounce off the side it came through: the nearer edge.
        double left = col * bw;
        double top = BRICKS_TOP + row * BRICK_H;
        double fromSide = Math.min(Math.abs(ballX - left), Math.abs(ballX - (left + bw))) / bw;
        double fromTop = Math.min(Math.abs(ballY - top), Math.abs(ballY - (top + BRICK_H))) / BRICK_H;
        if (fromSide < fromTop) {
            vx = -vx;
        } else {
            vy = -vy;
        }
        boolean cleared = true;
        for (boolean[] r : bricks) {
            for (boolean b : r) {
                cleared &= !b;
            }
        }
        if (cleared) {
            wall++;
            speed *= 1.15;
            sound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.2F);
            newWall();
        }
    }

    @Override
    void draw(DrawContext ctx, int mouseX, int mouseY) {
        double s = fieldW / W;
        ctx.fill(fieldX, fieldY, fieldX + fieldW, fieldY + fieldH, 0xFF1A1A22);
        // A little stone at the back.
        for (int y = 0; y < fieldH; y += 8) {
            for (int x = (y / 8) % 2 * 8; x < fieldW; x += 16) {
                ctx.fill(fieldX + x, fieldY + y, fieldX + x + 8, fieldY + y + 8, 0xFF1E1E27);
            }
        }
        double bw = brickW();
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                if (!bricks[row][col]) {
                    continue;
                }
                int x0 = fieldX + (int) Math.round(col * bw * s) + 1;
                int y0 = fieldY + (int) Math.round((BRICKS_TOP + row * BRICK_H) * s) + 1;
                int x1 = fieldX + (int) Math.round((col + 1) * bw * s) - 1;
                int y1 = fieldY + (int) Math.round((BRICKS_TOP + (row + 1) * BRICK_H) * s) - 1;
                ctx.fill(x0, y0, x1, y1, 0xFF6E6E6E);
                // Ore specks.
                int c = ORES[row][0];
                int d = ORES[row][1];
                int bwPx = x1 - x0;
                int bhPx = y1 - y0;
                ctx.fill(x0 + bwPx / 5, y0 + bhPx / 4, x0 + bwPx / 5 + 2, y0 + bhPx / 4 + 2, c);
                ctx.fill(x0 + bwPx / 2, y0 + bhPx / 2, x0 + bwPx / 2 + 2, y0 + bhPx / 2 + 2, d);
                ctx.fill(x0 + bwPx * 3 / 4, y0 + bhPx / 5, x0 + bwPx * 3 / 4 + 2, y0 + bhPx / 5 + 2, c);
                ctx.fill(x0, y1 - 1, x1, y1, 0x40000000);
            }
        }
        int px0 = fieldX + (int) Math.round((paddleX - PADDLE_W / 2) * s);
        int px1 = fieldX + (int) Math.round((paddleX + PADDLE_W / 2) * s);
        int py0 = fieldY + (int) Math.round(paddleY() * s);
        int py1 = fieldY + (int) Math.round((paddleY() + PADDLE_H) * s);
        ctx.fill(px0, py0, px1, py1, 0xFF8B5A2B);
        ctx.fill(px0, py0, px1, py0 + 1, 0xFFB07A44);
        int bx = fieldX + (int) Math.round((ballX - BALL / 2) * s);
        int by = fieldY + (int) Math.round((ballY - BALL / 2) * s);
        int size = Math.max(2, (int) Math.round(BALL * s));
        ctx.fill(bx, by, bx + size, by + size, 0xFFF0F0F0);
        // Balls left, bottom left.
        for (int i = 0; i < balls; i++) {
            ctx.fill(fieldX + 3 + i * 5, fieldY + fieldH - 5, fieldX + 6 + i * 5, fieldY + fieldH - 2, 0xFFF0F0F0);
        }
        if (state == State.PLAYING && stuck) {
            var hint = net.minecraft.text.Text.translatable("games.blockphone.bricks.serve");
            ctx.drawText(textRenderer, hint, fieldX + (fieldW - textRenderer.getWidth(hint)) / 2, py0 - 16, 0xFFC0C0CC, false);
        }
    }
}
