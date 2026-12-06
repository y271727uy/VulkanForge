package net.vulkanmod.integration.minecraft.client.gui.render.state;

import com.mojang.blaze3d.vertex.VertexConsumer;

public interface GuiElementRenderState {
    void buildVertices(VertexConsumer vertexConsumer);
}
