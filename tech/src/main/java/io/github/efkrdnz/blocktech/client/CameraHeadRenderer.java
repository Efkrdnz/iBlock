package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blocktech.BlockTech;
import io.github.efkrdnz.blocktech.block.SecurityCameraBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.TexturedRenderLayers;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/**
 * Draws a security camera's head, turned the way it is aimed. The bracket it hangs from is the
 * block's normal model; the head is a separate model, turned around the block's centre.
 */
public class CameraHeadRenderer implements BlockEntityRenderer<SecurityCameraBlockEntity> {
    public static final Identifier HEAD_MODEL = BlockTech.id("block/security_camera_head");

    public CameraHeadRenderer(BlockEntityRendererFactory.Context context) {
    }

    @Override
    public void render(SecurityCameraBlockEntity camera, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light, int overlay) {
        if (camera.getPos().equals(CameraFeed.watching()) || SecurityLens.inside(camera.getPos())) {
            return; // we are looking out of this one
        }
        MinecraftClient client = MinecraftClient.getInstance();
        BakedModel model = client.getBakedModelManager().getModel(HEAD_MODEL);
        if (model == null) {
            return;
        }
        matrices.push();
        matrices.translate(0.5, 0.5, 0.5);
        // The head model looks towards +Z (south); yaw turns it like an entity, pitch tilts it down.
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-camera.yaw()));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(camera.pitch()));
        matrices.translate(-0.5, -0.5, -0.5);
        client.getBlockRenderManager().getModelRenderer().render(matrices.peek(),
                vertexConsumers.getBuffer(TexturedRenderLayers.getEntityCutout()), camera.getCachedState(), model,
                1f, 1f, 1f, light, overlay);
        matrices.pop();
    }
}
