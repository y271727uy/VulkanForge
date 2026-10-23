package net.vulkanmod.compat.frapi.api.renderer.v1.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.vulkanmod.compat.minecraft.client.renderer.chunk.ChunkSectionLayer;

@FunctionalInterface
public interface BlockVertexConsumerProvider {
    VertexConsumer getBuffer(ChunkSectionLayer layer);
}
