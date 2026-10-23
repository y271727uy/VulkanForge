package net.vulkanmod.vulkan.sync;

import java.util.ArrayList;
import java.util.List;

/**
 * Fence-indexed GPU retirement callbacks. Callers invoke
 * {@link #beginFrameAfterFence(int)} only after the corresponding frame fence
 * has completed. Final shutdown uses {@link #drainAfterDeviceIdle()} after a
 * device-wide idle, which drains every remaining callback.
 */
public final class GpuRetirementQueue {
    private final List<Runnable>[] callbacks;
    private final List<SerialCallback> submissionCallbacks = new ArrayList<>();

    @SuppressWarnings("unchecked")
    public GpuRetirementQueue(int frameCount) {
        if (frameCount <= 0) {
            throw new IllegalArgumentException("frameCount must be positive");
        }
        callbacks = (List<Runnable>[]) new List<?>[frameCount];
        for (int i = 0; i < frameCount; i++) {
            callbacks[i] = new ArrayList<>();
        }
    }

    public synchronized void retireAfterFrame(int frame, Runnable callback) {
        checkFrame(frame);
        if (callback == null) {
            throw new IllegalArgumentException("callback must not be null");
        }
        callbacks[frame].add(callback);
    }

    public synchronized int beginFrameAfterFence(int frame) {
        checkFrame(frame);
        return drain(callbacks[frame]);
    }

    public synchronized int drainAfterDeviceIdle() {
        int drained = 0;
        boolean hadCallbacks;
        do {
            hadCallbacks = false;
            for (List<Runnable> frameCallbacks : callbacks) {
                if (!frameCallbacks.isEmpty()) {
                    hadCallbacks = true;
                    drained += drain(frameCallbacks);
                }
            }
            if (!submissionCallbacks.isEmpty()) {
                List<SerialCallback> ready = new ArrayList<>(submissionCallbacks);
                submissionCallbacks.clear();
                ready.forEach(callback -> callback.callback().run());
                drained += ready.size();
                hadCallbacks = true;
            }
        } while (hadCallbacks);
        return drained;
    }

    public synchronized void retireAfterSubmission(long submissionSerial, Runnable callback) {
        if (submissionSerial < 0L) {
            throw new IllegalArgumentException("submissionSerial must not be negative");
        }
        if (callback == null) {
            throw new IllegalArgumentException("callback must not be null");
        }
        submissionCallbacks.add(new SerialCallback(submissionSerial, callback));
    }

    public synchronized int drainCompletedSubmission(long completedSerial) {
        if (completedSerial < 0L) {
            throw new IllegalArgumentException("completedSerial must not be negative");
        }
        int drained = 0;
        for (int i = submissionCallbacks.size() - 1; i >= 0; i--) {
            SerialCallback callback = submissionCallbacks.get(i);
            if (callback.submissionSerial() <= completedSerial) {
                submissionCallbacks.remove(i);
                callback.callback().run();
                drained++;
            }
        }
        return drained;
    }

    public synchronized int pendingCount() {
        int pending = 0;
        for (List<Runnable> frameCallbacks : callbacks) {
            pending += frameCallbacks.size();
        }
        return pending + submissionCallbacks.size();
    }

    private static int drain(List<Runnable> frameCallbacks) {
        if (frameCallbacks.isEmpty()) {
            return 0;
        }
        List<Runnable> ready = new ArrayList<>(frameCallbacks);
        frameCallbacks.clear();
        ready.forEach(Runnable::run);
        return ready.size();
    }

    private void checkFrame(int frame) {
        if (frame < 0 || frame >= callbacks.length) {
            throw new IllegalArgumentException("frame index is outside the retirement queue: " + frame);
        }
    }

    private record SerialCallback(long submissionSerial, Runnable callback) {
    }
}
