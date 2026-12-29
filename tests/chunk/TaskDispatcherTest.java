package net.vulkanmod.render.chunk.build.task;

import net.vulkanmod.render.chunk.build.thread.BuilderResources;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class TaskDispatcherTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void await(CountDownLatch latch) {
        try {
            check(latch.await(5, TimeUnit.SECONDS), "timed out waiting for task");
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    private static ChunkTask task(Consumer<BuilderResources> body) {
        return new ChunkTask(null) {
            public String name() { return "fixture"; }
            public Result runTask(BuilderResources resources) {
                check(!resources.freed, "worker used released resources");
                body.accept(resources);
                return Result.SUCCESSFUL;
            }
        };
    }

    private static void priorityAndResize(TaskDispatcher dispatcher) throws Exception {
        dispatcher.createThreads(1);
        var started = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var results = new ArrayList<Integer>();
        var done = new CountDownLatch(4);
        dispatcher.schedule(task(resources -> {
            started.countDown();
            await(resume);
        }));
        await(started);
        check(!dispatcher.isIdle(), "claimed task reported idle");
        for (int i : List.of(1, 2, 3)) {
            ChunkTask next = task(resources -> {
                results.add(i);
                done.countDown();
            });
            next.highPriority = i != 1;
            dispatcher.schedule(next);
        }
        check(dispatcher.hasPendingWork(), "pending work");
        var pending = new CompileResult();
        dispatcher.scheduleSectionUpdate(pending);
        Thread resize = new Thread(() -> dispatcher.resizeThreads(1));
        resize.start();
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (resize.getState() != Thread.State.TIMED_WAITING && System.nanoTime() < limit) Thread.yield();
        check(resize.getState() == Thread.State.TIMED_WAITING, "resize did not join the busy worker");
        check(dispatcher.trySchedule(task(resources -> {
            results.add(4);
            done.countDown();
        })), "rejected task while resizing");
        resume.countDown();
        resize.join(5000);
        check(!resize.isAlive(), "resize did not finish");
        await(done);
        check(results.equals(List.of(2, 3, 1, 4)), "priority/FIFO " + results);
        check(!pending.released && !dispatcher.isIdle(), "lost completion during resize");
        dispatcher.stopThreads();
        check(pending.released && dispatcher.isIdle(), "undrained completion");
    }

    private static void stopDuringBuild(TaskDispatcher dispatcher) throws Exception {
        dispatcher.createThreads(1);
        var started = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var result = new CompileResult();
        ChunkTask active = task(resources -> {
            started.countDown();
            await(resume);
            check(!resources.freed, "freed before join");
            try {
                dispatcher.stopThreads();
                throw new AssertionError("worker allowed to join itself");
            } catch (IllegalStateException expected) {
                // A concurrent render-thread stop already owns the lifecycle lock.
            }
            dispatcher.scheduleSectionUpdate(result);
        });
        dispatcher.schedule(active);
        await(started);
        ChunkTask queued = task(resources -> { throw new AssertionError("old work ran"); });
        dispatcher.schedule(queued);
        var restored = new AtomicBoolean();
        Thread stop = new Thread(() -> {
            Thread.currentThread().interrupt();
            dispatcher.stopThreads();
            restored.set(Thread.currentThread().isInterrupted());
        });
        stop.start();
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!active.cancelled.get() && System.nanoTime() < limit) Thread.yield();
        check(active.cancelled.get(), "active task not cancelled");
        ChunkTask late = task(resources -> { throw new AssertionError("accepted after stop"); });
        check(!dispatcher.trySchedule(late) && late.cancelled.get(), "late submission");
        resume.countDown();
        stop.join(5000);
        check(!stop.isAlive() && restored.get(), "join failed or lost interrupt");
        check(queued.cancelled.get() && result.released && dispatcher.isIdle(), "shutdown left work");
        check(BuilderResources.live.get() == 0, "builder leak");
        var lateResult = new CompileResult();
        dispatcher.scheduleSectionUpdate(lateResult);
        check(lateResult.released && dispatcher.isIdle(), "late completion survived shutdown");
    }

    private static void recover(TaskDispatcher dispatcher) {
        dispatcher.createThreads(1);
        var damaged = new AtomicReference<BuilderResources>();
        var next = new CountDownLatch(1);
        dispatcher.schedule(task(resources -> {
            damaged.set(resources);
            throw new IllegalStateException("expected test failure");
        }));
        dispatcher.schedule(task(resources -> {
            check(damaged.get().freed && damaged.get() != resources, "dirty builder reused");
            next.countDown();
        }));
        await(next);
        var failedUpload = new CompileResult();
        dispatcher.scheduleSectionUpdate(failedUpload);
        try {
            dispatcher.updateSections();
            throw new AssertionError("expected upload failure");
        } catch (IllegalStateException expected) {
            check(failedUpload.released, "failed upload retained its buffers");
        }
        dispatcher.stopThreads();
        BuilderResources.failAt = 1;
        try {
            dispatcher.createThreads(3);
            throw new AssertionError("expected allocation failure");
        } catch (IllegalStateException expected) {
            check(BuilderResources.live.get() == 0, "partial startup leaked");
        } finally {
            BuilderResources.failAt = -1;
        }
    }

    public static void main(String[] args) throws Exception {
        var dispatcher = new TaskDispatcher();
        check(dispatcher.isIdle() && dispatcher.getResourcesArray().length == 0, "initial state");
        priorityAndResize(dispatcher);
        stopDuringBuild(dispatcher);
        recover(dispatcher);
        // Race first submission/stop against workers entering their wait loop.
        for (int i = 0; i < 200; i++) {
            dispatcher.createThreads(2);
            var done = new CountDownLatch(1);
            dispatcher.schedule(task(resources -> done.countDown()));
            await(done);
            dispatcher.stopThreads();
            check(dispatcher.isIdle(), "not idle after stop");
        }
        dispatcher.close();
        dispatcher.close();
        check(dispatcher.fixedBuffers.freed && BuilderResources.live.get() == 0, "shutdown leak");
        System.out.println("PASS chunk dispatcher lifecycle, priority, cancellation, recovery and 200 restarts");
    }
}
