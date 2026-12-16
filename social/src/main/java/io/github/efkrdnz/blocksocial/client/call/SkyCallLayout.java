package io.github.efkrdnz.blocksocial.client.call;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneFrame;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons.CallControl;
import io.github.efkrdnz.blocksocial.client.voice.CallAudio;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

/** The full-size and mirrored Sky calls share the same laid-out controls. */
final class SkyCallLayout {
    private static final int WHITE = 0xFFFFFFFF, SOFT = 0xFFDDDDE4, RED = 0xFFEF4939, GREEN = 0xFF29C967;
    private static final int SURFACE = 0xFF222226, BUTTON = 0xFF3C3C41, ALERT = 0xFFFFD589;
    private static final int W = 144, H = 256;
    private static Identifier backdrop;
    private final List<Target> targets = new ArrayList<>();
    private PhoneFrame frame;
    private TextRenderer font;
    private Calls.State state;
    private String peer;
    private boolean request;
    private int mouseX, mouseY;
    private int left, top, w, h, cx, bottom;
    private long lastSecond = -1;
    private Text time = Text.empty();

    private record Target(int cx, int cy, int rx, int ry, boolean round, Runnable action) {
        boolean contains(double x, double y) {
            double dx = x - cx, dy = y - cy;
            return round ? dx * dx + dy * dy <= rx * rx : Math.abs(dx) <= rx && Math.abs(dy) <= ry;
        }
    }

    /** Soft pools of light made once, with no per-frame blur and no access to the caller's photos. */
    private static Identifier backdrop() {
        if (backdrop != null) return backdrop;
        NativeImage image = new NativeImage(W, H, false);
        double[][] lights = {
                {0.14, 0.08, 0.26, 0.11, 37, 42, 60}, {0.43, 0.28, 0.25, 0.14, 84, 51, 6},
                {0.05, 0.45, 0.21, 0.19, 56, 10, 8}, {0.89, 0.40, 0.19, 0.25, 20, 33, 72},
                {0.40, 0.70, 0.28, 0.15, 57, 39, 11}, {0.22, 1.0, 0.34, 0.22, 28, 11, 28},
                {0.90, 0.96, 0.16, 0.30, 30, 24, 44}
        };
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                double red = 18, green = 18, blue = 23;
                for (double[] light : lights) {
                    double dx = ((double) x / W - light[0]) / light[2];
                    double dy = ((double) y / H - light[1]) / light[3];
                    double alpha = Math.exp(-0.74 * (dx * dx + dy * dy));
                    red += light[4] * alpha;
                    green += light[5] * alpha;
                    blue += light[6] * alpha;
                }
                image.setColor(x, y, 0xFF000000 | (int) blue << 16 | (int) green << 8 | (int) red);
            }
        }
        NativeImageBackedTexture texture = new NativeImageBackedTexture(image);
        backdrop = MinecraftClient.getInstance().getTextureManager().registerDynamicTexture("blocksocial_call", texture);
        texture.setFilter(true, false);
        return backdrop;
    }

    static void background(DrawContext ctx, PhoneFrame frame) {
        int x = frame.screenLeft(), y = frame.screenTop();
        if (Calls.state() == Calls.State.ACTIVE) {
            ctx.fill(x, y, frame.screenRight(), frame.screenBottom(), SURFACE);
        } else {
            ModernUi.finishLayer(ctx);
            ctx.drawTexture(backdrop(), x, y, frame.screenWidth(), frame.screenBottom() - y, 0, 0, W, H, W, H);
        }
    }

    void render(CallScreen screen, DrawContext ctx, TextRenderer text, int mx, int my, boolean typed) {
        frame = screen.frame();
        font = text;
        left = frame.screenLeft();
        top = frame.contentTop();
        bottom = frame.screenBottom();
        w = frame.screenWidth();
        h = bottom - top;
        cx = left + w / 2;
        mouseX = mx;
        mouseY = my;
        targets.clear();
        peer = Calls.peer();
        state = Calls.state();
        request = state == Calls.State.ACTIVE && Speakerphone.requested();
        boolean video = VideoCall.isVideoCall() || VideoCall.showsVideo();
        if (state != Calls.State.ACTIVE) {
            ringing(ctx, video);
        } else if (video) {
            video(screen, ctx, typed);
        } else {
            voice(screen, ctx, typed);
        }
    }

    private void ringing(DrawContext ctx, boolean video) {
        boolean incoming = state == Calls.State.INCOMING;
        if (video && state != Calls.State.ENDED && VideoCall.drawSelf(ctx, left, frame.screenTop(), w, bottom - frame.screenTop())) {
            ctx.fill(left, frame.screenTop(), left + w, bottom, 0x740C0D17);
        }
        Text info = switch (state) {
            case INCOMING -> label(video ? "incoming_video" : "incoming");
            case CALLING -> label(video ? "calling_video" : "calling");
            case RINGING -> label("ringing");
            default -> Calls.endedReason();
        };
        int y = top + Math.max(4, h / 10);
        name(ctx, cx, y, video ? w - 44 : w - 12);
        text(ctx, info, cx, y + (h < 168 ? 14 : 20), w - 12, 1, SOFT);
        if (state == Calls.State.ENDED) return;
        int r = Math.clamp(Math.min(w / 8, h / 12), 10, 18);
        int cy = bottom - Math.max(r + 15, h / 5);
        if (incoming) {
            int dx = w * 27 / 100;
            int alpha = 18 + (int) (12 * Math.sin(Util.getMeasuringTimeMs() * 0.005));
            ModernUi.round(ctx, cx + dx - r - 3, cy - r - 3, 2 * r + 6, 2 * r + 6, r + 3, alpha << 24 | 0x39EF86);
            button(ctx, cx - dx, cy, r, CallControl.END, RED, WHITE, false, "decline", Calls::hangUp);
            button(ctx, cx + dx, cy, r, CallControl.ANSWER, GREEN, WHITE, false, "answer", Calls::answer);
        } else {
            button(ctx, cx, cy, r, CallControl.END, RED, WHITE, false, "cancel", Calls::hangUp);
        }
        if (video) minimize(ctx, left + 12, top + 11, 8, null);
    }

    private void voice(CallScreen screen, DrawContext ctx, boolean typed) {
        boolean compact = h < 168;
        int title = top + (compact ? 2 : h / 25);
        boolean tiny = h < 116;
        int timeY = title + (tiny ? 0 : compact ? 14 : 20);
        name(ctx, tiny ? cx - 19 : cx, title, w - (tiny ? 50 : 12));
        text(ctx, timer(), tiny ? left + w - 21 : cx, timeY, tiny ? 33 : w - 12, 1.08F, SOFT);
        // Keep the speaking indicator tied to actual audio activity.
        int level = Math.clamp(Math.round(Calls.peerLevel() * 4), 0, 4);
        if (!tiny && level > 0) {
            int x = cx + Math.round(font.getWidth(time) * 0.54F) + 4;
            ModernUi.round(ctx, x, timeY + 4 - level / 2, 2, 2 + level, 1, GREEN);
            ModernUi.round(ctx, x + 3, timeY + 4 - level, 2, 2 + 2 * level, 1, GREEN);
            ModernUi.round(ctx, x + 6, timeY + 4 - level / 2, 2, 2 + level, 1, GREEN);
        }
        int endR = Math.clamp(Math.min(h / 13, w / 8), tiny ? 8 : 9, 17);
        int endY = bottom - Math.max(endR + (tiny ? 3 : 5), h * 13 / 100);
        int lower = endY - endR - 4;
        int headerEnd = title + (tiny ? 14 : compact ? 25 : 35);
        if (request) {
            permission(ctx, headerEnd, lower);
        } else {
            int upper = status(ctx, headerEnd);
            boolean mic = Calls.canMute();
            boolean speaker = Speakerphone.available();
            int count = 2 + (mic ? 1 : 0) + (speaker ? 1 : 0);
            if (typed) {
                screen.placeInput(lower - 13);
                lower -= 17;
                int lines = Math.clamp((lower - upper - 43) / 10, 1, 3);
                screen.drawSubtitles(ctx, lower - 1, lines);
                lower -= 10 * lines + 5;
            }
            int room = lower - upper;
            boolean oneRow = room < 68 || count == 2;
            boolean captions = room >= 31 && (!oneRow || count < 4);
            int r = Math.clamp(Math.min(w / (oneRow ? count * 2 + 2 : 9), (room / (oneRow ? 1 : 2) - (captions ? 16 : 3)) / 2), 6, 16);
            int stride = r * 2 + 16;
            int center = (upper + lower) / 2 - (captions ? 5 : 0);
            int col = Math.min(w / 5, r + 11);
            int i = 0;
            for (CallControl action : VOICE) {
                if (action == CallControl.MIC && !mic || action == CallControl.SPEAKER && !speaker) continue;
                int x = oneRow ? left + (2 * i + 1) * w / (2 * count) : count == 3 && i == 2 ? cx : cx + (i % 2 == 0 ? -col : col);
                int y = oneRow ? center : center + (i < 2 ? -stride / 2 : stride / 2);
                control(ctx, action, x, y, r, captions);
                i++;
            }
        }
        button(ctx, cx, endY, endR, CallControl.END, RED, WHITE, false, null, Calls::hangUp);
    }

    private static final CallControl[] VOICE = {
            CallControl.MIC, CallControl.SPEAKER, CallControl.CAMERA, CallControl.MINIMIZE
    };

    private void video(CallScreen screen, DrawContext ctx, boolean typed) {
        int y = frame.screenTop();
        boolean remote = VideoCall.drawRemote(ctx, left, y, w, bottom - y);
        if (remote) {
            ctx.fillGradient(left, y, left + w, top + 57, 0xDB080914, 0x00080914);
            ctx.fillGradient(left, bottom - 55, left + w, bottom, 0x00080914, 0xD4080914);
        }
        int thumbW = VideoCall.cameraOn() ? Math.min(w / 4, h / 5) : 0;
        if (thumbW > 0) {
            int thumbH = thumbW * 16 / 9;
            int tx = left + w - thumbW - 4;
            if (VideoCall.drawSelf(ctx, tx, top + 2, thumbW, thumbH)) {
                ModernUi.corners(ctx, tx, top + 2, thumbW, thumbH, 6, SURFACE);
                ModernUi.stroke(ctx, tx, top + 2, thumbW, thumbH, 6, 0x85FFFFFF);
            }
        }
        minimize(ctx, left + 12, top + 11, 9, null);
        int tw = w - 32 - thumbW, tx = left + 24 + tw / 2;
        boolean inline = typed && h < 116;
        text(ctx, Text.literal(Calls.name()), inline ? tx - 17 : tx, top + 1, inline ? tw - 34 : tw, 1.15F, WHITE);
        text(ctx, timer(), inline ? tx + tw / 2 - 15 : tx, top + (inline ? 1 : 14), inline ? 30 : tw, 0.98F, WHITE);
        int bar = bottom - Math.min(19, w / 8);
        if (request) {
            permission(ctx, top + 27, bar - 13);
            button(ctx, cx, bar, 11, CallControl.END, RED, WHITE, false, null, Calls::hangUp);
            return;
        }
        int upper = status(ctx, top + (inline ? 16 : 28));
        int lower = bar - 18;
        if (typed) {
            screen.placeInput(lower - 12);
            int lines = Math.clamp((lower - upper - 20) / 10, 1, 3);
            screen.drawSubtitles(ctx, lower - 17, lines);
            lower -= 20 + lines * 10;
        }
        if (!remote && lower > upper + 15) {
            int middle = (upper + lower) / 2;
            int face = Math.min(34, Math.max(0, lower - upper - 15));
            if (face >= 14) {
                int fx = cx - face / 2, fy = middle - face / 2 - 5;
                Calls.drawFace(ctx, fx, fy, face);
                ModernUi.corners(ctx, fx, fy, face, face, face / 2, SURFACE);
            }
            var callee = Calls.callee();
            Text reason = callee == null ? null : callee.noVideo(Calls.peer());
            text(ctx, reason == null ? label("video_off") : reason, cx, middle + face / 2, w - 10, 0.9F, SOFT);
        }
        int count = 2 + (Calls.canMute() ? 1 : 0) + (Speakerphone.available() ? 1 : 0) + (VideoCall.cameraOn() ? 1 : 0);
        int r = Math.min(12, (w - 6) / (2 * count) - 1);
        int i = 0;
        if (Calls.canMute()) control(ctx, CallControl.MIC, left + (++i * 2 - 1) * w / (2 * count), bar, r, false);
        if (Speakerphone.available()) control(ctx, CallControl.SPEAKER, left + (++i * 2 - 1) * w / (2 * count), bar, r, false);
        control(ctx, CallControl.CAMERA, left + (++i * 2 - 1) * w / (2 * count), bar, r, false);
        if (VideoCall.cameraOn()) control(ctx, CallControl.FLIP, left + (++i * 2 - 1) * w / (2 * count), bar, r, false);
        button(ctx, left + w - w / (2 * count), bar, r, CallControl.END, RED, WHITE, false, null, Calls::hangUp);
    }

    private int status(DrawContext ctx, int y) {
        CallAudio audio = Calls.audio();
        String note = Speakerphone.pending() ? "pending" : Speakerphone.enabled() ? "speaker_on"
                : audio != null && audio.noSpeaker() ? "no_output"
                : audio != null && audio.noMicrophone() ? "no_mic" : Calls.muted() ? "muted" : null;
        if (note != null && (h >= 116 || Speakerphone.pending() || Speakerphone.enabled())) {
            ModernUi.round(ctx, left + 5, y - 1, w - 10, 12, 6, 0xDA322D26);
            text(ctx, label(note), cx, y + 1, w - 16, 0.9F, ALERT);
            y += 14;
        }
        if (Speakerphone.sharing()) {
            if (h < 116) {
                pill(ctx, cx, y + 6, w - 12, "revoke", 0xFF9F3543, () -> Speakerphone.answer(false));
                return y + 14;
            }
            ModernUi.round(ctx, left + 4, y, w - 8, 25, 7, 0xFA472D33);
            text(ctx, label("sharing"), cx, y + 2, w - 14, 0.85F, WHITE);
            pill(ctx, cx, y + 18, w - 12, "revoke", 0xFF9F3543, () -> Speakerphone.answer(false));
            y += 28;
        }
        return y;
    }

    private void permission(DrawContext ctx, int start, int end) {
        int height = Math.min(78, end - start);
        int y = (start + end - height) / 2;
        ModernUi.round(ctx, left + 4, y, w - 8, height, 9, 0xFF34343D);
        Text prompt = label("request");
        var lines = font.wrapLines(prompt, w - 20);
        boolean compact = lines.size() * 10 + 26 > height;
        if (compact) {
            text(ctx, prompt, cx, y + 3, w - 15, 0.9F, WHITE);
        } else {
            int ly = y + (height - 19 - lines.size() * 10) / 2;
            for (var line : lines) {
                ctx.drawText(font, line, cx - font.getWidth(line) / 2, ly, WHITE, false);
                ly += 10;
            }
        }
        int dx = (w - 12) / 4;
        pill(ctx, cx - dx, y + height - 11, dx * 2 - 4, "decline", 0xFF555561, () -> Speakerphone.answer(false));
        pill(ctx, cx + dx, y + height - 11, dx * 2 - 4, "allow", 0xFF177552, () -> Speakerphone.answer(true));
    }

    private void pill(DrawContext ctx, int x, int y, int width, String caption, int background, Runnable action) {
        Target target = new Target(x, y, width / 2, 6, false, action);
        targets.add(target);
        ModernUi.round(ctx, x - width / 2, y - 6, width, 12, 6, target.contains(mouseX, mouseY) ? brighter(background) : background);
        text(ctx, label(caption), x, y - 4, width - 6, 0.87F, WHITE);
    }

    private void control(DrawContext ctx, CallControl action, int x, int y, int r, boolean captions) {
        switch (action) {
            case MIC -> {
                boolean muted = Calls.muted();
                button(ctx, x, y, r, action, muted ? WHITE : BUTTON, muted ? SURFACE : WHITE, muted,
                        captions ? muted ? "unmute" : "mute" : null, Calls::toggleMute);
            }
            case SPEAKER -> {
                boolean on = Speakerphone.enabled();
                boolean waiting = Speakerphone.pending();
                button(ctx, x, y, r, action, on ? WHITE : waiting ? ALERT : BUTTON, on || waiting ? SURFACE : WHITE,
                        false, captions ? on ? "stop_speaker" : waiting ? "await" : "speaker" : null, Speakerphone::toggle);
            }
            case CAMERA -> {
                boolean disabled = (VideoCall.isVideoCall() || VideoCall.showsVideo()) && !VideoCall.cameraOn();
                button(ctx, x, y, r, action, disabled ? WHITE : BUTTON, disabled ? SURFACE : WHITE, disabled,
                        captions ? "video" : null, VideoCall::toggleCamera);
            }
            case FLIP -> button(ctx, x, y, r, action, BUTTON, VideoCall.selfie() ? WHITE : ALERT, false, null, VideoCall::flip);
            case MINIMIZE -> minimize(ctx, x, y, r, captions ? "minimize" : null);
            default -> throw new IllegalArgumentException("Unsupported call control");
        }
    }

    private void minimize(DrawContext ctx, int x, int y, int r, String caption) {
        button(ctx, x, y, r, CallControl.MINIMIZE, BUTTON, WHITE, false, caption, () -> MinecraftClient.getInstance().setScreen(null));
    }

    private void button(DrawContext ctx, int x, int y, int r, CallControl glyph, int bg, int ink,
                        boolean crossed, String caption, Runnable action) {
        Target target = new Target(x, y, r, r, true, action);
        targets.add(target);
        boolean hover = target.contains(mouseX, mouseY);
        ModernUi.round(ctx, x - r, y - r, 2 * r, 2 * r, r, hover ? brighter(bg) : bg);
        if (hover) ModernUi.stroke(ctx, x - r, y - r, 2 * r, 2 * r, r, 0x90FFFFFF);
        glyph.draw(ctx, x, y, Math.max(6, r / 2 * 2 + 2), ink, crossed);
        if (caption != null) text(ctx, label(caption), x, y + r + 3, Math.min(w / 3, r * 2 + 15), 0.88F, SOFT);
    }

    private static int brighter(int argb) {
        return 0xFF000000 | Math.min(255, (argb >> 16 & 255) + 27) << 16
                | Math.min(255, (argb >> 8 & 255) + 27) << 8 | Math.min(255, (argb & 255) + 27);
    }

    private void name(DrawContext ctx, int x, int y, int max) {
        text(ctx, Text.literal(Calls.name()), x, y, max, h < 168 ? 1.2F : 1.7F, WHITE);
    }

    private void text(DrawContext ctx, Text s, int x, int y, int max, float scale, int color) {
        int width = font.getWidth(s);
        if (width == 0 || max <= 0) return;
        scale = Math.min(scale, (float) max / width);
        var matrix = ctx.getMatrices();
        matrix.push();
        matrix.translate(x - width * scale / 2, y, 0);
        matrix.scale(scale, scale, 1);
        ctx.drawText(font, s, 0, 0, color, false);
        matrix.pop();
    }

    private static Text label(String key) {
        return Text.translatable("call.blocksocial.sky." + key);
    }

    private Text timer() {
        long seconds = Math.max(0, Calls.duration() / 1000);
        if (lastSecond != seconds) {
            time = Text.literal(String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60));
            lastSecond = seconds;
        }
        return time;
    }

    boolean click(double x, double y) {
        // Never apply a click to a stale button after the call or its consent prompt changed.
        if (state != Calls.state() || !Calls.peer().equals(peer) || request != Speakerphone.requested()) return false;
        for (Target button : targets) {
            if (button.contains(x, y)) {
                PhoneSounds.click();
                button.action().run();
                return true;
            }
        }
        return false;
    }
}
