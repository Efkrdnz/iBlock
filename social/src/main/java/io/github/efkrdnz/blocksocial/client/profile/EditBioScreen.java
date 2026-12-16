package io.github.efkrdnz.blocksocial.client.profile;

import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.blockgram.PostListScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Edits the short text shown on your profile. */
public class EditBioScreen extends SocialScreen {
    private TextFieldWidget field;
    private String text;
    private boolean saving;
    private PixelButton save;

    public EditBioScreen(Screen parent, String bio) {
        super(Text.translatable("profile.blocksocial.edit_bio"), parent, PostListScreen.ACCENT);
        this.text = bio;
    }

    @Override
    protected void init() {
        super.init();
        field = SocialStyle.field(textRenderer, frame.screenLeft() + 4, appTop() + 18, frame.screenWidth() - 8, 12,
                Text.translatable("profile.blocksocial.bio"));
        field.setMaxLength(120);
        field.setPlaceholder(Text.translatable("profile.blocksocial.bio_placeholder"));
        field.setText(text);
        field.setChangedListener(value -> text = value);
        addDrawableChild(field);
        setInitialFocus(field);
        save = new PixelButton(frame.screenLeft() + 4, appTop() + 52, frame.screenWidth() - 8, 13);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        return 0;
    }

    @Override
    protected boolean statusInList() {
        return false;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (!SocialClient.available()) {
            return;
        }
        int x = frame.screenLeft() + 4;
        ctx.drawText(textRenderer, Text.translatable("profile.blocksocial.bio"), x, appTop() + 6, mutedInk(), false);
        ctx.drawText(textRenderer, text.length() + "/120", x, appTop() + 34, mutedInk(), false);
        save.draw(ctx, textRenderer, Text.translatable(saving ? "social.blocksocial.loading" : "profile.blocksocial.save"),
                primary(PostListScreen.ACCENT), mouseX, mouseY);
        hit(save.x(), save.y(), save.width(), save.height(), this::save);
        if (status != null) {
            drawWrapped(ctx, status, x, save.y() + 18, frame.screenWidth() - 8, danger());
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && field.isFocused()) {
            save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void save() {
        if (saving) {
            return;
        }
        saving = true;
        status = null;
        String submitted = text;
        JsonObject args = new JsonObject();
        args.addProperty("bio", submitted);
        SocialClient.request("set_bio", args).whenComplete((json, error) -> {
            saving = false;
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            if (client.currentScreen == this && text.equals(submitted)) {
                close();
            }
        });
    }
}
