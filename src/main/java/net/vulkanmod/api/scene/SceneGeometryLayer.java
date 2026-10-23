package net.vulkanmod.api.scene;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Objects;

/**
 * Immutable geometry for one semantic scene layer.
 *
 * <p>{@link #positions()} contains section-local {@code X,Y,Z} float
 * triples. {@link #indices()} contains logical unsigned-32-bit indices; a
 * negative Java {@code int} represents a value above {@code 2^31 - 1} and
 * should be read with {@link Integer#toUnsignedLong(int)}. Phase 3C does not
 * expose vertex formats, materials, Vulkan buffers, or draw commands.</p>
 */
public final class SceneGeometryLayer {
    private final SceneLayer layer;
    private final FloatBuffer positions;
    private final IntBuffer indices;

    public SceneGeometryLayer(SceneLayer layer, FloatBuffer positions, IntBuffer indices) {
        this.layer = Objects.requireNonNull(layer, "layer cannot be null");
        this.positions = copyPositions(positions);
        this.indices = copyIndices(indices);
    }

    /** Returns the stable semantic layer label. */
    public SceneLayer layer() {
        return layer;
    }

    /**
     * Returns a fresh read-only view positioned at the first XYZ component.
     * The returned values are relative to this section's origin.
     */
    public FloatBuffer positions() {
        return positions.asReadOnlyBuffer();
    }

    /**
     * Returns a fresh read-only view of logical unsigned-32-bit indices.
     */
    public IntBuffer indices() {
        return indices.asReadOnlyBuffer();
    }

    /** Returns the number of XYZ vertices in {@link #positions()}. */
    public int vertexCount() {
        return positions.remaining() / 3;
    }

    /** Returns the number of logical indices in {@link #indices()}. */
    public int indexCount() {
        return indices.remaining();
    }

    /** Returns an empty geometry payload for the requested layer. */
    public static SceneGeometryLayer empty(SceneLayer layer) {
        return new SceneGeometryLayer(layer, FloatBuffer.allocate(0), IntBuffer.allocate(0));
    }

    private static FloatBuffer copyPositions(FloatBuffer source) {
        Objects.requireNonNull(source, "positions cannot be null");
        FloatBuffer input = source.asReadOnlyBuffer();
        if (input.remaining() % 3 != 0) {
            throw new IllegalArgumentException("positions must contain complete XYZ triples");
        }
        FloatBuffer copy = FloatBuffer.allocate(input.remaining());
        copy.put(input);
        copy.flip();
        return copy.asReadOnlyBuffer();
    }

    private static IntBuffer copyIndices(IntBuffer source) {
        Objects.requireNonNull(source, "indices cannot be null");
        IntBuffer input = source.asReadOnlyBuffer();
        IntBuffer copy = IntBuffer.allocate(input.remaining());
        copy.put(input);
        copy.flip();
        return copy.asReadOnlyBuffer();
    }
}
