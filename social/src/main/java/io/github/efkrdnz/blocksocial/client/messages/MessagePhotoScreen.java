package io.github.efkrdnz.blocksocial.client.messages;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.client.net.SocialImages;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

/** A photo from a private message, as big as the phone allows, with Save to Gallery. */
public class MessagePhotoScreen extends SocialScreen {
    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("'received_'yyyy-MM-dd_HH.mm.ss'.png'");
    private final String peer;
    private final String imageId;
    private final String caption;
    private PixelButton save;
    private boolean saved;
    private boolean saving;

    public MessagePhotoScreen(Screen parent, String peer, String imageId, String sender, String caption) {
        super(Text.literal(sender), parent, MessagesScreen.ACCENT);
        this.peer = peer;
        this.imageId = imageId;
        this.caption = caption;
    }

    @Override
    protected void init() {
        super.init();
        save = new PixelButton(frame.screenLeft() + 4, frame.screenBottom() - 16, frame.screenWidth() - 8, 13);
    }

    @Override
    protected int scrollBottom() {
        return frame.screenBottom() - 19;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 3;
        int w = width - 8;
        PhotoTexture photo = SocialImages.getPrivate(peer, imageId);
        int h = photo == null ? w * 3 / 4 : Math.max(20, w * photo.height() / Math.max(1, photo.width()));
        ctx.fill(left + 4, y, left + 4 + w, y + h, PhoneAppearance.modern() ? ModernUi.colors().card() : 0xFF0B0B10);
        if (photo != null) {
            PhotoDrawing.drawContained(ctx, photo, left + 4, y, w, h);
        } else {
            Text label = Text.translatable(SocialImages.isFailed(imageId) ? "blockgram.blocksocial.photo_failed" : "social.blocksocial.loading");
            ctx.drawText(textRenderer, label, left + 4 + (w - textRenderer.getWidth(label)) / 2, y + h / 2 - 4, mutedInk(), false);
        }
        if (PhoneAppearance.modern()) {
            SocialStyle.corners(ctx, left + 4, y, w, h, 6, ModernUi.colors().bg());
        }
        y += h + 4;
        if (!caption.isEmpty()) {
            y += drawWrapped(ctx, Text.literal(caption), left + 5, y, width - 10, ink()) + 4;
        }
        return y - top;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        boolean ready = SocialImages.png(imageId) != null;
        Text label = Text.translatable(saved ? "messages.blocksocial.photo.saved"
                : saving ? "messages.blocksocial.photo.saving" : "messages.blocksocial.photo.save");
        save.draw(ctx, textRenderer, label, ready && !saved && !saving ? primary(MessagesScreen.ACCENT) : 0xFF505060, mouseX, mouseY);
        if (ready && !saved && !saving) {
            hit(save.x(), save.y(), save.width(), save.height(), this::save);
        }
        if (status != null) {
            ctx.drawText(textRenderer, status, frame.screenLeft() + 4, save.y() - 10, danger(), false);
        }
    }

    @Override
    protected boolean statusInList() {
        return false;
    }

    /** Copies the photo into the phone's Gallery, under Photos. */
    private void save() {
        byte[] png = SocialImages.png(imageId);
        if (png == null) {
            return;
        }
        PhoneSounds.click();
        saving = true;
        CompletableFuture.supplyAsync(() -> {
            try {
                Path dir = PhotoStorage.photosDir();
                Files.createDirectories(dir);
                Path file = dir.resolve(FILE_NAME.format(LocalDateTime.now()));
                Files.write(file, png);
                return true;
            } catch (IOException e) {
                BlockSocial.LOGGER.warn("Could not save a received photo", e);
                return false;
            }
        }, Util.getIoWorkerExecutor()).thenAcceptAsync(ok -> {
            saving = false;
            saved = ok;
            status = ok ? null : Text.translatable("messages.blocksocial.photo.save_failed");
        }, client);
    }
}
