package io.github.efkrdnz.blocksocial.client.messages;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.video.VideoStorage;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import java.nio.file.Path;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Check the recipient and media before starting an upload. */
final class ShareMediaScreen extends SocialScreen {
    private final ChatScreen chat;
    private final boolean video;
    private final Path file;
    private PhotoTexture preview;
    private int generation;
    private boolean failed;

    ShareMediaScreen(Screen parent, ChatScreen chat, Path file, boolean video) {
        super(Text.translatable(video ? "messages.blocksocial.video.send" : "messages.blocksocial.photo.pick"),
                parent, MessagesScreen.ACCENT);
        this.chat = chat;
        this.video = video;
        this.file = file;
    }

    @Override
    protected void init() {
        super.init();
        if (preview != null) {
            return;
        }
        failed = false;
        int request = ++generation;
        PhotoTextures.load(video ? VideoStorage.posterFor(file) : file, 256, texture -> {
            if (request != generation) {
                PhotoTextures.release(texture);
                return;
            }
            preview = texture;
            failed = texture == null;
        });
    }

    @Override
    public void removed() {
        generation++;
        PhotoTextures.release(preview);
        preview = null;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int x = left + 5;
        int w = width - 10;
        int y = top + 27;
        int h = Math.max(24, frame.screenBottom() - appTop() - 67);
        boolean modern = PhoneAppearance.modern();
        if (modern) {
            ModernUi.round(ctx, x, top + 4, w, 20, 8, ModernUi.colors().card());
        }
        PlayerFaces.draw(ctx, chat.peer(), x + 3, top + 7, 14, ModernUi.colors().card());
        ctx.drawText(textRenderer, PhoneText.fit(textRenderer, chat.getTitle().getString(), w - 25), x + 21, top + 10, ink(), false);
        ctx.fill(x, y, x + w, y + h, modern ? ModernUi.colors().tint() : CARD);
        if (preview == null) {
            drawCentered(ctx, Text.translatable(failed ? "blockgram.blocksocial.photo_failed" : "social.blocksocial.loading"),
                    y + h / 2 - 4);
        } else {
            PhotoDrawing.drawContained(ctx, preview, x, y, w, h);
        }
        if (modern) {
            SocialStyle.corners(ctx, x, y, w, h, 7, ModernUi.colors().bg());
        }
        PixelButton send = new PixelButton(x, y + h + 4, w, 15);
        send.draw(ctx, textRenderer, title,
                preview != null ? primary(MessagesScreen.ACCENT) : secondary(), mouseX, mouseY);
        if (preview != null) {
            hit(x, send.y(), w, send.height(), this::confirm);
        }
        PixelButton cancel = new PixelButton(x, send.y() + 18, w, 14);
        cancel.draw(ctx, textRenderer, Text.translatable("gui.cancel"), secondary(), mouseX, mouseY);
        hit(x, cancel.y(), w, cancel.height(), this::close);
        return h + 67;
    }

    private void confirm() {
        if (!displayedOnPhone() || preview == null) {
            return;
        }
        chat.openWithAttachment(() -> {
            if (video) {
                chat.sendVideo(file);
            } else {
                chat.sendPhoto(file);
            }
        });
    }
}
