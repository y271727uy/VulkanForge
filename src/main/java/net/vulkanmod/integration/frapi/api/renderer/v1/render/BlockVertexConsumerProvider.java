package net.vulkanmod.integration.frapi.api.renderer.v1.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;

@FunctionalInterface
public interface BlockVertexConsumerProvider {
    VertexConsumer getBuffer(ChunkSectionLayer layer);
}
