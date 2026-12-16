package io.github.efkrdnz.blocksocial.client.web;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import java.util.Locale;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Claiming an address and starting a site on it. */
public class CreateSiteScreen extends WebScreen {
    private final WebHomeScreen home;
    private TextFieldWidget addressField;
    private TextFieldWidget titleField;
    private String address = "";
    private String title = "";
    private int color;
    private boolean creating;
    private PixelButton create;

    public CreateSiteScreen(WebHomeScreen home) {
        super(Text.translatable("web.blocksocial.create_title"), home);
        this.home = home;
    }

    @Override
    protected void init() {
        super.init();
        int x = frame.screenLeft() + 4;
        int w = frame.screenWidth() - 8;
        int suffix = textRenderer.getWidth(".block") + 2;
        addressField = SocialStyle.field(textRenderer, x, appTop() + 15, w - suffix, 12, Text.translatable("web.blocksocial.address"));
        addressField.setMaxLength(20);
        addressField.setText(address);
        // Addresses are lower case letters, digits and dashes; anything else is dropped as it is typed.
        addressField.setTextPredicate(text -> text.chars().allMatch(c -> (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-'
                || (c >= 'A' && c <= 'Z')));
        addressField.setChangedListener(text -> {
            String lower = text.toLowerCase(Locale.ROOT);
            if (!lower.equals(text)) {
                addressField.setText(lower);
                return;
            }
            address = lower;
        });
        addDrawableChild(addressField);
        titleField = SocialStyle.field(textRenderer, x, appTop() + 43, w, 12, Text.translatable("web.blocksocial.site_title"));
        titleField.setMaxLength(40);
        titleField.setText(title);
        titleField.setChangedListener(text -> title = text);
        addDrawableChild(titleField);
        setInitialFocus(addressField);
        create = new PixelButton(x, appTop() + 104, w, 13);
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (!SocialClient.available()) {
            return;
        }
        int x = frame.screenLeft() + 4;
        int top = appTop();
        ctx.drawText(textRenderer, Text.translatable("web.blocksocial.address"), x, top + 5, mutedInk(), false);
        ctx.drawText(textRenderer, ".block", addressField.getX() + addressField.getWidth() + 2, top + 17, ink(), false);
        ctx.drawText(textRenderer, Text.translatable("web.blocksocial.site_title"), x, top + 33, mutedInk(), false);
        ctx.drawText(textRenderer, Text.translatable("web.blocksocial.color"), x, top + 61, mutedInk(), false);
        drawSwatches(ctx, x, top + 71, color, c -> color = c);
        visibility(ctx, x, top + 88, mouseX, mouseY);
        create.draw(ctx, textRenderer, Text.translatable(creating ? "social.blocksocial.loading" : "web.blocksocial.create_button"),
                creating ? 0xFF505060 : primary(WebHomeScreen.ACCENT), mouseX, mouseY);
        hit(create.x(), create.y(), create.width(), create.height(), this::create);
        int y = create.y() + 18;
        if (status != null) {
            drawWrapped(ctx, status, x, y, frame.screenWidth() - 8, danger());
        } else {
            drawWrapped(ctx, Text.translatable("web.blocksocial.address_rules"), x, y, frame.screenWidth() - 8, PhoneAppearance.modern() ? ModernUi.colors().muted() : 0xFF6A6A78);
        }
    }

    private void create() {
        if (creating) {
            return;
        }
        creating = true;
        status = null;
        JsonObject args = new JsonObject();
        args.addProperty("address", address);
        args.addProperty("title", title.isBlank() ? address : title);
        args.addProperty("color", color);
        args.addProperty("unlisted", unlisted);
        SocialClient.request("web_create", args).whenComplete((json, error) -> {
            creating = false;
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            if (client.currentScreen == this) {
                client.setScreen(new WebPageScreen(home, json));
            }
        });
    }
}
