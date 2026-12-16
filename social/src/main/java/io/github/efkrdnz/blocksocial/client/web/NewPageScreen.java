package io.github.efkrdnz.blocksocial.client.web;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import java.util.Locale;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Naming a new page; the editor opens next, and saving there creates the page. */
public class NewPageScreen extends WebScreen {
    private final WebPageScreen page;
    private TextFieldWidget field;
    private String name = "";
    private PixelButton next;

    public NewPageScreen(WebPageScreen page) {
        super(Text.translatable("web.blocksocial.add_page"), page);
        this.page = page;
    }

    @Override
    protected void init() {
        super.init();
        int x = frame.screenLeft() + 4;
        int w = frame.screenWidth() - 8;
        field = SocialStyle.field(textRenderer, x, appTop() + 15, w, 12, Text.translatable("web.blocksocial.page_name"));
        field.setMaxLength(20);
        field.setText(name);
        field.setTextPredicate(text -> text.chars().allMatch(c -> Character.isLetterOrDigit(c) || c == '-' || c == ' '));
        field.setChangedListener(text -> name = text);
        addDrawableChild(field);
        setInitialFocus(field);
        next = new PixelButton(x, appTop() + 32, w, 13);
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (!SocialClient.available()) {
            return;
        }
        int x = frame.screenLeft() + 4;
        ctx.drawText(textRenderer, Text.translatable("web.blocksocial.page_name"), x, appTop() + 5, mutedInk(), false);
        next.draw(ctx, textRenderer, Text.translatable("web.blocksocial.next"), primary(WebHomeScreen.ACCENT), mouseX, mouseY);
        hit(next.x(), next.y(), next.width(), next.height(), this::next);
        int y = next.y() + 18;
        String slug = slug();
        if (status != null) {
            drawWrapped(ctx, status, x, y, frame.screenWidth() - 8, danger());
        } else if (!slug.isEmpty()) {
            drawWrapped(ctx, Text.literal(WebMarkup.url(page.address(), slug)), x, y, frame.screenWidth() - 8, PhoneAppearance.modern() ? ModernUi.colors().muted() : 0xFF6A6A78);
        }
    }

    /** The name as it appears in addresses: lower case, spaces as dashes. */
    private String slug() {
        return name.strip().toLowerCase(Locale.ROOT).replaceAll("[ -]+", "-");
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && field.isFocused()) {
            next();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void next() {
        String slug = slug();
        if (!WebMarkup.PAGE.matcher(slug).matches()) {
            status = Text.translatable("social.blocksocial.error.web_bad_page");
            return;
        }
        if (page.pages().contains(slug)) {
            status = Text.translatable("web.blocksocial.page_exists");
            return;
        }
        client.setScreen(PageEditorScreen.newPage(page, slug));
    }
}
