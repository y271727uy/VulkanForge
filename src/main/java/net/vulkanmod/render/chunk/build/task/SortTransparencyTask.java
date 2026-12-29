package net.vulkanmod.render.chunk.build.task;

import net.minecraft.world.phys.Vec3;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.build.UploadBuffer;
import net.vulkanmod.render.chunk.build.thread.BuilderResources;
import net.vulkanmod.render.vertex.QuadSorter;
import net.vulkanmod.render.vertex.TerrainBuilder;
import net.vulkanmod.render.vertex.TerrainRenderType;

public class SortTransparencyTask extends ChunkTask {

    private final SectionSnapshot snapshot;
    private final QuadSorter.SortState transparencyState;
    private final float x, y, z;

    public SortTransparencyTask(RenderSection renderSection) {
        super(renderSection);
        snapshot = new SectionSnapshot(this);
        transparencyState = renderSection.getCompiledSection().transparencyState;
        Vec3 camera = snapshot.camera;
        x = (float) (camera.x - snapshot.x);
        y = (float) (camera.y - snapshot.y);
        z = (float) (camera.z - snapshot.z);
        net.vulkanmod.dev.IceWaterProbe.sortOrigin(renderSection, x, y, z);
    }

    public String name() {
        return "rend_chk_sort";
    }

    public Result runTask(BuilderResources context) {
        if (cancelled.get() || transparencyState == null) return Result.CANCELLED;

        TerrainBuilder builder = context.builderPack.builder(TerrainRenderType.TRANSLUCENT);
        builder.begin();
        builder.restoreSortState(transparencyState);
        builder.setupQuadSorting(x, y, z);
        TerrainBuilder.DrawState drawState = builder.endDrawing();

        // Sorting only replaces indices of the captured mesh. It does not publish scene geometry.
        CompileResult result = new CompileResult(snapshot, false, null, 0L, null, 0L, null);
        boolean published = false;
        try {
            result.renderedLayers.put(TerrainRenderType.TRANSLUCENT, new UploadBuffer(builder, drawState));
            if (cancelled.get()) return Result.CANCELLED;
            taskDispatcher.scheduleSectionUpdate(result);
            published = true;
            return Result.SUCCESSFUL;
        } finally {
            builder.reset();
            if (!published) result.release();
        }
    }
}
