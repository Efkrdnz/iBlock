package io.github.efkrdnz.blockphone.client.handheld;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.ScreenImage;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.screen.PhoneFrame;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.Window;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import io.github.efkrdnz.blockphone.client.screen.LandscapeGameScreen;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import io.github.efkrdnz.blockphone.client.api.PhoneAim;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;

/**
 * Draws the phone in first person as a small 3D slab with the live screen texture on
 * its face. Held low at the side like a map in one hand; raised in front of the
 * player when the phone is in use.
 */
public final class HandheldPhoneRenderer {
    /** Body colours, one 4x4 block each: bezel, edge, back, glass black. */
    private static final Identifier BODY = BlockPhone.id("textures/entity/phone_body.png");
    private static final Identifier WHITE = Identifier.ofVanilla("textures/misc/white.png");

    // Model, in screen pixels: the screen is WIDTH x HEIGHT, the body adds bezels around it.
    private static final float SIDE = 5;
    private static final float TOP = 12;
    private static final float BOTTOM = 14;
    private static final float DEPTH = 7;
    /** World size of one screen pixel. */
    private static final float PIXEL = 0.0023F;

    // The arm holding the phone: how far out to the side and how low the hand is (in phone widths
    // and heights), how thin the arm is front to back, how it leans, and its size.
    private static final float ARM_SIDE = 0.34F;
    private static final float ARM_LOW = 0.3F;
    private static final float ARM_THIN = 0.5F;
    private static final float ARM_LEAN_OUT = 30.0F;
    private static final float ARM_LEAN_BACK = 12.0F;
    private static final float ARM_SCALE = 0.7F;

    private HandheldPhoneRenderer() {
    }

    /** Anchor the lower glass edge on the palm. Vanilla already mirrors the hand position. */
    public static void thirdPerson(LivingEntity holder, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        matrices.push();
        // Lift the grip slightly from the fingertips and compensate for the arm raising to read.
        matrices.translate(0, 0, 0.04F);
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(OtherPhones.isUp(holder) ? -165F : -138F));
        matrices.scale(0.0026F, 0.0026F, 0.0026F);
        if (PhoneAppearance.modern()) {
            SkyPhoneModel.thirdPerson(matrices, consumers, light);
        } else {
            float w = HandheldScreenTexture.WIDTH + 2 * SIDE;
            float h = HandheldScreenTexture.HEIGHT + TOP + BOTTOM;
            matrices.translate(-w / 2, -h, 0);
            VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(BODY));
            drawBody(matrices, vc, light, w, h);
            // Idle glass only. The local player's live screen is private.
            box(vc, matrices.peek(), SIDE, TOP, -0.2F, w - SIDE, h - BOTTOM, -0.2F, 3, light, 0, 0, -1);
        }
        matrices.pop();
    }

    public static void render(AbstractClientPlayerEntity player, float tickDelta, Hand hand, float swingProgress,
                              float equipProgress, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        Arm arm = hand == Hand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == Arm.RIGHT ? 1.0F : -1.0F;
        boolean active = hand == HandheldPhone.activeHand(player);
        float raise = active ? HandheldPhone.raiseAmount(tickDelta) : 0.0F;
        // Sideways, for watching: nearer the middle and a little closer, turned less.
        float turn = active ? HandheldPhone.turnAmount(tickDelta) * raise : 0.0F;

        // Up at the face for the big phone screen: facing the eyes, its screen exactly where
        // that screen is drawn.
        float lift = active ? HandheldPhone.liftAmount(tickDelta) : 0.0F;
        boolean game = active && MinecraftClient.getInstance().currentScreen instanceof LandscapeGameScreen
                && HandheldPhone.canLift();
        if (game) lift = 1;
        turn *= 1 - lift;
        PhoneFrame rotatedFrame = active && MinecraftClient.getInstance().currentScreen
                instanceof io.github.efkrdnz.blockphone.client.screen.PhoneScreen phone
                && phone.frame() != null && phone.frame().landscape() ? phone.frame() : null;
        float keep = 1 - lift;

        matrices.push();
        // Lowered: at the side like a map in one hand. Raised: up and to the side of the
        // holding hand, turned a little towards the eyes, leaving the middle of the view clear.
        float x = MathHelper.lerp(turn, MathHelper.lerp(raise, side * 0.42F, side * 0.29F), side * 0.17F);
        float y = MathHelper.lerp(turn, MathHelper.lerp(raise, -0.22F, -0.09F), -0.06F) + equipProgress * -0.9F;
        float z = MathHelper.lerp(turn, MathHelper.lerp(raise, -0.78F, -0.47F), -0.44F);

        // Swing, like the map.
        float swing = MathHelper.sin(MathHelper.sqrt(swingProgress) * (float) Math.PI) * keep;
        x += side * -0.3F * swing;
        y += (0.2F * MathHelper.sin(MathHelper.sqrt(swingProgress) * (float) (Math.PI * 2)) - 0.2F * swing) * keep;
        float pitch = MathHelper.lerp(raise, -28.0F, -4.0F) + swing * -30.0F;
        float yaw = side * MathHelper.lerp(turn, MathHelper.lerp(raise, -12.0F, -14.0F), -6.0F);
        float roll = side * MathHelper.lerp(turn, MathHelper.lerp(raise, -6.0F, -2.0F), 0.0F);
        // Pointing it at something: the arm reaches out and down, the phone's top towards the point.
        float aim = active ? PhoneAim.amount(player, tickDelta) * keep * (1 - turn) : 0.0F;
        Vec3d aimPoint = aim > 0 ? PhoneAim.point(player) : null;
        if (aimPoint != null) {
            float[] rel = PhoneAim.relative(player, aimPoint, tickDelta, false);
            float relYaw = MathHelper.clamp(rel[0], -35.0F, 35.0F) * MathHelper.RADIANS_PER_DEGREE;
            float relPitch = MathHelper.clamp(rel[1], -30.0F, 30.0F) * MathHelper.RADIANS_PER_DEGREE;
            // Busy thumbs: a small, quick tremble while it works.
            float time = (player.age + tickDelta) * 0.9F;
            float tap = MathHelper.sin(time * 2.3F) * MathHelper.sin(time * 0.7F) * 0.004F;
            float ax = side * 0.3F + MathHelper.sin(relYaw) * 0.35F;
            float ay = -0.3F - MathHelper.sin(relPitch) * 0.3F + tap;
            float az = -0.78F;
            x = MathHelper.lerp(aim, x, ax);
            y = MathHelper.lerp(aim, y, ay);
            z = MathHelper.lerp(aim, z, az);
            pitch = MathHelper.lerp(aim, pitch, -48.0F + relPitch * MathHelper.DEGREES_PER_RADIAN * 0.5F);
            yaw = MathHelper.lerp(aim, yaw, -relYaw * MathHelper.DEGREES_PER_RADIAN * 0.8F);
            roll = MathHelper.lerp(aim, roll, side * -4.0F);
        }
        // A slight local approach for the pointer, independent of the eye projection and full lift.
        if (active) {
            float near = HandCursor.POSITION.approach(tickDelta) * raise * (1 - aim) * keep;
            x *= 1 - near * 0.32F;
            y += near * 0.042F;
            z += near * 0.06F;
            yaw *= 1 - near * 0.6F;
            pitch *= 1 - near * 0.6F;
            roll *= 1 - near * 0.6F;
        }
        if (lift > 0) {
            float[] up = liftedCenter(rotatedFrame);
            x = MathHelper.lerp(lift, x, up[0]);
            y = MathHelper.lerp(lift, y, up[1]);
            z = MathHelper.lerp(lift, z, up[2]);
            pitch *= keep;
            yaw *= keep;
            roll *= keep;
        }
        matrices.translate(x, y, z);
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitch));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(roll));
        // The hand holding it, behind the phone, in the phone's own space so it goes where the phone goes.
        renderArm(player, arm, side, matrices, consumers, light);

        // Map-style space: x to the right, y down, -z towards the camera.
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0F));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180.0F));
        matrices.scale(PIXEL, PIXEL, PIXEL);
        boolean modern = PhoneAppearance.modern();
        float shortAxis = modern ? SkyPhoneModel.WIDTH_SCALE : 1F;
        if (rotatedFrame != null) {
            turn = 1;
            shortAxis = (rotatedFrame.screenBottom() - rotatedFrame.screenTop()) * HandheldScreenTexture.HEIGHT
                    / (float) (rotatedFrame.screenWidth() * HandheldScreenTexture.WIDTH);
        } else if (modern && lift > 0) {
            // liftedCenter fits height. Match the responsive Sky frame's width separately.
            Window window = MinecraftClient.getInstance().getWindow();
            PhoneFrame frame = PhoneFrame.lifted(window.getScaledWidth(), window.getScaledHeight());
            float ratio = frame.screenWidth() * HandheldScreenTexture.HEIGHT
                    / (float) ((frame.screenBottom() - frame.screenTop()) * HandheldScreenTexture.WIDTH);
            shortAxis = MathHelper.lerp(lift, shortAxis, ratio);
        }
        // Turned sideways with its top to the left.
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-90.0F * turn));
        // Scale the shell, glass and pointer together in portrait coordinates.
        if (modern) matrices.scale(shortAxis, 1F, 1F);
        float bodyW = HandheldScreenTexture.WIDTH + 2 * SIDE;
        float bodyH = HandheldScreenTexture.HEIGHT + TOP + BOTTOM;
        matrices.translate(-bodyW / 2, -bodyH / 2, 0);

        if (modern) {
            SkyPhoneModel.body(matrices, consumers, light, lift >= 1F);
        } else {
            drawBody(matrices, consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(BODY)), light, bodyW, bodyH);
        }
        // The lifted practice child paints its own glass, leaving the parent mirror intact.
        if (game) {
            matrices.pop();
            return;
        }
        ScreenImage image = active && !HandheldPhone.aimPainted() ? HandheldPhone.screenImage() : null;
        // Sky live views cover the whole display. A second black plane would darken the antialiased edge.
        if (!modern || image == null || !image.texture().equals(io.github.efkrdnz.blockphone.client.api.LiveHandheldView.TEXTURE)) {
            VertexConsumer panel = consumers.getBuffer(RenderLayer.getText(HandheldScreenTexture.ID));
            if (modern) {
                SkyGlass.draw(matrices, panel, HandheldScreenTexture.WIDTH, HandheldScreenTexture.HEIGHT,
                        -0.4F, false, true, false);
            } else {
                drawScreen(matrices, panel);
            }
        }
        if (image != null) {
            VertexConsumer vc = consumers.getBuffer(RenderLayer.getText(image.texture()));
            if (modern) {
                boolean rotated = HandheldPhone.isLandscape();
                float width = rotated ? image.height() : image.width();
                float height = rotated ? image.width() : image.height();
                float scale = Math.min(HandheldScreenTexture.WIDTH / width, HandheldScreenTexture.HEIGHT / height);
                SkyGlass.draw(matrices, vc, width * scale, height * scale, -0.45F, rotated, image.bottomUp(), false);
            } else if (HandheldPhone.isLandscape()) {
                drawImage(matrices, vc, image);
            } else {
                drawUpright(matrices, vc, image);
            }
        }
        if (active && HandCursor.active()) {
            // The cursor and screen share the same model matrix at every point of the approach.
            HandPointer pointer = HandCursor.POSITION;
            Matrix4f m = matrices.peek().getPositionMatrix();
            if (modern) {
                SkyGlass.pointer(consumers.getBuffer(RenderLayer.getText(ModernIcons.atlas())), m, pointer);
            } else {
                VertexConsumer dot = consumers.getBuffer(RenderLayer.getText(WHITE));
                dotLayer(dot, m, pointer.modelX(), pointer.modelY(), -0.55F, 2.3F, 0xFF14203B);
                dotLayer(dot, m, pointer.modelX(), pointer.modelY(), -0.61F, 1.45F, 0xFFFFFFFF);
            }
        }
        matrices.pop();
    }

    private static void dotLayer(VertexConsumer vc, Matrix4f m, float x, float y, float z, float r, int color) {
        // Two short strips give the dot a round outline even at low GUI resolutions.
        for (int i = 0; i < 2; i++) {
            float rx = i == 0 ? r : r * 0.6F;
            float ry = i == 0 ? r * 0.6F : r;
            float l = SIDE + Math.max(0, x - rx), t = TOP + Math.max(0, y - ry);
            float right = SIDE + Math.min(HandheldScreenTexture.WIDTH, x + rx);
            float bottom = TOP + Math.min(HandheldScreenTexture.HEIGHT, y + ry);
            int full = LightmapTextureManager.MAX_LIGHT_COORDINATE;
            vc.vertex(m, l, bottom, z).color(color).texture(0, 1).light(full);
            vc.vertex(m, right, bottom, z).color(color).texture(1, 1).light(full);
            vc.vertex(m, right, t, z).color(color).texture(1, 0).light(full);
            vc.vertex(m, l, t, z).color(color).texture(0, 0).light(full);
        }
    }

    /**
     * Where the middle of the phone goes, up at the face: from the hand's projection (set up just
     * before the hand is drawn), so the phone's screen covers the big phone screen exactly,
     * whatever the field of view, window size and GUI scale.
     */
    private static float[] liftedCenter(PhoneFrame rotatedFrame) {
        MinecraftClient client = MinecraftClient.getInstance();
        Window window = client.getWindow();
        PhoneFrame frame = PhoneFrame.lifted(window.getScaledWidth(), window.getScaledHeight());
        double scale = window.getScaleFactor();
        float fbW = window.getFramebufferWidth();
        float fbH = window.getFramebufferHeight();
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        if (rotatedFrame != null) frame = rotatedFrame;
        float screenH = frame.landscape() ? frame.screenWidth() : frame.screenBottom() - frame.screenTop();
        // Distance at which the screen, HEIGHT pixels tall, covers screenH GUI pixels.
        float ndcHeight = (float) (2 * screenH * scale / fbH);
        float d = HandheldScreenTexture.HEIGHT * PIXEL * projection.m11() / ndcHeight;
        float cx = (frame.screenLeft() + frame.screenRight()) / 2F;
        float cy = (frame.screenTop() + frame.screenBottom()) / 2F;
        float ndcX = (float) (2 * cx * scale / fbW - 1);
        float ndcY = (float) (1 - 2 * cy * scale / fbH);
        float sx = ndcX * d / projection.m00();
        float sy = ndcY * d / projection.m11();
        // The screen's middle sits (BOTTOM - TOP) / 2 pixels above the phone's, and just in front of it.
        if (frame.landscape()) return new float[] {sx + (BOTTOM - TOP) / 2 * PIXEL, sy, -d - 0.4F * PIXEL};
        return new float[] {sx, sy - (BOTTOM - TOP) / 2 * PIXEL, -d - 0.4F * PIXEL};
    }

    /**
     * The player's own arm, holding the phone from below: the hand behind its lower half, the
     * forearm going down out of view. Drawn in the phone's space (its middle at the origin,
     * facing +z), wholly behind the phone's back so the phone is always in front of it.
     */
    private static void renderArm(AbstractClientPlayerEntity player, Arm arm, float side,
                                  MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        if (player.isInvisible() || !(MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(player)
                instanceof PlayerEntityRenderer renderer)) {
            return;
        }
        float bodyW = (HandheldScreenTexture.WIDTH + 2 * SIDE) * PIXEL;
        float bodyH = (HandheldScreenTexture.HEIGHT + TOP + BOTTOM) * PIXEL;
        // Far enough behind that the arm's front, leaning towards the eyes as it goes down, stays
        // behind the phone's back all the way to the phone's bottom edge.
        float halfDepth = 2 / 16F * ARM_SCALE * ARM_THIN;
        float drop = bodyH * (0.5F - ARM_LOW);
        float behind = DEPTH * PIXEL + halfDepth + drop * MathHelper.sin(ARM_LEAN_BACK * MathHelper.RADIANS_PER_DEGREE)
                / MathHelper.cos(ARM_LEAN_BACK * MathHelper.RADIANS_PER_DEGREE) + 0.012F;
        matrices.push();
        // The hand: behind the phone, low and towards the holding side.
        matrices.translate(side * bodyW * ARM_SIDE, -bodyH * ARM_LOW, -behind);
        // The arm leans back towards the viewer and out to its side as it goes down.
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * ARM_LEAN_OUT));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-ARM_LEAN_BACK));
        // Thinner front to back than the real arm: only its front shows, and it stays behind the phone.
        matrices.scale(ARM_SCALE, ARM_SCALE, ARM_SCALE * ARM_THIN);
        // The arm model hangs from the shoulder at (+-5, 2) model pixels, 12 long: put its hand end here.
        matrices.translate(side * 6 / 16F, -11 / 16F, 0);
        if (arm == Arm.RIGHT) {
            renderer.renderRightArm(matrices, consumers, light, player);
        } else {
            renderer.renderLeftArm(matrices, consumers, light, player);
        }
        matrices.pop();
    }

    private static void drawBody(MatrixStack matrices, VertexConsumer vc, int light, float w, float h) {
        MatrixStack.Entry entry = matrices.peek();
        // Front bezel, back and four edges.
        box(vc, entry, 0, 0, 0, w, h, 0, 0, light, 0, 0, -1);
        box(vc, entry, 0, 0, DEPTH, w, h, DEPTH, 2, light, 0, 0, 1);
        quad(vc, entry, 0, 0, 0, w, 0, 0, w, 0, DEPTH, 0, 0, DEPTH, 1, light, 0, -1, 0);
        quad(vc, entry, 0, h, 0, w, h, 0, w, h, DEPTH, 0, h, DEPTH, 1, light, 0, 1, 0);
        quad(vc, entry, 0, 0, 0, 0, h, 0, 0, h, DEPTH, 0, 0, DEPTH, 1, light, -1, 0, 0);
        quad(vc, entry, w, 0, 0, w, h, 0, w, h, DEPTH, w, 0, DEPTH, 1, light, 1, 0, 0);

        // Speaker slot, front camera and home button, just in front of the bezel.
        float mid = w / 2;
        box(vc, entry, mid - 10, 4.5F, -0.2F, mid + 10, 6.5F, -0.2F, 3, light, 0, 0, -1);
        box(vc, entry, mid + 14, 4, -0.2F, mid + 17, 7, -0.2F, 3, light, 0, 0, -1);
        float hy = h - BOTTOM / 2;
        box(vc, entry, mid - 4, hy - 4, -0.2F, mid + 4, hy + 4, -0.2F, 3, light, 0, 0, -1);
        box(vc, entry, mid - 3, hy - 3, -0.3F, mid + 3, hy + 3, -0.3F, 1, light, 0, 0, -1);
        // Black edge around the glass.
        box(vc, entry, SIDE - 1, TOP - 1, -0.1F, w - SIDE + 1, h - BOTTOM + 1, -0.1F, 3, light, 0, 0, -1);
    }

    private static void drawScreen(MatrixStack matrices, VertexConsumer vc) {
        Matrix4f m = matrices.peek().getPositionMatrix();
        float x1 = SIDE;
        float y1 = TOP;
        float x2 = SIDE + HandheldScreenTexture.WIDTH;
        float y2 = TOP + HandheldScreenTexture.HEIGHT;
        float z = -0.4F;
        int full = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        // Frame buffer textures are stored bottom-up, so the top of the screen is v = 1.
        vc.vertex(m, x1, y2, z).color(-1).texture(0, 0).light(full);
        vc.vertex(m, x2, y2, z).color(-1).texture(1, 0).light(full);
        vc.vertex(m, x2, y1, z).color(-1).texture(1, 1).light(full);
        vc.vertex(m, x1, y1, z).color(-1).texture(0, 1).light(full);
    }

    /**
     * A sideways picture fitted inside the screen. In the phone's own (upright) pixels, a point
     * (lx, ly) of the wide picture area sits at x = WIDTH - ly, y = lx.
     */
    private static void drawImage(MatrixStack matrices, VertexConsumer vc, ScreenImage image) {
        Matrix4f m = matrices.peek().getPositionMatrix();
        float areaW = HandheldScreenTexture.HEIGHT;
        float areaH = HandheldScreenTexture.WIDTH;
        float scale = Math.min(areaW / image.width(), areaH / image.height());
        float w = image.width() * scale;
        float h = image.height() * scale;
        float l = (areaW - w) / 2;
        float t = (areaH - h) / 2;
        float z = -0.45F;
        int full = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        // v of the picture's top and bottom rows: a frame buffer's run from the bottom up.
        float top = image.bottomUp() ? 1 : 0;
        float bottom = 1 - top;
        // Corners of the picture: top left, bottom left, bottom right, top right.
        vc.vertex(m, SIDE + areaH - t, TOP + l, z).color(-1).texture(0, top).light(full);
        vc.vertex(m, SIDE + areaH - (t + h), TOP + l, z).color(-1).texture(0, bottom).light(full);
        vc.vertex(m, SIDE + areaH - (t + h), TOP + l + w, z).color(-1).texture(1, bottom).light(full);
        vc.vertex(m, SIDE + areaH - t, TOP + l + w, z).color(-1).texture(1, top).light(full);
    }

    /** A picture fitted inside the upright screen, over the whole of it (no status bar). */
    private static void drawUpright(MatrixStack matrices, VertexConsumer vc, ScreenImage image) {
        Matrix4f m = matrices.peek().getPositionMatrix();
        float areaW = HandheldScreenTexture.WIDTH;
        float areaH = HandheldScreenTexture.HEIGHT;
        float scale = Math.min(areaW / image.width(), areaH / image.height());
        float w = image.width() * scale;
        float h = image.height() * scale;
        float x1 = SIDE + (areaW - w) / 2;
        float y1 = TOP + (areaH - h) / 2;
        float z = -0.45F;
        int full = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        // v of the picture's top and bottom rows: a frame buffer's run from the bottom up.
        float top = image.bottomUp() ? 1 : 0;
        float bottom = 1 - top;
        // Same winding as the screen: bottom left, bottom right, top right, top left.
        vc.vertex(m, x1, y1 + h, z).color(-1).texture(0, bottom).light(full);
        vc.vertex(m, x1 + w, y1 + h, z).color(-1).texture(1, bottom).light(full);
        vc.vertex(m, x1 + w, y1, z).color(-1).texture(1, top).light(full);
        vc.vertex(m, x1, y1, z).color(-1).texture(0, top).light(full);
    }

    /** A flat rectangle at a fixed depth, using colour block {@code color} of the body texture. */
    private static void box(VertexConsumer vc, MatrixStack.Entry e, float x1, float y1, float z1, float x2, float y2, float z2,
                            int color, int light, float nx, float ny, float nz) {
        quad(vc, e, x1, y2, z1, x2, y2, z1, x2, y1, z2, x1, y1, z2, color, light, nx, ny, nz);
    }

    private static void quad(VertexConsumer vc, MatrixStack.Entry e,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             int color, int light, float nx, float ny, float nz) {
        // Sample the middle of the colour's 4x4 block so the face is one flat colour.
        float u = (color * 4 + 2) / 16.0F;
        float v = 2 / 16.0F;
        vertex(vc, e, ax, ay, az, u, v, light, nx, ny, nz);
        vertex(vc, e, bx, by, bz, u, v, light, nx, ny, nz);
        vertex(vc, e, cx, cy, cz, u, v, light, nx, ny, nz);
        vertex(vc, e, dx, dy, dz, u, v, light, nx, ny, nz);
    }

    private static void vertex(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float z, float u, float v,
                               int light, float nx, float ny, float nz) {
        vc.vertex(e.getPositionMatrix(), x, y, z).color(-1).texture(u, v).overlay(OverlayTexture.DEFAULT_UV)
                .light(light).normal(e, nx, ny, nz);
    }
}
