package io.github.efkrdnz.blocksocial.client.web;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneTextArea;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.blockgram.ComposeScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Language;
import net.minecraft.util.Util;

/**
 * Writing a page in BlockWeb's markup, with buttons to add a photo from the gallery, see the
 * formatting help, and publish. Leaving with unsaved changes asks for a second go.
 */
public class PageEditorScreen extends SocialScreen {
    static final int MAX_MARKUP = 6000;
    private static final int TOOLBAR = 17;

    private final WebPageScreen page;
    private final String pageName;
    private String text;
    private boolean dirty;
    private boolean warned;
    private boolean busy;
    private boolean error;
    private PhoneTextArea box;
    private PixelButton photo;
    private PixelButton help;
    private PixelButton save;

    public PageEditorScreen(WebPageScreen page, String pageName, String markup) {
        super(Text.translatable("web.blocksocial.editing", pageName), page, WebHomeScreen.ACCENT);
        this.page = page;
        this.pageName = pageName;
        this.text = markup;
    }

    /** A page that does not exist yet: saving creates it. */
    static PageEditorScreen newPage(WebPageScreen page, String pageName) {
        String title = pageName.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + pageName.substring(1).replace('-', ' ');
        PageEditorScreen editor = new PageEditorScreen(page, pageName, "# " + title + "\n\n[Back home](home)");
        editor.dirty = true;
        return editor;
    }

    @Override
    protected void init() {
        super.init();
        int left = frame.screenLeft();
        int bottom = frame.screenBottom();
        box = new PhoneTextArea(textRenderer, left + 2, appTop() + 2, frame.screenWidth() - 4,
                bottom - TOOLBAR - 11 - appTop() - 2, Text.translatable("web.blocksocial.editor_hint"));
        box.setMaxLength(MAX_MARKUP);
        box.setText(text);
        box.setChangeListener(value -> {
            if (!value.equals(text)) {
                text = value;
                dirty = true;
                if (warned || error) {
                    status = null;
                    error = false;
                    warned = false;
                }
            }
        });
        addDrawableChild(box);
        setInitialFocus(box);
        int w = (frame.screenWidth() - 8) / 3;
        int y = bottom - TOOLBAR + 2;
        photo = new PixelButton(left + 2, y, w, 13);
        help = new PixelButton(left + 4 + w, y, w, 13);
        save = new PixelButton(left + 6 + 2 * w, y, frame.screenWidth() - 8 - 2 * w, 13);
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
        int left = frame.screenLeft();
        int lineY = frame.screenBottom() - TOOLBAR - 9;
        Text line;
        int color;
        if (status != null) {
            line = status;
            color = error || warned ? danger() : ink();
        } else {
            line = Text.translatable("web.blocksocial.count", text.length(), MAX_MARKUP);
            color = mutedInk();
        }
        ctx.drawText(textRenderer, Language.getInstance().reorder(textRenderer.trimToWidth(line, frame.screenWidth() - 6)),
                left + 3, lineY, color, false);
        photo.draw(ctx, textRenderer, Text.translatable("web.blocksocial.photo"), secondary(), mouseX, mouseY);
        help.draw(ctx, textRenderer, Text.translatable("web.blocksocial.help"), secondary(), mouseX, mouseY);
        save.draw(ctx, textRenderer, Text.translatable(busy ? "social.blocksocial.loading" : "web.blocksocial.publish"),
                busy ? 0xFF505060 : primary(WebHomeScreen.ACCENT), mouseX, mouseY);
        hit(photo.x(), photo.y(), photo.width(), photo.height(), this::pickPhoto);
        hit(help.x(), help.y(), help.width(), help.height(), () -> client.setScreen(new WebHelpScreen(this)));
        hit(save.x(), save.y(), save.width(), save.height(), this::save);
    }

    private void pickPhoto() {
        if (busy) {
            return;
        }
        client.setScreen(GalleryScreen.picker(this, Text.translatable("web.blocksocial.pick"), picked -> {
            client.setScreen(this);
            upload(picked);
        }));
    }

    private void upload(Path picked) {
        busy = true;
        error = false;
        status = Text.translatable("web.blocksocial.uploading");
        CompletableFuture.supplyAsync(() -> ComposeScreen.encode(picked), Util.getIoWorkerExecutor())
                .thenComposeAsync(png -> {
                    JsonObject args = new JsonObject();
                    args.addProperty("address", page.address());
                    args.addProperty("upload", SocialClient.upload(png));
                    return SocialClient.request("web_image", args);
                }, client)
                .whenCompleteAsync((json, failure) -> {
                    busy = false;
                    if (failure != null) {
                        status = SocialException.describe(failure);
                        error = true;
                        return;
                    }
                    status = null;
                    box.appendLine("![](img:" + json.get("image").getAsString() + ")");
                }, client);
    }

    private void save() {
        if (busy) {
            return;
        }
        busy = true;
        error = false;
        warned = false;
        status = null;
        String submitted = text;
        JsonObject args = new JsonObject();
        args.addProperty("address", page.address());
        args.addProperty("page", pageName);
        args.addProperty("markup", submitted);
        SocialClient.request("web_save_page", args).whenComplete((json, failure) -> {
            busy = false;
            if (failure != null) {
                status = SocialException.describe(failure);
                error = true;
                return;
            }
            page.show(json);
            dirty = !text.equals(submitted);
            if (dirty) {
                status = Text.translatable("web.blocksocial.newer_edits");
                warned = false;
            } else if (client.currentScreen == this) {
                client.setScreen(page);
            } else {
                status = Text.translatable("web.blocksocial.saved");
            }
        });
    }

    @Override
    public void close() {
        if (dirty && !warned) {
            warned = true;
            status = Text.translatable("web.blocksocial.unsaved");
            return;
        }
        super.close();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return box.isMouseOver(mouseX, mouseY) && box.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }
}
