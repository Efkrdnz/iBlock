package io.github.efkrdnz.blocksocial.client.ui;

import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Base for BlockSocial's phone screens: a scrolling area, clickable regions collected while
 * drawing, an optional button in the title bar, and a notice when the server has no BlockSocial.
 */
public abstract class SocialScreen extends AppScreen {
    public static final int TEXT = 0xFFFFFFFF;
    public static final int MUTED = 0xFF9090A0;
    public static final int CARD = 0xFF1E1E28;

    protected final int accent;
    protected double scroll;
    protected int contentHeight;
    @Nullable
    protected Text status;
    private final List<Hit> hits = new ArrayList<>();
    private final List<TitleButton> titleButtons = new ArrayList<>();

    private record TitleButton(String[] icon, Runnable action) {
    }

    /** {@code scrolled} regions only count where the scrolling area is visible. */
    private record Hit(int x, int y, int w, int h, boolean scrolled, Runnable action) {
    }

    private boolean drawingScrolled;
    private boolean scrollToEnd;

    protected SocialScreen(Text title, Screen parent, int accent) {
        super(title, parent, accent);
        this.accent = accent;
    }

    @Override
    protected boolean lightContent() {
        return PhoneAppearance.modern();
    }

    /** A hand click is dispatched with no full-size Minecraft screen open. */
    protected final boolean displayedOnPhone() {
        return client != null && (client.currentScreen == this
                || (client.currentScreen == null && HandheldPhone.isMirroring(this)));
    }

    protected static int ink() {
        return PhoneAppearance.modern() ? ModernUi.colors().ink() : TEXT;
    }

    protected static int mutedInk() {
        return PhoneAppearance.modern() ? ModernUi.colors().muted() : MUTED;
    }

    protected static int surface() {
        return PhoneAppearance.modern() ? ModernUi.colors().card() : CARD;
    }

    protected static int primary(int classic) {
        return PhoneAppearance.modern() ? ModernUi.ACTION : classic;
    }

    protected static int accentInk(int classic) {
        return PhoneAppearance.modern() ? ModernUi.colors().blue() : classic;
    }

    protected static int secondary() {
        return PhoneAppearance.modern() ? ModernUi.colors().tint() : 0xFF3A3A48;
    }

    protected static int danger() {
        return PhoneAppearance.modern() ? SocialStyle.errorInk() : 0xFFE06060;
    }

    /** Adds an icon button to the title bar; the first one added is rightmost. */
    protected void addTitleButton(String[] icon, Runnable action) {
        titleButtons.add(new TitleButton(icon, action));
    }

    @Override
    protected int titleRightInset() {
        return titleButtons.size() * (PhoneAppearance.modern() ? 15 : 12);
    }

    /** Top and bottom of the scrolling area; screens with a bar at the bottom shrink it. */
    protected int scrollTop() {
        return appTop();
    }

    protected int scrollBottom() {
        return frame.screenBottom();
    }

    protected double maxScroll() {
        return Math.max(0, contentHeight - (scrollBottom() - scrollTop()));
    }

    /** Registers a clickable region for this frame. */
    protected void hit(int x, int y, int w, int h, Runnable action) {
        if (!drawingScrolled || visible(y, h)) {
            hits.add(new Hit(x, y, w, h, drawingScrolled, action));
        }
    }

    @Override
    protected final void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        hits.clear();
        renderHeader(ctx, mouseX, mouseY);
        if (needsServer() && !SocialClient.available()) {
            drawCentered(ctx, Text.translatable("social.blocksocial.unavailable"), appTop() + 30);
            return;
        }
        ctx.enableScissor(frame.screenLeft(), scrollTop(), frame.screenRight(), scrollBottom());
        int left = frame.screenLeft();
        int top = scrollTop() - (int) scroll;
        drawingScrolled = true;
        contentHeight = renderScrolled(ctx, left, top, frame.screenWidth(), mouseX, mouseY);
        drawingScrolled = false;
        if (status != null && statusInList()) {
            drawCentered(ctx, status, top + contentHeight + 12);
            contentHeight += 40;
        }
        // Return to the phone-screen clip before drawing fixed controls.
        ctx.disableScissor();
        scroll = scrollToEnd ? maxScroll() : Math.min(scroll, maxScroll());
        scrollToEnd = false;
        drawScrollbar(ctx);
        renderFixed(ctx, mouseX, mouseY);
    }

    protected void renderHeader(DrawContext ctx, int mouseX, int mouseY) {
        boolean modern = PhoneAppearance.modern();
        int buttonX = frame.screenRight() - 12;
        for (TitleButton button : titleButtons) {
            int y = frame.contentTop() + 3;
            boolean hover = mouseX >= buttonX - 2 && mouseX < buttonX + 9 && mouseY >= y - 2 && mouseY < y + 9;
            if (modern) {
                ModernUi.round(ctx, buttonX - 2, y - 2, 11, 11, 5, hover ? ModernUi.ACTION : ModernUi.colors().tint());
            }
            int color = modern ? (hover ? TEXT : ModernUi.colors().blue()) : (hover ? 0xFFFFFFFF : 0xFFE8E8F0);
            SocialIcons.draw(ctx, button.icon(), buttonX, y, color, color);
            hit(buttonX - 2, y - 3, 11, 13, button.action());
            buttonX -= modern ? 15 : 12;
        }
    }

    /** False for screens that work without BlockSocial on the server, such as another mod's chat. */
    protected boolean needsServer() {
        return true;
    }

    /** Draws the scrolling content from ({@code left}, {@code top}) and returns its height. */
    protected abstract int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY);

    /** Whether {@link #status} is drawn below the scrolling content; false if the screen draws it itself. */
    protected boolean statusInList() {
        return true;
    }

    /** Draws parts that do not scroll, such as a bar at the bottom. */
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
    }

    protected boolean visible(int y, int height) {
        return y + height > scrollTop() && y < scrollBottom();
    }

    protected void drawCentered(DrawContext ctx, Text text, int y) {
        for (OrderedText line : textRenderer.wrapLines(text, frame.screenWidth() - 16)) {
            int x = frame.screenLeft() + (frame.screenWidth() - textRenderer.getWidth(line)) / 2;
            ctx.drawText(textRenderer, line, x, y, mutedInk(), false);
            y += 10;
        }
    }

    /** Like {@link #drawWrapped}, for text players typed: its links are underlined and open when tapped. */
    protected int drawLinked(DrawContext ctx, String text, int x, int y, int width, int color) {
        return drawLinked(ctx, text, x, y, LinkText.wrap(textRenderer, text, width), color);
    }

    protected int drawLinked(DrawContext ctx, String text, int x, int y, List<LinkText.Line> lines, int color) {
        return drawLinked(ctx, text, x, y, lines, null, color);
    }

    protected int drawLinked(DrawContext ctx, String text, int x, int y, List<LinkText.Line> lines,
                             List<LinkText.Link> links, int color) {
        if (!visible(y, lines.size() * 9)) {
            return lines.size() * 9;
        }
        return LinkText.draw(ctx, textRenderer, text, x, y, lines, links == null ? LinkText.find(text) : links, color, new LinkText.Area() {
            @Override
            public void hit(int hx, int hy, int w, int h, Runnable action) {
                SocialScreen.this.hit(hx, hy, w, h, action);
            }

            @Override
            public boolean visible(int vy, int h) {
                return SocialScreen.this.visible(vy, h);
            }
        }, this);
    }

    protected int drawWrapped(DrawContext ctx, Text text, int x, int y, int width, int color) {
        int height = 0;
        for (OrderedText line : textRenderer.wrapLines(text, width)) {
            if (visible(y + height, 9)) {
                ctx.drawText(textRenderer, line, x, y + height, color, false);
            }
            height += 9;
        }
        return height;
    }

    private void drawScrollbar(DrawContext ctx) {
        double max = maxScroll();
        if (max <= 0) {
            return;
        }
        int trackTop = scrollTop();
        int trackHeight = scrollBottom() - trackTop;
        int barHeight = Math.max(10, (int) (trackHeight * trackHeight / (double) contentHeight));
        int barTop = trackTop + (int) ((trackHeight - barHeight) * (scroll / max));
        int x = frame.screenRight() - 2;
        ctx.fill(x, barTop, x + 1, barTop + barHeight, PhoneAppearance.modern() ? 0x996887B0 : 0x80FFFFFF);
    }

    /** Scrolls so the bottom of the content is shown, as in a chat. */
    protected void scrollToBottom() {
        // The height is only known after layout. Keep the current viewport valid until then.
        scrollToEnd = true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (Hit hit : List.copyOf(hits)) {
                boolean inside = mouseX >= hit.x && mouseX < hit.x + hit.w && mouseY >= hit.y && mouseY < hit.y + hit.h;
                boolean shown = !hit.scrolled || (mouseY >= scrollTop() && mouseY < scrollBottom());
                if (inside && shown) {
                    PhoneSounds.click();
                    hit.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scrollToEnd = false;
        scroll = Math.max(0, Math.min(maxScroll(), scroll - verticalAmount * 18));
        return true;
    }
}
