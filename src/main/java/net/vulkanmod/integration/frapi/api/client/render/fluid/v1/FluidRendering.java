package net.vulkanmod.integration.frapi.api.client.render.fluid.v1;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

public final class FluidRendering {
    private FluidRendering() {
    }

    public interface DefaultRenderer {
        void render(FluidRenderHandler handler, BlockAndTintGetter world, BlockPos pos, VertexConsumer vertexConsumer, BlockState blockState, FluidState fluidState);
    }

    public static void render(FluidRenderHandler handler, BlockAndTintGetter world, BlockPos pos, VertexConsumer vertexConsumer,
                              BlockState blockState, FluidState fluidState, DefaultRenderer renderer) {
        renderer.render(handler, world, pos, vertexConsumer, blockState, fluidState);
    }
}
