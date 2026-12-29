package net.vulkanmod.render.chunk.build.task;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.RenderChunk;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.RenderChunk.RebuildTask;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.build.renderer.BlockRenderer;
import net.vulkanmod.render.chunk.build.renderer.FluidRenderer;
import net.vulkanmod.render.chunk.build.RenderRegion;
import net.vulkanmod.render.chunk.build.UploadBuffer;
import net.vulkanmod.render.chunk.build.thread.BuilderResources;
import net.vulkanmod.render.chunk.build.thread.ThreadBuilderPack;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.vertex.TerrainBuilder;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.api.scene.SceneSectionKey;
import net.vulkanmod.internal.terrain.TerrainSectionCapture;
import net.vulkanmod.internal.terrain.TerrainSurfaceManager;
import net.vulkanmod.internal.terrain.TerrainSurfaceSemantics;
import net.vulkanmod.internal.terrain.TerrainSurfaceSectionKey;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.EnumMap;

@SuppressWarnings("all")
public class BuildTask extends ChunkTask {
    @Nullable
    protected RenderRegion region;
    private float[] pointLights = net.vulkanmod.render.chunk.build.SectionPointLights.NONE;
    private boolean hasBloom;
    @Nullable private final RenderChunk vanillaChunk;

    private final SectionSnapshot snapshot;
    private final SceneSectionKey sceneKey;
    private final long sceneGeneration;
    private final TerrainSurfaceSectionKey terrainSurfaceKey;
    private final long terrainSurfaceGeneration;

    public BuildTask(RenderSection renderSection, RenderRegion renderRegion, boolean highPriority,
                     SceneSectionKey sceneKey, long sceneGeneration,
                     TerrainSurfaceSectionKey terrainSurfaceKey, long terrainSurfaceGeneration) {
        super(renderSection);
        this.snapshot = new SectionSnapshot(this);
        this.region = renderRegion;
        ViewArea view = Minecraft.getInstance().levelRenderer.viewArea;
        this.vanillaChunk = view == null ? null : view.getRenderChunkAt(
                new BlockPos(renderSection.xOffset(), renderSection.yOffset(), renderSection.zOffset()));
        this.highPriority = highPriority;
        this.sceneKey = sceneKey;
        this.sceneGeneration = sceneGeneration;
        this.terrainSurfaceKey = terrainSurfaceKey;
        this.terrainSurfaceGeneration = terrainSurfaceGeneration;
    }

    public String name() {
        return "rend_chk_rebuild";
    }

    public Result runTask(BuilderResources builderResources) {
        boolean collectBuildStats = shouldCollectBuildStats();
        long startTime = collectBuildStats ? System.nanoTime() : 0L;

        if (this.cancelled.get()) {
            return Result.CANCELLED;
        }

        CompileResult compileResult = this.compile(builderResources);
        boolean published = false;
        try {
            if (this.cancelled.get()) return Result.CANCELLED;
            CompiledSection compiledSection = new CompiledSection();
            compiledSection.blockEntities.addAll(compileResult.blockEntities);
            compiledSection.transparencyState = compileResult.transparencyState;
            compiledSection.isCompletelyEmpty = !compileResult.hasTerrainGeometry();
            compiledSection.pointLights = this.pointLights;
            compiledSection.hasBloom = this.hasBloom;
            compileResult.compiledSection = compiledSection;

            taskDispatcher.scheduleSectionUpdate(compileResult);
            published = true;
        } finally {
            if (!published) compileResult.release();
        }

        if (collectBuildStats) {
            float buildTime = (System.nanoTime() - startTime) * 0.000001f;
            builderResources.updateBuildStats((int) buildTime);
        }

        return Result.SUCCESSFUL;
    }

    private CompileResult compile(BuilderResources builderResources) {
        if (net.vulkanmod.dev.Phase4Chunks.ENABLED) net.vulkanmod.dev.Phase4Chunks.begin(snapshot.x, snapshot.y, snapshot.z, false);
        CompileResult compileResult = null;
        try {
        long perfBuildStart = net.vulkanmod.dev.PerformanceProbe.ENABLED ? System.nanoTime() : 0;
        String perfBuildScene = net.vulkanmod.dev.PerformanceChunks.scene;
        boolean captureSurface = this.terrainSurfaceKey != null
                && TerrainSurfaceManager.INSTANCE.hasSubscribers();
        boolean measureSurface = captureSurface && TerrainSurfaceManager.INSTANCE.metrics().enabled();
        long captureStart = measureSurface
                ? System.nanoTime() : 0L;
        TerrainSectionCapture terrainSurfaceCapture = captureSurface
                ? new TerrainSectionCapture(this.terrainSurfaceKey) : null;
        compileResult = new CompileResult(snapshot, true, this.sceneKey, this.sceneGeneration,
                this.terrainSurfaceKey, this.terrainSurfaceGeneration, terrainSurfaceCapture);

        BlockPos startBlockPos = new BlockPos(snapshot.x, snapshot.y, snapshot.z).immutable();
        VisGraph visGraph = new VisGraph();

        if (this.region == null) {
            compileResult.visibilitySet = visGraph.resolve();
            if (terrainSurfaceCapture != null && measureSurface) {
                TerrainSurfaceManager.INSTANCE.metrics().recordCapture(
                        System.nanoTime() - captureStart, terrainSurfaceCapture.retainedBytes());
            }
            if (net.vulkanmod.dev.PerformanceProbe.ENABLED) net.vulkanmod.dev.PerformanceChunks.record(perfBuildScene, false, perfBuildStart, compileResult.renderedLayers.values());
            return compileResult;
        }

        Vector3f pos = new Vector3f();
        ThreadBuilderPack bufferBuilders = builderResources.builderPack;
        setupBufferBuilders(bufferBuilders);

        this.region.loadBlockStates();
        this.region.initTintCache(builderResources.tintCache);

        builderResources.update(this.region, snapshot.x, snapshot.y, snapshot.z);

        BlockRenderer blockRenderer = builderResources.blockRenderer;

        FluidRenderer fluidRenderer = builderResources.fluidRenderer;

        BlockPos.MutableBlockPos blockPos = new BlockPos.MutableBlockPos();
        BlockEntityCollector collector = null;
        var lightCollector = net.vulkanmod.render.chunk.build.SectionPointLights.collector();
        var lightSink = lightCollector != null ? new net.vulkanmod.render.chunk.build.SectionPointLights.Sink() : null;
        var bloomMarker = net.vulkanmod.render.chunk.build.SectionBloom.marker();
        boolean hasBloom = false;

        for (int y = 0; y < 16; ++y) {
            for (int z = 0; z < 16; ++z) {
                for (int x = 0; x < 16; ++x) {
                    blockPos.set(snapshot.x + x, snapshot.y + y, snapshot.z + z);

                    BlockState blockState = this.region.getBlockState(blockPos);
                    if (net.vulkanmod.dev.Phase4Chunks.ENABLED) net.vulkanmod.dev.Phase4Chunks.blockState(net.minecraft.world.level.block.Block.getId(blockState));
                    if (blockState.isSolidRender(this.region, blockPos)) {
                        visGraph.setOpaque(blockPos);
                    }

                    if (blockState.hasBlockEntity()) {
                        BlockEntity blockEntity = this.region.getBlockEntity(blockPos);
                        if (blockEntity != null && !blockEntity.isRemoved()) {
                            if (collector == null) {
                                collector = new BlockEntityCollector(vanillaChunk, highPriority);
                            }
                            collector.add(blockEntity);
                        }
                    }

                    FluidState fluidState = blockState.getFluidState();
                    if (lightCollector != null) {
                        lightCollector.collect(this.region, blockPos, blockState, fluidState, lightSink);
                    }
                    if (bloomMarker != null) {
                        boolean fluidBloom = !fluidState.isEmpty() && bloomMarker.fluid(fluidState);
                        boolean blockBloom = bloomMarker.block(blockState);
                        fluidRenderer.setBloom(fluidBloom);
                        blockRenderer.setBloom(blockBloom);
                        hasBloom |= fluidBloom | blockBloom;
                    }
                    if (terrainSurfaceCapture != null
                            && TerrainSurfaceSemantics.isCandidate(blockState, fluidState)
                            && terrainSurfaceCapture.shouldReplace(x, y, z)) {
                        terrainSurfaceCapture.consider(
                                x, y, z,
                                net.minecraft.world.level.block.Block.getId(blockState),
                                TerrainSurfaceSemantics.packedLight(this.region, blockPos),
                                TerrainSurfaceSemantics.flags(blockState, fluidState));
                    }
                    if (!fluidState.isEmpty()) {
                        fluidRenderer.renderLiquid(blockState, fluidState, blockPos);
                    }

                    if (blockState.getRenderShape() == RenderShape.MODEL) {
                        pos.set(blockPos.getX() & 15, blockPos.getY() & 15, blockPos.getZ() & 15);
                        blockRenderer.renderBlock(blockState, blockPos, pos);
                    }
                }
            }
        }

        if (lightSink != null) {
            this.pointLights = lightSink.toArray();
        }
        if (bloomMarker != null) {
            fluidRenderer.setBloom(false);
            blockRenderer.setBloom(false);
            this.hasBloom = hasBloom;
        }

        if (collector != null) {
            compileResult.blockEntities.addAll(collector.result.blockEntities);
            compileResult.globalBlockEntities.addAll(collector.result.globalBlockEntities);
        }

        if (terrainSurfaceCapture != null) {
            terrainSurfaceCapture.resolveBiomes(this.region, blockPos);
            if (measureSurface) {
                TerrainSurfaceManager.INSTANCE.metrics().recordCapture(
                        System.nanoTime() - captureStart, terrainSurfaceCapture.retainedBytes());
            }
        }

        TerrainBuilder translucentTerrainBuilder = bufferBuilders.builder(TerrainRenderType.TRANSLUCENT);
        if (translucentTerrainBuilder.getBufferBuilder(QuadFacing.UNDEFINED.ordinal()).getVertices() > 0) {
            translucentTerrainBuilder.setupQuadSortingPoints();
            Vec3 camera = snapshot.camera;
            translucentTerrainBuilder.setupQuadSorting((float) (camera.x - snapshot.x),
                    (float) (camera.y - snapshot.y), (float) (camera.z - snapshot.z));
            compileResult.transparencyState = translucentTerrainBuilder.getSortState();
        }

        for (TerrainRenderType renderType : TerrainRenderType.VALUES) {
            TerrainBuilder builder = bufferBuilders.builder(renderType);

            TerrainBuilder.DrawState drawState = builder.endDrawing();
            UploadBuffer uploadBuffer = new UploadBuffer(builder, drawState);
            compileResult.renderedLayers.put(renderType, uploadBuffer);

            builder.clear();
        }

        compileResult.visibilitySet = visGraph.resolve();
        if (net.vulkanmod.dev.PerformanceProbe.ENABLED) net.vulkanmod.dev.PerformanceChunks.record(perfBuildScene, false, perfBuildStart, compileResult.renderedLayers.values());
        return compileResult;
    
        } catch (RuntimeException | Error failure) {
            if (compileResult != null) compileResult.release();
            throw failure;
        } finally {
            this.region = null;
            net.vulkanmod.dev.Phase4Chunks.end();
        }
    }

    // Use vanilla's cancellable collection hook without scheduling a second mesh build.
    // The view's chunk is only the enclosing instance. Each build owns its task and lists.
    private static final class BlockEntityCollector {
        private final RebuildTask.CompileResults result = new RebuildTask.CompileResults();
        @Nullable private final RebuildTask task;

        BlockEntityCollector(@Nullable RenderChunk chunk, boolean highPriority) {
            task = chunk == null ? null : chunk.new RebuildTask(null, 0.0, null, highPriority);
        }

        <E extends BlockEntity> void add(E entity) {
            if (task != null) {
                task.handleBlockEntity(result, entity);
                return;
            }
            // A build outside the active view has no vanilla task owner.
            BlockEntityRenderer<E> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity);
            if (renderer != null) {
                (renderer.shouldRenderOffScreen(entity) ? result.globalBlockEntities : result.blockEntities).add(entity);
            }
        }
    }

    private void setupBufferBuilders(ThreadBuilderPack builderPack) {
        for (TerrainRenderType renderType : TerrainRenderType.VALUES) {
            TerrainBuilder bufferBuilder = builderPack.builder(renderType);
            bufferBuilder.begin();
        }
    }

    private TerrainBuilder getTerrainBuilder(ThreadBuilderPack bufferBuilders, TerrainRenderType renderType) {
        renderType = compactRenderTypes(renderType);
        return bufferBuilders.builder(renderType);
    }

    private TerrainRenderType compactRenderTypes(TerrainRenderType renderType) {
        if (Initializer.CONFIG.uniqueOpaqueLayer) {
            renderType = switch (renderType) {
                case SOLID, CUTOUT, CUTOUT_MIPPED -> TerrainRenderType.CUTOUT_MIPPED;
                case TRANSLUCENT, WATER, TRIPWIRE -> TerrainRenderType.TRANSLUCENT;
            };
        } else {
            renderType = switch (renderType) {
                case SOLID, CUTOUT_MIPPED -> TerrainRenderType.CUTOUT_MIPPED;
                case CUTOUT -> TerrainRenderType.CUTOUT;
                case TRANSLUCENT, WATER, TRIPWIRE -> TerrainRenderType.TRANSLUCENT;
            };
        }

        return renderType;
    }

}
