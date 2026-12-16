package io.github.efkrdnz.blockphone.client.settings;

import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Do Not Disturb, and a switch per app for its notifications. */
public class NotificationsScreen extends SettingsPage {
    private static final int ROW = 22;

    public NotificationsScreen(Screen parent) {
        super(Text.translatable("settings.blockphone.notifications"), parent);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        PhoneSettings.Data data = PhoneSettings.get();
        y = toggleRow(ctx, Text.translatable("settings.blockphone.dnd"), null, data.doNotDisturb, left, y, width, mouseX, mouseY, () -> {
            data.doNotDisturb = !data.doNotDisturb;
            PhoneSettings.save();
        });
        y += drawWrapped(ctx, Text.translatable("settings.blockphone.dnd.hint"), left + 4, y, width - 8,
                frame.modern() ? ModernUi.colors().muted() : MUTED) + 6;

        List<PhoneApp> apps = PhoneApps.all().stream().filter(PhoneApp::available).filter(PhoneApp::hasNotifications).toList();
        y += drawHeading(ctx, Text.translatable("settings.blockphone.apps"), left + 4, y);
        if (apps.isEmpty()) {
            y += drawCentered(ctx, Text.translatable("settings.blockphone.no_notifying_apps"), y + 4) + 8;
        }
        for (PhoneApp app : apps) {
            boolean on = !PhoneNotifications.muted(app.id());
            y = toggleRow(ctx, app.name(), app, on, left, y, width, mouseX, mouseY, () -> PhoneNotifications.setMuted(app.id(), on));
        }
        return y - top + 4;
    }

    private int toggleRow(DrawContext ctx, Text label, PhoneApp app, boolean on, int left, int y, int width,
                          int mouseX, int mouseY, Runnable toggle) {
        boolean hover = hovered(left, y, width, ROW - 2, mouseX, mouseY);
        if (frame.modern()) {
            int x = left + 5;
            int w = width - 10;
            ModernUi.round(ctx, x, y, w, 21, 7, hover ? ModernUi.colors().tint() : ModernUi.colors().card());
            if (app != null) {
                io.github.efkrdnz.blockphone.client.screen.ModernIcons.draw(ctx, app, x + 4, y + 3, 15);
            }
            int start = app == null ? 6 : 23;
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, label.getString(), w - start - 29),
                    x + start, y + 6, ModernUi.colors().ink(), false);
            drawSwitch(ctx, x + w - 26, y + 4, on);
            hit(x, y, w, 21, toggle);
            return y + 24;
        }
        ctx.fill(left + 2, y, left + width - 2, y + ROW - 2, hover ? 0xFF2A2A36 : CARD);
        int textX = left + 6;
        if (app != null) {
            PhoneHomeScreen.drawIcon(ctx, app.icon(), left + 5, y + 2, 16);
            textX = left + 26;
        }
        ctx.drawText(textRenderer, textRenderer.trimToWidth(label, width - (textX - left) - 30).getString(), textX, y + 6, TEXT, false);
        // A pixel switch.
        int sx = left + width - 24;
        int sy = y + 5;
        ctx.fill(sx - 1, sy - 1, sx + 19, sy + 11, 0xFF0B0B10);
        ctx.fill(sx, sy, sx + 18, sy + 10, on ? 0xFF3F9F5F : 0xFF5A5A6A);
        int knob = on ? sx + 9 : sx + 1;
        ctx.fill(knob, sy + 1, knob + 8, sy + 9, on ? 0xFFFFFFFF : 0xFFB0B0BC);
        hit(left, y, width, ROW - 2, toggle);
        return y + ROW;
    }
}
