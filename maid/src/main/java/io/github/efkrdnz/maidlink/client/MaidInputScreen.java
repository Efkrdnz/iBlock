package io.github.efkrdnz.maidlink.client;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import io.github.efkrdnz.maidlink.client.messages.MaidInputs;
import io.github.efkrdnz.maidlink.client.messages.MaidVoice;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

final class MaidInputScreen extends ScrollingAppScreen {
    private List<MaidInputs.Device> devices = MaidInputs.available();

    MaidInputScreen(MaidSettingsScreen parent) {
        super(Text.translatable("maidlink.input.title"), parent, MaidLinkClient.ACCENT);
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        AiSettings settings = AiSettings.get();
        boolean missing = !settings.microphone.isEmpty() && MaidInputs.resolve(devices, settings.microphone) == null;
        int x = left + 4, w = width - 8, y = top + 4;
        int ink = frame.modern() ? ModernUi.colors().ink() : TEXT;
        Text hint = Text.translatable(missing ? "maidlink.input.missing" : "maidlink.input.hint");
        for (var line : textRenderer.wrapLines(hint, w)) {
            ctx.drawText(textRenderer, line, x, y, ink, false);
            y += 10;
        }
        float level = MaidVoice.inputLevel();
        if (level >= 0) {
            ctx.drawText(textRenderer, Text.translatable("maidlink.input.level"), x, y, ink, false);
            ctx.fill(x, y + 10, x + w, y + 13, MUTED);
            ctx.fill(x, y + 10, x + Math.round(w * Math.min(1, level * 5)), y + 13, 0xFF32B875);
            y += 16;
        }
        y += 4;
        for (int i = -1; i < devices.size(); i++) {
            String id = i < 0 ? "" : devices.get(i).id();
            Text label = i < 0 ? Text.translatable("maidlink.input.default") : Text.literal(devices.get(i).label());
            boolean on = id.equals(settings.microphone);
            var lines = textRenderer.wrapLines(label, w - 12);
            int height = lines.size() * 10 + 6;
            int color = on ? (frame.modern() ? ModernUi.ACTION : MaidLinkClient.ACCENT)
                    : frame.modern() ? ModernUi.colors().tint() : CARD;
            if (hovered(x, y, w, height, mouseX, mouseY) && !on) color = 0xFF505565;
            if (frame.modern()) ModernUi.round(ctx, x, y, w, height, 5, color);
            else ctx.fill(x, y, x + w, y + height, color);
            int ty = y + 4;
            for (var line : lines) {
                ctx.drawText(textRenderer, line, x + 6, ty, on || color == 0xFF505565 ? TEXT : ink, false);
                ty += 10;
            }
            hit(x, y, w, height, () -> {
                PhoneSounds.click();
                settings.microphone = id;
                settings.save();
            });
            y += height + 3;
        }
        ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable("maidlink.input.refresh"), x + w / 2, y + 4, ink);
        hit(x, y, w, 16, () -> {
            PhoneSounds.click();
            devices = MaidInputs.available();
            scroll = 0;
        });
        return y + 20 - top;
    }
}
