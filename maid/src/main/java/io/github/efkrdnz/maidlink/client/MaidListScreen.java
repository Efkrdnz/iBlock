package io.github.efkrdnz.maidlink.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/** The app's home: your maids, each with Call and Text. */
public class MaidListScreen extends ScrollingAppScreen {
    static final String[] GEAR = {
            " o o o ",
            "ooooooo",
            " oo oo ",
            "oo   oo",
            " oo oo ",
            "ooooooo",
            " o o o "};
    // Keep Sky on the custom pixel path. The Classic pattern is recognized by
    // ScrollingAppScreen and replaced with a textured glyph that disappears here.
    private static final String[] SKY_GEAR = {
            "   o   ",
            " ooooo ",
            " oo oo ",
            "oo   oo",
            " oo oo ",
            " ooooo ",
            "   o   "};
    static final String[] CAMERA = {
            "       ",
            "ooooo  ",
            "o   o o",
            "o   ooo",
            "o   o o",
            "ooooo  ",
            "       "};
    static final String[] BUBBLE = {
            "ooooooo",
            "o     o",
            "o ooo o",
            "o     o",
            "ooooooo",
            " oo    ",
            " o     "};
    private static final int CARD_HEIGHT = 46;

    private final List<MaidEntry> maids = new ArrayList<>();
    private boolean loaded;
    @Nullable
    private Text error;
    private int ticks;

    public MaidListScreen(Screen home) {
        super(Text.translatable("app.maidlink.maidlink"), home, MaidLinkClient.ACCENT);
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        clearTitleButtons();
        addTitleButton(frame.modern() ? SKY_GEAR : GEAR, () -> client.setScreen(new MaidSettingsScreen(this)));
        refresh();
    }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % 100 == 0) {
            refresh();
        }
    }

    private void refresh() {
        if (!MaidNet.available()) {
            error = Text.translatable("maidlink.error.unavailable");
            loaded = true;
            return;
        }
        MaidNet.request("maids", new JsonObject()).whenComplete((json, e) -> {
            loaded = true;
            if (e != null) {
                error = Text.translatable("maidlink.error." + MaidNet.Refused.key(e));
                return;
            }
            error = null;
            MaidDirectory.update(json);
            maids.clear();
            for (JsonElement element : json.getAsJsonArray("maids")) {
                maids.add(MaidEntry.of(element.getAsJsonObject()));
            }
        });
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        if (!AiSettings.get().ready()) {
            Text setupText = Text.translatable("maidlink.setup.card");
            if (frame.modern()) {
                int height = textRenderer.wrapLines(setupText, width - 18).size() * 9 + 24;
                ModernUi.round(ctx, left + 4, y, width - 8, Math.max(46, height), 8, ModernUi.colors().tint());
            } else {
                ctx.fill(left + 4, y, left + width - 4, y + 46, 0xFF2A1A22);
                ctx.fill(left + 4, y, left + 6, y + 46, MaidLinkClient.ACCENT);
            }
            int h = drawWrapped(ctx, setupText, left + 10, y + 4, width - 18, frame.modern() ? ModernUi.colors().ink() : TEXT);
            PixelButton setup = new PixelButton(left + 10, y + Math.max(26, h + 6), width - 20, 13);
            setup.draw(ctx, textRenderer, Text.translatable("maidlink.setup.button"), frame.modern() ? ModernUi.ACTION : MaidLinkClient.ACCENT, mouseX, mouseY);
            hit(setup.x(), setup.y(), setup.width(), setup.height(), () -> client.setScreen(new MaidSettingsScreen(this)));
            y += Math.max(46, h + 24) + 6;
        }
        if (error != null) {
            return y + drawCentered(ctx, error, y + 10) + 20 - top;
        }
        if (!loaded) {
            return y + drawCentered(ctx, Text.translatable("maidlink.loading"), y + 10) + 20 - top;
        }
        if (maids.isEmpty()) {
            y += 10;
            y += drawCentered(ctx, Text.translatable("maidlink.none"), y);
            return y + 10 - top;
        }
        for (MaidEntry maid : maids) {
            if (visible(y, CARD_HEIGHT)) {
                drawCard(ctx, maid, left + 4, y, width - 8, mouseX, mouseY);
            }
            y += CARD_HEIGHT + 4;
        }
        return y - top;
    }

    private void drawCard(DrawContext ctx, MaidEntry maid, int x, int y, int w, int mouseX, int mouseY) {
        boolean modern = frame.modern();
        if (modern) {
            ModernUi.round(ctx, x, y, w, CARD_HEIGHT, 8, ModernUi.colors().card());
        } else {
            ctx.fill(x, y, x + w, y + CARD_HEIGHT, CARD);
        }
        Entity entity = maid.onClient();
        drawAvatar(ctx, maid, entity, x + 3, y + 3, 22, mouseX, mouseY);
        if (modern) {
            SocialStyle.corners(ctx, x + 3, y + 3, 22, 22, 11, ModernUi.colors().card());
        }
        MaidChats.Conversation chat = MaidChats.get(maid.id(), maid.name());
        int nameRight = x + w - 4 - (chat.unread > 0 ? 12 : 0);
        String name = textRenderer.trimToWidth(maid.name(), nameRight - (x + 29));
        ctx.drawText(textRenderer, name, x + 29, y + 4, modern ? ModernUi.colors().ink() : TEXT, false);
        if (chat.unread > 0) {
            String n = chat.unread > 9 ? "9+" : String.valueOf(chat.unread);
            int bw = Math.max(9, textRenderer.getWidth(n) + 4);
            if (modern) {
                ModernUi.round(ctx, x + w - 3 - bw, y + 3, bw, 10, 5, ModernUi.ACTION);
            } else {
                ctx.fill(x + w - 3 - bw, y + 3, x + w - 3, y + 12, 0xFFE03A3A);
            }
            ctx.drawText(textRenderer, n, x + w - 3 - bw + (bw - textRenderer.getWidth(n)) / 2 + 1, y + 4, 0xFFFFFFFF, false);
        }
        Text status = status(maid);
        String line = textRenderer.trimToWidth(status.getString(), w - (modern ? 39 : 33));
        // Live maids get a green dot, far-away ones a grey one.
        if (modern) {
            ModernUi.round(ctx, x + 29, y + 16, 4, 4, 2, maid.live() ? SocialStyle.successInk() : ModernUi.colors().muted());
        } else {
            ctx.fill(x + 29, y + 16, x + 32, y + 19, maid.live() ? 0xFF5CD67A : 0xFF6A6A78);
        }
        ctx.drawText(textRenderer, line, x + 35, y + 14, modern ? ModernUi.colors().muted() : MUTED, false);

        int bw = (w - 9) / 2;
        PixelButton call = new PixelButton(x + 3, y + CARD_HEIGHT - 17, bw, 14);
        PixelButton text = new PixelButton(x + 6 + bw, y + CARD_HEIGHT - 17, bw, 14);
        call.draw(ctx, textRenderer, Text.literal("   ").append(Text.translatable("maidlink.call")), frame.modern() ? ModernUi.ACTION : MaidLinkClient.ACCENT, mouseX, mouseY);
        drawPattern(ctx, CAMERA, call.x() + 4, call.y() + 4, 0xFFFFFFFF);
        text.draw(ctx, textRenderer, Text.literal("   ").append(Text.translatable("maidlink.text")), modern ? ModernUi.colors().tint() : 0xFF4A6AD1, mouseX, mouseY);
        drawPattern(ctx, BUBBLE, text.x() + 4, text.y() + 4, modern ? ModernUi.colors().blue() : 0xFFFFFFFF);
        hit(call.x(), call.y(), call.width(), call.height(), () -> {
            PhoneSounds.click();
            io.github.efkrdnz.maidlink.client.messages.MaidPhoneCalls.call(this, maid, true);
        });
        hit(text.x(), text.y(), text.width(), text.height(), () -> {
            PhoneSounds.click();
            client.setScreen(MaidLinkClient.textScreen(this, maid));
        });
    }

    /** Her own model when she's close enough to draw; else a circle with her initial. */
    public static void drawAvatar(DrawContext ctx, MaidEntry maid, @Nullable Entity entity, int x, int y, int size,
                           int mouseX, int mouseY) {
        ctx.fill(x, y, x + size, y + size, PhoneAppearance.modern() ? ModernUi.colors().tint() : 0xFF2C2C3A);
        if (entity instanceof LivingEntity living) {
            // Head and shoulders: a big model, its feet below the box.
            int scale = Math.round(size * 1.05f);
            InventoryScreen.drawEntity(ctx, x, y, x + size, y + size, scale, 0.45f,
                    x + size / 2f + 8, y + size / 4f, living);
        } else {
            int color = 0xFF000000 | (maid.name().hashCode() & 0x7F7F7F) + 0x404040;
            if (PhoneAppearance.modern()) {
                ModernUi.round(ctx, x + 1, y + 1, size - 2, size - 2, size / 2, ModernUi.ACTION);
            } else {
                ctx.fill(x + 2, y + 2, x + size - 2, y + size - 2, color);
            }
            var font = net.minecraft.client.MinecraftClient.getInstance().textRenderer;
            String initial = maid.name().isEmpty() ? "?" : maid.name().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            ctx.drawText(font, initial, x + (size - font.getWidth(initial)) / 2 + 1, y + (size - 8) / 2 + 1, 0xFFFFFFFF, true);
        }
    }

    /** "Farming · 12 m", "Sitting · here", "Out of reach · 5 min ago". */
    static Text status(MaidEntry maid) {
        if (!maid.live()) {
            long minutes = Math.max(0, (System.currentTimeMillis() - maid.seenAt()) / 60_000);
            Text ago = minutes < 1 ? Text.translatable("maidlink.ago.now")
                    : minutes < 60 ? Text.translatable("maidlink.ago.minutes", minutes)
                    : Text.translatable("maidlink.ago.hours", minutes / 60);
            return Text.translatable("maidlink.status.away", ago);
        }
        Text doing = maid.sitting() ? Text.translatable("maidlink.status.sitting") : task(maid.task());
        if (maid.distance() < 0) {
            return Text.translatable("maidlink.status.other_world", doing);
        }
        return maid.distance() <= 3 ? Text.translatable("maidlink.status.here", doing)
                : Text.translatable("maidlink.status.distance", doing, maid.distance());
    }

    static Text task(String uid) {
        Identifier id = Identifier.tryParse(uid);
        if (id == null) {
            return Text.literal(uid);
        }
        return Text.translatableWithFallback("task." + id.getNamespace() + "." + id.getPath(), id.getPath().replace('_', ' '));
    }
}
