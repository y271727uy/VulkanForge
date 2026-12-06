package net.vulkanmod.integration.frapi.api.renderer.v1.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;

public final class RenderLayerHelper {
    private RenderLayerHelper() {
    }

    public static RenderType getEntityBlockLayer(ChunkSectionLayer layer) {
        if (layer == ChunkSectionLayer.TRANSLUCENT) {
            return Sheets.translucentItemSheet();
        }

        return Sheets.cutoutBlockSheet();
    }

    public static BlockVertexConsumerProvider entityDelegate(VertexConsumer vertexConsumer) {
        return layer -> vertexConsumer;
    }
}
