package io.github.efkrdnz.blockphone.client.games;

import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/**
 * A game on the phone's screen: a score bar on top and the playing field below. The game
 * runs in fixed steps of 1/60 second however fast the game draws. Space, Enter or a click
 * starts it; P pauses; the home button or Escape leaves.
 */
abstract class ArcadeScreen extends PhoneScreen {
    static final double STEP = 1 / 60.0;
    private static final int HEADER = 12;

    enum State { READY, PLAYING, PAUSED, OVER }

    private final String id;
    final int accent;
    State state = State.READY;
    int score;
    private boolean newBest;
    private long lastNanos = -1;
    private double pending;
    // The playing field, in screen coordinates.
    int fieldX;
    int fieldY;
    int fieldW;
    int fieldH;

    ArcadeScreen(String id, Screen parent, int accent) {
        super(Text.translatable("games.blockphone." + id), parent);
        this.id = id;
        this.accent = accent;
    }

    @Override
    protected void init() {
        super.init();
        fieldX = frame.screenLeft();
        fieldY = frame.contentTop() + HEADER;
        fieldW = frame.screenWidth();
        fieldH = frame.screenBottom() - fieldY;
        if (state == State.READY) {
            reset();
        }
    }

    /** Sets up a new game. */
    abstract void reset();

    /** Moves the game on by {@link #STEP}. */
    abstract void step();

    /** Draws the field (it is clipped to it). */
    abstract void draw(DrawContext ctx, int mouseX, int mouseY);

    /** The main button (Space, Enter, a click) while playing. */
    void action() {
    }

    /** Arrow keys and WASD while playing: dx, dy of -1, 0 or 1. */
    void direction(int dx, int dy) {
    }

    /** A click in the field while playing; returns true if it was used. */
    boolean click(double x, double y) {
        action();
        return true;
    }

    /** The line shown before a game starts. */
    Text howToPlay() {
        return Text.translatable("games.blockphone." + id + ".how");
    }

    void gameOver() {
        state = State.OVER;
        newBest = GameScores.submit(id, score);
        sound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F);
    }

    void sound(SoundEvent event, float pitch) {
        if (client != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(event, pitch, 0.5F));
        }
    }

    private void start() {
        reset();
        score = 0;
        newBest = false;
        state = State.PLAYING;
        lastNanos = -1;
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), 0xFF101016);
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long now = Util.getMeasuringTimeNano();
        if (state == State.PLAYING) {
            if (lastNanos >= 0) {
                pending = Math.min(0.1, pending + (now - lastNanos) / 1e9);
                while (pending >= STEP && state == State.PLAYING) {
                    pending -= STEP;
                    step();
                }
            }
        } else {
            pending = 0;
        }
        lastNanos = now;

        int top = frame.contentTop();
        ctx.fill(frame.screenLeft(), top, frame.screenRight(), top + HEADER, accent);
        Text scores = Text.translatable("games.blockphone.score", score, Math.max(score, GameScores.best(id)));
        int titleRoom = frame.screenWidth() - 10 - textRenderer.getWidth(scores);
        if (titleRoom > 12) {
            String shownTitle = textRenderer.getWidth(title) <= titleRoom ? title.getString()
                    : textRenderer.trimToWidth(title.getString(), titleRoom - textRenderer.getWidth("..")) + "..";
            ctx.drawText(textRenderer, shownTitle, frame.screenLeft() + 3, top + 2, 0xFFFFFFFF, true);
        }
        ctx.drawText(textRenderer, scores, frame.screenRight() - 3 - textRenderer.getWidth(scores), top + 2, 0xFFFFFFFF, true);

        ctx.enableScissor(fieldX, fieldY, fieldX + fieldW, fieldY + fieldH);
        draw(ctx, mouseX, mouseY);
        ctx.disableScissor();

        if (state != State.PLAYING) {
            Text heading = switch (state) {
                case READY -> title;
                case PAUSED -> Text.translatable("games.blockphone.paused");
                default -> Text.translatable(newBest ? "games.blockphone.new_best" : "games.blockphone.game_over");
            };
            Text detail = switch (state) {
                case READY -> howToPlay();
                case PAUSED -> Text.translatable("games.blockphone.resume");
                default -> Text.translatable("games.blockphone.final", score);
            };
            var lines = textRenderer.wrapLines(detail, fieldW - 16);
            Text go = Text.translatable(state == State.PAUSED ? "games.blockphone.press_resume" : "games.blockphone.press_start");
            var goLines = textRenderer.wrapLines(go, fieldW - 16);
            int h = 21 + (lines.size() + goLines.size()) * 9;
            int y = fieldY + (fieldH - h) / 2;
            ctx.fill(fieldX + 4, y, fieldX + fieldW - 4, y + h, 0xD0000000);
            ctx.drawText(textRenderer, heading, fieldX + (fieldW - textRenderer.getWidth(heading)) / 2, y + 5,
                    state == State.OVER && newBest ? 0xFFFFE060 : 0xFFFFFFFF, true);
            int ly = y + 17;
            for (OrderedText line : lines) {
                ctx.drawText(textRenderer, line, fieldX + (fieldW - textRenderer.getWidth(line)) / 2, ly, 0xFFC0C0CC, false);
                ly += 9;
            }
            int goColor = (Util.getMeasuringTimeMs() / 500) % 2 == 0 ? accent | 0xFF000000 : 0xFFFFFFFF;
            for (OrderedText line : goLines) {
                ctx.drawText(textRenderer, line, fieldX + (fieldW - textRenderer.getWidth(line)) / 2, ly + 2, goColor, false);
                ly += 9;
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean main = keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER;
        if (state != State.PLAYING) {
            if (main) {
                if (state == State.PAUSED) {
                    state = State.PLAYING;
                    lastNanos = -1;
                } else {
                    start();
                }
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_P -> state = State.PAUSED;
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_W -> direction(0, -1);
            case GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_S -> direction(0, 1);
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_A -> direction(-1, 0);
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_D -> direction(1, 0);
            default -> {
                if (main) {
                    action();
                    return true;
                }
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        return true;
    }

    /** Held keys, for games that move while a key is down. */
    boolean held(int key) {
        return client != null && GLFW.glfwGetKey(client.getWindow().getHandle(), key) == GLFW.GLFW_PRESS;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean inField = mouseX >= fieldX && mouseX < fieldX + fieldW && mouseY >= fieldY && mouseY < fieldY + fieldH;
        if (button == 0 && inField) {
            if (state == State.PLAYING) {
                if (click(mouseX, mouseY)) {
                    return true;
                }
            } else if (state == State.PAUSED) {
                state = State.PLAYING;
                lastNanos = -1;
                return true;
            } else {
                start();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void removed() {
        if (state == State.PLAYING) {
            state = State.PAUSED;
        }
    }
}
