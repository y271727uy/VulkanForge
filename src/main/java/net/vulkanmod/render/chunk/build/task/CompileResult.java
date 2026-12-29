package net.vulkanmod.render.chunk.build.task;

import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.vulkanmod.interfaces.VisibilitySetExtended;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.build.UploadBuffer;
import net.vulkanmod.render.vertex.QuadSorter;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.api.scene.SceneSectionKey;
import net.vulkanmod.internal.terrain.TerrainSectionCapture;
import net.vulkanmod.internal.terrain.TerrainSurfaceSectionKey;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

public class CompileResult {
    private final SectionSnapshot snapshot;
    public final RenderSection renderSection;
    public final boolean fullUpdate;
    public final int xOffset;
    public final int yOffset;
    public final int zOffset;
    public final short inAreaIndex;
    public final int chunkAreaIndex;
    public final SceneSectionKey sceneKey;
    public final long sceneGeneration;
    public final TerrainSurfaceSectionKey terrainSurfaceKey;
    public final long terrainSurfaceGeneration;
    public final TerrainSectionCapture terrainSurfaceCapture;

    final List<BlockEntity> globalBlockEntities = new ArrayList<>();
    final List<BlockEntity> blockEntities = new ArrayList<>();
    public final EnumMap<TerrainRenderType, UploadBuffer> renderedLayers = new EnumMap<>(TerrainRenderType.class);

    VisibilitySet visibilitySet;
    QuadSorter.SortState transparencyState;
    CompiledSection compiledSection;

    CompileResult(SectionSnapshot snapshot, boolean fullUpdate,
                  SceneSectionKey sceneKey, long sceneGeneration,
                  TerrainSurfaceSectionKey terrainSurfaceKey, long terrainSurfaceGeneration,
                  TerrainSectionCapture terrainSurfaceCapture) {
        this.snapshot = snapshot;
        this.renderSection = snapshot.section;
        this.fullUpdate = fullUpdate;
        this.xOffset = snapshot.x;
        this.yOffset = snapshot.y;
        this.zOffset = snapshot.z;
        this.inAreaIndex = snapshot.slot;
        this.chunkAreaIndex = snapshot.area.index;
        this.sceneKey = sceneKey;
        this.sceneGeneration = sceneGeneration;
        this.terrainSurfaceKey = terrainSurfaceKey;
        this.terrainSurfaceGeneration = terrainSurfaceGeneration;
        this.terrainSurfaceCapture = terrainSurfaceCapture;
    }

    /** Owns the cloned native buffers until the entire result is uploaded or discarded. */
    void release() {
        renderedLayers.values().forEach(UploadBuffer::release);
        renderedLayers.clear();
    }

    public boolean isSceneStateValid() {
        return this.sceneKey != null
                && this.renderSection.isSceneStateValid(this.sceneKey, this.sceneGeneration);
    }

    public boolean isSectionStateValid() {
        return snapshot.isCurrent();
    }

    public boolean isTerrainSurfaceStateValid() {
        return this.terrainSurfaceKey != null
                && this.renderSection.isTerrainSurfaceStateValid(
                this.terrainSurfaceKey, this.terrainSurfaceGeneration);
    }

    public boolean hasTerrainGeometry() {
        for (UploadBuffer uploadBuffer : this.renderedLayers.values()) {
            if (uploadBuffer.hasGeometry()) {
                return true;
            }
        }

        return false;
    }

    boolean needsResort() {
        return compiledSection.hasTransparencyState() && snapshot.needsResort();
    }

    public void updateSection() {
        this.renderSection.updateGlobalBlockEntities(globalBlockEntities);
        this.renderSection.setCompiledSection(compiledSection);
        this.renderSection.setVisibility(((VisibilitySetExtended)visibilitySet).getVisibility());
        this.renderSection.setCompletelyEmpty(compiledSection.isCompletelyEmpty);
        this.renderSection.setContainsBlockEntities(!blockEntities.isEmpty());
    }
}
