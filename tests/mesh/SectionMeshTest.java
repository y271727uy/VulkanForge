package net.vulkanmod.render.chunk.build.task;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.vulkanmod.render.vertex.CustomVertexFormat;
import net.vulkanmod.render.vertex.TerrainBufferBuilder;
import org.lwjgl.system.MemoryUtil;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.render.vertex.QuadSorter;
import net.vulkanmod.interfaces.VisibilitySetExtended;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.buffer.DrawBuffers;
import net.vulkanmod.render.chunk.buffer.UploadManager;
import net.vulkanmod.render.chunk.build.UploadBuffer;
import net.vulkanmod.render.chunk.build.thread.BuilderResources;

import static net.vulkanmod.render.vertex.TerrainRenderType.TRANSLUCENT;

/** Deterministically reorder CPU results and transfer completions, without Minecraft or a GPU. */
public final class SectionMeshTest {
    private static final class Visibility extends VisibilitySet implements VisibilitySetExtended {
        public long getVisibility() { return -1L; }
    }

    private static final class RecordingDispatcher extends TaskDispatcher {
        private SortTransparencyTask sort;

        @Override public boolean trySchedule(ChunkTask task) {
            sort = (SortTransparencyTask) task;
            return true;
        }
    }

    private final RecordingDispatcher dispatcher = new RecordingDispatcher();
    private final RenderSection section = new RenderSection(0, 0, 0, 0);
    private final UploadManager transfers = UploadManager.INSTANCE;
    private final DrawBuffers buffers;
    private final DrawBuffers.DrawParameters draw;

    private SectionMeshTest() {
        section.setChunkArea(WorldRenderer.getInstance().getChunkAreaManager().getChunkArea(0));
        buffers = section.getChunkArea().getDrawBuffers();
        draw = section.getDrawParameters(TRANSLUCENT, DrawBuffers.UNDEFINED_FACING_IDX);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private final class Request extends ChunkTask {
        final SectionSnapshot snapshot = new SectionSnapshot(this);
        Request() { super(SectionMeshTest.this.section); }
        public String name() { return "test"; }
        public Result runTask(BuilderResources resources) { throw new AssertionError(); }
    }

    private void submit(Request request, boolean sort, boolean empty) {
        var result = new CompileResult(request.snapshot, !sort, null, 0, null, 0, null);
        var data = new UploadBuffer(sort);
        if (!empty) result.renderedLayers.put(TRANSLUCENT, data);
        if (!sort) {
            result.compiledSection = new CompiledSection();
            if (!empty) result.compiledSection.transparencyState = new QuadSorter().getSortState();
            result.visibilitySet = new Visibility();
        }
        dispatcher.scheduleSectionUpdate(result);
        dispatcher.updateSections();
        check(empty || data.released, "CPU buffers retained");
    }

    private Runnable stage(Request request, boolean sort) {
        submit(request, sort, false);
        check(transfers.completions.size() == 1, "expected one completion per section");
        return transfers.completions.remove(0);
    }

    private void checkLive() {
        var vertices = buffers.getAreaBuffer(TRANSLUCENT);
        var indices = buffers.getIndexBuffer();
        check(vertices.count() == 1 && vertices.owns(draw.getVertexOffset()), "invalid vertex ownership");
        check(indices.count() == 1 && indices.owns(draw.getFirstIndex()), "invalid index ownership");
        check(draw.getIndexCount() == 6, "wrong quad count");
    }

    private static void parallelSorts() {
        // Two quads with different X centers, one immutable input shared by both workers.
        var vertices = MemoryUtil.memCalloc(8 * 16);
        QuadSorter.SortState shared;
        try {
            for (int i = 4; i < 8; i++) vertices.putShort(i * 16, (short) 2048);
            var source = new QuadSorter();
            source.setupQuadSortingPoints(MemoryUtil.memAddress(vertices), 8, CustomVertexFormat.COMPRESSED_TERRAIN);
            shared = source.getSortState();
        } finally {
            MemoryUtil.memFree(vertices);
        }
        var left = CompletableFuture.runAsync(() -> checkOrder(shared, -10, 4));
        var right = CompletableFuture.runAsync(() -> checkOrder(shared, 10, 0));
        CompletableFuture.allOf(left, right).join();
    }

    private static void checkOrder(QuadSorter.SortState shared, float cameraX, int firstVertex) {
        var sorter = new QuadSorter();
        sorter.restoreSortState(shared);
        sorter.setQuadSortOrigin(cameraX, 0, 0);
        var output = new TerrainBufferBuilder(24, 16, null);
        try {
            for (int i = 0; i < 1000; i++) {
                sorter.putSortedQuadIndices(output, VertexFormat.IndexType.SHORT);
                check(MemoryUtil.memGetShort(output.getPtr()) == firstVertex, "wrong first quad");
                check(MemoryUtil.memGetShort(output.getPtr() + 12) == 4 - firstVertex, "wrong second quad");
            }
        } finally {
            output.free();
        }
    }

    private void run() {
        parallelSorts();
        dispatcher.createThreads(1);
        transfers.onCopy = () -> check(transfers.completions.isEmpty(), "partial completion registered");
        Runnable initial = stage(new Request(), false);
        check(!section.isCompiled() && draw.getIndexCount() == 0, "published before transfer");
        initial.run();
        checkLive();
        check(draw.getFirstIndex() == 0 && section.buildGeneration() == 1, "initial mesh");

        Request lateCpu = new Request();
        Runnable lateGpu = stage(new Request(), true);
        Runnable newerMesh = stage(new Request(), false);
        check(draw.getFirstIndex() == 0 && buffers.getIndexBuffer().owns(0), "retired live mesh early");
        newerMesh.run();
        int newest = draw.getFirstIndex();
        lateGpu.run();
        submit(lateCpu, true, false);
        check(transfers.completions.isEmpty(), "recorded stale CPU result");
        check(draw.getFirstIndex() == newest && section.buildGeneration() == 2, "stale sort won");
        checkLive();

        Request oldSort = new Request();
        Runnable old = stage(oldSort, true);
        oldSort.cancel();
        stage(new Request(), true).run();
        int sorted = draw.getFirstIndex();
        old.run();
        check(sorted != newest && draw.getFirstIndex() == sorted, "out-of-order sorts");
        check(section.buildGeneration() == 2, "sort advanced mesh version");
        checkLive();

        Request oldBuild = new Request();
        Runnable obsolete = stage(oldBuild, false);
        oldBuild.cancel();
        obsolete.run();
        submit(oldBuild, false, false);
        check(draw.getFirstIndex() == sorted && transfers.completions.isEmpty(), "cancelled build won");
        checkLive();

        Runnable lateSort = stage(new Request(), true);
        submit(new Request(), false, true);
        lateSort.run();
        check(section.buildGeneration() == 3 && draw.getFirstIndex() == -1 && draw.getIndexCount() == 0,
                "old sort resurrected deleted transparency");
        check(buffers.getIndexBuffer().count() == 0 && buffers.getAreaBuffer(TRANSLUCENT).count() == 0,
                "empty replacement leaked segments");

        Request oldArea = new Request();
        Runnable recycled = stage(oldArea, false);
        buffers.releaseBuffers();
        recycled.run();
        check(section.buildGeneration() == 3 && draw.getIndexCount() == 0, "recycled area accepted old mesh");
        Runnable moved = stage(new Request(), false);
        check(dispatcher.sort == null, "unnecessary sort for a stationary camera");
        WorldRenderer.camera = new Vec3(4, 0, 0);
        moved.run();
        check(dispatcher.sort != null, "camera change during build lost");
        var firstSort = dispatcher.sort;
        section.resortTransparency(dispatcher);
        check(firstSort.cancelled.get() && dispatcher.sort != firstSort, "previous sort not superseded");
        var secondSort = dispatcher.sort;
        stage(new Request(), false).run();
        check(secondSort.cancelled.get(), "mesh replacement retained a sort for old geometry");
        checkLive();

        Runnable previousWorld = stage(new Request(), false);
        long version = section.buildGeneration();
        dispatcher.stopThreads();
        previousWorld.run();
        check(version == section.buildGeneration(), "publication after shutdown");
        checkLive();
        System.out.println("PASS parallel sorting, section generations, reverse completions, cancellation, empty mesh, area reuse, camera and shutdown");
    }

    public static void main(String[] args) {
        var test = new SectionMeshTest();
        try { test.run(); } finally { test.dispatcher.close(); }
    }
}
