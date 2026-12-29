package net.vulkanmod.render.chunk;

import com.google.common.collect.Sets;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.lwjgl.system.MemoryUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.vulkanmod.render.chunk.buffer.DrawBuffers;
import net.vulkanmod.render.chunk.build.RenderRegion;
import net.vulkanmod.render.chunk.build.RenderRegionBuilder;
import net.vulkanmod.render.chunk.build.task.TaskDispatcher;
import net.vulkanmod.render.chunk.build.task.BuildTask;
import net.vulkanmod.render.chunk.build.task.ChunkTask;
import net.vulkanmod.render.chunk.build.task.CompiledSection;
import net.vulkanmod.render.chunk.build.task.SortTransparencyTask;
import net.vulkanmod.render.chunk.build.thread.BuilderResources;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.chunk.graph.GraphDirections;
import net.vulkanmod.render.chunk.util.Util;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.api.scene.SceneSectionKey;
import net.vulkanmod.internal.scene.SceneManager;
import net.vulkanmod.internal.terrain.TerrainSurfaceManager;
import net.vulkanmod.internal.terrain.TerrainSurfaceSectionKey;
import net.vulkanmod.internal.terrain.TerrainSurfaceSectionState;

import java.util.Collection;
import java.util.Set;

public class RenderSection {
    private static final long OPEN_VISIBILITY = -1L;

    private ChunkArea chunkArea;
    public byte frustumIndex;
    public short lastFrame = -1;
    private short lastFrame2 = -1;
    public short inAreaIndex;

    public byte adjDirs;
    public RenderSection
            adjDown, adjUp,
            adjNorth, adjSouth,
            adjWest, adjEast;

    private final CompileStatus compileStatus = new CompileStatus();
    // Primitive fields keep the no-subscriber renderer path allocation-free.
    private SceneSectionKey sceneKey;
    private long sceneGeneration;
    private final TerrainSurfaceSectionState terrainSurfaceState = new TerrainSurfaceSectionState();

    private boolean dirty = true;
    private boolean playerChanged;
    private boolean completelyEmpty = true;
    private boolean containsBlockEntities = false;
    private long buildGeneration;

    public long visibility = OPEN_VISIBILITY;

    /** Whether the last finished occlusion test found this section visible; decides when it is drawn, never if. */
    public boolean occlusionVisible = true;
    public int occlusionStamp, occlusionIndex;
    /** Encoded min and max corner of the geometry of each layer, see {@link UploadBuffer#bounds()}. */
    private final short[][] geometryBounds = new short[TerrainRenderType.VALUES.length][];

    public int xOffset, yOffset, zOffset;
    private final DrawBuffers.DrawParameters[] drawParametersArray;

    // Graph-info
    public byte mainDir;
    public byte directions;
    public byte sourceDirs;
    public byte steps;
    public byte directionChanges;

    public RenderSection(int index, int x, int y, int z) {
        this.xOffset = x;
        this.yOffset = y;
        this.zOffset = z;

        int size = TerrainRenderType.VALUES.length * QuadFacing.VALUES.length;
        this.drawParametersArray = new DrawBuffers.DrawParameters[size];
        for (int i = 0; i < size; ++i) {
            this.drawParametersArray[i] = new DrawBuffers.DrawParameters();
        }
    }

    public void setOrigin(int x, int y, int z) {
        SceneSectionKey oldKey = this.sceneKey;
        if (oldKey != null && (this.xOffset != x || this.yOffset != y || this.zOffset != z)) {
            SceneManager.INSTANCE.invalidate(oldKey, this.sceneGeneration);
        }
        this.terrainSurfaceState.assign(null);
        this.reset();

        this.xOffset = x;
        this.yOffset = y;
        this.zOffset = z;
        this.refreshSceneIdentity();
        this.refreshTerrainSurfaceIdentity();
    }

    public void addDir(int direction) {
        sourceDirs |= (byte) (1 << direction);
    }

    public void setDirections(byte dirs, int direction) {
        this.directions = (byte) (this.directions | dirs | 1 << direction);
    }

    void setDirectionChanges(byte i) {
        this.directionChanges = i;
    }

    public boolean hasDirection(byte dir) {
        return (this.directions & (1 << dir)) > 0;
    }

    public boolean hasMainDirection() {
        return this.sourceDirs != 0;
    }

    public void setAdjacent(RenderSection adjacent, int direction) {

        switch (direction) {
            case GraphDirections.DOWN -> {
                this.adjDown = adjacent;
                adjacent.adjUp = this;
                addAdjDir(adjacent, direction);
            }

            case GraphDirections.UP -> {
                this.adjUp = adjacent;
                adjacent.adjDown = this;
                addAdjDir(adjacent, direction);
            }

            case GraphDirections.NORTH -> {
                this.adjNorth = adjacent;
                adjacent.adjSouth = this;
                addAdjDir(adjacent, direction);
            }

            case GraphDirections.SOUTH -> {
                this.adjSouth = adjacent;
                adjacent.adjNorth = this;
                addAdjDir(adjacent, direction);
            }

            case GraphDirections.WEST -> {
                this.adjWest = adjacent;
                adjacent.adjEast = this;
                addAdjDir(adjacent, direction);
            }

            case GraphDirections.EAST -> {
                this.adjEast = adjacent;
                adjacent.adjWest = this;
                addAdjDir(adjacent, direction);
            }
        }

    }

    public void resetAdjacent(int direction) {

        RenderSection adjacent;
        switch (direction) {
            case GraphDirections.DOWN -> {
                adjacent = this.adjDown;

                if (adjacent != null) {
                    adjacent.adjUp = null;
                    removeAdjDir(adjacent, direction);
                }
            }

            case GraphDirections.UP -> {
                adjacent = this.adjUp;

                if (adjacent != null) {
                    adjacent.adjDown = null;
                    removeAdjDir(adjacent, direction);
                }
            }

            case GraphDirections.NORTH -> {
                adjacent = this.adjNorth;

                if (adjacent != null) {
                    adjacent.adjSouth = null;
                    removeAdjDir(adjacent, direction);
                }
            }

            case GraphDirections.SOUTH -> {
                adjacent = this.adjSouth;

                if (adjacent != null) {
                    adjacent.adjNorth = null;
                    removeAdjDir(adjacent, direction);
                }
            }

            case GraphDirections.WEST -> {
                adjacent = this.adjWest;

                if (adjacent != null) {
                    adjacent.adjEast = null;
                    removeAdjDir(adjacent, direction);
                }
            }

            case GraphDirections.EAST -> {
                adjacent = this.adjEast;

                if (adjacent != null) {
                    adjacent.adjWest = null;
                    removeAdjDir(adjacent, direction);
                }
            }
        }

    }

    private void addAdjDir(RenderSection adjacent, int direction) {
        this.adjDirs |= (byte) (1 << direction);
        adjacent.adjDirs |= (byte) (1 << Util.getOppositeDirIdx((byte) direction));
    }

    private void removeAdjDir(RenderSection adjacent, int direction) {
        this.adjDirs &= (byte) ~(1 << direction);
        adjacent.adjDirs &= (byte) ~(1 << Util.getOppositeDirIdx((byte) direction));
    }

    public boolean resortTransparency(TaskDispatcher taskDispatcher) {
        CompiledSection compiledSection = this.getCompiledSection();

        if (this.compileStatus.sortTask != null) {
            this.compileStatus.sortTask.cancel();
        }

        if (!compiledSection.hasTransparencyState()) {
            return false;
        } else {
            this.compileStatus.sortTask = new SortTransparencyTask(this);
            return taskDispatcher.trySchedule(this.compileStatus.sortTask);
        }
    }

    public boolean rebuildChunkAsync(TaskDispatcher dispatcher, RenderRegionBuilder renderRegionCache) {
        BuildTask chunkCompileTask = this.createCompileTask(renderRegionCache);

        if (chunkCompileTask == null)
            return false;

        return dispatcher.trySchedule(chunkCompileTask);
    }

    // NOTE: synchronous rebuild path is still pending
    public void rebuildChunkSync(TaskDispatcher dispatcher, RenderRegionBuilder renderRegionCache) {
        BuildTask chunkCompileTask = this.createCompileTask(renderRegionCache);
        if (chunkCompileTask == null) {
            return;
        }

        BuilderResources builderResources = new BuilderResources();
        try {
            chunkCompileTask.runTask(builderResources);
            dispatcher.updateSections();
        } finally {
            builderResources.free();
        }
    }

    public BuildTask createCompileTask(RenderRegionBuilder renderRegionCache) {
        boolean flag = this.cancelTasks();

        Level level = WorldRenderer.getLevel();
        int secX = xOffset >> 4;
        int secZ = zOffset >> 4;
        int secY = yOffset >> 4;

        if (!ChunkStatusMap.INSTANCE.chunkRenderReady(secX, secZ))
            return null;

        RenderRegion renderRegion = renderRegionCache.createRegion(level, secX, secY, secZ);

        boolean flag1 = this.compileStatus.compiledSection == CompiledSection.UNCOMPILED;
        this.refreshSceneIdentity();
        long sceneGeneration = SceneManager.INSTANCE.hasSubscribers() ? incrementSceneGeneration() : 0L;
        this.refreshTerrainSurfaceIdentity();
        TerrainSurfaceSectionKey terrainSurfaceKey = this.terrainSurfaceState.key();
        long terrainSurfaceGeneration = terrainSurfaceKey != null
                ? this.terrainSurfaceState.beginBuild() : 0L;
        this.compileStatus.buildTask = ChunkTask.createBuildTask(
                this, renderRegion, !flag1 || flag, this.sceneKey, sceneGeneration,
                terrainSurfaceKey, terrainSurfaceGeneration);
        return this.compileStatus.buildTask;
    }

    private void refreshSceneIdentity() {
        if (!SceneManager.INSTANCE.hasSubscribers()) {
            this.sceneKey = null;
            this.sceneGeneration = 0L;
            return;
        }
        SceneSectionKey newKey = SceneManager.INSTANCE.key(xOffset >> 4, yOffset >> 4, zOffset >> 4);
        if (!java.util.Objects.equals(this.sceneKey, newKey)) {
            SceneSectionKey oldKey = this.sceneKey;
            if (oldKey != null) {
                SceneManager.INSTANCE.invalidate(oldKey, this.sceneGeneration);
            }
            this.sceneKey = newKey;
            this.sceneGeneration = Math.max(0L, SceneManager.INSTANCE.lastKnownGeneration(newKey));
        }
    }

    public SceneSectionKey sceneKey() {
        this.refreshSceneIdentity();
        return this.sceneKey;
    }

    public long sceneGeneration() {
        return this.sceneGeneration;
    }

    public boolean isSceneStateValid(SceneSectionKey key, long generation) {
        return java.util.Objects.equals(this.sceneKey, key)
                && this.sceneGeneration == generation
                && SceneManager.INSTANCE.isCurrentWorld(key);
    }

    private void refreshTerrainSurfaceIdentity() {
        if (!TerrainSurfaceManager.INSTANCE.hasSubscribers()) {
            this.terrainSurfaceState.assign(null);
            return;
        }
        TerrainSurfaceSectionKey newKey = TerrainSurfaceManager.INSTANCE.key(
                xOffset >> 4, yOffset >> 4, zOffset >> 4);
        this.terrainSurfaceState.assign(newKey);
    }

    public boolean isTerrainSurfaceStateValid(TerrainSurfaceSectionKey key, long generation) {
        return this.terrainSurfaceState.matches(key, generation)
                && TerrainSurfaceManager.INSTANCE.isCurrentWorld(key);
    }

    /** Monotonic generation of the mesh currently visible to draws and transparency sorts. */
    public long buildGeneration() {
        return this.buildGeneration;
    }

    private long incrementSceneGeneration() {
        if (this.sceneGeneration == Long.MAX_VALUE) {
            throw new IllegalStateException("Scene section generation exhausted");
        }
        return ++this.sceneGeneration;
    }

    protected boolean cancelTasks() {
        boolean flag = false;
        if (this.compileStatus.buildTask != null) {
            this.compileStatus.buildTask.cancel();
            this.compileStatus.buildTask = null;
            flag = true;
        }

        if (this.compileStatus.sortTask != null) {
            this.compileStatus.sortTask.cancel();
            this.compileStatus.sortTask = null;
        }

        return flag;
    }

    /** Render thread only. Retry once per section, never resurrect a superseded build. */
    public void retryFailedBuild(BuildTask failed) {
        if (compileStatus.buildTask == failed && !compileStatus.retried) {
            compileStatus.retried = true;
            setDirty(false);
        }
    }

    public void setNotDirty() {
        this.dirty = false;
        this.playerChanged = false;
    }

    public boolean isDirty() {
        return this.dirty;
    }

    public boolean isDirtyFromPlayer() {
        return this.dirty && this.playerChanged;
    }

    public int xOffset() {
        return xOffset;
    }

    public int yOffset() {
        return yOffset;
    }

    public int zOffset() {
        return zOffset;
    }

    public void resetDrawParameters(TerrainRenderType renderType) {
        this.chunkArea.getDrawBuffers().resetLayer(this, renderType);
    }

    public void setGeometryBounds(TerrainRenderType renderType, short[] bounds) {
        this.geometryBounds[renderType.ordinal()] = bounds;
    }

    /** Writes min and max of the opaque geometry as two vec4, for a section origin at {@code x, y, z}. */
    public void writeOpaqueBounds(long ptr, double x, double y, double z) {
        for (int axis = 0; axis < 3; axis++) {
            int min = Short.MAX_VALUE, max = Short.MIN_VALUE;
            for (int layer = 0; layer <= TerrainRenderType.CUTOUT.ordinal(); layer++) {
                short[] bounds = this.geometryBounds[layer];
                if (bounds == null) continue;
                min = Math.min(min, bounds[axis]);
                max = Math.max(max, bounds[axis + 3]);
            }
            if (min > max) {
                min = Short.MIN_VALUE;
                max = Short.MAX_VALUE;
            }
            double origin = axis == 0 ? x : axis == 1 ? y : z;
            var encoding = net.vulkanmod.render.vertex.TerrainGeometryEncoding.COMPRESSED_SHORT_XYZ;
            MemoryUtil.memPutFloat(ptr + axis * 4L, (float) (origin + encoding.decodeCompressedPosition((short) min)));
            MemoryUtil.memPutFloat(ptr + 16 + axis * 4L, (float) (origin + encoding.decodeCompressedPosition((short) max)));
        }
    }

    public DrawBuffers.DrawParameters getDrawParameters(TerrainRenderType renderType, int facing) {
        return this.drawParametersArray[renderType.ordinal() * QuadFacing.COUNT + facing];
    }

    public void setChunkArea(ChunkArea chunkArea) {
        this.chunkArea = chunkArea;

        this.frustumIndex = chunkArea.getFrustumIndex(xOffset, yOffset, zOffset);
    }

    public ChunkArea getChunkArea() {
        return this.chunkArea;
    }

    public CompiledSection getCompiledSection() {
        return compileStatus.compiledSection;
    }

    public boolean isCompiled() {
        return this.compileStatus.compiledSection != CompiledSection.UNCOMPILED;
    }

    public void setVisibility(long visibility) {
        this.visibility = visibility;
    }

    public void setCompletelyEmpty(boolean b) {
        this.completelyEmpty = b;
    }

    public void setContainsBlockEntities(boolean b) {
        this.containsBlockEntities = b;
    }

    public byte getDirections() {
        return directions;
    }

    public byte getVisibilityDirs() {
        return (byte) (this.visibility >> (Util.getOppositeDirIdx(this.mainDir) << 3));
    }

    public long getVisibility() {
        return visibility;
    }

    public boolean isCompletelyEmpty() {
        return this.completelyEmpty;
    }

    public boolean containsBlockEntities() {
        return this.containsBlockEntities;
    }

    public void updateGlobalBlockEntities(Collection<BlockEntity> fullSet) {
        Set<BlockEntity> sectionSet = compileStatus.globalBlockEntities;

        if (sectionSet.size() != fullSet.size() || !sectionSet.containsAll(fullSet)) {
            Set<BlockEntity> toRemove = Sets.newHashSet(sectionSet);
            Set<BlockEntity> toAdd = Sets.newHashSet(fullSet);
            toAdd.removeAll(sectionSet);
            toRemove.removeAll(fullSet);

            sectionSet.clear();
            sectionSet.addAll(fullSet);

            WorldRenderer.getInstance().updateGlobalBlockEntities(toRemove, toAdd);
        }
    }

    private void reset() {
        this.cancelTasks();
        this.compileStatus.retried = false;
        this.compileStatus.compiledSection = CompiledSection.UNCOMPILED;
        this.dirty = true;
        this.visibility = OPEN_VISIBILITY;
        this.completelyEmpty = true;
        this.occlusionVisible = true;

        this.resetDrawParameters();
    }

    private void resetDrawParameters() {
        if (this.chunkArea == null)
            return;

        for (TerrainRenderType renderType : TerrainRenderType.VALUES) {
            resetDrawParameters(renderType);
        }
    }

    public void setDirty(boolean playerChanged) {
        this.playerChanged = playerChanged || this.dirty && this.playerChanged;
        this.dirty = true;
        WorldRenderer.getInstance().scheduleGraphUpdate();
    }

    public void setCompiledSection(CompiledSection compiledSection) {
        // A camera move may have scheduled another sort while the replacement was building.
        if (compileStatus.sortTask != null) {
            compileStatus.sortTask.cancel();
            compileStatus.sortTask = null;
        }
        this.compileStatus.retried = false;
        this.compileStatus.compiledSection = compiledSection;
        this.buildGeneration++;
    }

    public boolean setLastFrame(short i) {
        boolean alreadySet = i == this.lastFrame;
        if (!alreadySet)
            this.lastFrame = i;
        return alreadySet;
    }

    public boolean setLastFrame2(short i) {
        boolean alreadySet = i == this.lastFrame2;
        if (!alreadySet)
            this.lastFrame2 = i;
        return alreadySet;
    }

    public short getLastFrame() {
        return this.lastFrame;
    }

    public short getLastFrame2() {
        return this.lastFrame2;
    }

    static class CompileStatus {
        CompiledSection compiledSection = CompiledSection.UNCOMPILED;
        Set<BlockEntity> globalBlockEntities = new ObjectOpenHashSet<>();
        boolean retried;
        BuildTask buildTask;
        SortTransparencyTask sortTask;
    }
}
