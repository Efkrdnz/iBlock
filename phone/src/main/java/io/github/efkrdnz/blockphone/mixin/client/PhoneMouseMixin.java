package io.github.efkrdnz.blockphone.mixin.client;

import io.github.efkrdnz.blockphone.client.handheld.HandCursor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.util.math.Smoother;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Route raw input before vanilla updates camera deltas, hotbar or attack/use bindings. */
@Mixin(Mouse.class)
abstract class PhoneMouseMixin {
    @Shadow @Final private MinecraftClient client;
    @Shadow private double x;
    @Shadow private double y;
    @Shadow private double cursorDeltaX;
    @Shadow private double cursorDeltaY;
    @Shadow private boolean hasResolutionChanged;
    @Shadow @Final private Smoother cursorXSmoother;
    @Shadow @Final private Smoother cursorYSmoother;

    @Inject(method = "onCursorPos", at = @At("HEAD"), cancellable = true)
    private void blockphone$point(long window, double nx, double ny, CallbackInfo ci) {
        if (window != client.getWindow().getHandle() || !HandCursor.active()) return;
        if (!hasResolutionChanged) HandCursor.move(nx - x, ny - y);
        hasResolutionChanged = false;
        // Keep GLFW's baseline current so releasing the modifier cannot rotate the camera.
        x = nx;
        y = ny;
        cursorDeltaX = cursorDeltaY = 0;
        ci.cancel();
    }

    @Inject(method = "updateMouse", at = @At("HEAD"), cancellable = true)
    private void blockphone$holdCamera(double dt, CallbackInfo ci) {
        if (!HandCursor.active()) return;
        cursorDeltaX = cursorDeltaY = 0;
        cursorXSmoother.clear();
        cursorYSmoother.clear();
        ci.cancel();
    }

    @Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
    private void blockphone$click(long window, int button, int action, int mods, CallbackInfo ci) {
        if (window == client.getWindow().getHandle() && HandCursor.button(button, action)) ci.cancel();
    }

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void blockphone$wheel(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (window != client.getWindow().getHandle() || !HandCursor.active()) return;
        boolean discrete = client.options.getDiscreteMouseScroll().getValue();
        double speed = client.options.getMouseWheelSensitivity().getValue();
        HandCursor.scroll((discrete ? Math.signum(horizontal) : horizontal) * speed,
                (discrete ? Math.signum(vertical) : vertical) * speed);
        ci.cancel();
    }
}
