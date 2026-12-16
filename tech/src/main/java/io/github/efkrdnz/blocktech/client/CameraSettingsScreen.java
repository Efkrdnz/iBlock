package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.server.TechServer;
import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** One device's settings: its name, and for cameras whether it sends motion alerts. */
public class CameraSettingsScreen extends AppScreen {
    private final TechDevice device;
    private TextFieldWidget nameField;
    private String name;
    private boolean alerts;
    private PixelButton saveButton;
    private PixelButton alertsButton;
    private PixelButton watchButton;
    private Text status;
    private int statusColor = ScrollingAppScreen.MUTED;

    public CameraSettingsScreen(Screen parent, TechDevice device) {
        super(Text.literal(device.name()), parent, device.camera() ? CamerasScreen.ACCENT : PrintScreen.ACCENT);
        this.device = device;
        this.name = device.name();
        this.alerts = device.alerts();
    }

    @Override
    protected void init() {
        super.init();
        int left = frame.screenLeft() + 4;
        int width = frame.screenWidth() - 8;
        int top = appTop();
        nameField = new TextFieldWidget(textRenderer, left, top + 16, width, 12, Text.translatable("tech.blocktech.name"));
        nameField.setMaxLength(TechServer.NAME_LENGTH);
        nameField.setText(name);
        nameField.setChangedListener(text -> name = text);
        if (frame.modern()) {
            nameField.setDrawsBackground(false);
            nameField.setEditableColor(ModernUi.colors().ink());
            nameField.setDimensionsAndPosition(width - 8, 10, left + 4, top + 18);
        }
        addDrawableChild(nameField);
        saveButton = new PixelButton(left, top + 32, width, 14);
        alertsButton = new PixelButton(left, top + 74, width, 14);
        watchButton = new PixelButton(left, top + 92, width, 14);
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected int titleLeftInset() {
        return frame.modern() ? 14 : 0;
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (frame.modern()) ModernIcons.title(ctx, device.camera() ? TechClient.CAMERAS_APP : TechClient.PRINT_APP, titleX(), titleY());
        int left = frame.screenLeft() + 4;
        int width = frame.screenWidth() - 8;
        int top = appTop();
        int accent = device.camera() ? CamerasScreen.ACCENT : PrintScreen.ACCENT;
        boolean sky = frame.modern();
        int muted = sky ? ModernUi.colors().muted() : ScrollingAppScreen.MUTED;
        if (sky) {
            ModernUi.round(ctx, left, top + 15, width, 14, 4, ModernUi.colors().card());
            int focus = ModernUi.dark() ? (device.camera() ? ModernUi.colors().blue() : 0xFFCCA5FC) : accent;
            ModernUi.stroke(ctx, left, top + 15, width, 14, 4, nameField.isFocused() ? focus : ModernUi.colors().line());
            ModernUi.round(ctx, left - 2, top + 49, width + 4, device.camera() ? 23 : 13, 4,
                    device.camera() ? ModernUi.colors().tint() : ModernUi.dark() ? 0xFF32264A : 0xFFEADFFF);
        }
        ctx.drawText(textRenderer, Text.translatable("tech.blocktech.name"), left, top + 5, sky ? ModernUi.colors().ink() : ScrollingAppScreen.TEXT, false);
        saveButton.draw(ctx, textRenderer, Text.translatable("tech.blocktech.save"), accent, mouseX, mouseY);
        ctx.drawText(textRenderer, Text.translatable("tech.blocktech.location", device.where()), left, top + 52,
                muted, false);
        if (device.camera()) {
            ctx.drawText(textRenderer, Text.translatable("tech.blocktech.mount_label",
                    Text.translatable("tech.blocktech.mount_short." + CamerasScreen.mount(device))), left, top + 62, muted, false);
            alertsButton.draw(ctx, textRenderer, Text.translatable(alerts ? "tech.blocktech.alerts_on" : "tech.blocktech.alerts_off"),
                    alerts ? 0xFF2E8B57 : 0xFF4A4A58, mouseX, mouseY);
            watchButton.draw(ctx, textRenderer, Text.translatable("tech.blocktech.watch"), accent, mouseX, mouseY);
            int y = top + 112;
            for (var line : textRenderer.wrapLines(Text.translatable("tech.blocktech.alerts_hint"), width)) {
                ctx.drawText(textRenderer, line, left, y, muted, false);
                y += 10;
            }
        }
        if (status != null) {
            int y = top + (device.camera() ? 150 : 74);
            int ink = statusColor;
            if (sky) {
                ink = statusColor == 0xFF7CDA9A
                        ? (ModernUi.dark() ? 0xFF69E4B7 : 0xFF056D55)
                        : (ModernUi.dark() ? 0xFFFF93A5 : 0xFFB6344A);
            }
            for (var line : textRenderer.wrapLines(status, width)) {
                ctx.drawText(textRenderer, line, left, y, ink, false);
                y += 10;
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (saveButton.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                save();
                return true;
            }
            if (device.camera() && alertsButton.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                toggleAlerts();
                return true;
            }
            if (device.camera() && watchButton.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                List<TechDevice> one = new java.util.ArrayList<>(List.of(device));
                io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.openViewer(new PhoneCameraScreen(this, one, 0));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void save() {
        JsonObject args = new JsonObject();
        args.addProperty("id", device.id());
        args.addProperty("name", name.strip());
        TechClient.request("rename", args).whenComplete((json, error) -> {
            if (error != null) {
                status = TechException.describe(error);
                statusColor = 0xFFE06060;
            } else {
                status = Text.translatable("tech.blocktech.saved");
                statusColor = 0xFF7CDA9A;
                TechClient.refresh();
            }
        });
    }

    private void toggleAlerts() {
        boolean wanted = !alerts;
        JsonObject args = new JsonObject();
        args.addProperty("id", device.id());
        args.addProperty("on", wanted);
        TechClient.request("alerts", args).whenComplete((json, error) -> {
            if (error != null) {
                status = TechException.describe(error);
                statusColor = 0xFFE06060;
            } else {
                alerts = wanted;
                status = null;
                TechClient.refresh();
            }
        });
    }
}
