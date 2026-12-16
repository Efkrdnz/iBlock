package io.github.efkrdnz.blockphone.client.maps;

import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Saves where the player stands: a name and a pin colour. */
public class SavePlaceScreen extends AppScreen {
    private static int nextColor;

    private TextFieldWidget name;
    private String text = "";
    private int color = nextColor;
    private PixelButton save;
    private int x;
    private int y;
    private int z;
    private String dimension = "";

    public SavePlaceScreen(Screen parent) {
        super(Text.translatable("maps.blockphone.save_place"), parent, MapScreen.ACCENT);
        ClientPlayerEntity player = net.minecraft.client.MinecraftClient.getInstance().player;
        if (player != null) {
            x = player.getBlockX();
            y = player.getBlockY();
            z = player.getBlockZ();
            dimension = player.getWorld().getRegistryKey().getValue().toString();
            text = Text.translatable("maps.blockphone.default_name", Places.all().size() + 1).getString();
        }
    }

    /** Saving a spot that is not where you stand, such as one shared in a message. */
    public SavePlaceScreen(Screen parent, int x, int y, int z) {
        this(parent);
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override
    protected void init() {
        super.init();
        name = new TextFieldWidget(textRenderer, frame.screenLeft() + 4, appTop() + 16, frame.screenWidth() - 8, 12,
                Text.translatable("maps.blockphone.name"));
        name.setMaxLength(32);
        name.setText(text);
        name.setChangedListener(value -> text = value);
        addDrawableChild(name);
        setInitialFocus(name);
        save = new PixelButton(frame.screenLeft() + 4, appTop() + 82, frame.screenWidth() - 8, 13);
    }

    private int swatchX(int i) {
        int size = (frame.screenWidth() - 8) / Places.COLORS.length;
        return frame.screenLeft() + 4 + i * size;
    }

    private int swatchSize() {
        return (frame.screenWidth() - 8) / Places.COLORS.length - 2;
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int left = frame.screenLeft() + 4;
        ctx.drawText(textRenderer, Text.translatable("maps.blockphone.name"), left, appTop() + 5, 0xFF9090A0, false);
        ctx.drawText(textRenderer, Text.translatable("maps.blockphone.colour"), left, appTop() + 34, 0xFF9090A0, false);
        int size = swatchSize();
        for (int i = 0; i < Places.COLORS.length; i++) {
            int sx = swatchX(i);
            int sy = appTop() + 45;
            ctx.fill(sx, sy, sx + size, sy + size, i == color ? 0xFFFFFFFF : 0xFF0B0B10);
            ctx.fill(sx + 1, sy + 1, sx + size - 1, sy + size - 1, Places.COLORS[i]);
        }
        ctx.drawText(textRenderer, x + " " + y + " " + z, left, appTop() + 49 + size, 0xFFFFFFFF, false);
        save.draw(ctx, textRenderer, Text.translatable("maps.blockphone.save"), MapScreen.ACCENT, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int size = swatchSize();
            for (int i = 0; i < Places.COLORS.length; i++) {
                int sx = swatchX(i);
                int sy = appTop() + 45;
                if (mouseX >= sx && mouseX < sx + size && mouseY >= sy && mouseY < sy + size) {
                    PhoneSounds.click();
                    color = i;
                    return true;
                }
            }
            if (save.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                save();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && name.isFocused()) {
            save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void save() {
        if (dimension.isEmpty()) {
            return;
        }
        String placeName = text.trim().isEmpty() ? Text.translatable("maps.blockphone.default_name", Places.all().size() + 1).getString() : text.trim();
        Places.add(new Places.Place(placeName, x, y, z, dimension, Places.COLORS[color]));
        nextColor = (color + 1) % Places.COLORS.length;
        close();
    }
}
