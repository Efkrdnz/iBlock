package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blocktech.block.TechBlocks;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;

/** Draws the MinePro strapped on top of each pet that wears one, facing where the pet looks. */
final class PetCamRenderer {
    private static final ItemStack MINE_PRO = new ItemStack(TechBlocks.MINE_PRO);

    private PetCamRenderer() {
    }

    static void register() {
        WorldRenderEvents.AFTER_ENTITIES.register(PetCamRenderer::render);
    }

    private static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || TechClient.petCamIds().isEmpty() || context.consumers() == null) {
            return;
        }
        float tickDelta = context.tickCounter().getTickDelta(false);
        Vec3d cameraPos = context.camera().getPos();
        MatrixStack matrices = context.matrixStack() == null ? new MatrixStack() : context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        for (int id : TechClient.petCamIds()) {
            Entity pet = client.world.getEntityById(id);
            if (pet == null || pet == CameraFeed.following() || pet.isInvisible()) {
                continue; // don't draw the one we're looking out of
            }
            Vec3d at = CameraFeed.petLens(pet, tickDelta).subtract(cameraPos);
            float yaw = CameraFeed.petYaw(pet, tickDelta);
            int light = WorldRenderer.getLightmapCoordinates(client.world, BlockPos.ofFloored(pet.getEyePos()));
            matrices.push();
            matrices.translate(at.x, at.y - 0.03, at.z);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pet.getPitch(tickDelta)));
            matrices.scale(0.6f, 0.6f, 0.6f);
            client.getItemRenderer().renderItem(MINE_PRO, ModelTransformationMode.NONE, light, OverlayTexture.DEFAULT_UV,
                    matrices, consumers, client.world, id);
            matrices.pop();
        }
    }
}
