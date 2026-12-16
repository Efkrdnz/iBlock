package io.github.efkrdnz.blocksocial.client.web;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.net.SocialImages;
import io.github.efkrdnz.blocksocial.client.ui.LinkText;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialTime;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;

/**
 * One page of a BlockWeb site. Links to other pages open on top of this one, so the back
 * button walks back through them like a browser's history.
 */
public class WebPageScreen extends SocialScreen {
    private static final int HEADER = 26;
    private static final int URL_BAR = 11;

    private final Screen root;
    private final String address;
    private String page;
    @Nullable
    private JsonObject site;
    private List<WebMarkup.Block> blocks = List.of();
    private String markup = "";
    private final List<String> pages = new ArrayList<>();
    private boolean canEdit;
    private boolean protectedPage;
    private JsonObject prompt;

    boolean protectedPage() {
        return protectedPage;
    }

    void challenge(JsonObject json) {
        prompt = json;
        status = null;
    }
    private boolean shareAdded;
    private boolean buttonsAdded;

    public WebPageScreen(Screen parent, String address, String page) {
        super(Text.translatable("app.blocksocial.blockweb"), parent, WebHomeScreen.ACCENT);
        this.root = parent instanceof WebPageScreen p ? p.root : parent;
        this.address = address;
        this.page = page;
        load();
    }

    /** A page that is already loaded, as after creating a site. */
    WebPageScreen(Screen parent, JsonObject json) {
        super(Text.translatable("app.blocksocial.blockweb"), parent, WebHomeScreen.ACCENT);
        this.root = parent instanceof WebPageScreen p ? p.root : parent;
        this.address = json.getAsJsonObject("site").get("address").getAsString();
        show(json);
    }

    /** The screen BlockWeb was opened from, under every page. */
    Screen root() {
        return root;
    }

    String address() {
        return address;
    }

    String page() {
        return page;
    }

    List<String> pages() {
        return pages;
    }

    @Nullable
    JsonObject site() {
        return site;
    }

    private void load() {
        if (!SocialClient.available()) {
            return;
        }
        status = Text.translatable("social.blocksocial.loading");
        JsonObject args = new JsonObject();
        args.addProperty("address", address);
        args.addProperty("page", page);
        SocialClient.request("web_get", args).whenComplete((json, error) -> {
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            if (json.has("nonce")) {
                challenge(json);
                if (displayedOnPhone()) client.setScreen(new PagePasswordScreen(this, this, prompt));
                return;
            }
            show(json);
        });
    }

    /** Shows a page the server sent: after loading, saving, or changing the site's settings. */
    void show(JsonObject json) {
        prompt = null;
        protectedPage = json.has("protected") && json.get("protected").getAsBoolean();
        site = json.getAsJsonObject("site");
        String next = json.get("page").getAsString();
        if (!next.equals(page)) {
            scroll = 0;
        }
        page = next;
        markup = json.get("markup").getAsString();
        blocks = WebMarkup.parse(markup);
        pages.clear();
        for (JsonElement name : json.getAsJsonArray("pages")) {
            pages.add(name.getAsString());
        }
        canEdit = json.get("canEdit").getAsBoolean();
        status = null;
        if (!shareAdded) {
            shareAdded = true;
            addTitleButton(SocialIcons.SHARE, () -> client.setScreen(
                    new io.github.efkrdnz.blocksocial.client.messages.PlayerPickerScreen(this, WebMarkup.url(address, page))));
        }
        if (canEdit && !buttonsAdded) {
            buttonsAdded = true;
            addTitleButton(SocialIcons.GEAR, () -> {
                if (site != null && canEdit) {
                    client.setScreen(new SiteSettingsScreen(this));
                }
            });
            addTitleButton(SocialIcons.PENCIL, () -> {
                if (site != null && canEdit) {
                    client.setScreen(new PageEditorScreen(this, page, markup));
                }
            });
        }
    }

    /** Only the site's details changed. */
    void updateSite(JsonObject summary) {
        site = summary;
    }

    /** A page of this site was deleted; if it was this one, show the home page. */
    void pageDeleted(String name) {
        pages.remove(name);
        if (name.equals(page)) {
            page = "home";
            scroll = 0;
            site = null;
            load();
        }
    }

    @Override
    protected int scrollTop() {
        return appTop() + URL_BAR;
    }

    /** The address of the page, as a browser shows it. */
    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (!SocialClient.available()) {
            return;
        }
        int left = frame.screenLeft();
        int top = appTop();
        boolean modern = PhoneAppearance.modern();
        if (modern) {
            ModernUi.round(ctx, left + 2, top, frame.screenWidth() - 4, URL_BAR, 6, ModernUi.colors().card());
        } else {
            ctx.fill(left, top, frame.screenRight(), top + URL_BAR, 0xFF181820);
            ctx.fill(left, top + URL_BAR - 1, frame.screenRight(), top + URL_BAR, 0xFF0B0B10);
        }
        SocialIcons.draw(ctx, SocialIcons.HOME, left + 3, top + 2, accentInk(0xFF9090A0), 0);
        hit(left + 1, top, 11, URL_BAR, () -> client.setScreen(root));
        String url = textRenderer.trimToWidth(WebMarkup.url(address, page), frame.screenWidth() - 16);
        ctx.drawText(textRenderer, url, left + 13, top + 2, modern ? ModernUi.colors().ink() : 0xFFC8C8D0, false);
    }

    private int color() {
        return site == null ? WebHomeScreen.ACCENT : WebMarkup.color(site.get("color").getAsInt());
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        if (prompt != null) {
            var unlock = new io.github.efkrdnz.blockphone.client.screen.PixelButton(left + 4, top + 8, width - 8, 13);
            unlock.draw(ctx, textRenderer, Text.literal("Enter password"), primary(WebHomeScreen.ACCENT), mouseX, mouseY);
            hit(left + 4, top + 8, width - 8, 13, () -> client.setScreen(new PagePasswordScreen(this, this, prompt)));
            return 24;
        }
        if (site == null) {
            return 0;
        }
        boolean modern = PhoneAppearance.modern();
        int color = color();
        int y = top;

        // The site's banner.
        if (visible(y, HEADER)) {
            if (modern) {
                ModernUi.round(ctx, left + 2, y + 1, width - 4, HEADER - 1, 6, color);
            } else {
                ctx.fill(left, y, left + width, y + HEADER, color);
                ctx.fill(left, y + HEADER - 2, left + width, y + HEADER, 0x40000000);
            }
            Text title = Text.literal(textRenderer.trimToWidth(site.get("title").getAsString(), width - 10)).formatted(Formatting.BOLD);
            ctx.drawText(textRenderer, title, left + 5, y + 5, modern ? onColor(color) : 0xFFFFFFFF, !modern);
            String by = textRenderer.trimToWidth(Text.translatable("web.blocksocial.by", site.get("ownerName").getAsString()).getString(), width - 10);
            ctx.drawText(textRenderer, by, left + 5, y + 15, modern ? onColor(color) : 0xD0FFFFFF, false);
        }
        y += HEADER;

        // The site's pages, as chips that wrap.
        if (pages.size() > 1) {
            int x = left + 4;
            y += 4;
            for (String name : List.copyOf(pages)) {
                int w = textRenderer.getWidth(name) + 8;
                if (x + w > left + width - 4 && x > left + 4) {
                    x = left + 4;
                    y += 14;
                }
                boolean current = name.equals(page);
                boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 12;
                if (visible(y, 12)) {
                    if (modern) {
                        ModernUi.round(ctx, x, y, w, 12, 6, current ? color : hover ? ModernUi.colors().tint() : ModernUi.colors().card());
                        ctx.drawText(textRenderer, name, x + 4, y + 2, current ? onColor(color) : ModernUi.colors().ink(), false);
                    } else {
                        ctx.fill(x, y, x + w, y + 12, current ? color : hover ? 0xFF33333F : 0xFF262632);
                        ctx.drawText(textRenderer, name, x + 4, y + 2, current ? 0xFFFFFFFF : 0xFFC8C8D0, false);
                    }
                }
                if (!current) {
                    hit(x, y, w, 12, () -> client.setScreen(new WebPageScreen(this, address, name)));
                }
                x += w + 3;
            }
            y += 14;
        }

        y += 4;
        int x = left + 5;
        int inner = width - 10;
        for (WebMarkup.Block block : blocks) {
            y += drawBlock(ctx, block, x, y, inner, color, mouseX, mouseY);
        }

        // Footer.
        y += 8;
        ctx.fill(left + 4, y, left + width - 4, y + 1, modern ? ModernUi.colors().line() : 0xFF2A2A34);
        y += 4;
        Text footer = Text.translatable("web.blocksocial.footer", SocialTime.ago(site.get("updated").getAsLong()),
                site.get("views").getAsInt());
        y += drawWrapped(ctx, footer, x, y, inner, modern ? ModernUi.colors().muted() : 0xFF6A6A78);
        return y - top + 6;
    }

    private int drawBlock(DrawContext ctx, WebMarkup.Block block, int x, int y, int width, int color, int mouseX, int mouseY) {
        boolean modern = PhoneAppearance.modern();
        switch (block.kind()) {
            case H1 -> {
                int h = drawWrapped(ctx, Text.literal(block.text()).formatted(Formatting.BOLD), x, y + 3, width, modern ? ModernUi.colors().ink() : lighten(color));
                if (visible(y + h + 4, 1)) {
                    ctx.fill(x, y + h + 4, x + width, y + h + 5, color);
                }
                return h + 9;
            }
            case H2 -> {
                return drawWrapped(ctx, Text.literal(block.text()).formatted(Formatting.BOLD), x, y + 2, width, ink()) + 4;
            }
            case PARAGRAPH -> {
                return drawLinked(ctx, block.text(), x, y, width, modern ? ModernUi.colors().ink() : 0xFFD0D0D8) + 2;
            }
            case BULLET -> {
                if (visible(y, 9)) {
                    ctx.fill(x + 2, y + 3, x + 5, y + 6, color);
                }
                return drawLinked(ctx, block.text(), x + 9, y, width - 9, modern ? ModernUi.colors().ink() : 0xFFD0D0D8) + 2;
            }
            case QUOTE -> {
                int h = drawWrapped(ctx, Text.literal(block.text()).formatted(Formatting.ITALIC), x + 7, y + 2, width - 7, modern ? ModernUi.colors().muted() : 0xFFB0B0BC);
                if (!modern) {
                    ctx.fill(x, y, x + width, y + h + 4, 0x30000000);
                }
                ctx.fill(x, y, x + 2, y + h + 4, color);
                return h + 6;
            }
            case DIVIDER -> {
                if (visible(y + 4, 1)) {
                    ctx.fill(x, y + 4, x + width, y + 5, modern ? ModernUi.colors().line() : 0xFF3A3A48);
                }
                return 9;
            }
            case SPACE -> {
                return 6;
            }
            case LINK -> {
                return drawLink(ctx, block, x, y, width, color, mouseX, mouseY);
            }
            case IMAGE -> {
                return drawImage(ctx, block, x, y, width);
            }
        }
        return 0;
    }

    private int drawLink(DrawContext ctx, WebMarkup.Block block, int x, int y, int width, int color, int mouseX, int mouseY) {
        WebMarkup.Target target = WebMarkup.resolve(address, block.target());
        String web = target == null ? webAddress(block.target()) : null;
        if (web != null) {
            // A button to the real web: the site's own button, opening in the Browser.
            target = new WebMarkup.Target("", web);
        }
        List<OrderedText> lines = textRenderer.wrapLines(Text.literal(block.text()), width - 14);
        int h = Math.max(13, lines.size() * 9 + 4);
        boolean hover = target != null && mouseX >= x && mouseX < x + width && mouseY >= y + 1 && mouseY < y + 1 + h;
        if (visible(y, h + 2)) {
            int fill = target == null ? 0xFF2A2A34 : hover ? lighten(color) : color;
            boolean modern = PhoneAppearance.modern();
            if (modern) {
                ModernUi.round(ctx, x, y + 1, width, h, 6, target == null ? ModernUi.colors().line() : fill);
            } else {
                ctx.fill(x, y + 1, x + width, y + 1 + h, 0xFF0B0B10);
                ctx.fill(x + 1, y + 2, x + width - 1, y + h, fill);
                ctx.fill(x + 1, y + 2, x + width - 1, y + 3, 0x30FFFFFF);
            }
            int text = modern ? (target == null ? ModernUi.colors().muted() : onColor(fill))
                    : (target == null ? 0xFF7A7A88 : 0xFFFFFFFF);
            int ty = y + 1 + (h - lines.size() * 9) / 2 + 1;
            for (OrderedText line : lines) {
                ctx.drawText(textRenderer, line, x + 5, ty, text, !modern && target != null);
                ty += 9;
            }
            if (target != null) {
                ctx.drawText(textRenderer, ">", x + width - 9, y + 1 + (h - 8) / 2, text, !modern);
            }
        }
        if (target != null) {
            WebMarkup.Target to = target;
            hit(x, y + 1, width, h, () -> {
                if (to.address().isEmpty()) {
                    LinkText.open(this, to.page());
                } else {
                    follow(to);
                }
            });
        }
        return h + 3;
    }

    /** {@code target} if it is an address on the real web ({@code https://...} or {@code www....}), else null. */
    private static @Nullable String webAddress(String target) {
        String t = target.strip();
        List<LinkText.Link> links = LinkText.find(t);
        return links.size() == 1 && links.get(0).start() == 0 && links.get(0).end() == t.length() && !LinkText.isBlockWeb(t) ? t : null;
    }

    private void follow(WebMarkup.Target target) {
        if (target.address().equals(address) && target.page().equals(page)) {
            scroll = 0;
            return;
        }
        client.setScreen(new WebPageScreen(this, target.address(), target.page()));
    }

    private int drawImage(DrawContext ctx, WebMarkup.Block block, int x, int y, int width) {
        PhotoTexture photo = SocialImages.get(block.target());
        int h = photo == null ? width * 9 / 16
                : Math.max(16, Math.min(width * 5 / 4, width * photo.height() / Math.max(1, photo.width())));
        if (visible(y, h)) {
            ctx.fill(x, y, x + width, y + h, PhoneAppearance.modern() ? ModernUi.colors().tint() : 0xFF0B0B10);
            if (photo != null) {
                PhotoDrawing.drawContained(ctx, photo, x, y, width, h);
            } else {
                Text label = Text.translatable(SocialImages.isFailed(block.target())
                        ? "blockgram.blocksocial.photo_failed" : "social.blocksocial.loading");
                ctx.drawText(textRenderer, label, x + (width - textRenderer.getWidth(label)) / 2, y + h / 2 - 4, mutedInk(), false);
            }
            if (PhoneAppearance.modern()) {
                SocialStyle.corners(ctx, x, y, width, h, 5, ModernUi.colors().bg());
            }
        }
        int used = h + 2;
        if (!block.text().isEmpty()) {
            used += drawWrapped(ctx, Text.literal(block.text()).formatted(Formatting.ITALIC), x, y + used, width, mutedInk());
        }
        return used + 3;
    }

    private static int onColor(int argb) {
        int brightness = 3 * (argb >> 16 & 255) + 6 * (argb >> 8 & 255) + (argb & 255);
        return brightness > 1350 ? 0xFF13213A : 0xFFFFFFFF;
    }

    static int lighten(int argb) {
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 60);
        int g = Math.min(255, ((argb >> 8) & 0xFF) + 60);
        int b = Math.min(255, (argb & 0xFF) + 60);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }
}
