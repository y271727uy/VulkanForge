package net.vulkanmod.render.chunk.build;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import java.util.Arrays;

/**
 * Point lights a section's blocks emit, collected while the section is built. A colored-light integration installs a
 * {@link Collector}; with none installed the build loop does no extra work. A light is 8 floats, the std140/std430
 * layout {@code struct { vec4 color; vec3 position; float radius; }}, position in world space.
 */
public final class SectionPointLights {
    public static final int FLOATS_PER_LIGHT = 8;
    public static final float[] NONE = new float[0];

    @FunctionalInterface
    public interface Collector {
        /** Called on a builder thread for every block of the section; appends 0 or more lights to {@code sink}. */
        void collect(BlockAndTintGetter region, BlockPos pos, BlockState state, FluidState fluid, Sink sink);
    }

    private static volatile Collector collector;

    private SectionPointLights() {
    }

    public static void install(Collector value) {
        collector = value;
    }

    public static Collector collector() {
        return collector;
    }

    /** Growable per-build buffer; one per build, not shared between threads. */
    public static final class Sink {
        private float[] data = new float[FLOATS_PER_LIGHT * 4];
        private int size;

        public void add(float r, float g, float b, float a, float x, float y, float z, float radius) {
            if (this.size + FLOATS_PER_LIGHT > this.data.length) this.data = Arrays.copyOf(this.data, this.data.length * 2);
            float[] d = this.data;
            int i = this.size;
            d[i] = r; d[i + 1] = g; d[i + 2] = b; d[i + 3] = a;
            d[i + 4] = x; d[i + 5] = y; d[i + 6] = z; d[i + 7] = radius;
            this.size = i + FLOATS_PER_LIGHT;
        }

        public float[] toArray() {
            return this.size == 0 ? NONE : Arrays.copyOf(this.data, this.size);
        }
    }
}
