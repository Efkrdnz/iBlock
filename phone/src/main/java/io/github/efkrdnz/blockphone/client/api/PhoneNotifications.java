package io.github.efkrdnz.blockphone.client.api;

import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.toast.Toast;
import net.minecraft.client.toast.ToastManager;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Phone notifications: a pop-up in the corner with the app's icon, and a chime. The player
 * can turn them off per app, or all at once with Do Not Disturb, in Settings.
 *
 * <pre>{@code PhoneNotifications.post(MyMod.id("myapp"), Text.literal("Hello"), Text.literal("It works"));}</pre>
 */
public final class PhoneNotifications {
    private static final long DURATION_MS = 4000;

    private PhoneNotifications() {
    }

    /**
     * Shows a notification from {@code appId} (a registered app), unless the player muted it.
     * Call on the client thread.
     *
     * @return whether it was shown
     */
    public static boolean post(Identifier appId, Text title, @Nullable Text message) {
        if (!enabled(appId)) {
            return false;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        PhoneApp app = PhoneApps.get(appId);
        client.getToastManager().add(new PhoneToast(app == null ? null : app.icon(), title, message));
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.6F, 0.5F));
        return true;
    }

    /** Whether notifications from {@code appId} are shown right now. */
    public static boolean enabled(Identifier appId) {
        PhoneSettings.Data data = PhoneSettings.get();
        return !data.doNotDisturb && !data.muted.contains(appId.toString());
    }

    public static boolean muted(Identifier appId) {
        return PhoneSettings.get().muted.contains(appId.toString());
    }

    public static void setMuted(Identifier appId, boolean muted) {
        PhoneSettings.Data data = PhoneSettings.get();
        data.muted.remove(appId.toString());
        if (muted) {
            data.muted.add(appId.toString());
        }
        PhoneSettings.save();
    }

    private record PhoneToast(@Nullable Identifier icon, Text title, @Nullable Text message) implements Toast {
        @Override
        public Visibility draw(DrawContext ctx, ToastManager manager, long startTime) {
            TextRenderer font = manager.getClient().textRenderer;
            int w = getWidth();
            int h = getHeight();
            ctx.fill(0, 0, w, h, 0xFF0B0B10);
            ctx.fill(1, 1, w - 1, h - 1, 0xF0202029);
            ctx.fill(1, 1, w - 1, 2, 0x20FFFFFF);
            if (icon != null) {
                PhoneHomeScreen.drawIcon(ctx, icon, 6, 8, 16);
            }
            int textX = icon != null ? 28 : 8;
            int textW = w - textX - 6;
            if (message == null) {
                ctx.drawText(font, font.trimToWidth(title, textW).getString(), textX, 12, 0xFFFFFFFF, false);
            } else {
                ctx.drawText(font, font.trimToWidth(title, textW).getString(), textX, 7, 0xFFFFFFFF, false);
                ctx.drawText(font, font.trimToWidth(message, textW).getString(), textX, 18, 0xFFA8A8B8, false);
            }
            return startTime >= DURATION_MS * manager.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
        }
    }
}
