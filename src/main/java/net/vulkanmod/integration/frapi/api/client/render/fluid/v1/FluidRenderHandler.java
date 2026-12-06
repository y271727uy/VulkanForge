package net.vulkanmod.integration.frapi.api.client.render.fluid.v1;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.material.FluidState;

public interface FluidRenderHandler {
    TextureAtlasSprite[] getFluidSprites(BlockAndTintGetter view, BlockPos pos, FluidState state);
    int getFluidColor(BlockAndTintGetter view, BlockPos pos, FluidState state);
}
