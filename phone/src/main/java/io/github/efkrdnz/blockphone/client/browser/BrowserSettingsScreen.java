package io.github.efkrdnz.blockphone.client.browser;

import io.github.efkrdnz.blockphone.client.browser.cef.BrowserEngine;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The Browser's settings: search engine, phone versions of sites, clearing history and cookies. */
public class BrowserSettingsScreen extends ScrollingAppScreen {
    private static final int ROW = 20;
    private int clearedHistory;
    private int clearedCookies;

    public BrowserSettingsScreen(Screen parent) {
        super(Text.translatable("browser.blockphone.settings"), parent, 0xFF3A6FC4);
    }

    @Override
    public void tick() {
        clearedHistory = Math.max(0, clearedHistory - 1);
        clearedCookies = Math.max(0, clearedCookies - 1);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 2;
        y += drawHeading(ctx, Text.translatable("browser.blockphone.search_engine"), left + 4, y);
        for (BrowserData.Engine engine : BrowserData.Engine.values()) {
            boolean on = BrowserData.engine() == engine;
            boolean hover = hovered(left, y, width, ROW - 2, mouseX, mouseY);
            ctx.fill(left + 2, y, left + width - 2, y + ROW - 2, hover ? 0xFF2A2A36 : CARD);
            ctx.drawText(textRenderer, engine.label, left + 8, y + 5, TEXT, false);
            // A radio dot.
            int rx = left + width - 16;
            ctx.fill(rx, y + 4, rx + 9, y + 13, 0xFF0B0B10);
            ctx.fill(rx + 1, y + 5, rx + 8, y + 12, 0xFF2A2A34);
            if (on) {
                ctx.fill(rx + 2, y + 6, rx + 7, y + 11, 0xFF3A6FC4);
            }
            hit(left, y, width, ROW - 2, () -> BrowserData.setEngine(engine));
            y += ROW;
        }
        y += 4;
        y += drawHeading(ctx, Text.translatable("browser.blockphone.sites"), left + 4, y);
        boolean mobile = BrowserData.mobile();
        y = toggle(ctx, Text.translatable("browser.blockphone.mobile"), mobile, left, y, width, mouseX, mouseY,
                () -> BrowserData.setMobile(!mobile));
        y += drawWrapped(ctx, Text.translatable("browser.blockphone.mobile_hint"), left + 6, y, width - 12, MUTED) + 6;
        boolean sharp = BrowserData.sharp();
        y = toggle(ctx, Text.translatable("browser.blockphone.sharp"), sharp, left, y, width, mouseX, mouseY,
                () -> BrowserData.setSharp(!sharp));
        y += drawWrapped(ctx, Text.translatable("browser.blockphone.sharp_hint"), left + 6, y, width - 12, MUTED) + 6;

        y += drawHeading(ctx, Text.translatable("browser.blockphone.privacy"), left + 4, y);
        y = button(ctx, Text.translatable(clearedHistory > 0 ? "browser.blockphone.cleared" : "browser.blockphone.clear_history"),
                left, y, width, mouseX, mouseY, () -> {
                    BrowserData.clearHistory();
                    clearedHistory = 40;
                });
        if (BrowserApp.engineInstalled()) {
            y = button(ctx, Text.translatable(clearedCookies > 0 ? "browser.blockphone.cleared" : "browser.blockphone.clear_cookies"),
                    left, y, width, mouseX, mouseY, () -> {
                        BrowserEngine.clearCookies();
                        clearedCookies = 40;
                    });
        }
        return y - top + 4;
    }

    /** A row with a switch on the right; returns the y below it. */
    private int toggle(DrawContext ctx, Text label, boolean on, int left, int y, int width, int mouseX, int mouseY,
                       Runnable flip) {
        boolean hover = hovered(left, y, width, ROW - 2, mouseX, mouseY);
        ctx.fill(left + 2, y, left + width - 2, y + ROW - 2, hover ? 0xFF2A2A36 : CARD);
        ctx.drawText(textRenderer, label, left + 8, y + 5, TEXT, false);
        int sx = left + width - 24;
        int sy = y + 4;
        ctx.fill(sx - 1, sy - 1, sx + 19, sy + 11, 0xFF0B0B10);
        ctx.fill(sx, sy, sx + 18, sy + 10, on ? 0xFF3F9F5F : 0xFF5A5A6A);
        int knob = on ? sx + 9 : sx + 1;
        ctx.fill(knob, sy + 1, knob + 8, sy + 9, on ? 0xFFFFFFFF : 0xFFB0B0BC);
        hit(left, y, width, ROW - 2, flip);
        return y + ROW;
    }

    private int button(DrawContext ctx, Text label, int left, int y, int width, int mouseX, int mouseY, Runnable action) {
        boolean hover = hovered(left, y, width, ROW - 2, mouseX, mouseY);
        ctx.fill(left + 2, y, left + width - 2, y + ROW - 2, hover ? 0xFF2A2A36 : CARD);
        ctx.drawText(textRenderer, label, left + 8, y + 5, 0xFFE06060, false);
        hit(left, y, width, ROW - 2, action);
        return y + ROW;
    }
}
