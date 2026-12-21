package net.vulkanmod.render.chunk.build;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

/**
 * Optional per-block bloom marking for chunk meshes, installed by an integration (Shimmer). A marked block's vertices
 * carry {@link #LIGHT_FLAG} in their packed light, which the compressed terrain format keeps in bit 0 of the block
 * light byte (the lightmap only samples its high nibble), so a later pass can select the bloom geometry.
 */
public final class SectionBloom {
    /** Bit 8 of the block light: the marker Shimmer itself puts in vanilla's UV2 (0x1F0 for 0xF0). */
    public static final int LIGHT_FLAG = 0x100;
    /** Light for a bloom fluid: full bright plus the marker, what Shimmer gives vanilla's liquid renderer. */
    public static final int FLUID_LIGHT = 0x00F000F0 | LIGHT_FLAG;

    public interface Marker {
        boolean block(BlockState state);

        boolean fluid(FluidState fluid);
    }

    private static volatile Marker marker;

    private SectionBloom() {
    }

    public static void install(Marker bloomMarker) {
        marker = bloomMarker;
    }

    public static @Nullable Marker marker() {
        return marker;
    }
}
