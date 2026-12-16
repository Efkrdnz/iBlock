package io.github.efkrdnz.blockphone.client.paint;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

/** Paint's start: a new blank canvas in one of three shapes, or a photo from the gallery to draw on. */
public class PaintHomeScreen extends AppScreen {
    public static final int ACCENT = 0xFFD06A28;

    private record Choice(Text label, Text detail, int color, Runnable action) {
    }

    private final List<PixelButton> boxes = new ArrayList<>();
    private List<Choice> choices = List.of();

    public PaintHomeScreen(Screen parent) {
        super(Text.translatable("app.blockphone.paint"), parent, ACCENT);
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        choices = List.of(
                new Choice(Text.translatable("paint.blockphone.new_tall"), Text.literal("270 x 480"), 0xFF3A3A48,
                        () -> open(PaintScreen.blank(this, 270, 480))),
                new Choice(Text.translatable("paint.blockphone.new_wide"), Text.literal("480 x 270"), 0xFF3A3A48,
                        () -> open(PaintScreen.blank(this, 480, 270))),
                new Choice(Text.translatable("paint.blockphone.new_square"), Text.literal("360 x 360"), 0xFF3A3A48,
                        () -> open(PaintScreen.blank(this, 360, 360))),
                new Choice(Text.translatable("paint.blockphone.edit_photo"), Text.translatable("paint.blockphone.edit_photo_detail"),
                        ACCENT, () -> open(GalleryScreen.picker(this, Text.translatable("paint.blockphone.pick"),
                        path -> open(PaintScreen.photo(this, path))))));
        boxes.clear();
        int y = appTop() + 6;
        for (int i = 0; i < choices.size(); i++) {
            if (i == choices.size() - 1) {
                y += 6;
            }
            boxes.add(new PixelButton(frame.screenLeft() + 6, y, frame.screenWidth() - 12, 24));
            y += 27;
        }
    }

    private void open(Screen screen) {
        if (client != null) {
            client.setScreen(screen);
        }
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        for (int i = 0; i < choices.size(); i++) {
            Choice choice = choices.get(i);
            PixelButton box = boxes.get(i);
            if (frame.modern()) {
                box.draw(ctx, textRenderer, Text.empty(), ModernUi.colors().card(), mouseX, mouseY);
                int cy = box.y() + box.height() / 2;
                ModernUi.round(ctx, box.x() + 5, cy - 8, 16, 16, 6, choice.color());
                ctx.drawText(textRenderer, "+", box.x() + 10, cy - 4, 0xFFFFFFFF, false);
                int avail = box.width() - 29;
                ctx.drawText(textRenderer, textRenderer.trimToWidth(choice.label().getString(), avail), box.x() + 25, cy - 9, ModernUi.colors().ink(), false);
                ctx.drawText(textRenderer, textRenderer.trimToWidth(choice.detail().getString(), avail), box.x() + 25, cy + 1, ModernUi.colors().muted(), false);
                continue;
            }
            box.draw(ctx, textRenderer, Text.empty(), choice.color(), mouseX, mouseY);
            ctx.drawText(textRenderer, choice.label(), box.x() + 6, box.y() + 4, 0xFFFFFFFF, true);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(choice.detail().getString(), box.width() - 12),
                    box.x() + 6, box.y() + 14, 0xFFC8C8D0, false);
        }
        int y = boxes.get(boxes.size() - 1).y() + 32;
        for (OrderedText line : textRenderer.wrapLines(Text.translatable("paint.blockphone.home_hint"), frame.screenWidth() - 12)) {
            ctx.drawText(textRenderer, line, frame.screenLeft() + 6, y, 0xFF8A8A9A, false);
            y += 9;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (int i = 0; i < boxes.size(); i++) {
                if (boxes.get(i).contains(mouseX, mouseY)) {
                    PhoneSounds.click();
                    choices.get(i).action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
