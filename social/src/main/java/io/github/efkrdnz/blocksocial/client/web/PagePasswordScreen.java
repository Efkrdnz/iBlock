package io.github.efkrdnz.blocksocial.client.web;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.PageKey;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** A local, masked game input. No clipboard, text history or account fields. */
final class PagePasswordScreen extends WebScreen {
    private final WebPageScreen page;
    private final String name;
    private final char[] input = new char[64];
    private int length;
    private boolean busy;
    private JsonObject challenge;

    PagePasswordScreen(WebPageScreen page, Screen parent, JsonObject challenge) {
        super(Text.literal("Page password"), parent);
        this.page = page;
        this.name = page.page();
        this.challenge = challenge;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        int x = frame.screenLeft() + 4;
        int w = frame.screenWidth() - 8;
        int y = appTop() + 5;
        y += drawWrapped(ctx, Text.literal(WebMarkup.url(page.address(), name)), x, y, w, ink()) + 6;
        y += drawWrapped(ctx, Text.literal("Use a game-only password. Never use an account password."),
                x, y, w, mutedInk()) + 6;
        ctx.fill(x, y, x + w, y + 14, surface());
        String mask = length == 0 ? "Type here..." : "*".repeat(Math.min(length, 14)) + "  " + length;
        ctx.drawText(textRenderer, mask, x + 3, y + 3, length == 0 ? mutedInk() : ink(), false);
        y += 18;
        PixelButton submit = new PixelButton(x, y, w, 13);
        submit.draw(ctx, textRenderer, Text.literal(busy ? "Checking..." : challenge != null ? "Unlock" : "Save password"),
                primary(WebHomeScreen.ACCENT), mouseX, mouseY);
        hit(x, y, w, 13, () -> submit(false));
        y += 17;
        if (challenge == null && page.protectedPage()) {
            PixelButton clear = new PixelButton(x, y, w, 13);
            clear.draw(ctx, textRenderer, Text.literal("Remove password"), secondary(), mouseX, mouseY);
            hit(x, y, w, 13, () -> submit(true));
            y += 17;
        }
        if (status != null) drawWrapped(ctx, status, x, y, w, danger());
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (!busy && length < input.length && !Character.isISOControl(c) && !Character.isSurrogate(c)) {
            input[length++] = c;
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) submit(false);
        else if (key == GLFW.GLFW_KEY_BACKSPACE && !busy && length > 0) input[--length] = 0;
        else if (key == GLFW.GLFW_KEY_ESCAPE) return super.keyPressed(key, scan, mods);
        return true;
    }

    private void resetInput() {
        Arrays.fill(input, (char) 0);
        length = 0;
    }

    @Override
    public void removed() {
        resetInput();
        super.removed();
    }

    private void submit(boolean clear) {
        if (busy || !name.equals(page.page())) return;
        if (!clear && length == 0) {
            status = Text.literal("Enter a password.");
            return;
        }
        busy = true;
        status = null;
        char[] copy = Arrays.copyOf(input, length);
        resetInput();
        boolean setting = challenge == null;
        String salt = setting ? PageKey.random() : challenge.get("salt").getAsString();
        String nonce = setting ? "" : challenge.get("nonce").getAsString();
        JsonObject args = new JsonObject();
        args.addProperty("address", page.address());
        args.addProperty("page", name);
        CompletableFuture.runAsync(() -> {
            if (clear) {
                Arrays.fill(copy, (char) 0);
                args.addProperty("clear", true);
            } else {
                String key = PageKey.derive(copy, salt);
                if (setting) {
                    args.addProperty("salt", salt);
                    args.addProperty("verifier", key);
                } else {
                    args.addProperty("proof", PageKey.proof(key, nonce));
                }
            }
        }).thenComposeAsync(ignored -> SocialClient.request(setting ? "web_lock" : "web_get", args), client)
                .whenCompleteAsync((json, error) -> {
                    busy = false;
                    if (error != null) {
                        status = SocialException.describe(error);
                    } else if (json.has("nonce")) {
                        page.challenge(json);
                        challenge = json;
                        status = Text.literal("Incorrect or expired. Try again.");
                    } else if (name.equals(page.page())) {
                        page.show(json);
                        if (displayedOnPhone()) client.setScreen(page);
                    }
                }, client);
    }
}
