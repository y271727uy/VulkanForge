package net.vulkanmod.render.chunk.build.task;

import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.ChunkArea;
import net.vulkanmod.render.chunk.ChunkAreaManager;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.buffer.DrawBuffers;
import net.vulkanmod.render.chunk.build.thread.BuilderResources;
import net.vulkanmod.render.chunk.build.thread.ThreadBuilderPack;
import net.vulkanmod.internal.scene.SceneManager;
import net.vulkanmod.internal.scene.SceneGeometryExtractor;
import net.vulkanmod.api.scene.SceneSectionSnapshot;
import net.vulkanmod.internal.terrain.TerrainSurfaceManager;
import net.vulkanmod.render.chunk.buffer.UploadManager;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class TaskDispatcher {
    // A worker must never contend for the lifecycle lock held by a caller joining that worker.
    private final Object lifecycle = new Object();
    private final Object workLock = new Object();
    private final Queue<ChunkTask> highPriorityTasks = new ArrayDeque<>();
    private final Queue<ChunkTask> lowPriorityTasks = new ArrayDeque<>();
    private final Queue<CompileResult> compileResults = new ConcurrentLinkedQueue<>();
    private final Queue<BuildTask> failedBuilds = new ConcurrentLinkedQueue<>();
    public final ThreadBuilderPack fixedBuffers = new ThreadBuilderPack();

    private Worker[] workers = new Worker[0];
    private int active;
    private enum PoolState { STOPPED, RUNNING, RESIZING, CLOSED }
    private PoolState state = PoolState.STOPPED;
    private volatile Throwable workerFailure;
    // A settings-only resize keeps this epoch. A world/grid shutdown invalidates in-flight callbacks.
    private volatile long gridGeneration;

    private Object lifecycleLock() {
        if (Thread.currentThread() instanceof Worker) {
            throw new IllegalStateException("A builder cannot join its own pool");
        }
        return lifecycle;
    }

    public void createThreads() {
        createThreads(0);
    }

    /** A new world/grid must never inherit work or results from the previous one. */
    public void createThreads(int count) {
        synchronized (lifecycleLock()) {
            validateStart(count);
            stopThreads();
            startWorkers(count);
        }
    }

    /** A settings-only resize keeps queued work and lets already claimed tasks publish normally. */
    public void resizeThreads(int count) {
        synchronized (lifecycleLock()) {
            validateStart(count);
            if (workers.length == 0) return;
            stopWorkers(PoolState.RESIZING);
            startWorkers(count);
        }
    }

    private void validateStart(int count) {
        if (state == PoolState.CLOSED) throw new IllegalStateException("Chunk dispatcher is closed");
        if (count < 0) throw new IllegalArgumentException("Negative builder count");
    }

    private void startWorkers(int count) {
        if (count == 0) count = Math.max((Runtime.getRuntime().availableProcessors() - 1) / 2, 1);

        try {
            synchronized (workLock) {
                workers = new Worker[count];
                for (int i = 0; i < count; i++) workers[i] = new Worker(i);
                for (Worker worker : workers) worker.start();
                state = PoolState.RUNNING;
            }
        } catch (RuntimeException | Error failure) {
            stopThreads();
            throw failure;
        }
    }

    private boolean acceptingWork() {
        return state == PoolState.RUNNING || state == PoolState.RESIZING;
    }

    public void schedule(ChunkTask task) {
        trySchedule(task);
    }

    public boolean trySchedule(ChunkTask task) {
        if (task == null) return false;
        synchronized (workLock) {
            if (!acceptingWork() || task.cancelled.get()) {
                task.cancel();
                return false;
            }
            (task.highPriority ? highPriorityTasks : lowPriorityTasks).add(task);
            workLock.notify();
            return true;
        }
    }

    private final class Worker extends Thread {
        private BuilderResources resources;
        private ChunkTask current;

        Worker(int index) {
            super("Builder-" + index);
            setPriority(Thread.NORM_PRIORITY);
            resources = new BuilderResources();
        }

        private boolean claimTask() {
            synchronized (workLock) {
                while (state == PoolState.RUNNING && highPriorityTasks.isEmpty() && lowPriorityTasks.isEmpty()) {
                    try {
                        workLock.wait();
                    } catch (InterruptedException ignored) {
                        // Only the shared stop condition ends a worker. Recheck it under the same lock.
                    }
                }
                if (state != PoolState.RUNNING) return false;
                current = highPriorityTasks.isEmpty() ? lowPriorityTasks.remove() : highPriorityTasks.remove();
                active++;
                return true;
            }
        }

        @Override
        public void run() {
            try {
                while (claimTask()) {
                    try {
                        if (!current.cancelled.get()) current.runTask(resources);
                    } catch (RuntimeException failure) {
                        handleFailure(current, failure);
                        // A failed renderer may leave builders mid-draw or retain mod-specific state.
                        BuilderResources replacement = new BuilderResources();
                        BuilderResources damaged = resources;
                        synchronized (workLock) {
                            resources = replacement;
                        }
                        damaged.free();
                    } finally {
                        synchronized (workLock) {
                            current = null;
                            active--;
                        }
                    }
                }
            } catch (RuntimeException | Error fatal) {
                // Initialization/recovery failures and Errors must also reach the render thread.
                workerFailure = fatal;
                throw fatal;
            }
        }
    }

    private void handleFailure(ChunkTask task, RuntimeException failure) {
        RenderSection section = task.section;
        String location = section == null ? "unknown" :
                section.xOffset() + ", " + section.yOffset() + ", " + section.zOffset();
        Initializer.LOGGER.error("Chunk task {} failed at {} on {}", task.name(), location,
                Thread.currentThread().getName(), failure);
        if (task instanceof BuildTask build && !task.cancelled.get()) failedBuilds.add(build);
    }

    public void stopThreads() {
        synchronized (lifecycleLock()) {
            if (state == PoolState.CLOSED) return;
            gridGeneration++;
            stopWorkers(PoolState.STOPPED);
            clearBatchQueue();
            failedBuilds.clear();
            CompileResult result;
            while ((result = compileResults.poll()) != null) result.release();
        }
    }

    private void stopWorkers(PoolState next) {
        synchronized (workLock) {
            state = next;
            if (next == PoolState.STOPPED) {
                for (Worker worker : workers) {
                    if (worker != null && worker.current != null) worker.current.cancel();
                }
            }
            workLock.notifyAll();
        }

        boolean interrupted = false;
        for (Worker worker : workers) {
            if (worker == null) continue;
            boolean warned = false;
            while (worker.isAlive()) {
                try {
                    worker.join(warned ? 0L : 5000L);
                    if (worker.isAlive()) {
                        warned = true;
                        Throwable blocked = new Throwable("Builder stack during shutdown");
                        blocked.setStackTrace(worker.getStackTrace());
                        Initializer.LOGGER.warn("Still waiting for {} to finish", worker.getName(), blocked);
                    }
                } catch (InterruptedException ignored) {
                    // Finish the handoff before restoring the caller's interrupt flag.
                    interrupted = true;
                }
            }
            worker.resources.free();
        }
        synchronized (workLock) {
            workers = new Worker[0];
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    public void close() {
        synchronized (lifecycleLock()) {
            if (state == PoolState.CLOSED) return;
            stopThreads();
            fixedBuffers.freeAll();
            synchronized (workLock) {
                state = PoolState.CLOSED;
            }
        }
    }

    public boolean updateSections() {
        Throwable failure = workerFailure;
        if (failure != null) {
            workerFailure = null;
            if (failure instanceof Error error) throw error;
            throw new IllegalStateException("Chunk worker failed during recovery", failure);
        }
        BuildTask failed;
        while ((failed = failedBuilds.poll()) != null) failed.section.retryFailedBuild(failed);

        CompileResult result;
        boolean updated = false;
        while ((result = compileResults.poll()) != null) {
            try {
                doSectionUpdate(result);
                updated = true;
            } finally {
                result.release();
            }
        }
        return updated;
    }

    public void scheduleSectionUpdate(CompileResult result) {
        synchronized (workLock) {
            if (acceptingWork()) {
                compileResults.add(result);
                return;
            }
        }
        result.release();
    }

    private boolean canPublish(CompileResult result) {
        if (!result.isSectionStateValid()) return false;
        if (result.sceneKey != null && !result.isSceneStateValid()) {
            SceneManager.INSTANCE.recordDroppedCompletion();
            return false;
        }
        if (result.terrainSurfaceKey != null && !result.isTerrainSurfaceStateValid()) {
            TerrainSurfaceManager.INSTANCE.metrics().recordRejected();
            return false;
        }

        WorldRenderer renderer = WorldRenderer.getInstance();
        ChunkAreaManager manager = renderer == null ? null : renderer.getChunkAreaManager();
        ChunkArea area = result.renderSection.getChunkArea();
        return manager != null && manager.getChunkArea(area.index) == area;
    }

    private void doSectionUpdate(CompileResult result) {
        if (!canPublish(result)) return;

        long generation = gridGeneration;
        SceneSectionSnapshot scene = extractScene(result);
        DrawBuffers buffers = result.renderSection.getChunkArea().getDrawBuffers();
        DrawBuffers.PendingUpload pending = buffers.stage(result);
        // The staging copy is synchronous. Only metadata and GPU offsets survive result.release().
        Runnable complete = () -> {
            if (generation != gridGeneration || !canPublish(result)) {
                pending.discard();
                return;
            }
            pending.commit();
            if (!result.fullUpdate) return;

            result.updateSection();
            // The camera may have stopped moving while a sort for the old mesh was in flight.
            if (result.needsResort()) result.renderSection.resortTransparency(this);
            if (result.terrainSurfaceCapture != null) {
                TerrainSurfaceManager.INSTANCE.publishAccepted(result.terrainSurfaceKey, result.terrainSurfaceCapture);
            }
            if (scene != null) {
                SceneManager.INSTANCE.publishIfCurrent(result.sceneKey, result.sceneGeneration, scene);
            }
        };
        if (UploadManager.INSTANCE.hasPendingUploads()) {
            UploadManager.INSTANCE.addCompletionCallback(complete);
        } else {
            complete.run();
        }
    }

    private static SceneSectionSnapshot extractScene(CompileResult result) {
        if (!result.fullUpdate || result.sceneKey == null || !SceneManager.INSTANCE.hasSubscribers()) return null;
        try {
            return SceneGeometryExtractor.extract(result.sceneKey, result.sceneGeneration, result.renderedLayers);
        } catch (RuntimeException exception) {
            Initializer.LOGGER.error("Failed to extract terrain geometry for {} generation {}",
                    result.sceneKey, result.sceneGeneration, exception);
            return null;
        }
    }

    public boolean isIdle() {
        synchronized (workLock) {
            return active == 0 && highPriorityTasks.isEmpty() && lowPriorityTasks.isEmpty()
                    && compileResults.isEmpty() && failedBuilds.isEmpty() && workerFailure == null;
        }
    }

    public boolean hasPendingWork() {
        return !isIdle();
    }

    public void clearBatchQueue() {
        synchronized (workLock) {
            ChunkTask task;
            while ((task = highPriorityTasks.poll()) != null) task.cancel();
            while ((task = lowPriorityTasks.poll()) != null) task.cancel();
        }
    }

    public String getStats() {
        synchronized (workLock) {
            return "iT: " + (workers.length - active) + " Ts: " + (highPriorityTasks.size() + lowPriorityTasks.size());
        }
    }

    public BuilderResources[] getResourcesArray() {
        synchronized (workLock) {
            BuilderResources[] resources = new BuilderResources[workers.length];
            for (int i = 0; i < workers.length; i++) resources[i] = workers[i].resources;
            return resources;
        }
    }
}
