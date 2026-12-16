package io.github.efkrdnz.blockphone.client.games;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The list of games, each with its best score. */
public class GamesScreen extends AppScreen {
    public static final int ACCENT = 0xFF2E9A50;

    private record Game(String id, int color, Function<Screen, Screen> open) {
    }

    private static final List<Game> GAMES = List.of(
            new Game("snake", 0xFF3F8F3F, SnakeGame::new),
            new Game("bricks", 0xFF5A5A70, BrickBreakerGame::new),
            new Game("stack", 0xFF4A6FD0, StackGame::new));

    private final List<PixelButton> boxes = new ArrayList<>();

    public GamesScreen(Screen parent) {
        super(Text.translatable("app.blockphone.games"), parent, ACCENT);
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        boxes.clear();
        int y = appTop() + 6;
        for (int i = 0; i < GAMES.size(); i++) {
            boxes.add(new PixelButton(frame.screenLeft() + 6, y, frame.screenWidth() - 12, 30));
            y += 34;
        }
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        for (int i = 0; i < GAMES.size(); i++) {
            Game game = GAMES.get(i);
            PixelButton box = boxes.get(i);
            int best = GameScores.best(game.id());
            Text detail = best > 0 ? Text.translatable("games.blockphone.best", best) : Text.translatable("games.blockphone.not_played");
            if (frame.modern()) {
                box.draw(ctx, textRenderer, Text.empty(), ModernUi.colors().card(), mouseX, mouseY);
                int cy = box.y() + box.height() / 2;
                ModernUi.round(ctx, box.x() + 5, cy - 8, 16, 16, 6, game.color());
                ctx.drawText(textRenderer, ">", box.x() + 10, cy - 4, 0xFFFFFFFF, false);
                int avail = box.width() - 29;
                ctx.drawText(textRenderer, textRenderer.trimToWidth(Text.translatable("games.blockphone." + game.id()).getString(), avail), box.x() + 25, cy - 9, ModernUi.colors().ink(), false);
                ctx.drawText(textRenderer, textRenderer.trimToWidth(detail.getString(), avail), box.x() + 25, cy + 1, ModernUi.colors().muted(), false);
                continue;
            }
            box.draw(ctx, textRenderer, Text.empty(), game.color(), mouseX, mouseY);
            ctx.drawText(textRenderer, Text.translatable("games.blockphone." + game.id()), box.x() + 6, box.y() + 5, 0xFFFFFFFF, true);
            ctx.drawText(textRenderer, detail, box.x() + 6, box.y() + 17, 0xFFD8D8E0, false);
            Text play = Text.literal(">");
            ctx.drawText(textRenderer, play, box.x() + box.width() - 10, box.y() + 11, 0xFFFFFFFF, true);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (int i = 0; i < boxes.size(); i++) {
                if (boxes.get(i).contains(mouseX, mouseY) && client != null) {
                    PhoneSounds.click();
                    client.setScreen(GAMES.get(i).open().apply(this));
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
