package io.github.efkrdnz.blockphone.client.camera;

import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * The Camera app on the big phone: the live viewfinder with a button for every setting
 * (flash, filter, sound, upright or sideways, front or back camera, zoom, photo or video)
 * and the shutter. Closing it goes back to the camera on the phone in hand, if it is held.
 */
public class CameraScreen extends PhoneScreen {
    /** The width of the phone in hand's screen, in its pixels. */
    private static final int PHONE_WIDTH = 90;

    private final List<CameraLayout.Hit> hits = new ArrayList<>();
    private float scale = 1;
    private float originX;
    private float originY;
    private int pressedTicks;
    /** A press on the viewfinder: a tap takes the photo, a drag turns to aim. */
    private boolean pressingView;
    private boolean draggedView;
    private double pressX;
    private double pressY;

    public CameraScreen(Screen parent) {
        super(Text.translatable("app.blockphone.camera"), parent);
    }

    @Override
    public void tick() {
        CameraMode.keepOpen();
        if (pressedTicks > 0) {
            pressedTicks--;
        }
    }

    @Override
    protected void init() {
        super.init();
        CameraMode.keepOpen();
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), 0xFF000000);
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // The same screen as on the phone in hand, drawn bigger, with every button clickable.
        hits.clear();
        scale = frame.screenWidth() / (float) PHONE_WIDTH;
        originX = frame.screenLeft();
        originY = frame.contentTop();
        int height = Math.round((frame.screenBottom() - originY) / scale);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(originX, originY, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        CameraLayout.paint(ctx, PHONE_WIDTH, height, pressedTicks > 0, false, hits);
        ctx.getMatrices().pop();
    }

    @Override
    protected void onHomeButton() {
        HandheldPhone.leaveApp();
        super.onHomeButton();
    }

    /** Back to the game when the camera is up on the phone in hand, else back to the phone. */
    @Override
    public void close() {
        if (client != null && HandheldPhone.view() instanceof CameraHandheldView
                && HandheldPhone.isHolding(client.player)) {
            client.setScreen(null);
        } else {
            super.close();
        }
    }

    private void shoot() {
        CameraMode.shutter();
        pressedTicks = 3;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            double x = (mouseX - originX) / scale;
            double y = (mouseY - originY) / scale;
            for (CameraLayout.Hit hit : hits) {
                if (hit.contains(x, y)) {
                    PhoneSounds.click();
                    hit.action().run();
                    return true;
                }
            }
        }
        if ((button == 0 || button == 1) && onViewfinder(mouseX, mouseY)) {
            pressingView = true;
            draggedView = button == 1; // Right-drag only turns.
            pressX = mouseX;
            pressY = mouseY;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean onViewfinder(double mouseX, double mouseY) {
        return mouseX >= frame.screenLeft() && mouseX < frame.screenRight()
                && mouseY >= frame.contentTop() && mouseY < frame.screenBottom();
    }

    /** Dragging on the viewfinder turns the player, as moving the phone would, at the mouse's speed. */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (pressingView && client != null && client.player != null) {
            if (!draggedView && Math.hypot(mouseX - pressX, mouseY - pressY) > 3) {
                draggedView = true;
            }
            if (draggedView) {
                double sensitivity = client.options.getMouseSensitivity().getValue() * 0.6 + 0.2;
                double speed = sensitivity * sensitivity * sensitivity * 8.0 * client.getWindow().getScaleFactor()
                        / CameraMode.zoom();
                // As in the Cameras app: dragging right turns right.
                client.player.changeLookDirection(deltaX * speed, deltaY * speed);
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (pressingView) {
            pressingView = false;
            if (!draggedView && button == 0) {
                shoot();
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        // Smooth for touchpads (small amounts) and wheels alike.
        CameraMode.zoomBy((float) Math.pow(1.2, vertical));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER) {
            shoot();
            return true;
        }
        // Held arrows repeat, zooming smoothly.
        if (keyCode == GLFW.GLFW_KEY_UP) {
            CameraMode.zoomBy(1.12F);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN) {
            CameraMode.zoomBy(1 / 1.12F);
            return true;
        }
        if (CameraMode.selfieKey.matchesKey(keyCode, scanCode)) {
            CameraMode.toggleSelfie();
        } else if (CameraMode.filterKey.matchesKey(keyCode, scanCode)) {
            CameraMode.nextFilter();
        } else if (CameraMode.modeKey.matchesKey(keyCode, scanCode)) {
            CameraMode.setVideoMode(!CameraMode.isVideoMode());
        } else if (CameraMode.flashKey.matchesKey(keyCode, scanCode)) {
            CameraMode.nextFlash();
        } else if (CameraMode.micKey.matchesKey(keyCode, scanCode)) {
            CameraMode.nextSound();
        } else if (CameraMode.rotateKey.matchesKey(keyCode, scanCode)) {
            CameraMode.rotate();
        } else if (CameraMode.galleryKey.matchesKey(keyCode, scanCode)) {
            CameraMode.openGallery(client);
        } else {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        return true;
    }
}
