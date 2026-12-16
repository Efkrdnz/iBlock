package io.github.efkrdnz.blocksocial.client.web;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

/**
 * BlockWeb's start page: an address bar, your own sites, and a directory of listed sites in the
 * world, newest or most visited first.
 */
public class WebHomeScreen extends SocialScreen {
    public static final int ACCENT = 0xFF8A5A2B;
    private static final int BAR = 18;
    private static final int TABS = 13;
    static final int ROW = 22;

    private static boolean lastPopular;

    private final List<JsonObject> sites = new ArrayList<>();
    private final List<JsonObject> mine = new ArrayList<>();
    private int limit = 3;
    private boolean popular = lastPopular;
    private boolean loaded;
    private int generation;
    private TextFieldWidget address;
    private String addressText = "";
    private PixelButton go;

    public WebHomeScreen(Screen parent) {
        super(Text.translatable("app.blocksocial.blockweb"), parent, ACCENT);
    }

    @Override
    protected void init() {
        super.init();
        int left = frame.screenLeft();
        address = SocialStyle.field(textRenderer, left + 3, appTop() + 3, frame.screenWidth() - 24, 12,
                Text.translatable("web.blocksocial.address"));
        address.setMaxLength(64);
        address.setPlaceholder(Text.translatable("web.blocksocial.address_hint").formatted(Formatting.GRAY));
        address.setText(addressText);
        address.setChangedListener(text -> addressText = text);
        addDrawableChild(address);
        go = new PixelButton(frame.screenRight() - 19, appTop() + 3, 16, 12);
        // Coming back from a site or from creating one: the lists may have changed.
        reload();
    }

    @Override
    protected int scrollTop() {
        return appTop() + BAR + TABS;
    }

    private void reload() {
        if (!SocialClient.available()) {
            return;
        }
        int request = ++generation;
        if (!loaded) {
            status = Text.translatable("social.blocksocial.loading");
        }
        JsonObject args = new JsonObject();
        args.addProperty("sort", popular ? "popular" : "new");
        SocialClient.request("web_directory", args).whenComplete((json, error) -> {
            if (request != generation) {
                return;
            }
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            loaded = true;
            sites.clear();
            mine.clear();
            for (JsonElement site : json.getAsJsonArray("sites")) {
                sites.add(site.getAsJsonObject());
            }
            for (JsonElement site : json.getAsJsonArray("mine")) {
                mine.add(site.getAsJsonObject());
            }
            limit = json.get("limit").getAsInt();
            status = sites.isEmpty() ? Text.translatable("web.blocksocial.empty") : null;
        });
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (!SocialClient.available()) {
            return;
        }
        int left = frame.screenLeft();
        int top = appTop();
        if (!PhoneAppearance.modern()) {
            ctx.fill(left, top, frame.screenRight(), top + BAR, 0xFF181820);
        }
        go.draw(ctx, textRenderer, Text.literal(">"), primary(ACCENT), mouseX, mouseY);
        hit(go.x(), go.y(), go.width(), go.height(), this::open);
        int tabsTop = top + BAR;
        int half = frame.screenWidth() / 2;
        drawTab(ctx, Text.translatable("web.blocksocial.tab.new"), left, tabsTop, half, !popular, mouseX, mouseY);
        drawTab(ctx, Text.translatable("web.blocksocial.tab.popular"), left + half, tabsTop, frame.screenWidth() - half, popular,
                mouseX, mouseY);
        hit(left, tabsTop, half, TABS, () -> switchTab(false));
        hit(left + half, tabsTop, frame.screenWidth() - half, TABS, () -> switchTab(true));
    }

    private void drawTab(DrawContext ctx, Text label, int x, int y, int w, boolean selected, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + TABS;
        if (PhoneAppearance.modern()) {
            SocialStyle.segment(ctx, textRenderer, label, x, y, w, selected, hover);
            return;
        }
        ctx.fill(x, y, x + w, y + TABS, selected ? 0xFF262632 : hover ? 0xFF1E1E28 : 0xFF181820);
        if (selected) {
            ctx.fill(x, y + TABS - 2, x + w, y + TABS, ACCENT);
        }
        ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 3, selected ? TEXT : MUTED, false);
    }

    private void switchTab(boolean toPopular) {
        if (popular != toPopular) {
            popular = toPopular;
            lastPopular = toPopular;
            scroll = 0;
            loaded = false;
            reload();
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        if (!loaded) {
            return 0;
        }
        int y = top + 4;
        int x = left + 4;
        ctx.drawText(textRenderer, Text.translatable("web.blocksocial.your_sites", mine.size(), limit), x, y, mutedInk(), false);
        y += 11;
        for (JsonObject site : List.copyOf(mine)) {
            y += drawRow(ctx, site, left, y, width, mouseX, mouseY);
        }
        if (mine.size() < limit) {
            PixelButton create = new PixelButton(x, y + 1, width - 8, 13);
            if (visible(create.y(), create.height())) {
                create.draw(ctx, textRenderer, Text.translatable("web.blocksocial.create"), primary(ACCENT), mouseX, mouseY);
            }
            hit(create.x(), create.y(), create.width(), create.height(),
                    () -> client.setScreen(new CreateSiteScreen(this)));
            y += 17;
        }
        y += 6;
        ctx.drawText(textRenderer, Text.translatable("web.blocksocial.all_sites"), x, y, mutedInk(), false);
        y += 11;
        for (JsonObject site : List.copyOf(sites)) {
            y += drawRow(ctx, site, left, y, width, mouseX, mouseY);
        }
        return y - top + 2;
    }

    /** A site in a list: a coloured tile with its first letter, its title, address and visits. */
    private int drawRow(DrawContext ctx, JsonObject site, int left, int y, int width, int mouseX, int mouseY) {
        if (visible(y, ROW)) {
            drawSiteRow(ctx, site, left, y, width, mouseX, mouseY);
        }
        String siteAddress = site.get("address").getAsString();
        hit(left, y, width, ROW, () -> client.setScreen(new WebPageScreen(this, siteAddress, "home")));
        return ROW;
    }

    private void drawSiteRow(DrawContext ctx, JsonObject site, int left, int y, int width, int mouseX, int mouseY) {
        var font = textRenderer;
        boolean hover = mouseX >= left && mouseX < left + width && mouseY >= y && mouseY < y + ROW;
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, left + 2, y, width - 4, ROW - 1, 6, hover ? ModernUi.colors().tint() : ModernUi.colors().card());
        } else if (hover) {
            ctx.fill(left, y, left + width, y + ROW, 0xFF1E1E28);
        }
        int color = WebMarkup.color(site.get("color").getAsInt());
        String title = site.get("title").getAsString();
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, left + 4, y + 3, 16, 16, 5, color);
        } else {
            ctx.fill(left + 4, y + 3, left + 20, y + 19, 0xFF0B0B10);
            ctx.fill(left + 5, y + 4, left + 19, y + 18, color);
            ctx.fill(left + 5, y + 4, left + 19, y + 5, 0x30FFFFFF);
        }
        String letter = title.isEmpty() ? "?" : title.substring(0, 1).toUpperCase(Locale.ROOT);
        ctx.drawText(font, letter, left + 12 - font.getWidth(letter) / 2, y + 7, 0xFFFFFFFF, true);
        int tx = left + 24;
        int room = width - 28;
        ctx.drawText(font, font.trimToWidth(title, room), tx, y + 3, ink(), false);
        String address = site.get("address").getAsString() + ".block";
        String line = site.has("unlisted") && site.get("unlisted").getAsBoolean()
                ? "Unlisted · " + address : address + " · " + site.get("ownerName").getAsString();
        ctx.drawText(font, font.trimToWidth(line, room), tx, y + 12, mutedInk(), false);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && address.isFocused()) {
            open();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Opens what was typed in the address bar: {@code name}, {@code name.block} or {@code name.block/page}. */
    private void open() {
        String typed = addressText.strip().toLowerCase(Locale.ROOT);
        if (typed.isEmpty()) {
            address.setFocused(true);
            setFocused(address);
            return;
        }
        int slash = typed.indexOf('/');
        String host = slash >= 0 ? typed.substring(0, slash) : typed;
        if (!host.endsWith(".block")) {
            typed = host + ".block" + (slash >= 0 ? typed.substring(slash) : "");
        }
        WebMarkup.Target target = WebMarkup.resolve("", typed);
        if (target == null || target.address().isEmpty()) {
            status = Text.translatable("social.blocksocial.error.web_bad_address");
            return;
        }
        client.setScreen(new WebPageScreen(this, target.address(), target.page()));
    }
}
