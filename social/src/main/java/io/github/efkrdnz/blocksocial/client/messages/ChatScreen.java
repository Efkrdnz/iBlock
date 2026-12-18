package io.github.efkrdnz.blocksocial.client.messages;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.gallery.VideoViewerScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blocksocial.client.ui.SkySocialGlyphs;
import io.github.efkrdnz.blocksocial.client.call.Calls;
import io.github.efkrdnz.blocksocial.client.call.CallScreen;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import io.github.efkrdnz.blocksocial.client.blockgram.ComposeScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialImages;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.VoiceClips;
import io.github.efkrdnz.blocksocial.client.net.VideoClips;
import io.github.efkrdnz.blocksocial.client.voice.VoicePlayer;
import io.github.efkrdnz.blocksocial.client.voice.VoiceRecorder;
import io.github.efkrdnz.blocksocial.client.voice.VoiceText;
import io.github.efkrdnz.blocksocial.server.SocialData;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.util.concurrent.CompletableFuture;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import io.github.efkrdnz.blocksocial.client.profile.ProfileScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.LinkText;
import io.github.efkrdnz.blocksocial.client.ui.SharedLocation;
import io.github.efkrdnz.blocksocial.client.ui.InputBar;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialTime;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** One conversation: bubbles, newest at the bottom, updated live as messages arrive. */
public class ChatScreen extends SocialScreen {
    private static final int MINE = 0xFF2F7A49;
    private static final int THEIRS = 0xFF33333F;
    private static final int NEW_MESSAGES_HEIGHT = 14;

    private final String peer;
    private final boolean playerAvatar;
    private final List<JsonObject> messages = new ArrayList<>();
    // Width, typeface and language can change on re-init. Retain only string layout, never screen actions.
    private final LinkedHashMap<String, BubbleText> bubbleText = new LinkedHashMap<>(32, 0.75F, true);
    private record BubbleText(List<LinkText.Line> lines, List<LinkText.Link> links, int width) {}

    private BubbleText layout(String body, int width) {
        BubbleText result = bubbleText.get(body);
        if (result == null) {
            List<LinkText.Line> lines = LinkText.wrap(textRenderer, body, width);
            result = new BubbleText(lines, LinkText.find(body), LinkText.width(textRenderer, body, lines));
            if (bubbleText.size() >= SocialData.MAX_MESSAGES_PER_CONVERSATION) bubbleText.pollFirstEntry();
            bubbleText.put(body, result);
        }
        return result;
    }

    private boolean online;
    private InputBar input;
    private String draft = "";
    private boolean sending;
    private boolean refreshOnOpen = true;
    private boolean newMessages;
    private int threadRequest;
    /** While the mic button is held: the recording, where the press began, and whether sliding away cancels it. */
    @Nullable
    private VoiceRecorder recorder;
    private double recordStartX;
    private boolean cancelling;
    /** A voice message tapped before it was downloaded: it plays once it is here. */
    @Nullable
    private String waitingToPlay;
    @Nullable
    private String waitingVideo;
    @Nullable
    private Runnable pendingAttachment;
    private final BiConsumer<String, JsonObject> listener = (type, json) -> {
        if (type.equals("message")) {
            JsonObject message = json.getAsJsonObject("message");
            if (message.get("from").getAsString().equals(peer())) {
                boolean follow = atBottom();
                if (messages.isEmpty() && !sending) {
                    status = null;
                }
                if (!insertMessage(message)) {
                    return;
                }
                online = true;
                if (follow) {
                    showLatest();
                } else {
                    newMessages = true;
                }
                markRead();
            }
        }
    };

    public ChatScreen(Screen parent, String peer, String name) {
        this(parent, peer, name, "");
    }

    /** A conversation with {@code draft} already typed, ready to send. */
    public ChatScreen(Screen parent, String peer, String name, String draft) {
        super(Text.literal(name), parent, MessagesScreen.ACCENT);
        this.draft = draft;
        this.peer = peer;
        playerAvatar = playerIdentity(peer);
        if (SocialClient.callsAllowed()) {
            addTitleButton(SocialIcons.PHONE, () -> call(false));
            addTitleButton(SocialIcons.VIDEO, () -> call(true));
        }
    }

    private static boolean playerIdentity(String id) {
        try {
            java.util.UUID.fromString(id);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private void call(boolean video) {
        if (Calls.canCall()) Calls.call(peer, title.getString(), video);
        if (Calls.state() != Calls.State.IDLE) client.setScreen(new CallScreen(this));
    }

    public String peer() {
        return peer;
    }

    static void drawStatusDot(DrawContext ctx, int x, int y, boolean online) {
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x, y, 4, 4, 2, online ? SocialStyle.successInk() : 0xFF9CAAC0);
            return;
        }
        ctx.fill(x, y, x + 3, y + 3, online ? 0xFF50D070 : 0xFF606070);
    }

    private void load() {
        if (!SocialClient.available()) {
            return;
        }
        int request = ++threadRequest;
        long requestedThrough = latestId();
        if (messages.isEmpty() && !sending) {
            status = Text.translatable("social.blocksocial.loading");
        }
        Text loadingStatus = status;
        JsonObject args = new JsonObject();
        args.addProperty("peer", peer);
        SocialClient.request("thread", args).whenComplete((json, error) -> {
            if (request != threadRequest) {
                return;
            }
            if (error != null) {
                if (!sending && status == loadingStatus) {
                    status = SocialException.describe(error);
                }
                return;
            }
            long latest = latestId();
            if (latest == requestedThrough) {
                SocialClient.updateUnread(json);
                online = json.get("online").getAsBoolean();
            }
            boolean follow = messages.isEmpty() || atBottom();
            mergePage(json, requestedThrough);
            if (!sending && status == loadingStatus) {
                status = messages.isEmpty() ? Text.translatable("messages.blocksocial.say_hi") : null;
            }
            if (follow) {
                showLatest();
            } else if (latestId() > latest) {
                newMessages = true;
            }
        });
    }

    private static long messageId(JsonObject message) {
        return message.get("id").getAsLong();
    }

    private long latestId() {
        return messages.isEmpty() ? -1 : messageId(messages.getLast());
    }

    // A send acknowledgement and a thread refresh can both contain the same message.
    private boolean insertMessage(JsonObject message) {
        long id = messageId(message);
        int at = messages.size();
        while (at > 0 && messageId(messages.get(at - 1)) > id) {
            at--;
        }
        if (at > 0 && messageId(messages.get(at - 1)) == id) {
            return false;
        }
        messages.add(at, message);
        trimHistory();
        return true;
    }

    private void mergePage(JsonObject json, long requestedThrough) {
        // Refresh only the newest page. Preserve earlier history when it overlaps, and
        // always keep live events that arrived while the request was in flight.
        var merged = new TreeMap<Long, JsonObject>();
        for (JsonElement entry : json.getAsJsonArray("messages")) {
            JsonObject message = entry.getAsJsonObject();
            merged.put(messageId(message), message);
        }
        boolean overlaps = json.get("more").getAsBoolean() && !merged.isEmpty() && merged.firstKey() <= requestedThrough;
        for (JsonObject message : messages) {
            long id = messageId(message);
            if (overlaps || id > requestedThrough) {
                merged.putIfAbsent(id, message);
            }
        }
        messages.clear();
        messages.addAll(merged.values());
        trimHistory();
    }

    private void trimHistory() {
        int excess = messages.size() - SocialData.MAX_MESSAGES_PER_CONVERSATION;
        if (excess > 0) {
            messages.subList(0, excess).clear();
        }
    }

    private void markRead() {
        JsonObject args = new JsonObject();
        args.addProperty("peer", peer);
        SocialClient.request("read", args).thenAccept(SocialClient::updateUnread);
    }

    @Override
    protected void init() {
        super.init();
        bubbleText.clear();
        SocialClient.addListener(listener);
        if (refreshOnOpen) {
            refreshOnOpen = false;
            load();
        }
        input = new InputBar(textRenderer, frame.screenLeft(), frame.screenRight(), frame.screenBottom(), 256,
                Text.translatable("messages.blocksocial.type"), true);
        input.field.setText(draft);
        input.field.setChangedListener(text -> draft = text);
        addDrawableChild(input.field);
        setInitialFocus(input.field);
        if (pendingAttachment != null) {
            Runnable submit = pendingAttachment;
            pendingAttachment = null;
            submit.run();
        }
    }

    /** A new hand mirror initializes the screen only on its first redraw. */
    void openWithAttachment(Runnable submit) {
        var minecraft = net.minecraft.client.MinecraftClient.getInstance();
        minecraft.setScreen(this);
        if (minecraft.currentScreen == this) {
            submit.run();
        } else if (minecraft.currentScreen == null && HandheldPhone.isMirroring(this)) {
            pendingAttachment = submit;
        }
    }

    @Override
    public void removed() {
        SocialClient.removeListener(listener);
        refreshOnOpen = true;
        threadRequest++;
        waitingVideo = null;
        pendingAttachment = null;
        if (recorder != null) {
            recorder.cancel();
            recorder = null;
        }
    }

    @Override
    protected int titleRightInset() {
        return frame.modern() ? frame.screenWidth() : super.titleRightInset() + 6;
    }

    @Override
    protected int scrollTop() {
        return frame.modern() ? frame.contentTop() + 34 : super.scrollTop();
    }

    @Override
    protected void renderHeader(DrawContext ctx, int mouseX, int mouseY) {
        if (!frame.modern()) {
            super.renderHeader(ctx, mouseX, mouseY);
            drawStatusDot(ctx, titleX() + 2 + displayedTitleWidth(), titleY() + 3, online);
            hit(frame.screenLeft(), frame.contentTop(), displayedTitleWidth() + 12, TITLE_BAR, this::openProfile);
            return;
        }
        var colors = ModernUi.colors();
        int left = frame.screenLeft(), right = frame.screenRight(), top = frame.contentTop();
        int cx = left + frame.screenWidth() / 2;
        int head = ModernUi.dark() ? 0xFF191A20 : 0xFFF7F7FA;
        ctx.fill(left, top, right, scrollTop(), head);
        ctx.fill(left, scrollTop() - 1, right, scrollTop(), colors.line());
        ctx.fill(left, scrollTop(), right, frame.screenBottom(), ModernUi.dark() ? colors.bg() : colors.card());
        if (playerAvatar) {
            PlayerFaces.draw(ctx, peer, cx - 9, top + 2, 18, head);
        } else {
            ModernUi.round(ctx, cx - 9, top + 2, 18, 18, 9, ModernUi.dark() ? 0xFF47506E : 0xFF798BAB);
            String name = title.getString();
            String letter = name.isBlank() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1));
            ctx.drawText(textRenderer, letter, cx - textRenderer.getWidth(letter) / 2, top + 7, TEXT, false);
        }
        ModernUi.round(ctx, cx + 4, top + 15, 6, 6, 3, head);
        drawStatusDot(ctx, cx + 5, top + 16, online);
        String name = PhoneText.fit(textRenderer, title.getString(), frame.screenWidth() - 27);
        int tx = cx - (textRenderer.getWidth(name) + 7) / 2;
        ctx.drawText(textRenderer, name, tx, top + 22, colors.ink(), false);
        SkySocialGlyphs.NEXT.draw(ctx, tx + textRenderer.getWidth(name) + 1, top + 23, 6, colors.muted());
        hit(cx - 14, top, 28, 21, this::openProfile);
        hit(tx, top + 21, textRenderer.getWidth(name) + 7, 12, this::openProfile);
        headerButton(ctx, SkySocialGlyphs.BACK, left + 2, top + 2, mouseX, mouseY, this::close);
        if (SocialClient.callsAllowed()) {
            headerButton(ctx, SkySocialGlyphs.PHONE, right - 39, top + 2, mouseX, mouseY, () -> call(false));
            headerButton(ctx, SkySocialGlyphs.VIDEO, right - 20, top + 2, mouseX, mouseY, () -> call(true));
        }
    }

    private void openProfile() {
        client.setScreen(new ProfileScreen(this, peer, title.getString()));
    }

    private void headerButton(DrawContext ctx, SkySocialGlyphs icon, int x, int y, int mx, int my, Runnable action) {
        if (mx >= x && mx < x + 18 && my >= y && my < y + 18) {
            ModernUi.round(ctx, x, y, 18, 18, 9, ModernUi.colors().hover());
        }
        icon.draw(ctx, x + 2, y + 2, 14, ModernUi.dark() ? 0xFF62ADFF : 0xFF0073EA);
        hit(x, y, 18, 18, action);
    }

    private boolean atBottom() {
        return scroll >= maxScroll() - 1;
    }

    private void showLatest() {
        newMessages = false;
        scrollToBottom();
    }

    @Override
    protected int scrollBottom() {
        return frame.screenBottom() - (input == null ? InputBar.HEIGHT : input.height()) - (newMessages ? NEW_MESSAGES_HEIGHT : 0);
    }

    private static int bubbleInk(boolean mine) {
        return mine ? TEXT : ink();
    }

    private static int bubbleColor(boolean mine) {
        if (mine) return ModernUi.dark() ? 0xFF0878ED : 0xFF0077EC;
        return ModernUi.dark() ? 0xFF303137 : 0xFFE9E9EE;
    }

    private int bubbleX(int left, int width, int bubbleWidth, boolean mine) {
        int inset = frame.modern() ? 7 : 4;
        return mine ? left + width - inset - bubbleWidth : left + inset;
    }

    private static void bubble(DrawContext ctx, int x, int y, int w, int h, boolean mine, boolean tail) {
        if (PhoneAppearance.modern()) {
            int color = bubbleColor(mine);
            if (tail) {
                (mine ? SkySocialGlyphs.TAIL_RIGHT : SkySocialGlyphs.TAIL_LEFT)
                        .draw(ctx, mine ? x + w - 6 : x - 4, y + h - 10, 10, color);
            }
            ModernUi.round(ctx, x, y, w, h, 8, color);
        } else {
            int color = mine ? MINE : THEIRS;
            ctx.fill(x + 1, y, x + w - 1, y + h, color);
            ctx.fill(x, y + 1, x + w, y + h - 1, color);
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        boolean sky = frame.modern();
        int maxBubble = sky ? width * 4 / 5 : width * 3 / 4;
        int y = top + 3;
        long previousTime = 0;
        for (int i = 0; i < messages.size(); i++) {
            JsonObject message = messages.get(i);
            long time = message.get("time").getAsLong();
            if (time - previousTime > 10 * 60_000) {
                // A time stamp when the conversation picks up after a pause.
                if (visible(y, 9)) {
                    Text stamp = Text.literal(SocialTime.ago(time).getString() + " · " + SocialTime.clock(time));
                    ctx.drawText(textRenderer, stamp, left + (width - textRenderer.getWidth(stamp)) / 2, y, mutedInk(), false);
                }
                y += 11;
            }
            previousTime = time;
            boolean mine = !message.get("from").getAsString().equals(peer);
            boolean tail = sky && (i + 1 == messages.size() || !grouped(message, messages.get(i + 1)));
            int gap = sky ? (tail ? 5 : 1) : 3;
            if (message.has("videoBytes")) {
                y += drawVideo(ctx, message, mine, left, y, width, maxBubble, tail) + gap;
                continue;
            }
            if (VoiceText.isVoice(message)) {
                y += drawVoice(ctx, message, mine, left, y, width, maxBubble, mouseX, mouseY, tail) + gap;
                continue;
            }
            if (VoiceText.isPhoto(message)) {
                y += drawPhoto(ctx, message, mine, left, y, width, maxBubble, tail) + gap;
                continue;
            }
            String body = message.get("text").getAsString();
            int padding = sky ? 6 : 4;
            BubbleText text = layout(body, maxBubble - 2 * padding);
            int bubbleHeight = text.lines().size() * 9 + (sky ? 7 : 5);
            if (visible(y, bubbleHeight)) {
                int bubbleWidth = text.width() + 2 * padding;
                int x = bubbleX(left, width, bubbleWidth, mine);
                bubble(ctx, x, y, bubbleWidth, bubbleHeight, mine, tail);
                drawLinked(ctx, body, x + padding, y + (sky ? 4 : 3), text.lines(), text.links(), bubbleInk(mine));
            }
            y += bubbleHeight + gap;
        }
        return y - top;
    }

    static boolean grouped(JsonObject first, JsonObject next) {
        long gap = next.get("time").getAsLong() - first.get("time").getAsLong();
        return gap >= 0 && gap < 120_000 && first.get("from").equals(next.get("from"));
    }

    /** A photo, at its own shape within limits, with its caption under it. Tap to see it big. */
    private int drawPhoto(DrawContext ctx, JsonObject message, boolean mine, int left, int y, int width, int maxBubble, boolean tail) {
        String id = message.has("image") ? message.get("image").getAsString() : null;
        String caption = message.get("text").getAsString();
        if (id == null) {
            Text gone = Text.translatable("messages.blocksocial.photo.gone");
            int bubbleWidth = Math.min(maxBubble, textRenderer.getWidth(gone) + 8);
            int x = bubbleX(left, width, bubbleWidth, mine);
            if (visible(y, 14)) {
                bubble(ctx, x, y, bubbleWidth, 14, mine, tail);
                ctx.drawText(textRenderer, textRenderer.trimToWidth(gone.getString(), bubbleWidth - 8), x + 4, y + 3,
                        PhoneAppearance.modern() ? bubbleInk(mine) : MUTED, false);
            }
            return 14;
        }
        int w = Math.max(1, message.get("imageW").getAsInt());
        int h = Math.max(1, message.get("imageH").getAsInt());
        int photoW = Math.min(maxBubble - 4, 110);
        int photoH = Math.max(40, Math.min(140, photoW * h / w));
        List<OrderedText> lines = caption.isEmpty() ? List.of() : textRenderer.wrapLines(Text.literal(caption), photoW - 4);
        int bubbleWidth = photoW + 4;
        int bubbleHeight = photoH + 4 + (lines.isEmpty() ? 0 : lines.size() * 9 + 2);
        int x = bubbleX(left, width, bubbleWidth, mine);
        if (visible(y, bubbleHeight)) {
            bubble(ctx, x, y, bubbleWidth, bubbleHeight, mine, tail);
            ctx.fill(x + 2, y + 2, x + 2 + photoW, y + 2 + photoH, PhoneAppearance.modern() ? ModernUi.colors().tint() : 0xFF0B0B10);
            PhotoTexture photo = SocialImages.getPrivate(peer, id);
            if (photo != null) {
                PhotoDrawing.drawCovered(ctx, photo, x + 2, y + 2, photoW, photoH);
            } else {
                Text label = Text.translatable(SocialImages.isFailed(id) ? "blockgram.blocksocial.photo_failed" : "social.blocksocial.loading");
                String shown = textRenderer.trimToWidth(label.getString(), photoW - 4);
                ctx.drawText(textRenderer, shown, x + 2 + (photoW - textRenderer.getWidth(shown)) / 2, y + 2 + photoH / 2 - 4, mutedInk(), false);
            }
            if (PhoneAppearance.modern()) {
                SocialStyle.corners(ctx, x + 2, y + 2, photoW, photoH, 6, bubbleColor(mine));
            }
            int ty = y + photoH + 5;
            for (OrderedText line : lines) {
                ctx.drawText(textRenderer, line, x + 4, ty, bubbleInk(mine), false);
                ty += 9;
            }
        }
        String sender = mine ? client.getSession().getUsername() : title.getString();
        hit(x, y, bubbleWidth, bubbleHeight, () -> client.setScreen(new MessagePhotoScreen(this, peer, id, sender, caption)));
        return bubbleHeight;
    }

    private int drawVideo(DrawContext ctx, JsonObject message, boolean mine, int left, int y, int width, int maxBubble, boolean tail) {
        int h = 24;
        if (!visible(y, h)) {
            return h;
        }
        String id = message.has("video") ? message.get("video").getAsString() : null;
        int bytes = message.get("videoBytes").getAsInt();
        int w = Math.min(100, maxBubble);
        int x = bubbleX(left, width, w, mine);
        bubble(ctx, x, y, w, h, mine, tail);
        int foreground = bubbleInk(mine);
        int icon = mine || !frame.modern() ? TEXT : ModernUi.colors().blue();
        for (int i = 0; i < 5; i++) {
            ctx.fill(x + 6 + i, y + 7 + i, x + 7 + i, y + 17 - i, icon);
        }
        Text label = Text.translatable(id == null ? "messages.blocksocial.video.gone"
                : id.equals(waitingVideo) ? "social.blocksocial.loading" : "messages.blocksocial.video.play");
        PhoneText.drawCenteredFitted(ctx, textRenderer, label, x + (w + 12) / 2, y + 3, Math.max(1, w - 19), foreground, false);
        String size = (bytes + 999) / 1000 + " kB";
        ctx.drawText(textRenderer, size, x + (w + 12 - textRenderer.getWidth(size)) / 2, y + 13, foreground, false);
        if (id != null && waitingVideo == null) {
            hit(x, y, w, h, () -> playVideo(id, bytes));
        }
        return h;
    }

    private void playVideo(String id, int bytes) {
        if (waitingVideo != null || recorder != null || !displayedOnPhone()) {
            return;
        }
        waitingVideo = id;
        int request = threadRequest;
        VideoClips.download(peer, id, bytes).whenCompleteAsync((file, error) -> {
            if (!displayedOnPhone() || request != threadRequest || recorder != null) {
                if (request == threadRequest) {
                    waitingVideo = null;
                }
                if (file != null) {
                    VideoViewerScreen.discardMessageFile(file);
                }
                return;
            }
            waitingVideo = null;
            if (error != null) {
                status = SocialException.describe(error);
                showLatest();
                return;
            }
            VoicePlayer.stop();
            Screen viewer = VideoViewerScreen.message(this, file);
            if (client.currentScreen == null && viewer instanceof PhoneScreen phone) {
                HandheldPhone.showScreen(phone);
            } else {
                client.setScreen(viewer);
            }
        }, client);
    }

    void pickVideo() {
        if (sending || recorder != null) {
            return;
        }
        client.setScreen(GalleryScreen.mediaPicker(this, Text.translatable("messages.blocksocial.video.pick"),
                false, true, file -> client.setScreen(new ShareMediaScreen(this, this, file, true)), () -> {}));
    }

    void sendVideo(java.nio.file.Path file) {
        if (sending || recorder != null || !displayedOnPhone()) {
            return;
        }
        sending = true;
        status = Text.translatable("messages.blocksocial.video.sending");
        showLatest();
        VideoClips.send(peer, file).whenCompleteAsync((json, error) -> finishSend(json, error, null), client);
    }

    /** Opens the Gallery to pick a photo; what is typed goes with it as a caption. */
    void pickPhoto() {
        if (sending || recorder != null) {
            return;
        }
        client.setScreen(GalleryScreen.mediaPicker(this, Text.translatable("blockgram.blocksocial.pick"),
                true, SocialClient.videoMessages(), GalleryScreen.Tab.PHOTOS, file -> {
                    if (file.getFileName().toString().endsWith(".mp4")) {
                        client.setScreen(new ShareMediaScreen(this, this, file, true));
                    } else {
                        openWithAttachment(() -> sendPhoto(file));
                    }
                }, () -> {}));
    }

    void sendPhoto(java.nio.file.Path photo) {
        if (sending || recorder != null || !displayedOnPhone()) {
            return;
        }
        String submitted = draft;
        sending = true;
        status = Text.translatable("messages.blocksocial.photo.sending");
        showLatest();
        CompletableFuture.supplyAsync(() -> ComposeScreen.encode(photo), Util.getIoWorkerExecutor()).thenComposeAsync(png -> {
            JsonObject args = new JsonObject();
            args.addProperty("to", peer);
            args.addProperty("upload", SocialClient.upload(png));
            args.addProperty("text", submitted.trim());
            return SocialClient.request("send_photo", args);
        }, client).whenCompleteAsync((json, error) -> finishSend(json, error, submitted), client);
    }

    /** A voice message: play button, waveform (lit up as far as it has played) and length. */
    private int drawVoice(DrawContext ctx, JsonObject message, boolean mine, int left, int y, int width, int maxBubble,
                          int mouseX, int mouseY, boolean tail) {
        int ms = message.get("voiceMs").getAsInt();
        String id = message.has("voice") ? message.get("voice").getAsString() : null;
        Text gone = Text.translatable("messages.blocksocial.voice.gone", VoiceText.time(ms));
        // A sound that was let go is just a line of text, as wide as it needs.
        int bubbleWidth = Math.min(maxBubble, id == null ? textRenderer.getWidth(gone) + 8 : 124);
        int bubbleHeight = 18;
        int x = bubbleX(left, width, bubbleWidth, mine);
        if (!visible(y, bubbleHeight)) {
            return bubbleHeight;
        }
        boolean modern = PhoneAppearance.modern();
        bubble(ctx, x, y, bubbleWidth, bubbleHeight, mine, tail);
        if (id == null) {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(gone.getString(), bubbleWidth - 8), x + 4, y + 5, modern ? bubbleInk(mine) : MUTED, false);
            return bubbleHeight;
        }
        float played = VoicePlayer.progress(id);
        boolean playing = played >= 0;
        boolean loading = id.equals(waitingToPlay);
        // Play / pause / loading, in a little round button.
        int bx = x + 3;
        int by = y + 3;
        if (modern) {
            ModernUi.round(ctx, bx, by, 12, 12, 6, mine ? 0x44FFFFFF : ModernUi.ACTION);
        } else {
            ctx.fill(bx + 1, by, bx + 11, by + 12, 0x40FFFFFF);
            ctx.fill(bx, by + 1, bx + 12, by + 11, 0x40FFFFFF);
        }
        if (loading) {
            int dot = (int) (Util.getMeasuringTimeMs() / 250 % 3);
            for (int i = 0; i < 3; i++) {
                ctx.fill(bx + 2 + i * 3, by + 5, bx + 4 + i * 3, by + 7, i == dot ? TEXT : 0x80FFFFFF);
            }
        } else if (playing) {
            ctx.fill(bx + 3, by + 3, bx + 5, by + 9, TEXT);
            ctx.fill(bx + 7, by + 3, bx + 9, by + 9, TEXT);
        } else {
            for (int i = 0; i < 4; i++) {
                ctx.fill(bx + 4 + i, by + 2 + i, bx + 5 + i, by + 10 - i, TEXT);
            }
        }
        // Waveform.
        String wave = message.has("wave") ? message.get("wave").getAsString() : "";
        int timeWidth = textRenderer.getWidth("0:00") + 4;
        int wx0 = x + 18;
        int wx1 = x + bubbleWidth - timeWidth - 3;
        int bars = VoiceFormat.WAVE_BARS;
        int quietWave = modern && ModernUi.dark() ? 0xFF617B9F : 0xFFA7BBD5;
        int mid = y + bubbleHeight / 2;
        for (int i = 0; i < bars; i++) {
            int level = i < wave.length() ? wave.charAt(i) - 'a' : 2;
            int h = 1 + level * 5 / 15;
            int b0 = wx0 + i * (wx1 - wx0) / bars;
            int b1 = Math.max(b0 + 1, wx0 + (i + 1) * (wx1 - wx0) / bars - 1);
            boolean lit = playing && (i + 0.5F) / bars <= played;
            int waveColor = modern ? (mine ? (lit ? TEXT : 0xFFA4C8FF) : (lit ? ModernUi.colors().blue() : quietWave))
                    : lit ? TEXT : 0x90FFFFFF & (mine ? 0xFFB8E0C4 : 0xFFB0B0C0) | 0x90000000;
            ctx.fill(b0, mid - h, b1, mid + h + 1, waveColor);
        }
        String time = VoiceText.time(playing ? Math.round(played * ms) : ms);
        ctx.drawText(textRenderer, time, x + bubbleWidth - 3 - textRenderer.getWidth(time), y + 5,
                modern ? bubbleInk(mine) : playing ? TEXT : 0xFFD0D0D8, false);
        hit(x, y, bubbleWidth, bubbleHeight, () -> toggle(id));
        return bubbleHeight;
    }

    /** Plays a voice message, or stops it if it is playing. */
    private void toggle(String id) {
        if (VoicePlayer.isPlaying(id)) {
            VoicePlayer.stop();
            return;
        }
        if (id.equals(waitingToPlay)) {
            waitingToPlay = null;
            return;
        }
        VoicePlayer.stop();
        short[] pcm = VoiceClips.get(peer, id);
        if (pcm != null) {
            VoicePlayer.play(id, pcm);
            waitingToPlay = null;
        } else if (VoiceClips.isFailed(id)) {
            status = Text.translatable("messages.blocksocial.voice.load_failed");
        } else {
            waitingToPlay = id;
        }
    }

    private boolean micMode() {
        return SocialClient.voiceAllowed() && draft.isBlank() && !sending;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (waitingToPlay != null) {
            short[] pcm = VoiceClips.get(peer, waitingToPlay);
            if (pcm != null) {
                VoicePlayer.play(waitingToPlay, pcm);
                waitingToPlay = null;
            } else if (VoiceClips.isFailed(waitingToPlay)) {
                waitingToPlay = null;
                status = Text.translatable("messages.blocksocial.voice.load_failed");
            }
        }
        if (VoicePlayer.takeFailure()) {
            status = Text.translatable("messages.blocksocial.voice.play_failed");
        }
        if (recorder != null && recorder.full()) {
            finishRecording(true); // The longest a voice message can be: it goes as it is.
        }
        // The recording strip takes the text box's place.
        input.field.visible = recorder == null;
        if (!SocialClient.available()) {
            return;
        }
        if (newMessages) {
            if (atBottom()) {
                newMessages = false;
            } else {
                PixelButton jump = new PixelButton(frame.screenLeft() + 3, scrollBottom(), frame.screenWidth() - 6, NEW_MESSAGES_HEIGHT - 1);
                jump.draw(ctx, textRenderer, Text.empty(), primary(MessagesScreen.ACCENT), mouseX, mouseY);
                PhoneText.drawCenteredFitted(ctx, textRenderer, Text.translatable("messages.blocksocial.new_below"),
                        jump.x() + jump.width() / 2, jump.y() + 3, jump.width() - 4, TEXT, false);
                hit(jump.x(), jump.y(), jump.width(), jump.height(), this::showLatest);
            }
        }
        if (frame.modern()) {
            input.drawMessage(ctx, frame.screenLeft(), frame.screenRight(), frame.screenBottom(), mouseX, mouseY, sending, micMode());
        } else {
            input.draw(ctx, textRenderer, frame.screenLeft(), frame.screenRight(), frame.screenBottom(), MessagesScreen.ACCENT,
                    mouseX, mouseY, sending);
        }
        if (!sending && recorder == null && input.attach != null) {
            hit(input.attach.x(), input.attach.y(), input.attach.width(), input.attach.height(),
                    () -> client.setScreen(new AttachmentScreen(this)));
        }
        if (recorder != null) {
            drawRecording(ctx);
        } else if (micMode()) {
            // With nothing typed, the send button is the mic: hold it to record.
            if (!frame.modern()) {
                input.send.draw(ctx, textRenderer, Text.empty(), MessagesScreen.ACCENT, mouseX, mouseY);
                drawMic(ctx, input.send.x() + input.send.width() / 2, input.send.y() + 2, TEXT);
            }
        } else if (!sending) {
            hit(input.send.x(), input.send.y(), input.send.width(), input.send.height(), this::send);
        }
    }

    /** A little microphone, centred on {@code cx}, 8 pixels tall from {@code top}. */
    public static void drawMic(DrawContext ctx, int cx, int top, int color) {
        if (PhoneAppearance.modern()) {
            SocialIcons.microphone(ctx, cx, top, color, false);
            return;
        }
        ctx.fill(cx - 1, top, cx + 1, top + 5, color);
        ctx.fill(cx - 2, top + 1, cx + 2, top + 4, color);
        ctx.fill(cx - 3, top + 3, cx - 2, top + 5, color);
        ctx.fill(cx + 2, top + 3, cx + 3, top + 5, color);
        ctx.fill(cx - 2, top + 5, cx + 2, top + 6, color);
        ctx.fill(cx, top + 6, cx + 1, top + 7, color);
        ctx.fill(cx - 2, top + 7, cx + 3, top + 8, color);
    }

    /** Over the input bar while recording: time, level, and how to cancel. */
    private void drawRecording(DrawContext ctx) {
        int left = frame.screenLeft();
        int right = frame.screenRight();
        int bottom = frame.screenBottom();
        boolean modern = PhoneAppearance.modern();
        ctx.fill(left, bottom - input.height() + 1, right, bottom, modern ? ModernUi.colors().card() : 0xFF101018);
        int top = bottom - (input.height() + InputBar.HEIGHT) / 2;
        boolean blink = Util.getMeasuringTimeMs() / 400 % 2 == 0;
        ctx.fill(left + 5, top + 7, left + 9, top + 11, cancelling ? 0xFF606070 : blink ? 0xFFE03030 : 0xFF902020);
        String time = VoiceText.time(recorder.millis());
        ctx.drawText(textRenderer, time, left + 12, top + 5, ink(), false);
        int x = left + 14 + textRenderer.getWidth(time);
        if (cancelling) {
            // The time is not needed any more: the warning gets the whole strip.
            ctx.fill(left + 11, top + 2, x, top + 16, modern ? ModernUi.colors().card() : 0xFF101018);
            String warn = textRenderer.trimToWidth(Text.translatable("messages.blocksocial.voice.release_cancel").getString(), input.send.x() - 3 - (left + 12));
            ctx.drawText(textRenderer, warn, left + 12, top + 5, modern ? SocialStyle.errorInk() : 0xFFE05050, false);
        } else {
            // A live level meter, then the hint.
            int level = Math.round(recorder.level() * 6);
            for (int i = 0; i < 6; i++) {
                int h = 1 + i;
                ctx.fill(x + i * 3, top + 13 - h, x + i * 3 + 2, top + 13, i < level ? 0xFF50D070 : modern && ModernUi.dark() ? ModernUi.colors().line() : 0xFF33333F);
            }
            Text hint = Text.translatable("messages.blocksocial.voice.slide");
            int hx = x + 20;
            String shown = textRenderer.trimToWidth(hint.getString(), input.send.x() - 3 - hx);
            ctx.drawText(textRenderer, shown, hx, top + 5, mutedInk(), false);
        }
        // The held mic, red.
        int sx = input.send.x();
        int sy = input.send.y();
        if (modern) {
            ModernUi.round(ctx, sx, sy, 16, 16, 8, cancelling ? ModernUi.colors().muted() : SocialStyle.RED);
        } else {
            ctx.fill(sx - 1, sy - 1, sx + input.send.width() + 1, sy + input.send.height() + 1, cancelling ? 0xFF606070 : 0xFFD03030);
        }
        drawMic(ctx, sx + input.send.width() / 2, sy + (modern ? 4 : 2), modern && cancelling ? ModernUi.colors().card() : TEXT);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && recorder == null && SocialClient.available() && micMode() && input.send.contains(mouseX, mouseY)) {
            startRecording(mouseX);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (recorder != null) {
            cancelling = mouseX < recordStartX - 30;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (recorder != null && button == 0) {
            finishRecording(!cancelling && mouseX >= recordStartX - 30);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void startRecording(double mouseX) {
        VoicePlayer.stop();
        recorder = VoiceRecorder.start();
        if (recorder == null) {
            status = Text.translatable("messages.blocksocial.voice.no_mic");
            return;
        }
        PhoneSounds.click();
        status = null;
        recordStartX = mouseX;
        cancelling = false;
    }

    /** Ends the recording: sends it, or throws it away. */
    private void finishRecording(boolean send) {
        VoiceRecorder done = recorder;
        recorder = null;
        cancelling = false;
        if (done == null) {
            return;
        }
        if (!send) {
            done.cancel();
            return;
        }
        short[] pcm = done.stop();
        if (VoiceFormat.millis(pcm.length) < VoiceFormat.MIN_MS) {
            status = Text.translatable("messages.blocksocial.voice.hold");
            return;
        }
        PhoneSounds.click();
        sending = true;
        status = Text.translatable("messages.blocksocial.voice.sending");
        CompletableFuture.supplyAsync(() -> new Encoded(VoiceFormat.encode(pcm, pcm.length), VoiceFormat.wave(pcm, pcm.length)),
                Util.getMainWorkerExecutor()).thenComposeAsync(encoded -> {
            JsonObject args = new JsonObject();
            args.addProperty("to", peer);
            args.addProperty("upload", SocialClient.upload(encoded.file()));
            args.addProperty("wave", encoded.wave());
            return SocialClient.request("send_voice", args);
        }, client).whenCompleteAsync((json, error) -> {
            finishSend(json, error, null);
            if (error == null && json.getAsJsonObject("message").has("voice")) {
                VoiceClips.remember(json.getAsJsonObject("message").get("voice").getAsString(), pcm);
            }
        }, client);
    }

    private record Encoded(byte[] file, String wave) {
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (recorder != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            finishRecording(false);
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && input.field.isFocused()) {
            send();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void send() {
        String submitted = draft;
        String text = submitted.trim();
        sendText(text, submitted);
    }

    void shareLocation(SharedLocation location) {
        if (displayedOnPhone() && SocialClient.available()) {
            sendText(location.message(), null);
        }
    }

    private void sendText(String text, @Nullable String submitted) {
        if (sending || recorder != null || text.isEmpty()) {
            return;
        }
        sending = true;
        status = null;
        JsonObject args = new JsonObject();
        args.addProperty("to", peer);
        args.addProperty("text", text);
        SocialClient.request("send", args).whenComplete((json, error) -> finishSend(json, error, submitted));
    }

    private void finishSend(JsonObject json, Throwable error, @Nullable String submitted) {
        sending = false;
        if (error != null) {
            status = SocialException.describe(error);
            if (atBottom()) {
                scrollToBottom();
            }
            return;
        }
        insertMessage(json.getAsJsonObject("message"));
        status = null;
        // A newer draft belongs to the next message, including while a voice clip uploads.
        if (draft.equals(submitted)) {
            input.field.setText("");
        }
        showLatest();
    }
}
