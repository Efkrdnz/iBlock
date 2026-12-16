package io.github.efkrdnz.blockcasino.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The blackjack dealer: a villager in the librarian's red cap, drawn from the vanilla villager
 * textures on {@link DealerModel}, whose arms move on their own. Its dealing hand reaches to the
 * shoe, flicks each card towards its place and turns the hole card over; between cards both
 * hands rest on the table. The head follows the cards and shakes when the player wins.
 *
 * <p>It is drawn in two passes: {@link #drawBody} before the table, so the table hides the legs,
 * and {@link #drawArms} after it, so the hands lie on the felt. The hands aim by searching for
 * the arm angles whose hand lands nearest the point asked for, on the same transforms used to
 * draw, so where a hand appears is where the cards come from.
 */
final class Dealer {
    private static final Identifier[] LAYERS = {
            Identifier.ofVanilla("textures/entity/villager/villager.png"),
            Identifier.ofVanilla("textures/entity/villager/type/plains.png"),
            Identifier.ofVanilla("textures/entity/villager/profession/librarian.png"),
            Identifier.ofVanilla("textures/entity/villager/profession_level/stone.png"),
    };
    /** Model pixels from the top of the hat to the feet. */
    private static final float MODEL_HEIGHT = 34;
    /** Seen a little from above, like the table. */
    private static final float TILT = 22 * MathHelper.RADIANS_PER_DEGREE;
    private static final float BODY_Z = 60;
    private static final float ARMS_Z = 200;

    private final DealerModel model = new DealerModel();
    private final float x;
    private final float feet;
    /** Canvas pixels per block. */
    private final float scale;

    private final Arm dealing;
    private final Arm resting;
    private float headYaw;
    private float headPitch;
    private float headYawTarget;
    private float headPitchTarget;
    private int shakeTicks;
    private int age;
    private long lastFrame = -1;

    /** One arm: its angles now, and the angles it is moving to. */
    private final class Arm {
        final boolean right;
        float pitch = -1.2f;
        float yaw;
        float targetPitch = -1.2f;
        float targetYaw;
        float aimX = Float.NaN;
        float aimY = Float.NaN;

        Arm(boolean right) {
            this.right = right;
        }

        void aim(float tx, float ty) {
            if (tx == aimX && ty == aimY) {
                return;
            }
            aimX = tx;
            aimY = ty;
            float bestPitch = targetPitch;
            float bestYaw = targetYaw;
            float best = Float.MAX_VALUE;
            // Forward only (pitch below zero), and not swung far behind the body.
            for (float p = -2.4f; p <= -0.4f; p += 0.08f) {
                for (float y = -1.3f; y <= 1.3f; y += 0.08f) {
                    Vector3f hand = handAt(right, p, y);
                    float d = (hand.x - tx) * (hand.x - tx) + (hand.y - ty) * (hand.y - ty)
                            // A little preference for a natural, lower arm when several reach.
                            + 0.4f * p * p;
                    if (d < best) {
                        best = d;
                        bestPitch = p;
                        bestYaw = y;
                    }
                }
            }
            targetPitch = bestPitch;
            targetYaw = bestYaw;
        }

        void step(float k) {
            pitch += (targetPitch - pitch) * k;
            yaw += (targetYaw - yaw) * k;
        }
    }

    /**
     * @param x      the canvas x of the dealer's middle
     * @param feet   the canvas y of its feet (behind the table)
     * @param height its height from feet to the top of the hat, in canvas pixels
     */
    Dealer(float x, float feet, float height) {
        this.x = x;
        this.feet = feet;
        this.scale = height / (MODEL_HEIGHT / 16f);
        // The arm on the right of the screen is the villager's left; it deals from the shoe there.
        this.dealing = new Arm(false);
        this.resting = new Arm(true);
    }

    // ---- what it does ----

    /** Looks towards a point: {@code side} from -1 (far left) to 1 (far right), {@code down} 0 to 1. */
    void lookAt(float side, float down) {
        headYawTarget = -MathHelper.clamp(side, -1, 1) * 0.65f;
        headPitchTarget = 0.05f + MathHelper.clamp(down, 0, 1) * 0.55f;
    }

    /** Moves the dealing hand to a point on the canvas (as near as the arm reaches). */
    void reach(float tx, float ty) {
        dealing.aim(tx, ty);
    }

    /** Both hands back on the edge of the table, either side of the dealer. */
    void rest(float tableY) {
        dealing.aim(x + 15, tableY + 10);
        resting.aim(x - 15, tableY + 10);
    }

    /** Puts the other hand down on the table edge, whatever the dealing hand does. */
    void restOtherHand(float tableY) {
        resting.aim(x - 15, tableY + 10);
    }

    /** Shakes its head "no", as villagers do. */
    void shakeHead() {
        shakeTicks = 30;
    }

    void tick() {
        age++;
        if (shakeTicks > 0) {
            shakeTicks--;
        }
    }

    /** Where the dealing hand is on the canvas now. */
    float[] hand() {
        Vector3f hand = handAt(dealing.right, dealing.pitch, dealing.yaw);
        return new float[] {hand.x, hand.y};
    }

    // ---- drawing ----

    /** Head and body, to be drawn before the table. */
    void drawBody(DrawContext ctx, float delta) {
        animate(delta);
        draw(ctx, BODY_Z, false);
    }

    /** The arms, to be drawn after the table. */
    void drawArms(DrawContext ctx) {
        draw(ctx, ARMS_Z, true);
    }

    private void animate(float delta) {
        long now = Util.getMeasuringTimeMs();
        float dt = lastFrame < 0 ? 1 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float armK = 1 - (float) Math.exp(-dt * 22);
        float headK = 1 - (float) Math.exp(-dt * 10);
        dealing.step(armK);
        resting.step(armK);
        headYaw += (headYawTarget - headYaw) * headK;
        headPitch += (headPitchTarget - headPitch) * headK;
        float t = age + delta;
        model.head.yaw = headYaw + MathHelper.sin(t * 0.05f) * 0.05f;
        model.head.pitch = headPitch;
        model.head.roll = 0;
        if (shakeTicks > 0) {
            // As vanilla villagers do when they refuse a trade.
            model.head.roll = 0.3f * MathHelper.sin(0.45f * t);
            model.head.pitch = 0.4f;
        }
        pose(model.rightArm, resting.right ? resting : dealing);
        pose(model.leftArm, resting.right ? dealing : resting);
        // Breathing.
        model.body.pivotY = MathHelper.sin(t * 0.08f) * 0.15f;
    }

    private static void pose(net.minecraft.client.model.ModelPart part, Arm arm) {
        part.pitch = arm.pitch;
        part.yaw = arm.yaw;
        part.roll = 0;
    }

    private void draw(DrawContext ctx, float z, boolean arms) {
        MatrixStack matrices = ctx.getMatrices();
        matrices.push();
        matrices.translate(0, 0, z);
        place(matrices);
        DiffuseLighting.method_34742();
        VertexConsumerProvider.Immediate buffers = ctx.getVertexConsumers();
        for (int i = 0; i < LAYERS.length; i++) {
            var buffer = buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(LAYERS[i]));
            int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
            int overlay = OverlayTexture.DEFAULT_UV;
            if (arms) {
                // Bare hands: only the skin layer, the clothes would cover them.
                model.rightHand.visible = i == 0;
                model.leftHand.visible = i == 0;
                model.rightArm.render(matrices, buffer, light, overlay);
                model.leftArm.render(matrices, buffer, light, overlay);
            } else {
                model.head.render(matrices, buffer, light, overlay);
                model.body.render(matrices, buffer, light, overlay);
            }
        }
        ctx.draw();
        DiffuseLighting.enableGuiDepthLighting();
        matrices.pop();
    }

    /** From model pixels (y down, feet at 24, front towards -z) to the canvas, seen a little from above. */
    private void place(MatrixStack matrices) {
        matrices.translate(x, feet, 0);
        matrices.scale(scale, scale, -scale);
        matrices.translate(0, -24 / 16f, 0);
        // Tip forward around the chest, which stays where it is.
        matrices.translate(0, 8 / 16f, 0);
        matrices.multiply(new Quaternionf().rotationX(TILT));
        matrices.translate(0, -8 / 16f, 0);
    }

    /** Where a hand would be on the canvas with these arm angles. */
    private Vector3f handAt(boolean right, float pitch, float yaw) {
        MatrixStack matrices = new MatrixStack();
        place(matrices);
        matrices.translate((right ? -DealerModel.SHOULDER_X : DealerModel.SHOULDER_X) / 16f, DealerModel.SHOULDER_Y / 16f, 0);
        matrices.multiply(new Quaternionf().rotationZYX(0, yaw, pitch));
        return matrices.peek().getPositionMatrix().transformPosition(new Vector3f(0, DealerModel.ARM_LENGTH / 16f, 0));
    }
}
