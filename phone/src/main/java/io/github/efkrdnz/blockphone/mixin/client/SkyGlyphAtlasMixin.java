package io.github.efkrdnz.blockphone.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import io.github.efkrdnz.blockphone.client.screen.SkyGlyphAtlas;
import net.minecraft.client.font.FontStorage;
import net.minecraft.client.font.GlyphAtlasTexture;
import net.minecraft.client.font.TextRenderLayerSet;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FontStorage.class)
abstract class SkyGlyphAtlasMixin {
    @Shadow
    public abstract Identifier getId();

    @WrapOperation(
            method = "getGlyphRenderer(Lnet/minecraft/client/font/RenderableGlyph;)Lnet/minecraft/client/font/GlyphRenderer;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/font/TextRenderLayerSet;ofIntensity(Lnet/minecraft/util/Identifier;)Lnet/minecraft/client/font/TextRenderLayerSet;"))
    private TextRenderLayerSet blockphone$skyLayers(Identifier texture, Operation<TextRenderLayerSet> original) {
        return PhoneFonts.SKY.equals(getId()) && SkyGlyphAtlas.useAlphaMask()
                ? TextRenderLayerSet.of(texture) : original.call(texture);
    }

    @WrapOperation(
            method = "getGlyphRenderer(Lnet/minecraft/client/font/RenderableGlyph;)Lnet/minecraft/client/font/GlyphRenderer;",
            at = @At(value = "NEW", target = "net/minecraft/client/font/GlyphAtlasTexture"))
    private GlyphAtlasTexture blockphone$skyAtlas(TextRenderLayerSet layers, boolean hasColor,
                                                  Operation<GlyphAtlasTexture> original) {
        if (!hasColor && PhoneFonts.SKY.equals(getId())) {
            return new SkyGlyphAtlas(layers);
        }
        return original.call(layers, hasColor);
    }
}
