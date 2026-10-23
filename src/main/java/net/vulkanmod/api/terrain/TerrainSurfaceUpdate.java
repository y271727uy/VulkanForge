package net.vulkanmod.api.terrain;

import java.nio.LongBuffer;
import java.util.Objects;
import java.util.Optional;

/** Immutable notification for one terrain-surface lifecycle change. */
public record TerrainSurfaceUpdate(
        TerrainSurfaceUpdateType type,
        Optional<TerrainSurfaceWorldInfo> world,
        Optional<TerrainSurfaceChunkKey> chunk,
        Optional<TerrainSurfaceChunkSnapshot> snapshot,
        long generation,
        LongBuffer dirtyColumns) {
    public TerrainSurfaceUpdate {
        type = Objects.requireNonNull(type, "type cannot be null");
        world = Objects.requireNonNull(world, "world cannot be null");
        chunk = Objects.requireNonNull(chunk, "chunk cannot be null");
        snapshot = Objects.requireNonNull(snapshot, "snapshot cannot be null");
        dirtyColumns = copyDirtyColumns(dirtyColumns);

        if (type == TerrainSurfaceUpdateType.WORLD_RESET && world.isEmpty()) {
            throw new IllegalArgumentException("WORLD_RESET requires world metadata");
        }
        if (type == TerrainSurfaceUpdateType.CHUNK_PUBLISHED
                && (chunk.isEmpty() || snapshot.isEmpty())) {
            throw new IllegalArgumentException("CHUNK_PUBLISHED requires chunk and snapshot");
        }
        if (type == TerrainSurfaceUpdateType.CHUNK_REMOVED && chunk.isEmpty()) {
            throw new IllegalArgumentException("CHUNK_REMOVED requires chunk metadata");
        }
    }

    public LongBuffer dirtyColumns() {
        return dirtyColumns.asReadOnlyBuffer();
    }

    public boolean isDirty(int localX, int localZ) {
        int index = TerrainSurfaceChunkSnapshot.index(localX, localZ);
        return (dirtyColumns.get(index >>> 6) & (1L << (index & 63))) != 0L;
    }

    public static TerrainSurfaceUpdate worldReset(TerrainSurfaceWorldInfo world) {
        return new TerrainSurfaceUpdate(
                TerrainSurfaceUpdateType.WORLD_RESET,
                Optional.of(Objects.requireNonNull(world, "world cannot be null")),
                Optional.empty(), Optional.empty(), 0L, zeroMask());
    }

    public static TerrainSurfaceUpdate chunkPublished(
            TerrainSurfaceChunkSnapshot snapshot, LongBuffer dirtyColumns) {
        Objects.requireNonNull(snapshot, "snapshot cannot be null");
        return new TerrainSurfaceUpdate(
                TerrainSurfaceUpdateType.CHUNK_PUBLISHED,
                Optional.empty(), Optional.of(snapshot.key()), Optional.of(snapshot),
                snapshot.generation(), dirtyColumns);
    }

    public static TerrainSurfaceUpdate chunkRemoved(TerrainSurfaceChunkKey chunk, long generation) {
        return new TerrainSurfaceUpdate(
                TerrainSurfaceUpdateType.CHUNK_REMOVED,
                Optional.empty(), Optional.of(Objects.requireNonNull(chunk, "chunk cannot be null")),
                Optional.empty(), generation, zeroMask());
    }

    private static LongBuffer zeroMask() {
        return LongBuffer.allocate(4);
    }

    private static LongBuffer copyDirtyColumns(LongBuffer source) {
        Objects.requireNonNull(source, "dirtyColumns cannot be null");
        LongBuffer input = source.asReadOnlyBuffer();
        if (input.remaining() != 4) {
            throw new IllegalArgumentException("dirtyColumns must contain exactly four longs");
        }
        LongBuffer copy = LongBuffer.allocate(4);
        copy.put(input).flip();
        return copy.asReadOnlyBuffer();
    }
}
