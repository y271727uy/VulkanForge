package net.vulkanmod.render.chunk.build.task;

import net.minecraft.world.phys.Vec3;
import net.vulkanmod.render.chunk.ChunkArea;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.WorldRenderer;

/**
 * Captured on the render thread before enqueue. Cancellation orders requests of the same kind,
 * while the published mesh generation prevents a sort crossing a completed rebuild.
 */
final class SectionSnapshot {
    final RenderSection section;
    private final ChunkTask owner;
    final int x, y, z;
    final Vec3 camera;
    final short slot;
    final ChunkArea area;
    private final long areaGeneration;
    private final long meshGeneration;

    SectionSnapshot(ChunkTask owner) {
        this.owner = owner;
        section = owner.section;
        x = section.xOffset();
        y = section.yOffset();
        z = section.zOffset();
        Vec3 position = WorldRenderer.getCameraPos();
        camera = position == null ? Vec3.ZERO : position;
        slot = section.inAreaIndex;
        area = section.getChunkArea();
        areaGeneration = area.getDrawBuffers().generation();
        meshGeneration = section.buildGeneration();
    }

    boolean needsResort() {
        Vec3 position = WorldRenderer.getCameraPos();
        return position != null && position.distanceToSqr(camera) > 2.0D;
    }

    /** Render thread only, both before recording copies and at fence completion. */
    boolean isCurrent() {
        return !owner.cancelled.get() && section.buildGeneration() == meshGeneration
                && section.getChunkArea() == area && area.getDrawBuffers().generation() == areaGeneration
                && section.inAreaIndex == slot
                && section.xOffset() == x && section.yOffset() == y && section.zOffset() == z;
    }
}
