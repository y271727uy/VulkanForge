package net.vulkanmod.integration.frapi.api.renderer.v1;

import com.mojang.blaze3d.vertex.PoseStack;
import net.vulkanmod.integration.frapi.api.renderer.v1.mesh.MutableMesh;
import net.vulkanmod.integration.frapi.api.renderer.v1.render.BlockVertexConsumerProvider;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.vulkanmod.integration.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

public interface Renderer {
    MutableMesh mutableMesh();

    void render(ModelBlockRenderer modelBlockRenderer, BlockAndTintGetter blockAndTintGetter,
                BlockStateModel blockStateModel, BlockState blockState, BlockPos blockPos, PoseStack poseStack,
                BlockVertexConsumerProvider blockVertexConsumerProvider, boolean cull, long seed, int overlay);

    void render(PoseStack.Pose pose, BlockVertexConsumerProvider blockVertexConsumerProvider, BlockStateModel blockStateModel,
                float red, float green, float blue, int light, int overlay, BlockAndTintGetter blockAndTintGetter,
                BlockPos blockPos, BlockState blockState);

    void renderBlockAsEntity(BlockRenderDispatcher blockRenderDispatcher, BlockState blockState,
                             PoseStack poseStack, MultiBufferSource multiBufferSource, int light, int overlay,
                             BlockAndTintGetter blockAndTintGetter, BlockPos pos);
}
