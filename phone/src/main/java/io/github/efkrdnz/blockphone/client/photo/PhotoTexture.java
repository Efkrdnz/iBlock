package io.github.efkrdnz.blockphone.client.photo;

import net.minecraft.util.Identifier;

/** A photo uploaded to the GPU: its texture id and size in pixels. */
public record PhotoTexture(Identifier id, int width, int height) {
}
