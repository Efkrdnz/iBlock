package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.mixin.client.TextRendererAccessor;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.Style;
import net.minecraft.util.Identifier;

/** Sky's font for measurement, input and drawing. Never replaces MinecraftClient.textRenderer. */
public final class PhoneFonts extends TextRenderer {
    public static final Identifier SKY = Identifier.of("blockphone", "sky");
    private static TextRenderer source;
    private static PhoneFonts sky;
    private static Thread drawing;

    private PhoneFonts(TextRenderer vanilla) {
        super(((TextRendererAccessor) vanilla).blockphone$fontStorageAccessor(), false);
    }

    /** Use this renderer for layout and input that happen outside a draw call. */
    public static TextRenderer ui(TextRenderer vanilla) {
        if (!PhoneAppearance.modern() || vanilla instanceof PhoneFonts) {
            return vanilla;
        }
        if (source != vanilla) {
            sky = new PhoneFonts(vanilla);
            source = vanilla;
        }
        return sky;
    }

    /**
     * Some widgets and handheld apps fetch the global renderer themselves. Scope their
     * draw calls to this thread, including nested phone renders, without changing the HUD.
     */
    public static Scope scope() {
        if (!PhoneAppearance.modern() || drawing == Thread.currentThread()) {
            return () -> {};
        }
        drawing = Thread.currentThread();
        return () -> drawing = null;
    }

    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }

    /** Called from TextRenderer's shared glyph lookup for both widths and rendering. */
    public static Identifier font(TextRenderer renderer, Identifier requested) {
        return active(renderer) && Style.DEFAULT_FONT_ID.equals(requested) ? SKY : requested;
    }

    public static boolean active(TextRenderer renderer) {
        return renderer instanceof PhoneFonts || (drawing != null && drawing == Thread.currentThread());
    }
}
