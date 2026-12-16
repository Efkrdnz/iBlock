package io.github.efkrdnz.blocksocial.client.messages;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.ui.InputBar;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.ui.SharedLocation;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.server.TextRules;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** Attachment choices stay bound to the chat that opened the menu. */
final class AttachmentScreen extends SocialScreen {
    private final ChatScreen chat;
    @Nullable
    private SharedLocation location;

    AttachmentScreen(ChatScreen chat) {
        super(Text.translatable("messages.blocksocial.attach"), chat, MessagesScreen.ACCENT);
        this.chat = chat;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int x = left + 5;
        int w = width - 10;
        int y = top + 5;
        if (frame.modern()) {
            ModernUi.round(ctx, x, y, w, 24, 8, ModernUi.colors().card());
        } else {
            ctx.fill(x, y, x + w, y + 24, CARD);
        }
        PlayerFaces.draw(ctx, chat.peer(), x + 4, y + 4, 16, surface());
        PhoneText.drawCenteredFitted(ctx, textRenderer, chat.getTitle(), x + 22 + (w - 22) / 2, y + 8, w - 27, ink(), false);
        y += 30;
        if (location == null) {
            choice(ctx, x, y, w, "messages.blocksocial.photo.preview", null, chat::pickPhoto, mouseX, mouseY);
            choice(ctx, x, y + 24, w, "messages.blocksocial.video", SocialIcons.VIDEO, this::video, mouseX, mouseY);
            choice(ctx, x, y + 48, w, "messages.blocksocial.location", SocialIcons.PIN, this::capture, mouseX, mouseY);
            y += 72;
        } else {
            y += drawWrapped(ctx, Text.translatable("messages.blocksocial.location.once"), x + 2, y, w - 4, mutedInk()) + 5;
            y += drawWrapped(ctx, Text.literal(location.coordinates()), x + 2, y, w - 4, ink()) + 3;
            y += drawWrapped(ctx, Text.literal(location.dimension().toString()), x + 2, y, w - 4, ink()) + 7;
            // A double tap on the location row must never also press Send.
            y = Math.max(y, top + 108);
            PixelButton confirm = new PixelButton(x, y, w, 17);
            confirm.draw(ctx, textRenderer, Text.translatable("messages.blocksocial.location.send"),
                    primary(MessagesScreen.ACCENT), mouseX, mouseY);
            hit(x, y, w, 17, this::confirm);
            y += 21;
        }
        PixelButton cancel = new PixelButton(x, y, w, 15);
        cancel.draw(ctx, textRenderer, Text.translatable("gui.cancel"), secondary(), mouseX, mouseY);
        hit(x, y, w, 15, this::close);
        return y - top + 20;
    }

    private void choice(DrawContext ctx, int x, int y, int w, String label, @Nullable String[] icon,
                        Runnable action, int mouseX, int mouseY) {
        PixelButton button = new PixelButton(x, y, w, 20);
        button.draw(ctx, textRenderer, Text.empty(), frame.modern() ? ModernUi.colors().card() : secondary(), mouseX, mouseY);
        int color = accentInk(TEXT);
        if (icon == null) {
            InputBar.drawPicture(ctx, x + 6, y + 6, color);
        } else {
            SocialIcons.draw(ctx, icon, x + 6, y + 6, color, color);
        }
        PhoneText.drawCenteredFitted(ctx, textRenderer, Text.translatable(label), x + w / 2, y + 6, w - 34, ink(), false);
        hit(x, y, w, 20, action);
    }

    private void video() {
        if (SocialClient.videoMessages()) {
            chat.pickVideo();
        } else {
            status = Text.translatable("messages.blocksocial.video.unsupported");
            scrollToBottom();
        }
    }

    private void capture() {
        if (client.player == null || client.world == null || location != null) {
            return;
        }
        var pos = client.player.getBlockPos();
        SharedLocation pin = new SharedLocation(pos.getX(), pos.getY(), pos.getZ(), client.world.getRegistryKey().getValue());
        if (pin.message().length() > TextRules.MESSAGE) {
            status = Text.translatable("messages.blocksocial.location.long");
            return;
        }
        location = pin;
        status = null;
        scroll = 0;
    }

    private void confirm() {
        SharedLocation pin = location;
        if (pin != null && displayedOnPhone()) {
            location = null;
            chat.openWithAttachment(() -> chat.shareLocation(pin));
        }
    }
}
