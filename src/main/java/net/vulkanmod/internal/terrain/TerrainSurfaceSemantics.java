package net.vulkanmod.internal.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.vulkanmod.api.terrain.TerrainSurfaceChunkSnapshot;

/** Cheap candidate/metadata policy shared by capture and targeted fallback. */
public final class TerrainSurfaceSemantics {
    private TerrainSurfaceSemantics() {
    }

    public static boolean isCandidate(BlockState state, FluidState fluid) {
        return !state.isAir() || !fluid.isEmpty();
    }

    public static int flags(BlockState state, FluidState fluid) {
        int flags = 0;
        if (!state.isAir()) {
            flags |= TerrainSurfaceChunkSnapshot.FLAG_HAS_BLOCK;
        }
        if (!fluid.isEmpty()) {
            flags |= TerrainSurfaceChunkSnapshot.FLAG_HAS_FLUID;
        }
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)
                && Boolean.TRUE.equals(state.getValue(BlockStateProperties.WATERLOGGED))) {
            flags |= TerrainSurfaceChunkSnapshot.FLAG_WATERLOGGED;
        }
        if (state.getLightEmission() > 0) {
            flags |= TerrainSurfaceChunkSnapshot.FLAG_EMISSIVE_HINT;
        }
        return flags;
    }

    public static int packedLight(BlockAndTintGetter getter, BlockPos pos) {
        int block = getter.getBrightness(LightLayer.BLOCK, pos) & 15;
        int sky = getter.getBrightness(LightLayer.SKY, pos) & 15;
        return block | (sky << 4);
    }
}
