package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.block.PrinterBlockEntity;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

/**
 * The Print app: pick a photo, a size and a printer, and print. The photo sits at the top in a
 * frame, the way it will hang; printing slides the page out over it. The printer makes maps you
 * can hold or hang in item frames; bigger sizes are posters made of several maps.
 */
public class PrintScreen extends ScrollingAppScreen {
    public static final int ACCENT = 0xFF8A4FB8;
    /** Columns and rows of maps for each size. */
    private static final int[][] SIZES = {{1, 1}, {2, 1}, {2, 2}};
    private static final long PRINT_MS = 1_600;
    private static final int LOW = 8;
    /** Height of the bar the Print button sits in. */
    private static final int BAR = 28;

    private static final int GOOD = 0xFF7CDA9A;
    private static final int WARN = 0xFFE8B860;
    private static final int BAD = 0xFFE87070;
    private static final int FRAME_DARK = 0xFF5A3A1E;
    private static final int FRAME_LIGHT = 0xFF9A6A3A;
    private static final int RAISED = 0xFF2A2A36;
    private static final int OUTLINE = 0xFFD8D8E4;

    private static final String[] PRINTER = {
            "..ooooooo..",
            "..o.....o..",
            "ooooooooooo",
            "o.........o",
            "o......oo.o",
            "ooooooooooo",
            "..o.....o..",
            "..ooooooo..",
    };
    private static final String[] PAPER = {
            "oooo.",
            "o..oo",
            "o...o",
            "o...o",
            "ooooo",
    };
    private static final String[] INK = {
            "..o..",
            ".ooo.",
            "ooooo",
            "ooooo",
            ".ooo.",
    };
    private static final String[] PICTURE = {
            "ooooooooooooo",
            "o...........o",
            "o........oo.o",
            "o........oo.o",
            "o...o.......o",
            "o..ooo...o..o",
            "o.ooooo.ooo.o",
            "ooooooooooooo",
    };
    private static final String[] CHECK = {
            "......o",
            ".....oo",
            "o...oo.",
            "oo.oo..",
            ".ooo...",
            "..o....",
    };
    private static final String[] CROSS = {
            "o...o",
            ".o.o.",
            "..o..",
            ".o.o.",
            "o...o",
    };
    private static final String[] LEFT = {"..o", ".oo", "ooo", ".oo", "..o"};
    private static final String[] RIGHT = {"o..", "oo.", "ooo", "oo.", "o.."};
    private static int nextJob = 1;

    @Nullable
    private String printerId;
    @Nullable
    private Path photo;
    private int size;
    @Nullable
    private byte[][] tiles;
    @Nullable
    private PhotoTexture preview;
    private boolean converting;
    private boolean printing;
    /** When the page started sliding out, or 0. */
    private long printStartedAt;
    /** The answer to the print request, held until the page is out. */
    @Nullable
    private Runnable afterPrint;
    @Nullable
    private Text status;
    private boolean statusGood;
    private boolean refreshing;

    public PrintScreen(Screen parent) {
        super(Text.translatable("app.blocktech.print"), parent, ACCENT);
        addTitleButton(CamerasScreen.REFRESH, this::load);
    }

    @Override
    protected void init() {
        super.init();
        load();
    }

    private void load() {
        if (!TechClient.available() || refreshing) {
            return;
        }
        refreshing = true;
        TechClient.refresh().whenComplete((json, error) -> client.execute(() -> {
            refreshing = false;
            if (error != null) {
                setStatus(TechException.describe(error), false);
            } else {
                pickPrinter();
            }
        }));
    }

    /** Keeps the chosen printer if it is still there; otherwise picks the best one. */
    private void pickPrinter() {
        List<TechDevice> printers = TechClient.printers();
        if (printerId != null && printers.stream().anyMatch(p -> p.id().equals(printerId))) {
            return;
        }
        printerId = printers.stream()
                .filter(p -> p.online() && p.paper() >= pages() && p.ink() >= pages())
                .findFirst()
                .or(() -> printers.stream().filter(TechDevice::online).findFirst())
                .or(() -> printers.stream().findFirst())
                .map(TechDevice::id)
                .orElse(null);
    }

    @Nullable
    private TechDevice printer() {
        for (TechDevice printer : TechClient.printers()) {
            if (printer.id().equals(printerId)) {
                return printer;
            }
        }
        return null;
    }

    private void setStatus(@Nullable Text text, boolean good) {
        status = text;
        statusGood = good;
    }

    // ---- Drawing -------------------------------------------------------------------------------

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        if (frame.modern()) {
            ctx.fillGradient(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(),
                    0xFF281D43, 0xFF111529);
        } else {
            super.renderScreenBackground(ctx);
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        if (!TechClient.available()) {
            return drawCentered(ctx, Text.translatable("tech.blocktech.unavailable"), top + 30) + 30;
        }
        int y = top + 6;
        y = drawPhoto(ctx, left, y, width, mouseX, mouseY) + 8;
        y = drawSizes(ctx, left, y, width, mouseX, mouseY) + 8;
        y = drawPrinter(ctx, left, y, width, mouseX, mouseY) + 6;
        y = drawStatus(ctx, left, y, width);
        y += drawWrapped(ctx, Text.translatable("tech.blocktech.print.refill", PrinterBlockEntity.INK_PER_ITEM),
                left + 5, y + 6, width - 10, 0xFF6E6E80) + 10;
        return y - top + 4;
    }

    /** The photo in a frame, the shape the print will be. Tap it to pick another. */
    private int drawPhoto(DrawContext ctx, int left, int y, int width, int mouseX, int mouseY) {
        int pw = width - 18;
        int ph = photo == null ? 58 : pw * rows() / cols();
        if (ph > 76) {
            ph = 76;
            pw = ph * cols() / rows();
        }
        int px = left + (width - pw) / 2;
        boolean hover = !printing && hovered(px - 3, y - 3, pw + 6, ph + 6, mouseX, mouseY);
        if (visible(y - 3, ph + 6)) {
            if (photo == null) {
                drawEmptyPhoto(ctx, px, y, pw, ph, hover);
            } else {
                // An item frame: dark wood with a lighter inner edge.
                if (frame.modern()) {
                    ModernUi.round(ctx, px - 3, y - 3, pw + 6, ph + 6, 5, ModernUi.dark() ? 0xFF745E91 : 0xFFE4D6FD);
                } else {
                    ctx.fill(px - 3, y - 3, px + pw + 3, y + ph + 3, FRAME_DARK);
                    ctx.fill(px - 2, y - 2, px + pw + 2, y + ph + 2, FRAME_LIGHT);
                    ctx.fill(px - 1, y - 1, px + pw + 1, y + ph + 1, FRAME_DARK);
                }
                ctx.fill(px, y, px + pw, y + ph, 0xFF0C0C10);
                if (preview != null) {
                    PhotoDrawing.drawCovered(ctx, preview, px, y, pw, ph);
                    // Seams where one map meets the next.
                    for (int c = 1; c < cols(); c++) {
                        ctx.fill(px + pw * c / cols(), y, px + pw * c / cols() + 1, y + ph, 0x70000000);
                    }
                    for (int r = 1; r < rows(); r++) {
                        ctx.fill(px, y + ph * r / rows(), px + pw, y + ph * r / rows() + 1, 0x70000000);
                    }
                } else if (converting) {
                    drawDots(ctx, px + pw / 2, y + ph / 2);
                }
                drawPrinting(ctx, px, y, pw, ph);
                if (hover && printStartedAt == 0) {
                    // A small tag in the corner, so the photo stays in view.
                    Text change = Text.translatable("tech.blocktech.print.change");
                    int tw = textRenderer.getWidth(change) + 8;
                    if (frame.modern()) ModernUi.round(ctx, px + pw - tw - 3, y + ph - 15, tw, 12, 4, 0xDF211B3D);
                    else ctx.fill(px + pw - tw - 3, y + ph - 15, px + pw - 3, y + ph - 3, 0xD0101016);
                    ctx.drawText(textRenderer, change, px + pw - tw + 1, y + ph - 13, TEXT, false);
                }
            }
        }
        if (!printing) {
            hit(px - 3, y - 3, pw + 6, ph + 6, this::pickPhoto);
        }
        return y + ph + 3;
    }

    private void drawEmptyPhoto(DrawContext ctx, int x, int y, int w, int h, boolean hover) {
        if (frame.modern()) {
            ModernUi.round(ctx, x, y, w, h, 7, hover ? 0xFF483464 : 0xFF302448);
            ModernUi.stroke(ctx, x, y, w, h, 7, hover ? 0xFFE6C9FF : 0xFF80659F);
        } else {
            int line = hover ? 0xFFB0B0C0 : 0xFF50505E;
            ctx.fill(x, y, x + w, y + h, hover ? 0xFF22222C : 0xFF18181F);
            // A dashed edge.
            for (int i = 0; i < w; i += 4) {
                ctx.fill(x + i, y, x + Math.min(w, i + 2), y + 1, line);
                ctx.fill(x + i, y + h - 1, x + Math.min(w, i + 2), y + h, line);
            }
            for (int i = 0; i < h; i += 4) {
                ctx.fill(x, y + i, x + 1, y + Math.min(h, i + 2), line);
                ctx.fill(x + w - 1, y + i, x + w, y + Math.min(h, i + 2), line);
            }
        }
        Text hint = Text.translatable("tech.blocktech.print.no_photo");
        var lines = textRenderer.wrapLines(hint, w - 10);
        int ty = y + (h - 12 - lines.size() * 10) / 2;
        drawPattern(ctx, PICTURE, x + (w - 13) / 2, ty, hover ? TEXT : MUTED);
        ty += 12;
        for (var row : lines) {
            ctx.drawText(textRenderer, row, x + (w - textRenderer.getWidth(row)) / 2, ty, hover ? TEXT : MUTED, false);
            ty += 10;
        }
    }

    /** Three bouncing dots while the photo is turned into map colours. */
    private void drawDots(DrawContext ctx, int cx, int cy) {
        long now = Util.getMeasuringTimeMs();
        for (int i = 0; i < 3; i++) {
            int bounce = (int) Math.round(Math.max(0, Math.sin((now / 140.0) - i * 0.9)) * 3);
            ctx.fill(cx - 7 + i * 6, cy - bounce, cx - 5 + i * 6, cy + 2 - bounce, MUTED);
        }
    }

    /** The page coming out: printed rows appear from the top, under a moving print head. */
    private void drawPrinting(DrawContext ctx, int x, int y, int w, int h) {
        if (printStartedAt == 0) {
            return;
        }
        float t = MathHelper.clamp((Util.getMeasuringTimeMs() - printStartedAt) / (float) PRINT_MS, 0, 1);
        int line = y + Math.round(h * t);
        if (line < y + h) {
            ctx.fill(x, line, x + w, y + h, 0xF0EDE6D6); // blank paper still to print
        }
        // The head moving across, a little ahead of the ink.
        int head = Math.min(y + h - 2, line);
        ctx.fill(x - 2, head - 1, x + w + 2, head + 2, 0xFF2A2A30);
        int sweep = x + (int) ((Util.getMeasuringTimeMs() / 2) % Math.max(1, w - 6));
        ctx.fill(sweep, head - 1, sweep + 6, head + 2, 0xFF606070);
        if (t >= 1 && afterPrint != null) {
            Runnable done = afterPrint;
            afterPrint = null;
            done.run();
        }
    }

    /** Little pictures of item frames for each size. */
    private int drawSizes(DrawContext ctx, int left, int y, int width, int mouseX, int mouseY) {
        int gap = 4;
        int bw = (width - 8 - gap * 2) / 3;
        int bh = 27;
        for (int i = 0; i < SIZES.length; i++) {
            int bx = left + 4 + i * (bw + gap);
            boolean chosen = i == size;
            boolean hover = !printing && hovered(bx, y, bw, bh, mouseX, mouseY);
            if (visible(y, bh)) {
                if (frame.modern()) {
                    ModernUi.round(ctx, bx, y, bw, bh, 5, chosen ? 0xFF593580 : hover ? 0xFF403260 : 0xFF28233E);
                    if (chosen) ModernUi.stroke(ctx, bx, y, bw, bh, 5, 0xFFECDAFF);
                } else {
                    ctx.fill(bx, y, bx + bw, y + bh, chosen ? 0xFF34343F : hover ? 0xFF282832 : CARD);
                    if (chosen) {
                        outline(ctx, bx, y, bw, bh, OUTLINE);
                    }
                }
                int c = SIZES[i][0];
                int r = SIZES[i][1];
                int cell = 7;
                int gx = bx + (bw - c * cell - (c - 1)) / 2;
                int gy = y + 3 + (15 - r * cell - (r - 1)) / 2;
                for (int cx = 0; cx < c; cx++) {
                    for (int cy = 0; cy < r; cy++) {
                        int fx = gx + cx * (cell + 1);
                        int fy = gy + cy * (cell + 1);
                        ctx.fill(fx, fy, fx + cell, fy + cell, frame.modern() ? (chosen ? 0xFFDAB6FF : 0xFF8F7DB0) : chosen ? FRAME_LIGHT : 0xFF6A5A4A);
                        ctx.fill(fx + 1, fy + 1, fx + cell - 1, fy + cell - 1, chosen ? 0xFF8FB4D8 : 0xFF4A505A);
                    }
                }
                Text label = Text.literal(c + "×" + r);
                ctx.drawText(textRenderer, label, bx + (bw - textRenderer.getWidth(label)) / 2, y + bh - 10,
                        chosen ? TEXT : MUTED, false);
            }
            int index = i;
            hit(bx, y, bw, bh, () -> {
                if (!printing && size != index) {
                    PhoneSounds.click();
                    size = index;
                    convert();
                }
            });
        }
        y += bh + 3;
        Text hint = Text.translatable("tech.blocktech.print.size_" + size);
        y += drawWrapped(ctx, hint, left + 5, y, width - 10, MUTED);
        return y;
    }

    /** The chosen printer: name, whether it can print this, and how much paper and ink it has. */
    private int drawPrinter(DrawContext ctx, int left, int y, int width, int mouseX, int mouseY) {
        List<TechDevice> printers = TechClient.printers();
        int index = -1;
        for (int i = 0; i < printers.size(); i++) {
            if (printers.get(i).id().equals(printerId)) {
                index = i;
            }
        }
        // Heading, with arrows to flip through printers when there's more than one.
        ctx.drawText(textRenderer, Text.translatable("tech.blocktech.print.printer"), left + 5, y + 2, MUTED, false);
        if (printers.size() > 1) {
            String count = (index + 1) + "/" + printers.size();
            int right = left + width - 5;
            int cw = textRenderer.getWidth(count);
            boolean hoverNext = hovered(right - 8, y - 1, 9, 11, mouseX, mouseY);
            boolean hoverPrev = hovered(right - 8 - cw - 14, y - 1, 9, 11, mouseX, mouseY);
            drawPattern(ctx, RIGHT, right - 4, y + 2, hoverNext ? TEXT : MUTED);
            ctx.drawText(textRenderer, count, right - 8 - cw, y + 2, MUTED, false);
            drawPattern(ctx, LEFT, right - 8 - cw - 8, y + 2, hoverPrev ? TEXT : MUTED);
            int current = index;
            hit(right - 8, y - 1, 9, 11, () -> flip(printers, current, 1));
            hit(right - 8 - cw - 14, y - 1, 9, 11, () -> flip(printers, current, -1));
        }
        y += 13;

        TechDevice printer = index >= 0 ? printers.get(index) : null;
        int ch = 49;
        if (printer == null) {
            Text empty = !TechClient.loaded() || refreshing ? Text.translatable("tech.blocktech.print.looking")
                    : Text.translatable("tech.blocktech.no_printers");
            if (visible(y, ch)) {
                if (frame.modern()) ModernUi.round(ctx, left + 4, y, width - 8, ch, 6, 0xFF2D2447);
                else ctx.fill(left + 4, y, left + width - 4, y + ch, CARD);
                drawPattern(ctx, PRINTER, left + 9, y + 7, 0xFF50505E);
            }
            int used = drawWrapped(ctx, empty, left + 25, y + 6, width - 33, MUTED);
            return y + Math.max(ch, used + 12);
        }
        boolean hover = printers.size() > 1 && hovered(left + 4, y, width - 8, ch, mouseX, mouseY);
        if (visible(y, ch)) {
            if (frame.modern()) ModernUi.round(ctx, left + 4, y, width - 8, ch, 6, hover ? 0xFF413260 : 0xFF2D2447);
            else ctx.fill(left + 4, y, left + width - 4, y + ch, hover ? 0xFF24242E : CARD);
            Readiness ready = readiness(printer);
            drawPattern(ctx, PRINTER, left + 9, y + 6, ready.color);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(printer.name(), width - 34), left + 25, y + 5, TEXT, false);
            // A small coloured dot and what it means.
            ctx.fill(left + 25, y + 18, left + 28, y + 21, ready.color);
            ctx.drawText(textRenderer, ready.text, left + 31, y + 16, ready.color, false);
            if (printer.online()) {
                gauge(ctx, PAPER, left + 9, y + 29, width - 18, printer.paper(), PrinterBlockEntity.MAX_PAPER);
                gauge(ctx, INK, left + 9, y + 39, width - 18, printer.ink(), PrinterBlockEntity.MAX_INK);
            }
        }
        if (printers.size() > 1) {
            int current = index;
            hit(left + 4, y, width - 8, ch, () -> flip(printers, current, 1));
        }
        return y + ch;
    }

    private void flip(List<TechDevice> printers, int current, int step) {
        if (printing || printers.isEmpty()) {
            return;
        }
        PhoneSounds.click();
        printerId = printers.get(Math.floorMod(current + step, printers.size())).id();
        setStatus(null, false);
    }

    /** A thin bar: how full, and red if it won't cover this print. */
    private void gauge(DrawContext ctx, String[] icon, int x, int y, int width, int amount, int max) {
        boolean shortOf = amount < pages() && !creative();
        int color = shortOf ? BAD : amount < LOW ? WARN : 0xFFC8C8D4;
        drawPattern(ctx, icon, x, y, color);
        String number = String.valueOf(amount);
        int numberW = textRenderer.getWidth(number);
        int bx = x + 9;
        int bw = width - 9 - numberW - 4;
        ctx.fill(bx, y + 2, bx + bw, y + 4, 0xFF34343F);
        int filled = Math.round(bw * MathHelper.clamp(amount / (float) max, 0, 1));
        ctx.fill(bx, y + 2, bx + filled, y + 4, color);
        // How much this print will use, marked on the bar.
        int need = Math.round(bw * MathHelper.clamp(pages() / (float) max, 0, 1));
        if (!creative() && need > 0 && filled - need >= 0) {
            ctx.fill(bx + filled - need, y + 1, bx + filled - need + 1, y + 5, 0xFF0C0C10);
        }
        ctx.drawText(textRenderer, number, x + width - numberW, y - 1, color, false);
    }

    private record Readiness(Text text, int color, boolean ok) {
    }

    private Readiness readiness(TechDevice printer) {
        if (!printer.online()) {
            return new Readiness(Text.translatable("tech.blocktech.print.unreachable"), BAD, false);
        }
        boolean free = creative();
        if (!free && printer.paper() < pages()) {
            return new Readiness(Text.translatable("tech.blocktech.print.needs_paper"), BAD, false);
        }
        if (!free && printer.ink() < pages()) {
            return new Readiness(Text.translatable("tech.blocktech.print.needs_ink"), BAD, false);
        }
        if (printer.paper() < LOW || printer.ink() < LOW) {
            return new Readiness(Text.translatable(printer.paper() < LOW ? "tech.blocktech.print.low_paper"
                    : "tech.blocktech.print.low_ink"), WARN, true);
        }
        return new Readiness(Text.translatable("tech.blocktech.print.ready"), GOOD, true);
    }

    @Override
    protected int scrollBottom() {
        return super.scrollBottom() - barHeight();
    }

    /** The Print button stays at the bottom, wherever the page is scrolled. */
    @Override
    protected int titleLeftInset() {
        return frame.modern() ? 14 : 0;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (frame.modern()) ModernIcons.title(ctx, TechClient.PRINT_APP, titleX(), titleY());
        if (!TechClient.available()) {
            return;
        }
        int left = frame.screenLeft();
        int width = frame.screenWidth();
        int top = scrollBottom();
        if (frame.modern()) {
            ModernUi.round(ctx, left + 1, top, width - 2, barHeight(), 7, 0xFF36284F);
        } else {
            ctx.fill(left, top, left + width, top + barHeight(), 0xFF14141A);
            ctx.fill(left, top, left + width, top + 1, 0xFF2A2A34);
        }
        // How the last print went, with a tick or a cross.
        int ly = top + 5;
        int color = statusGood ? GOOD : BAD;
        boolean first = true;
        for (var line : statusLines()) {
            if (first) {
                drawPattern(ctx, statusGood ? CHECK : CROSS, left + 5, ly + 1, color);
                first = false;
            }
            ctx.drawText(textRenderer, line, left + 15, ly, color, false);
            ly += 9;
        }
        if (ly > top + 5) {
            top = ly - 2;
        }
        TechDevice printer = printer();
        boolean ok = printer != null && readiness(printer).ok();
        boolean ready = tiles != null && ok && !printing;
        PixelButton button = new PixelButton(left + 5, top + 5, width - 10, 18);
        Text label = printing ? Text.translatable("tech.blocktech.print.printing")
                : Text.translatable(pages() == 1 ? "tech.blocktech.print.go_one" : "tech.blocktech.print.go", pages());
        button.draw(ctx, textRenderer, label, ready ? ACCENT : 0xFF3A3A46,
                ready && hovered(button.x(), button.y(), button.width(), button.height(), mouseX, mouseY) ? mouseX : -1, mouseY);
        hit(button.x(), button.y(), button.width(), button.height(), this::print);
        if (printStartedAt > 0) {
            float t = MathHelper.clamp((Util.getMeasuringTimeMs() - printStartedAt) / (float) PRINT_MS, 0, 1);
            ctx.fill(button.x() + 1, button.y() + button.height() - 2,
                    button.x() + 1 + Math.round((button.width() - 2) * t), button.y() + button.height() - 1, ACCENT);
        }
    }

    /** A hint under the printer: what to do next, or what this print uses. */
    private int drawStatus(DrawContext ctx, int left, int y, int width) {
        Text line = null;
        if (photo == null) {
            line = Text.translatable("tech.blocktech.print.hint_photo");
        } else if (printer() != null && !creative()) {
            line = Text.translatable("tech.blocktech.print.uses", pages());
        }
        if (line != null) {
            y += drawWrapped(ctx, line, left + 5, y, width - 10, MUTED) + 2;
        }
        return y;
    }

    /** Lines of the result message shown above the Print button. */
    private List<net.minecraft.text.OrderedText> statusLines() {
        if (status == null || printing) {
            return List.of();
        }
        return textRenderer.wrapLines(status, frame.screenWidth() - 20);
    }

    private int barHeight() {
        int lines = statusLines().size();
        return BAR + (lines > 0 ? lines * 9 + 3 : 0);
    }

    private static void outline(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y, x + 1, y + h, color);
        ctx.fill(x + w - 1, y, x + w, y + h, color);
    }

    private boolean creative() {
        return client.player != null && client.player.getAbilities().creativeMode;
    }

    private int cols() {
        return SIZES[size][0];
    }

    private int rows() {
        return SIZES[size][1];
    }

    private int pages() {
        return cols() * rows();
    }

    // ---- Doing things ---------------------------------------------------------------------------

    private void pickPhoto() {
        PhoneSounds.click();
        client.setScreen(GalleryScreen.picker(this, Text.translatable("tech.blocktech.print.pick"), path -> {
            photo = path;
            client.setScreen(this);
            convert();
        }));
    }

    /** Loads the photo and turns it into map colours, off the render thread. */
    public void convert() {
        if (photo == null) {
            return;
        }
        Path path = photo;
        int cols = cols();
        int rows = rows();
        converting = true;
        tiles = null;
        PhotoTextures.release(preview);
        preview = null;
        setStatus(null, false);
        CompletableFuture.supplyAsync(() -> {
            try (InputStream in = Files.newInputStream(path); NativeImage image = NativeImage.read(in)) {
                return MapDither.convert(image, cols, rows);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, Util.getMainWorkerExecutor()).whenCompleteAsync((result, error) -> {
            if (!path.equals(photo) || cols != cols() || rows != rows()) {
                return; // the choice changed while this was working
            }
            converting = false;
            if (error != null) {
                setStatus(Text.translatable("tech.blocktech.print.bad_photo"), false);
                return;
            }
            tiles = result;
            preview = PhotoTextures.upload(MapDither.preview(result, cols, rows));
        }, client);
    }

    private void print() {
        if (printing) {
            return;
        }
        TechDevice printer = printer();
        if (printer == null) {
            setStatus(Text.translatable("tech.blocktech.no_printers"), false);
            return;
        }
        if (tiles == null) {
            if (photo == null) {
                pickPhoto();
            }
            return;
        }
        if (!readiness(printer).ok()) {
            return;
        }
        PhoneSounds.click();
        int job = nextJob++;
        TechClient.sendTiles(job, tiles);
        JsonObject args = new JsonObject();
        args.addProperty("id", printer.id());
        args.addProperty("job", job);
        args.addProperty("cols", cols());
        args.addProperty("rows", rows());
        printing = true;
        printStartedAt = Util.getMeasuringTimeMs();
        setStatus(null, false);
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_DISPENSER_DISPENSE, 0.9f, 0.6f));
        String name = printer.name();
        TechClient.request("print", args).whenComplete((json, error) -> client.execute(() -> {
            if (error != null) {
                // No page comes out: stop at once and say why.
                printing = false;
                printStartedAt = 0;
                setStatus(TechException.describe(error), false);
                load();
                return;
            }
            int printed = json.get("printed").getAsInt();
            afterPrint = () -> {
                printing = false;
                printStartedAt = 0;
                client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1f, 1f));
                setStatus(Text.translatable(printed == 1 ? "tech.blocktech.print.done_one" : "tech.blocktech.print.done", printed, name), true);
                load();
            };
        }));
    }

    @Override
    public void removed() {
        super.removed();
        if (afterPrint != null) {
            afterPrint.run();
        }
    }

    /** For the demo: as if this photo had been picked in the gallery. */
    public void choose(Path path, int sizeIndex) {
        photo = path;
        size = sizeIndex;
        convert();
    }

    public boolean ready() {
        return tiles != null;
    }

    public void printNow() {
        print();
    }

    public void nextPrinter() {
        List<TechDevice> printers = TechClient.printers();
        int index = 0;
        for (int i = 0; i < printers.size(); i++) {
            if (printers.get(i).id().equals(printerId)) {
                index = i;
            }
        }
        flip(printers, index, 1);
    }
}
