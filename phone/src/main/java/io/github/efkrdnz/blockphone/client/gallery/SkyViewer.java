package io.github.efkrdnz.blockphone.client.gallery;

import io.github.efkrdnz.blockphone.client.camera.SkyMedia;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneFrame;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** Shared layout for Sky's photo and video viewers. Hit regions use the same geometry as drawing. */
final class SkyViewer {
    final PixelButton back, previous, next, first, edit, info, trash;
    private final PhoneFrame frame;
    private final List<Path> files;
    private final PostChooser post;
    private final int radius;
    private final boolean video;
    private Text subtitle = Text.empty();

    void subtitle(Text text) {
        subtitle = text;
    }

    SkyViewer(PhoneFrame frame, TextRenderer font, List<Path> files, PostChooser post, boolean video) {
        this.frame = frame;
        this.files = files;
        this.post = post;
        this.video = video;
        int x = frame.screenLeft() + 3, y = frame.screenBottom() - 20;
        back = new PixelButton(x, frame.contentTop() + 3, 17, 17);
        previous = new PixelButton(x, y - 20, 15, 17);
        next = new PixelButton(frame.screenRight() - 18, previous.y(), 15, 17);
        radius = (frame.screenWidth() - 40 - 16) / 26;
        post.layout(font, x, frame.screenRight() - 3, y + 14);
        int w = (post.postLeft() - x - 2) / (video ? 3 : 4);
        first = new PixelButton(x, y, w, 16);
        edit = new PixelButton(x + w, y, w, 16);
        info = new PixelButton(x + (video ? 1 : 2) * w, y, w, 16);
        trash = new PixelButton(info.x() + w, y, w, 16);
    }

    int top() { return frame.contentTop() + 24; }
    int bottom() { return previous.y() - 3; }

    private PixelButton tile(int offset) {
        int side = offset == 0 ? 16 : 12;
        int cx = frame.screenLeft() + frame.screenWidth() / 2 + offset * 13 + Integer.signum(offset) * 3;
        return new PixelButton(cx - side / 2, previous.y() + 8 - side / 2, side, side);
    }

    int picked(int index, double x, double y) {
        if (!post.isOpen()) {
            for (int i = Math.max(-radius, -index); i <= Math.min(radius, files.size() - index - 1); i++) {
                if (tile(i).contains(x, y)) return index + i;
            }
        }
        return -1;
    }

    void draw(DrawContext ctx, TextRenderer font, int mx, int my, int index, Text date,
              boolean armed, boolean playing, Text error) {
        var p = ModernUi.colors();
        int left = frame.screenLeft(), width = frame.screenWidth(), cx = left + width / 2;
        back.draw(ctx, font, Text.empty(), p.card(), mx, my);
        ModernIcons.Symbol.BACK.draw(ctx, back.x() + 2, back.y() + 2, 13, p.blue());
        PhoneText.drawCenteredFitted(ctx, font, date, cx, back.y(), width - 42, p.ink(), false);
        PhoneText.drawCenteredFitted(ctx, font, Text.literal((index + 1) + " / " + files.size()).append(subtitle),
                cx, back.y() + 10, width - 42, p.muted(), false);
        if (post.isOpen()) {
            post.render(ctx, font, left, width, mx, my);
            return;
        }
        if (error != null) {
            int y = bottom() - 12;
            for (var line : font.wrapLines(error, width - 8)) {
                ctx.drawText(font, line, left + 4, y, ModernUi.dark() ? 0xFFFFAAAA : 0xFFAC2030, false);
                y += 9;
            }
            return;
        }
        for (int i = Math.max(-radius, -index); i <= Math.min(radius, files.size() - index - 1); i++) {
            PixelButton b = tile(i);
            var thumb = PhotoTextures.thumbnail(files.get(index + i));
            if (thumb != null) PhotoDrawing.drawCovered(ctx, thumb, b.x(), b.y(), b.width(), b.height());
            else ctx.fill(b.x(), b.y(), b.x() + b.width(), b.y() + b.height(), p.line());
            if (i == 0 || b.contains(mx, my)) ctx.drawBorder(b.x() - 1, b.y() - 1, b.width() + 2, b.height() + 2, p.blue());
        }
        for (PixelButton b : List.of(previous, next)) {
            if (b.contains(mx, my)) SkyMedia.pill(ctx, b.x(), b.y(), b.width(), b.height(), p.hover());
            (b == previous ? ModernIcons.Symbol.BACK : ModernIcons.Symbol.FORWARD)
                    .draw(ctx, b.x() + 1, b.y() + 2, 13, p.blue());
        }
        SkyMedia.pill(ctx, first.x(), first.y(), trash.x() + trash.width() - first.x(), first.height(), p.card());
        if (video) {
            if (first.contains(mx, my)) SkyMedia.pill(ctx, first.x(), first.y(), first.width(), 16, p.hover());
            (playing ? SkyMedia.PAUSE : SkyMedia.PLAY).draw(ctx, first.x() + first.width() / 2 - 6, first.y() + 2, 12, p.blue());
        } else {
            action(ctx, font, first, "Share", mx, my);
            action(ctx, font, edit, "Edit", mx, my);
        }
        action(ctx, font, info, "Info", mx, my);
        if (armed) {
            trash.draw(ctx, font, Text.literal("Yes"), 0xFFC03030, mx, my);
            SkyMedia.pill(ctx, cx - 28, bottom() - 15, 56, 13, 0xE0AA1624);
            PhoneText.drawCenteredFitted(ctx, font, Text.literal("Delete?"), cx, bottom() - 12, 52, -1, false);
        } else {
            int x = trash.x() + trash.width() / 2, y = trash.y() + 4;
            int red = ModernUi.dark() ? 0xFFFF8686 : 0xFFC02632;
            if (trash.contains(mx, my)) SkyMedia.pill(ctx, trash.x(), trash.y(), trash.width(), 16, p.hover());
            ctx.drawBorder(x - 3, y + 2, 7, 7, red);
            ctx.fill(x - 4, y, x + 5, y + 1, red);
            ctx.fill(x - 1, y - 1, x + 2, y, red);
        }
        post.render(ctx, font, left, width, mx, my);
    }

    private static void action(DrawContext ctx, TextRenderer font, PixelButton b, String name, int mx, int my) {
        var p = ModernUi.colors();
        if (b.contains(mx, my)) SkyMedia.pill(ctx, b.x(), b.y(), b.width(), b.height(), p.hover());
        PhoneText.drawCenteredFitted(ctx, font, Text.literal(name), b.x() + b.width() / 2, b.y() + 4, b.width() - 4, p.blue(), false);
    }
}
