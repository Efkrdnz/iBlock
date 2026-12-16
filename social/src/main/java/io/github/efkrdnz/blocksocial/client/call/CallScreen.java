package io.github.efkrdnz.blocksocial.client.call;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blocksocial.client.messages.ChatScreen;
import io.github.efkrdnz.blocksocial.client.api.PhoneCalls;
import net.minecraft.client.gui.widget.TextFieldWidget;
import io.github.efkrdnz.blocksocial.client.voice.CallAudio;
import io.github.efkrdnz.blocksocial.client.voice.VoiceText;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/**
 * The call on the phone: who, how long, and round buttons to answer, decline, mute and hang
 * up. Leaving it (Esc or the home button) keeps the call going.
 */
public class CallScreen extends PhoneScreen {
    private static final int GREEN = 0xFF2FA35A;
    private static final int RED = 0xFFD03A3A;
    private static final int GREY = 0xFF4A4A58;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int MUTED = 0xFFB0B0C0;
    private static final int RADIUS = 11;

    private record Button(int cx, int cy, Runnable action) {
    }

    private final java.util.List<Button> buttons = new java.util.ArrayList<>();
    private final SkyCallLayout sky = new SkyCallLayout();
    /** The shrink button of a video call (left, top, right, bottom); null when not shown. */
    private int[] shrink;
    /** Calls with contacts that can't hear you: the line you type in. Null for players. */
    @org.jetbrains.annotations.Nullable
    private TextFieldWidget input;
    /** The home button was pressed: leave for the home screen rather than put the phone down. */
    private boolean goingHome;

    public CallScreen(Screen parent) {
        super(Text.translatable("call.blocksocial.title"), parent);
    }

    @Override
    protected void init() {
        super.init();
        PhoneCalls.Callee callee = Calls.callee();
        if (callee != null && callee.typing(Calls.peer())) {
            String draft = input == null ? "" : input.getText();
            input = SocialStyle.field(textRenderer, frame.screenLeft() + 3, frame.screenBottom() - 45,
                    frame.screenWidth() - 6, 12, Text.translatable("call.blocksocial.say"));
            input.setMaxLength(500);
            input.setPlaceholder(Text.translatable("call.blocksocial.say"));
            input.setText(draft);
            input.visible = false;
            addDrawableChild(input);
        } else {
            input = null;
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (input != null) {
            input.visible = Calls.state() == Calls.State.ACTIVE;
        }
        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    protected void onHomeButton() {
        goingHome = true;
        try {
            super.onHomeButton();
        } finally {
            goingHome = false;
        }
    }

    /**
     * Escape puts the phone down with the call still on it, as on a real phone, rather than
     * going back to the chat it was made from. Without a phone in hand, back to that chat.
     */
    @Override
    public void close() {
        if (!goingHome && client != null && Calls.state() != Calls.State.IDLE
                && io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.isHolding(client.player)) {
            client.setScreen(null);
            return;
        }
        super.close();
    }

    /** The subtitle on screen, and since when, to page through a long one. */
    private static String subtitleShown = "";
    private static long subtitleSince;
    private static final long PAGE_MS = 2600;

    /**
     * What they last said, over the typing line, at most {@code maxLines} lines at a time (a
     * longer one shows a page at a time, as subtitles do); and dots while they think.
     */
    void drawSubtitles(DrawContext ctx, int bottom, int maxLines) {
        PhoneCalls.Callee callee = Calls.callee();
        if (callee == null || Calls.state() != Calls.State.ACTIVE) {
            return;
        }
        int left = frame.screenLeft();
        int right = frame.screenRight();
        int cx = left + frame.screenWidth() / 2;
        if (callee.thinking(Calls.peer())) {
            int y = bottom - 7;
            if (PhoneAppearance.modern()) {
                ModernUi.round(ctx, cx - 13, y - 6, 26, 12, 6, ModernUi.ACTION);
            } else {
                ctx.fill(cx - 13, y - 6, cx + 13, y + 6, 0xA0000000);
            }
            long t = Util.getMeasuringTimeMs() / 160;
            for (int i = 0; i < 3; i++) {
                int lift = t % 6 == i * 2 || t % 6 == i * 2 + 1 ? 1 : 0;
                ctx.fill(cx - 8 + i * 6, y - 1 - lift, cx - 5 + i * 6, y + 2 - lift, 0xFFE0E0E8);
            }
            return;
        }
        String said = callee.subtitle(Calls.peer());
        if (said == null || said.isBlank()) {
            return;
        }
        java.util.List<OrderedText> lines = textRenderer.wrapLines(Text.literal(said), frame.screenWidth() - 10);
        long now = Util.getMeasuringTimeMs();
        if (!said.equals(subtitleShown)) {
            subtitleShown = said;
            subtitleSince = now;
        }
        int per = Math.max(1, maxLines);
        if (lines.size() > per) {
            int pages = (lines.size() + per - 1) / per;
            int page = (int) Math.min(pages - 1, (now - subtitleSince) / PAGE_MS);
            lines = lines.subList(page * per, Math.min(lines.size(), page * per + per));
        }
        int y = bottom - lines.size() * 10;
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, left + 2, y - 2, right - left - 4, bottom - y + 2, 5, 0xDD13213A);
        } else {
            ctx.fill(left + 2, y - 2, right - 2, bottom, 0xA0000000);
        }
        for (OrderedText line : lines) {
            ctx.drawText(textRenderer, line, cx - textRenderer.getWidth(line) / 2, y, TEXT, false);
            y += 10;
        }
    }

    void placeInput(int y) {
        if (input != null) {
            input.setY(y + (PhoneAppearance.modern() ? 2 : 0));
        }
    }

    @Override
    protected boolean darkStatusBar() {
        return frame.modern();
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        if (frame.modern()) {
            SkyCallLayout.background(ctx, frame);
            return;
        }
        ctx.fillGradient(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(),
                0xFF1A2A24, 0xFF0E0E14);
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        buttons.clear();
        shrink = null;
        Calls.State state = Calls.state();
        if (state == Calls.State.IDLE) {
            if (client != null && client.currentScreen == this) {
                close(); // The call is over.
            }
            return;
        }
        if (frame.modern()) {
            sky.render(this, ctx, textRenderer, mouseX, mouseY, input != null);
            return;
        }
        if (VideoCall.isVideoCall() || VideoCall.showsVideo()) {
            renderVideo(ctx, state, mouseX, mouseY);
            return;
        }
        int left = frame.screenLeft();
        int width = frame.screenWidth();
        int cx = left + width / 2;
        int top = frame.contentTop();
        CallAudio audio = Calls.audio();

        // The face, with rings that pulse while they talk.
        int face = 32;
        int fy = top + (input != null ? 12 : 26); // Typed calls need room for subtitles.
        float talking = Calls.peerLevel();
        if (state == Calls.State.INCOMING || state == Calls.State.RINGING) {
            talking = (float) (0.5 + 0.5 * Math.sin(Util.getMeasuringTimeMs() / 180.0));
        }
        int ring = Math.round(talking * 6);
        if (ring > 0) {
            ctx.fill(cx - face / 2 - ring - 1, fy - ring - 1, cx + face / 2 + ring + 1, fy + face + ring + 1, 0x302FA35A);
            ctx.fill(cx - face / 2 - 2, fy - 2, cx + face / 2 + 2, fy + face + 2, 0x802FA35A);
        }
        Calls.drawFace(ctx, cx - face / 2, fy, face);

        int y = fy + face + 8;
        centered(ctx, Text.literal(Calls.name()), y, TEXT);
        y += 12;
        Text status = switch (state) {
            case CALLING -> Text.translatable("call.blocksocial.calling");
            case RINGING -> Text.translatable("call.blocksocial.ringing");
            case INCOMING -> Text.translatable("call.blocksocial.incoming");
            case ACTIVE -> Text.literal(VoiceText.time((int) Calls.duration()));
            case ENDED, IDLE -> Calls.endedReason();
        };
        y += centered(ctx, status, y, state == Calls.State.ENDED ? 0xFFE08080 : MUTED);
        if (audio != null) {
            y += 6;
            if (audio.noMicrophone()) {
                y += centered(ctx, Text.translatable("call.blocksocial.no_mic"), y, 0xFFE0B050);
            } else if (audio.muted()) {
                y += centered(ctx, Text.translatable("call.blocksocial.muted"), y, 0xFFE0B050);
            }
            if (audio.noSpeaker()) {
                centered(ctx, Text.translatable("call.blocksocial.no_speaker"), y, 0xFFE0B050);
            }
        } else if (Calls.virtualMuted() && state == Calls.State.ACTIVE) {
            y += 4;
            y += centered(ctx, Text.translatable("call.blocksocial.muted_short"), y, 0xFFE0B050);
        }

        // The buttons.
        int by = frame.screenBottom() - 34;
        int third = width / 4;
        if (input != null) {
            placeInput(by - RADIUS - 17);
            int subtitleBottom = by - RADIUS - 20;
            drawSubtitles(ctx, subtitleBottom, Math.min(3, (subtitleBottom - y - 4) / 10));
        }
        switch (state) {
            case INCOMING -> {
                button(ctx, cx - third, by, RED, true, Text.translatable("call.blocksocial.decline"), Calls::hangUp, mouseX, mouseY);
                button(ctx, cx + third, by, GREEN, false, Text.translatable("call.blocksocial.answer"), Calls::answer, mouseX, mouseY);
            }
            case CALLING, RINGING, ACTIVE -> {
                boolean muted = Calls.muted();
                if (state == Calls.State.ACTIVE && input != null && !Calls.canMute()) {
                    // They can't hear you anyway: no mute.
                    button(ctx, cx - third, by, GREY, false, Text.translatable("call.blocksocial.camera"), VideoCall::toggleCamera, mouseX, mouseY);
                    drawCamera(ctx, cx - third, by, TEXT, false);
                    button(ctx, cx + third, by, RED, true, Text.translatable("call.blocksocial.end"), Calls::hangUp, mouseX, mouseY);
                } else if (state == Calls.State.ACTIVE) {
                    // "Mute" either way: lit up while on, as on a real phone ("Unmute" crowds "Video").
                    button(ctx, cx - third, by, muted ? 0xFFE8E8F0 : GREY, false,
                            Text.translatable("call.blocksocial.mute"), Calls::toggleMute, mouseX, mouseY);
                    drawMic(ctx, cx - third, by - 4, muted ? 0xFF202028 : TEXT, muted);
                    button(ctx, cx, by, GREY, false, Text.translatable("call.blocksocial.camera"), VideoCall::toggleCamera, mouseX, mouseY);
                    drawCamera(ctx, cx, by, TEXT, false);
                    button(ctx, cx + third, by, RED, true, Text.translatable("call.blocksocial.end"), Calls::hangUp, mouseX, mouseY);
                } else {
                    button(ctx, cx, by, RED, true, Text.translatable("call.blocksocial.end"), Calls::hangUp, mouseX, mouseY);
                }
            }
            default -> {
            }
        }
    }

    /**
     * A video call, FaceTime style: their video fills the screen and yours sits small in the
     * top corner (before they answer, yours fills it). The button at the top left shrinks the
     * call to a little window, and the call goes on.
     */
    private void renderVideo(DrawContext ctx, Calls.State state, int mouseX, int mouseY) {
        int left = frame.screenLeft();
        int right = frame.screenRight();
        int top = frame.screenTop();
        int bottom = frame.screenBottom();
        int width = frame.screenWidth();
        int cx = left + width / 2;
        CallAudio audio = Calls.audio();

        boolean theirs = state == Calls.State.ACTIVE && VideoCall.drawRemote(ctx, left, top, width, bottom - top);
        boolean yoursBig = false;
        if (!theirs) {
            if (state != Calls.State.ACTIVE && VideoCall.drawSelf(ctx, left, top, width, bottom - top)) {
                yoursBig = true; // Ringing: you see yourself, as on a real phone.
            } else {
                int face = 40;
                int faceX = cx - face / 2;
                int faceY = top + (bottom - top) / 2 - face;
                int textY = faceY + face + 6;
                if (input != null) {
                    // Typed calls keep the lower half for subtitles: the face goes up, beside your picture.
                    int sw = width / 3;
                    faceX = left + (width - sw - 4 - face) / 2;
                    faceY = frame.contentTop() + 30;
                    textY = Math.max(faceY + face, frame.contentTop() + 2 + sw * 16 / 9) + 6;
                }
                Calls.drawFace(ctx, faceX, faceY, face);
                if (state == Calls.State.ACTIVE) {
                    PhoneCalls.Callee callee = Calls.callee();
                    Text why = callee != null ? callee.noVideo(Calls.peer()) : null;
                    centered(ctx, why != null ? why : Text.translatable("call.blocksocial.their_camera_off"), textY, MUTED);
                }
            }
        }
        if (!yoursBig && VideoCall.cameraOn()) {
            int sw = width / 3;
            int sh = sw * 16 / 9;
            int sx = right - sw - 4;
            int sy = frame.contentTop() + 2;
            ctx.fill(sx - 1, sy - 1, sx + sw + 1, sy + sh + 1, 0xFFFFFFFF);
            if (!VideoCall.drawSelf(ctx, sx, sy, sw, sh)) {
                ctx.fill(sx, sy, sx + sw, sy + sh, 0xFF202028);
            }
        }

        // Who and how long, over the top.
        int y = frame.contentTop() + 3;
        ctx.fill(left, frame.contentTop(), right, frame.contentTop() + 24, 0x60000000);
        Text status = switch (state) {
            case CALLING -> Text.translatable("call.blocksocial.calling_video");
            case RINGING -> Text.translatable("call.blocksocial.ringing");
            case INCOMING -> Text.translatable("call.blocksocial.incoming_video");
            case ACTIVE -> Text.literal(VoiceText.time((int) Calls.duration()));
            case ENDED, IDLE -> Calls.endedReason();
        };
        int textLeft = left + 18;
        ctx.drawText(textRenderer, Calls.name(), textLeft, y, TEXT, true);
        ctx.drawText(textRenderer, status, textLeft, y + 10, state == Calls.State.ENDED ? 0xFFE08080 : 0xFFD0F0D8, true);
        if (Calls.muted() && Calls.canMute()) {
            ctx.drawText(textRenderer, Text.translatable("call.blocksocial.muted_short"), textLeft, y + 20, 0xFFE0B050, true);
        }

        // Shrink: the call goes on in a little window.
        int bx = left + 3;
        int byTop = frame.contentTop() + 4;
        boolean overShrink = mouseX >= bx && mouseX < bx + 12 && mouseY >= byTop && mouseY < byTop + 12;
        ctx.fill(bx, byTop, bx + 12, byTop + 12, overShrink ? 0xC0404050 : 0x90000000);
        ctx.fill(bx + 2, byTop + 2, bx + 10, byTop + 3, TEXT);
        ctx.fill(bx + 2, byTop + 2, bx + 3, byTop + 10, TEXT);
        ctx.fill(bx + 6, byTop + 6, bx + 10, byTop + 10, TEXT);
        shrink = new int[] {bx, byTop, bx + 12, byTop + 12};

        // The buttons, on a dark strip along the bottom.
        int by = bottom - 16;
        if (input != null && state == Calls.State.ACTIVE) {
            placeInput(by - 29);
            ctx.fill(left, by - 31, right, by - 15, 0x80000000);
            drawSubtitles(ctx, by - 33, 3);
        }
        ctx.fill(left, by - 15, right, bottom, 0x80000000);
        switch (state) {
            case INCOMING -> {
                button(ctx, cx - width / 4, by, RED, true, null, Calls::hangUp, mouseX, mouseY);
                button(ctx, cx + width / 4, by, GREEN, false, null, Calls::answer, mouseX, mouseY);
                drawCamera(ctx, cx + width / 4 + 9, by - 9, TEXT, false);
            }
            case ACTIVE -> {
                if (!Calls.canMute()) {
                    // They can't hear you: camera, flip and hang up.
                    int step = width / 3;
                    int x0 = cx - step;
                    boolean camera = VideoCall.cameraOn();
                    button(ctx, x0, by, camera ? GREY : 0xFFE8E8F0, false, null, VideoCall::toggleCamera, mouseX, mouseY);
                    drawCamera(ctx, x0, by, camera ? TEXT : 0xFF202028, !camera);
                    button(ctx, x0 + step, by, GREY, false, null, VideoCall::flip, mouseX, mouseY);
                    drawFlip(ctx, x0 + step, by, VideoCall.selfie() ? TEXT : 0xFFFFD84A);
                    button(ctx, x0 + step * 2, by, RED, true, null, Calls::hangUp, mouseX, mouseY);
                    return;
                }
                int step = width / 4;
                int x0 = cx - step * 3 / 2;
                boolean muted = Calls.muted();
                button(ctx, x0, by, muted ? 0xFFE8E8F0 : GREY, false, null, Calls::toggleMute, mouseX, mouseY);
                drawMic(ctx, x0, by - 4, muted ? 0xFF202028 : TEXT, muted);
                boolean camera = VideoCall.cameraOn();
                button(ctx, x0 + step, by, camera ? GREY : 0xFFE8E8F0, false, null, VideoCall::toggleCamera, mouseX, mouseY);
                drawCamera(ctx, x0 + step, by, camera ? TEXT : 0xFF202028, !camera);
                button(ctx, x0 + step * 2, by, GREY, false, null, VideoCall::flip, mouseX, mouseY);
                drawFlip(ctx, x0 + step * 2, by, VideoCall.selfie() ? TEXT : 0xFFFFD84A);
                button(ctx, x0 + step * 3, by, RED, true, null, Calls::hangUp, mouseX, mouseY);
            }
            case CALLING, RINGING -> button(ctx, cx, by, RED, true, null, Calls::hangUp, mouseX, mouseY);
            default -> {
            }
        }
    }

    /** A video camera, struck through when off. */
    private static void drawCamera(DrawContext ctx, int cx, int cy, int color, boolean off) {
        ctx.fill(cx - 5, cy - 3, cx + 1, cy + 3, color);
        ctx.fill(cx + 1, cy - 1, cx + 2, cy + 1, color);
        ctx.fill(cx + 2, cy - 2, cx + 3, cy + 2, color);
        ctx.fill(cx + 3, cy - 3, cx + 4, cy + 3, color);
        if (off) {
            for (int i = 0; i < 9; i++) {
                ctx.fill(cx - 5 + i, cy - 4 + i, cx - 4 + i, cy - 3 + i, RED);
            }
        }
    }

    /** Two curved arrows: the front or back camera. */
    private static void drawFlip(DrawContext ctx, int cx, int cy, int color) {
        ctx.fill(cx - 4, cy - 4, cx + 3, cy - 3, color);
        ctx.fill(cx - 5, cy - 3, cx - 4, cy + 1, color);
        ctx.fill(cx + 1, cy - 6, cx + 2, cy - 1, color);
        ctx.fill(cx + 2, cy - 5, cx + 3, cy - 2, color);
        ctx.fill(cx - 3, cy + 3, cx + 4, cy + 4, color);
        ctx.fill(cx + 4, cy - 1, cx + 5, cy + 3, color);
        ctx.fill(cx - 2, cy + 1, cx - 1, cy + 6, color);
        ctx.fill(cx - 3, cy + 2, cx - 2, cy + 5, color);
    }

    private int centered(DrawContext ctx, Text text, int y, int color) {
        int h = 0;
        for (OrderedText line : textRenderer.wrapLines(text, frame.screenWidth() - 12)) {
            ctx.drawText(textRenderer, line, frame.screenLeft() + (frame.screenWidth() - textRenderer.getWidth(line)) / 2, y + h, color, false);
            h += 10;
        }
        return h;
    }

    /** A round button; {@code handset} draws a phone on it (the mute button draws its own icon). */
    private void button(DrawContext ctx, int cx, int cy, int color, boolean hangUp, @org.jetbrains.annotations.Nullable Text label, Runnable action, int mouseX, int mouseY) {
        boolean hover = (mouseX - cx) * (mouseX - cx) + (mouseY - cy) * (mouseY - cy) <= RADIUS * RADIUS;
        circle(ctx, cx, cy, RADIUS, hover ? brighter(color) : color);
        if (color == GREEN || color == RED) {
            drawHandset(ctx, cx - 4, cy - 4, TEXT);
        }
        if (label != null) {
            int w = textRenderer.getWidth(label);
            ctx.drawText(textRenderer, label, cx - w / 2, cy + RADIUS + 3, MUTED, false);
        }
        buttons.add(new Button(cx, cy, action));
    }

    private static int brighter(int color) {
        int r = Math.min(255, ((color >> 16) & 0xFF) + 30);
        int g = Math.min(255, ((color >> 8) & 0xFF) + 30);
        int b = Math.min(255, (color & 0xFF) + 30);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static void circle(DrawContext ctx, int cx, int cy, int r, int color) {
        for (int dy = -r; dy < r; dy++) {
            double y = dy + 0.5;
            int half = (int) Math.round(Math.sqrt(r * r - y * y));
            ctx.fill(cx - half, cy + dy, cx + half, cy + dy + 1, color);
        }
    }

    private static final String[] HANDSET = {
            "oo.......",
            "ooo......",
            "ooo......",
            ".oo......",
            "..oo.....",
            "...oo.oo.",
            "....ooooo",
            ".....oooo",
            ".......o.",
    };

    /** A little telephone handset, 9 by 9. */
    public static void drawHandset(DrawContext ctx, int x, int y, int color) {
        if (PhoneAppearance.modern()) {
            SocialIcons.handset(ctx, x, y, color, false);
            return;
        }
        for (int row = 0; row < HANDSET.length; row++) {
            for (int col = 0; col < HANDSET[row].length(); col++) {
                if (HANDSET[row].charAt(col) == 'o') {
                    ctx.fill(x + col, y + row, x + col + 1, y + row + 1, color);
                }
            }
        }
    }

    /** A microphone, struck through when muted. */
    private static void drawMic(DrawContext ctx, int cx, int top, int color, boolean muted) {
        ChatScreen.drawMic(ctx, cx, top, color);
        if (muted) {
            for (int i = 0; i < 9; i++) {
                ctx.fill(cx - 4 + i, top - 1 + i, cx - 3 + i, top + i, RED);
            }
        }
    }

    /** Sends what was typed to the other end. */
    private void say() {
        PhoneCalls.Callee callee = Calls.callee();
        if (input == null || callee == null || Calls.state() != Calls.State.ACTIVE || callee.thinking(Calls.peer())) {
            return;
        }
        String text = input.getText().strip();
        if (!text.isEmpty()) {
            input.setText("");
            callee.say(Calls.peer(), text);
        }
    }

    /** For tests and the demo: types {@code text} and sends it. */
    public void typeAndSay(String text) {
        if (input != null) {
            input.setText(text);
            say();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && frame.modern() && sky.click(mouseX, mouseY)) return true;
        if (button == 0 && shrink != null && mouseX >= shrink[0] && mouseX < shrink[2] && mouseY >= shrink[1] && mouseY < shrink[3]) {
            PhoneSounds.click();
            client.setScreen(null); // The call goes on: on the phone in hand, or in a little window without it.
            return true;
        }
        if (button == 0) {
            for (Button b : buttons) {
                if ((mouseX - b.cx()) * (mouseX - b.cx()) + (mouseY - b.cy()) * (mouseY - b.cy()) <= RADIUS * RADIUS) {
                    PhoneSounds.click();
                    b.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (input != null && input.isFocused() && input.visible) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                say();
                return true;
            }
            if (keyCode != GLFW.GLFW_KEY_ESCAPE) {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        if (Calls.key().matchesKey(keyCode, scanCode)) {
            if (Calls.state() == Calls.State.INCOMING) {
                Calls.answer();
            } else {
                Calls.hangUp();
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_M && Calls.state() == Calls.State.ACTIVE) {
            Calls.toggleMute();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
