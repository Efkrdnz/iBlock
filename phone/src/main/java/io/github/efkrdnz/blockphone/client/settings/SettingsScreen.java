package io.github.efkrdnz.blockphone.client.settings;

import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.api.PhoneRingtones;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.Identifier;
import io.github.efkrdnz.blockphone.client.wallpaper.WallpaperScreen;
import io.github.efkrdnz.blockphone.client.wallpaper.Wallpapers;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** The Settings app: wallpaper, notifications, apps' own settings, and the phone's version. */
public class SettingsScreen extends SettingsPage {
    public static final int ACCENT = 0xFF5A5A66;
    private static final int ROW = 22;
    private String query = "";
    private TextFieldWidget search;
    private final List<PhoneApp> appSettings = new ArrayList<>();

    public SettingsScreen(Screen parent) {
        super(Text.translatable("app.blockphone.settings"), parent);
    }

    @Override
    protected void init() {
        super.init();
        appSettings.clear();
        for (PhoneApp app : PhoneApps.all()) {
            if (app.available() && app.createSettingsScreen(this) != null) {
                appSettings.add(app);
            }
        }
        if (!frame.modern()) {
            search = null;
            query = "";
            return;
        }
        Text hint = Text.translatable("settings.blockphone.search");
        search = new TextFieldWidget(textRenderer, frame.screenLeft() + 21, appTop() + 9, frame.screenWidth() - 43, 10, hint);
        search.setDrawsBackground(false);
        search.setText(query);
        search.setChangedListener(value -> {
            query = value;
            scroll = 0;
        });
        addDrawableChild(search);
    }

    @Override
    protected int scrollTop() {
        return appTop() + (frame.modern() ? 25 : 0);
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (search == null) return;
        var colors = ModernUi.colors();
        search.setEditableColor(colors.ink());
        int x = frame.screenLeft() + 5;
        int y = appTop() + 5;
        int w = frame.screenWidth() - 10;
        ModernUi.round(ctx, x, y, w, 17, 7, colors.card());
        ModernUi.stroke(ctx, x, y, w, 17, 7, search.isFocused() ? colors.blue() : colors.line());
        ModernIcons.Symbol.SEARCH.draw(ctx, x + 4, y + 4, 9, colors.muted());
        if (query.isEmpty() && !search.isFocused()) {
            String placeholder = Text.translatable("settings.blockphone.search").getString();
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, placeholder, w - 22), x + 16, y + 4, colors.muted(), false);
        }
        if (!query.isEmpty()) {
            ctx.drawText(textRenderer, "x", x + w - 12, y + 4, colors.blue(), false);
            hit(x + w - 16, y, 16, 17, () -> search.setText(""));
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        if (frame.modern()) {
            return drawSky(ctx, left, top, width, mouseX, mouseY);
        }
        int y = top + 4;
        y += drawHeading(ctx, Text.translatable("settings.blockphone.personalise"), left + 4, y);
        y = row(ctx, Text.translatable("settings.blockphone.os"), OperatingSystemScreen.name(false),
                null, left, y, width, mouseX, mouseY, () -> client.setScreen(new OperatingSystemScreen(this)));
        // Wallpaper, with a small preview.
        boolean hover = hovered(left, y, width, ROW + 8, mouseX, mouseY);
        ctx.fill(left + 2, y, left + width - 2, y + ROW + 8, hover ? 0xFF2A2A36 : CARD);
        Wallpapers.draw(ctx, left + 6, y + 3, 15, 24);
        int textW = width - 40;
        ctx.drawText(textRenderer, Text.translatable("settings.blockphone.wallpaper"), left + 26, y + 6, TEXT, false);
        ctx.drawText(textRenderer, textRenderer.trimToWidth(Text.translatable("settings.blockphone.wallpaper.hint"), textW).getString(),
                left + 26, y + 16, MUTED, false);
        ctx.drawText(textRenderer, ">", left + width - 10, y + 11, MUTED, false);
        hit(left, y, width, ROW + 8, () -> client.setScreen(new WallpaperScreen(this)));
        y += ROW + 12;

        y = row(ctx, Text.translatable("settings.blockphone.notifications"),
                Text.translatable(PhoneSettings.get().doNotDisturb ? "settings.blockphone.dnd_on" : "settings.blockphone.notifications.hint"),
                null, left, y, width, mouseX, mouseY, () -> client.setScreen(new NotificationsScreen(this)));
        y = row(ctx, Text.translatable("settings.blockphone.ringtone"),
                io.github.efkrdnz.blockphone.client.api.PhoneRingtones.name(io.github.efkrdnz.blockphone.client.api.PhoneRingtones.selected()),
                null, left, y, width, mouseX, mouseY, () -> client.setScreen(new RingtoneScreen(this)));
        y += 4;

        // Apps with their own settings page.
        if (!appSettings.isEmpty()) {
            y += drawHeading(ctx, Text.translatable("settings.blockphone.apps"), left + 4, y);
            for (PhoneApp app : appSettings) {
                y = row(ctx, app.name(), null, app.icon(), left, y, width, mouseX, mouseY, () -> {
                    Screen screen = app.createSettingsScreen(this);
                    if (screen != null) {
                        client.setScreen(screen);
                    }
                });
            }
            y += 4;
        }

        y += drawHeading(ctx, Text.translatable("settings.blockphone.about"), left + 4, y);
        String version = FabricLoader.getInstance().getModContainer("blockphone")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        ctx.fill(left + 2, y, left + width - 2, y + ROW, CARD);
        ctx.drawText(textRenderer, Text.translatable("settings.blockphone.version", version), left + 6, y + 7, TEXT, false);
        y += ROW + 4;
        return y - top;
    }

    private enum Symbol { SYSTEM, DARK_MODE, WALLPAPER, ICONS, BELL, NOTE, APP }

    private record Entry(Text title, Text detail, Symbol symbol, PhoneApp app, Runnable open) {
    }

    private int drawSky(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        String term = query.strip().toLowerCase(Locale.ROOT);
        List<Entry> options = new ArrayList<>();
        options.add(new Entry(Text.translatable("settings.blockphone.os"), OperatingSystemScreen.name(true),
                Symbol.SYSTEM, null, () -> client.setScreen(new OperatingSystemScreen(this))));
        options.add(new Entry(Text.translatable("settings.blockphone.dark_mode"), null,
                Symbol.DARK_MODE, null, () -> PhoneSettings.setDarkMode(!PhoneSettings.darkMode())));
        options.add(new Entry(Text.translatable("settings.blockphone.wallpaper"), null,
                Symbol.WALLPAPER, null, () -> client.setScreen(new WallpaperScreen(this))));
        options.add(new Entry(Text.translatable("settings.blockphone.icon_size"), IconSizeScreen.name(PhoneSettings.iconSize()),
                Symbol.ICONS, null, () -> client.setScreen(new IconSizeScreen(this))));
        options.add(new Entry(Text.translatable("settings.blockphone.notifications"),
                PhoneSettings.get().doNotDisturb ? Text.translatable("settings.blockphone.dnd_on") : null,
                Symbol.BELL, null, () -> client.setScreen(new NotificationsScreen(this))));
        options.add(new Entry(Text.translatable("settings.blockphone.ringtone"), PhoneRingtones.name(PhoneRingtones.selected()),
                Symbol.NOTE, null, () -> client.setScreen(new RingtoneScreen(this))));
        List<Entry> apps = new ArrayList<>();
        for (PhoneApp app : appSettings) {
            if (app.available()) {
                apps.add(new Entry(app.name(), null, Symbol.APP, app, () -> {
                    Screen next = app.createSettingsScreen(this);
                    if (next != null) client.setScreen(next);
                }));
            }
        }
        int y = group(ctx, "settings.blockphone.personalise", options, term, left, top, width, mouseX, mouseY);
        y = group(ctx, "settings.blockphone.apps", apps, term, left, y, width, mouseX, mouseY);
        String version = FabricLoader.getInstance().getModContainer("blockphone")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        Text about = Text.translatable("settings.blockphone.version", version);
        if (term.isEmpty() || about.getString().toLowerCase(Locale.ROOT).contains(term)
                || Text.translatable("settings.blockphone.about").getString().toLowerCase(Locale.ROOT).contains(term)) {
            y += drawHeading(ctx, Text.translatable("settings.blockphone.about"), left + 9, y);
            var colors = ModernUi.colors();
            ModernUi.round(ctx, left + 5, y, width - 10, 22, 7, colors.card());
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, about.getString(), width - 22),
                    left + 11, y + 7, colors.ink(), false);
            y += 26;
        }
        if (y == top) {
            y += drawCentered(ctx, Text.translatable("settings.blockphone.no_results"), top + 18) + 22;
        }
        return y - top + 5;
    }

    private int group(DrawContext ctx, String key, List<Entry> rows, String term, int left, int y, int width, int mx, int my) {
        Text heading = Text.translatable(key);
        if (!term.isEmpty() && !heading.getString().toLowerCase(Locale.ROOT).contains(term)) {
            rows.removeIf(row -> !row.title.getString().toLowerCase(Locale.ROOT).contains(term)
                    && (row.detail == null || !row.detail.getString().toLowerCase(Locale.ROOT).contains(term))
                    && !(row.symbol == Symbol.BELL && Text.translatable("settings.blockphone.dnd").getString()
                            .toLowerCase(Locale.ROOT).contains(term)));
        }
        if (rows.isEmpty()) return y;
        var colors = ModernUi.colors();
        y += drawHeading(ctx, heading, left + 9, y);
        int x = left + 5;
        int w = width - 10;
        for (int i = 0; i < rows.size(); i++) {
            Entry row = rows.get(i);
            int h = row.detail == null ? 23 : 27;
            if (visible(y, h)) {
                boolean hover = hovered(x, y, w, h, mx, my);
                groupRow(ctx, x, y, w, h, i == 0, i == rows.size() - 1, hover);
                int mid = y + h / 2;
                if (row.app != null) {
                    ModernIcons.draw(ctx, row.app, x + 5, mid - 8, 16);
                } else {
                    icon(ctx, row.symbol, x + 5, mid - 8);
                }
                boolean toggle = row.symbol == Symbol.DARK_MODE;
                int textW = w - (toggle ? 55 : 38);
                int titleY = row.detail == null ? mid - 4 : mid - 9;
                if ((row.symbol == Symbol.SYSTEM || toggle) && textRenderer.getWidth(row.title) > textW) {
                    PhoneText.drawCenteredFitted(ctx, textRenderer, row.title, x + 25 + textW / 2,
                            titleY, textW, colors.ink(), false);
                } else {
                    ctx.drawText(textRenderer, PhoneText.fit(textRenderer, row.title.getString(), textW),
                            x + 25, titleY, colors.ink(), false);
                }
                if (row.detail != null) {
                    ctx.drawText(textRenderer, PhoneText.fit(textRenderer, row.detail.getString(), textW),
                            x + 25, mid + 1, colors.muted(), false);
                }
                if (toggle) {
                    drawSwitch(ctx, x + w - 26, mid - 6, PhoneSettings.darkMode());
                } else {
                    chevron(ctx, x + w - 7, mid - 3, 1, hover ? colors.blue() : 0xFF899EB8);
                }
                hit(x, y, w, h, row.open);
            }
            y += h;
        }
        return y + 5;
    }

    private static void icon(DrawContext ctx, Symbol symbol, int x, int y) {
        int color = switch (symbol) {
            case SYSTEM -> ModernUi.ACTION;
            case DARK_MODE -> 0xFF394675;
            case WALLPAPER -> 0xFF159B82;
            case ICONS -> 0xFF4761C7;
            case BELL -> 0xFFE45168;
            case NOTE -> 0xFF8564D6;
            default -> ModernUi.colors().muted();
        };
        ModernUi.round(ctx, x, y, 16, 16, 5, color);
        switch (symbol) {
            case SYSTEM -> {
                ModernUi.stroke(ctx, x + 4, y + 2, 8, 12, 2, 0xFFFFFFFF);
                ctx.fill(x + 6, y + 11, x + 10, y + 12, 0xFFFFFFFF);
            }
            case DARK_MODE -> ModernIcons.Symbol.QUIET.draw(ctx, x + 2, y + 2, 12, 0xFFFFFFFF);
            case WALLPAPER -> {
                ModernUi.round(ctx, x + 9, y + 3, 4, 4, 2, 0xFFFFDA82);
                ModernIcons.Symbol.MOUNTAINS.draw(ctx, x + 1, y + 1, 14, 0xFFFFFFFF);
            }
            case ICONS -> {
                for (int i = 0; i < 4; i++) {
                    ModernUi.round(ctx, x + 3 + (i % 2) * 6, y + 3 + (i / 2) * 6, 4, 4, 1,
                            i == 3 ? 0xFF9BDBFF : 0xFFFFFFFF);
                }
            }
            case BELL -> {
                ModernUi.round(ctx, x + 4, y + 3, 8, 9, 4, 0xFFFFFFFF);
                ctx.fill(x + 3, y + 9, x + 13, y + 11, 0xFFFFFFFF);
                ctx.fill(x + 7, y + 12, x + 9, y + 13, 0xFFFFFFFF);
            }
            case NOTE -> {
                ctx.fill(x + 8, y + 3, x + 10, y + 11, 0xFFFFFFFF);
                ctx.fill(x + 9, y + 3, x + 13, y + 5, 0xFFFFFFFF);
                ModernUi.round(ctx, x + 4, y + 9, 6, 4, 2, 0xFFFFFFFF);
            }
            default -> { }
        }
    }

    /** A tappable row with an optional icon and second line; returns the y below it. */
    private int row(DrawContext ctx, Text label, Text hint, Identifier icon, int left, int y, int width,
                    int mouseX, int mouseY, Runnable action) {
        boolean hover = hovered(left, y, width, ROW, mouseX, mouseY);
        ctx.fill(left + 2, y, left + width - 2, y + ROW - 2, hover ? 0xFF2A2A36 : CARD);
        int textX = left + 6;
        if (icon != null) {
            PhoneHomeScreen.drawIcon(ctx, icon, left + 5, y + 2, 16);
            textX = left + 26;
        }
        int textW = width - (textX - left) - 14;
        if (hint == null) {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(label, textW).getString(), textX, y + 6, TEXT, false);
        } else {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(label, textW).getString(), textX, y + 2, TEXT, false);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(hint, textW).getString(), textX, y + 11, MUTED, false);
        }
        ctx.drawText(textRenderer, ">", left + width - 10, y + 6, MUTED, false);
        hit(left, y, width, ROW - 2, action);
        return y + ROW;
    }
}
