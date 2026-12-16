package io.github.efkrdnz.maidlink.client.messages;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import io.github.efkrdnz.blocksocial.client.messages.MessagesScreen;
import io.github.efkrdnz.blocksocial.client.ui.InputBar;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.maidlink.client.MaidChats;
import io.github.efkrdnz.maidlink.client.MaidDirectory;
import io.github.efkrdnz.maidlink.client.MaidEntry;
import io.github.efkrdnz.maidlink.client.MaidListScreen;
import io.github.efkrdnz.maidlink.client.MaidSounds;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import io.github.efkrdnz.maidlink.client.MaidSettingsScreen;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Texting a maid inside the Messages app, looking just like a chat with a player. The camera in
 * the title bar video calls her.
 */
public class MaidMessageScreen extends SocialScreen {
    private static final int MINE = 0xFF2F7A49;
    private static final int THEIRS = 0xFF33333F;
    private MaidEntry maid;
    private final MaidChats.Conversation chat;
    private InputBar input;
    private String draft = "";
    private int seenLines = -1;
    private boolean seenWaiting;

    public MaidMessageScreen(Screen parent, MaidEntry maid) {
        super(Text.literal(maid.name()), parent, MessagesScreen.ACCENT);
        this.maid = maid;
        this.chat = MaidChats.get(maid.id(), maid.name());
        // The same call buttons as a chat with a player.
        addTitleButton(SocialIcons.PHONE, () -> call(false));
        addTitleButton(SocialIcons.VIDEO, () -> call(true));
    }

    private void call(boolean video) {
        MaidEntry fresh = MaidDirectory.find(maid.id());
        if (fresh != null) {
            maid = fresh;
        }
        MaidPhoneCalls.call(this, maid, video);
    }

    @Override
    protected boolean needsServer() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        input = new InputBar(textRenderer, frame.screenLeft(), frame.screenRight(), frame.screenBottom(), 500,
                Text.translatable("messages.blocksocial.type"));
        input.field.setText(draft);
        input.field.setChangedListener(text -> draft = text);
        addDrawableChild(input.field);
        setInitialFocus(input.field);
        MaidChats.viewing = maid.id();
        MaidChats.markRead(chat);
        MaidDirectory.refresh(() -> {
        });
    }

    @Override
    public void removed() {
        if (maid.id().equals(MaidChats.viewing)) {
            MaidChats.viewing = null;
        }
    }

    @Override
    protected int titleLeftInset() {
        return frame.modern() ? 14 : 0;
    }

    @Override
    protected int titleRightInset() {
        return super.titleRightInset() + (frame.modern() ? 6 : 0);
    }

    @Override
    protected int scrollBottom() {
        return frame.screenBottom() - InputBar.HEIGHT;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        MaidChats.markRead(chat);
        int maxBubble = width * 3 / 4;
        int y = top + 3;
        List<MaidChats.Line> lines = chat.visible();
        if (!AiSettings.get().ready()) {
            // No AI yet: say where to set one up.
            y += drawWrapped(ctx, Text.translatable("maidlink.messages.setup"), left + 8, y + 6, width - 16, accentInk(MUTED)) + 10;
            hit(left, top, width, y - top, () -> client.setScreen(new MaidSettingsScreen(this)));
        } else if (lines.isEmpty() && !chat.waiting) {
            drawCentered(ctx, Text.translatable("messages.blocksocial.say_hi"), y + 20);
            y += 40;
        }
        for (MaidChats.Line line : lines) {
            if (line.note()) {
                Text note = Text.literal(line.text());
                if (visible(y, 9)) {
                    ctx.drawText(textRenderer, note, left + (width - textRenderer.getWidth(note)) / 2, y + 1, mutedInk(), false);
                }
                y += 12;
                continue;
            }
            y += bubble(ctx, line.text(), line.me(), left, y, width, maxBubble) + 3;
        }
        if (chat.waiting) {
            y += typing(ctx, left + 4, y) + 3;
        } else if (chat.error != null) {
            int h = drawWrapped(ctx, chat.error, left + 6, y + 2, width - 12, frame.modern() ? SocialStyle.errorInk() : 0xFFFF7A7A);
            y += h + 4;
            Text retry = Text.translatable("maidlink.retry");
            int w = textRenderer.getWidth(retry) + 8;
            if (visible(y, 11)) {
                if (frame.modern()) {
                    ModernUi.round(ctx, left + 6, y, w, 11, 5, SocialStyle.RED);
                } else {
                    ctx.fill(left + 6, y, left + 6 + w, y + 11, 0xFF7A3A3A);
                }
                ctx.drawText(textRenderer, retry, left + 10, y + 2, TEXT, false);
            }
            hit(left + 6, y, w, 11, this::retry);
            y += 14;
        }
        return y - top;
    }

    private int bubble(DrawContext ctx, String text, boolean mine, int left, int y, int width, int maxBubble) {
        List<OrderedText> wrapped = textRenderer.wrapLines(Text.literal(text), maxBubble - 8);
        int bubbleHeight = wrapped.size() * 9 + 5;
        if (!visible(y, bubbleHeight)) {
            return bubbleHeight;
        }
        int textWidth = 0;
        for (OrderedText line : wrapped) {
            textWidth = Math.max(textWidth, textRenderer.getWidth(line));
        }
        int bubbleWidth = textWidth + 8;
        int x = mine ? left + width - 4 - bubbleWidth : left + 4;
        if (frame.modern()) {
            ModernUi.round(ctx, x, y, bubbleWidth, bubbleHeight, 7, mine ? ModernUi.ACTION : ModernUi.colors().card());
        } else {
            int color = mine ? MINE : THEIRS;
            ctx.fill(x + 1, y, x + bubbleWidth - 1, y + bubbleHeight, color);
            ctx.fill(x, y + 1, x + bubbleWidth, y + bubbleHeight - 1, color);
        }
        int ty = y + 3;
        for (OrderedText line : wrapped) {
            ctx.drawText(textRenderer, line, x + 4, ty, mine ? TEXT : ink(), false);
            ty += 9;
        }
        return bubbleHeight;
    }

    /** Three dots while she writes. */
    private int typing(DrawContext ctx, int x, int y) {
        if (frame.modern()) {
            ModernUi.round(ctx, x, y, 26, 13, 6, ModernUi.colors().card());
        } else {
            ctx.fill(x + 1, y, x + 25, y + 13, THEIRS);
            ctx.fill(x, y + 1, x + 26, y + 12, THEIRS);
        }
        long t = System.currentTimeMillis() / 160;
        for (int i = 0; i < 3; i++) {
            int lift = (t % 6) == i * 2 || (t % 6) == i * 2 + 1 ? 1 : 0;
            ctx.fill(x + 6 + i * 6, y + 6 - lift, x + 9 + i * 6, y + 9 - lift, accentInk(0xFFB8B8C8));
        }
        return 13;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        // Online dot after her name, as for players: green when she's nearby.
        if (frame.modern()) {
            MaidListScreen.drawAvatar(ctx, maid, null, titleX() - 14, titleY() - 2, 11, mouseX, mouseY);
            SocialStyle.corners(ctx, titleX() - 14, titleY() - 2, 11, 11, 5, ModernUi.colors().card());
            ModernUi.round(ctx, titleX() + displayedTitleWidth() + 2, titleY() + 3, 4, 4, 2,
                    maid.live() ? SocialStyle.successInk() : ModernUi.colors().muted());
        } else {
            int dotX = frame.screenLeft() + 6 + textRenderer.getWidth(title);
            ctx.fill(dotX, frame.contentTop() + 6, dotX + 3, frame.contentTop() + 9, maid.live() ? 0xFF50D070 : 0xFF606070);
        }
        input.draw(ctx, textRenderer, frame.screenLeft(), frame.screenRight(), frame.screenBottom(), MessagesScreen.ACCENT,
                mouseX, mouseY);
        hit(input.send.x(), input.send.y(), input.send.width(), input.send.height(), this::send);
        int count = chat.lines.size();
        if (count != seenLines || chat.waiting != seenWaiting) {
            seenLines = count;
            seenWaiting = chat.waiting;
            scrollToBottom();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && input.field.isFocused()) {
            send();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void send() {
        String text = draft.strip();
        if (text.isEmpty() || chat.waiting) {
            return;
        }
        input.field.setText("");
        MaidSounds.sent();
        MaidChats.send(chat, text, false);
    }

    private void retry() {
        if (chat.waiting) {
            return;
        }
        List<MaidChats.Line> lines = chat.lines;
        if (!lines.isEmpty() && lines.getLast().me()) {
            MaidChats.Line last = lines.removeLast();
            if (last.hidden()) {
                MaidChats.prompt(chat, last.text(), false);
            } else {
                MaidChats.send(chat, last.text(), false);
            }
        }
    }

    /** For the demo: types and sends a message as a player would. */
    public void demoSend(String text) {
        draft = text;
        input.field.setText(text);
        send();
    }

    /** For the demo: the call button. */
    public void demoCall() {
        call(true);
    }

    /** For the demo: a call without video. */
    public void demoVoiceCall() {
        call(false);
    }
}
