package io.github.efkrdnz.blockphone.client.settings;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.SkyGrid;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings.IconSize;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The preview uses the same four-column geometry and artwork as the Sky home screen. */
public final class IconSizeScreen extends SettingsPage {
    private static final IconSize[] OPTIONS = IconSize.values();
    private static final int ROW = 24;
    private final SkyGrid preview = new SkyGrid(false);
    private final List<PhoneApp> examples = List.of("camera", "gallery", "notes", "maps").stream()
            .map(id -> PhoneApps.get(BlockPhone.id(id))).filter(Objects::nonNull).toList();

    public IconSizeScreen(Screen parent) {
        super(Text.translatable("settings.blockphone.icon_size"), parent);
    }

    static Text name(IconSize size) {
        return Text.translatable("settings.blockphone.icon_size." + size.name().toLowerCase(Locale.ROOT));
    }

    @Override
    protected void init() {
        super.init();
        preview.layout(examples, 0, 0, frame.screenWidth(), frame.screenBottom() - frame.contentTop(), 0);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        IconSize selected = PhoneSettings.iconSize();
        if (visible(top, 47)) {
            int size = preview.iconSize(selected);
            ModernUi.round(ctx, left + 2, top + 4, width - 4, 42, 9, ModernUi.colors().tint());
            for (int i = 0; i < examples.size(); i++) {
                int cx = left + (2 * i + 1) * width / 8;
                ModernIcons.draw(ctx, examples.get(i), cx - size / 2, top + 25 - size / 2, size);
            }
        }
        int x = left + 5;
        int w = width - 10;
        int y = top + 51;
        for (IconSize option : OPTIONS) {
            boolean active = selected == option;
            boolean hover = hovered(x, y, w, ROW, mouseX, mouseY);
            groupRow(ctx, x, y, w, ROW, option == IconSize.SMALL, option == IconSize.LARGE, hover);
            int color = active ? ModernUi.colors().blue() : ModernUi.colors().ink();
            int sample = option.pixels(11, 14);
            ModernUi.round(ctx, x + 13 - sample / 2, y + ROW / 2 - sample / 2, sample, sample,
                    sample / 4, active ? ModernUi.colors().blue() : ModernUi.colors().muted());
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, name(option).getString(), w - 45),
                    x + 25, y + 8, color, false);
            if (active) check(ctx, x + w - 16, y + 8, ModernUi.colors().blue());
            hit(x, y, w, ROW, () -> PhoneSettings.setIconSize(option));
            y += ROW;
        }
        y += drawWrapped(ctx, Text.translatable("settings.blockphone.icon_size.hint"), left + 9,
                y + 8, width - 18, ModernUi.colors().muted());
        return y - top + 14;
    }
}
