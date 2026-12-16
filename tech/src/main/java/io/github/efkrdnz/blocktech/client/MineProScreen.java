package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * The MinePro app: film yourself with the MinePro on your head (everything on your screen,
 * this phone included), and watch or film through the MinePros on your pets.
 */
public class MineProScreen extends ScrollingAppScreen {
    public static final int ACCENT = 0xFFD9731E;
    private static final int ROW = 30;
    private static final String[] PAW = {
            ".o.o.",
            ".o.o.",
            "o...o",
            "..o..",
            ".ooo.",
            ".ooo.",
    };

    private Text status;

    public MineProScreen(Screen parent) {
        super(Text.translatable("app.blocktech.minepro"), parent, ACCENT);
        addTitleButton(CamerasScreen.REFRESH, this::load);
    }

    @Override
    protected void init() {
        super.init();
        load();
    }

    private void load() {
        if (!TechClient.available()) {
            return;
        }
        TechClient.refresh().whenComplete((json, error) -> status = error == null ? null : TechException.describe(error));
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected int titleLeftInset() {
        return frame.modern() ? 14 : 0;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (frame.modern()) ModernIcons.title(ctx, TechClient.MINEPRO_APP, titleX(), titleY());
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        // You.
        y += drawHeading(ctx, Text.translatable("tech.blocktech.minepro.you"), left + 4, y);
        boolean wearing = MineProRecorder.wearing(client);
        boolean filmingMe = MineProRecorder.recording(MineProRecorder.Mode.SELF);
        int cardH = 40;
        boolean sky = frame.modern();
        if (sky) {
            ModernUi.round(ctx, left + 4, y, width - 8, cardH, 7, 0xFF103B52);
            ModernUi.stroke(ctx, left + 4, y, width - 8, cardH, 7, 0xFF2C647C);
        } else {
            ctx.fill(left + 4, y, left + width - 4, y + cardH, CARD);
        }
        Text state = filmingMe ? Text.literal("REC " + MineProRecorder.clock(MineProRecorder.elapsedMs()))
                : MineProRecorder.preparing() ? Text.translatable("tech.blocktech.minepro.getting_ready")
                : Text.translatable(wearing ? "tech.blocktech.minepro.on_head" : "tech.blocktech.minepro.not_worn");
        if (filmingMe && (System.currentTimeMillis() / 500) % 2 == 0) {
            if (sky) ModernUi.round(ctx, left + 9, y + 7, 6, 6, 3, 0xFFFF476D);
            else ctx.fill(left + 9, y + 7, left + 15, y + 13, 0xFFE03030);
        }
        ctx.drawText(textRenderer, state, left + (filmingMe ? 19 : 9), y + 6, filmingMe ? 0xFFFF7070 : TEXT, false);
        PixelButton film = new PixelButton(left + 8, y + 20, width - 16, 14);
        Text label = Text.translatable(filmingMe ? "tech.blocktech.minepro.stop" : "tech.blocktech.minepro.film_me");
        boolean can = wearing || filmingMe;
        film.draw(ctx, textRenderer, label, filmingMe ? 0xFFB03030 : can ? (sky ? 0xFF05778A : ACCENT) : 0xFF4A4A58,
                hovered(film.x(), film.y(), film.width(), film.height(), mouseX, mouseY) ? mouseX : -1, mouseY);
        hit(film.x(), film.y(), film.width(), film.height(), MineProRecorder::toggleSelf);
        y += cardH + 4;
        y += drawWrapped(ctx, Text.translatable(wearing ? "tech.blocktech.minepro.self_hint" : "tech.blocktech.minepro.wear_hint",
                TechClientKeys.recordKeyName()), left + 5, y, width - 10, sky ? ModernUi.colors().muted() : MUTED) + 8;

        // Pets.
        y += drawHeading(ctx, Text.translatable("tech.blocktech.minepro.pets"), left + 4, y);
        List<TechDevice> pets = TechClient.available() ? TechClient.petCams() : List.of();
        for (int i = 0; i < pets.size(); i++) {
            TechDevice pet = pets.get(i);
            if (visible(y, ROW)) {
                boolean hover = hovered(left + 4, y, width - 8, ROW - 2, mouseX, mouseY);
                if (sky) {
                    int tint = ModernUi.dark() ? 0xFF15384A : 0xFFD9F3F7;
                    ModernUi.round(ctx, left + 4, y, width - 8, ROW - 2, 6, hover ? tint : ModernUi.colors().card());
                    ModernUi.round(ctx, left + 8, y + 4, 20, 20, 10, pet.online() ? 0xFF12677D : 0xFF55657C);
                    drawPattern(ctx, PAW, left + 16, y + 11, 0xFFFFFFFF);
                    ctx.drawText(textRenderer, PhoneText.fit(textRenderer, pet.name(), width - 40), left + 33, y + 5, ModernUi.colors().ink(), false);
                    Text line = Text.translatable(pet.online() ? "tech.blocktech.minepro.tap_watch" : "tech.blocktech.offline");
                    ctx.drawText(textRenderer, PhoneText.fit(textRenderer, line.getString(), width - 40), left + 33, y + 16,
                            pet.online() ? ModernUi.colors().muted() : ModernUi.dark() ? 0xFFFFA0B1 : 0xFFAA3348, false);
                } else {
                    ctx.fill(left + 4, y, left + width - 4, y + ROW - 2, hover ? 0xFF2A2A38 : CARD);
                    ctx.fill(left + 8, y + 4, left + 28, y + 24, pet.online() ? 0xFF5A3A1A : 0xFF2A2A2A);
                    drawPattern(ctx, PAW, left + 16, y + 11, pet.online() ? 0xFFFFD9A0 : 0xFF707070);
                    ctx.drawText(textRenderer, pet.name(), left + 33, y + 5, TEXT, false);
                    Text line = Text.translatable(pet.online() ? "tech.blocktech.minepro.tap_watch" : "tech.blocktech.offline");
                    ctx.drawText(textRenderer, line, left + 33, y + 16, pet.online() ? MUTED : 0xFFD06060, false);
                }
            }
            int index = i;
            hit(left + 4, y, width - 8, ROW - 2,
                    () -> HandheldPhone.openViewer(new PetFeedScreen(this, new ArrayList<>(TechClient.petCams()), index)));
            y += ROW;
        }
        if (status != null) {
            y += drawCentered(ctx, status, y + 6) + 10;
        } else if (pets.isEmpty()) {
            y += drawWrapped(ctx, Text.translatable("tech.blocktech.minepro.no_pets"), left + 5, y + 2, width - 10, sky ? ModernUi.colors().muted() : MUTED) + 8;
        }
        y += drawWrapped(ctx, Text.translatable("tech.blocktech.minepro.gallery"), left + 5, y + 4, width - 10, sky ? ModernUi.colors().muted() : MUTED) + 8;
        return y - top + 4;
    }
}
