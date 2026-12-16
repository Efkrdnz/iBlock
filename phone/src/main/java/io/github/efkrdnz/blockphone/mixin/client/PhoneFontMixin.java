package io.github.efkrdnz.blockphone.mixin.client;

import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(TextRenderer.class)
abstract class PhoneFontMixin {
    @ModifyVariable(method = "getFontStorage", at = @At("HEAD"), argsOnly = true)
    private Identifier blockphone$uiFont(Identifier requested) {
        return PhoneFonts.font((TextRenderer) (Object) this, requested);
    }

    // Both plain and ordered text have shadow as the first boolean parameter.
    @ModifyVariable(method = {
            "drawInternal(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/client/font/TextRenderer$TextLayerType;IIZ)I",
            "drawInternal(Lnet/minecraft/text/OrderedText;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/client/font/TextRenderer$TextLayerType;II)I"
    }, at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 2)
    private boolean blockphone$uiShadow(boolean shadow) {
        return shadow && !PhoneFonts.active((TextRenderer) (Object) this);
    }
}
