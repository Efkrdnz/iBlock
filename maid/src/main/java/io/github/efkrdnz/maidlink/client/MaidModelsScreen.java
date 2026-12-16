package io.github.efkrdnz.maidlink.client;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import io.github.efkrdnz.maidlink.ai.AiClient;
import io.github.efkrdnz.maidlink.ai.AiException;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** The models your key can use, straight from the provider. Tap one to use it. */
public class MaidModelsScreen extends ScrollingAppScreen {
    private final MaidSettingsScreen settingsScreen;
    private final List<String> models = new ArrayList<>();
    private boolean loading = true;
    @Nullable
    private Text error;

    public MaidModelsScreen(MaidSettingsScreen parent) {
        super(Text.translatable("maidlink.models.title"), parent, MaidLinkClient.ACCENT);
        this.settingsScreen = parent;
        AiClient.of(AiSettings.get()).models().whenComplete((list, e) -> client.execute(() -> {
            loading = false;
            if (e != null) {
                error = Text.translatable("maidlink.error.ai." + AiException.of(e).code);
            } else {
                models.addAll(list);
            }
        }));
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        if (loading) {
            return drawCentered(ctx, Text.translatable("maidlink.loading"), y + 10) + 24;
        }
        if (error != null) {
            return drawCentered(ctx, error, y + 10) + 24;
        }
        if (models.isEmpty()) {
            return drawCentered(ctx, Text.translatable("maidlink.models.none"), y + 10) + 24;
        }
        AiSettings settings = AiSettings.get();
        String current = settings.model(settings.provider);
        for (String model : models) {
            boolean on = model.equals(current);
            if (visible(y, 13)) {
                boolean hover = hovered(left + 4, y, width - 8, 13, mouseX, mouseY);
                if (frame.modern()) {
                    ModernUi.round(ctx, left + 4, y, width - 8, 13, 6, on ? ModernUi.ACTION : hover ? ModernUi.colors().tint() : ModernUi.colors().card());
                    ctx.drawText(textRenderer, PhoneText.fit(textRenderer, model, width - 20), left + 10, y + 3,
                            on ? TEXT : ModernUi.colors().ink(), false);
                } else {
                    ctx.fill(left + 4, y, left + width - 4, y + 13, on ? MaidLinkClient.ACCENT : hover ? 0xFF2E2E3C : CARD);
                    ctx.drawText(textRenderer, textRenderer.trimToWidth(model, width - 14), left + 7, y + 3, TEXT, false);
                }
            }
            hit(left + 4, y, width - 8, 13, () -> {
                PhoneSounds.click();
                settingsScreen.chooseModel(model);
                close();
            });
            y += 15;
        }
        return y - top + 4;
    }
}
