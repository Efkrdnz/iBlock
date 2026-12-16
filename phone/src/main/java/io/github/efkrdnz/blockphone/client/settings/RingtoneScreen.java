package io.github.efkrdnz.blockphone.client.settings;

import io.github.efkrdnz.blockphone.client.api.PhoneRingtones;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.sound.Ringtones;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Pick the ringtone: tapping one plays it once and chooses it. */
public class RingtoneScreen extends SettingsPage {
    private static final int ROW = 22;

    public RingtoneScreen(Screen parent) {
        super(Text.translatable("settings.blockphone.ringtone"), parent);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        List<String> ids = new ArrayList<>();
        Ringtones.ALL.forEach(r -> ids.add(r.id()));
        ids.add(Ringtones.SILENT);
        String selected = PhoneRingtones.selected();
        for (String id : ids) {
            boolean on = id.equals(selected);
            boolean hover = hovered(left, y, width, ROW - 2, mouseX, mouseY);
            if (frame.modern()) {
                int x = left + 5;
                int w = width - 10;
                groupRow(ctx, x, y, w, ROW, id.equals(ids.getFirst()), id.equals(ids.getLast()), hover);
                if (on) {
                    check(ctx, x + w - 15, y + 7, ModernUi.colors().blue());
                }
                ctx.drawText(textRenderer, PhoneText.fit(textRenderer, PhoneRingtones.name(id).getString(), w - 26),
                        x + 6, y + 7, on ? ModernUi.colors().blue() : ModernUi.colors().ink(), false);
                hit(x, y, w, ROW, () -> {
                    PhoneRingtones.select(id);
                    PhoneRingtones.preview(id);
                });
                y += ROW;
                continue;
            }
            ctx.fill(left + 2, y, left + width - 2, y + ROW - 2, hover ? 0xFF2A2A36 : CARD);
            // A round pixel radio button.
            int rx = left + 7;
            int ry = y + 5;
            ctx.fill(rx + 1, ry, rx + 9, ry + 10, 0xFF8A8A98);
            ctx.fill(rx, ry + 1, rx + 10, ry + 9, 0xFF8A8A98);
            ctx.fill(rx + 1, ry + 1, rx + 9, ry + 9, 0xFF16161C);
            if (on) {
                ctx.fill(rx + 3, ry + 2, rx + 7, ry + 8, 0xFF5BD75B);
                ctx.fill(rx + 2, ry + 3, rx + 8, ry + 7, 0xFF5BD75B);
            }
            ctx.drawText(textRenderer, PhoneRingtones.name(id), left + 22, y + 6, TEXT, false);
            hit(left, y, width, ROW - 2, () -> {
                PhoneRingtones.select(id);
                PhoneRingtones.preview(id);
            });
            y += ROW;
        }
        y += drawWrapped(ctx, Text.translatable(PhoneSettings.get().doNotDisturb
                ? "settings.blockphone.ringtone.dnd" : "settings.blockphone.ringtone.hint"), left + 4, y + 2, width - 8,
                frame.modern() ? ModernUi.colors().muted() : MUTED) + 6;
        return y - top;
    }

    @Override
    public void removed() {
        super.removed();
        if (!PhoneRingtones.ringing()) {
            PhoneRingtones.stopRinging();
        }
    }
}
