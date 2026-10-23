package net.vulkanmod.dev;

/**
 * Render-thread camera capture request state.  A request is only completed
 * by the renderer after its pre-present GPU readback has finished.
 */
public final class DevCameraCaptureHandoff {
    public enum Status { UNKNOWN, PENDING, COMPLETED, FAILED }

    private long nextRequestId;
    private long pendingRequestId;
    private long completedRequestId = -1L;
    private long failedRequestId = -1L;

    public long request() {
        if (pendingRequestId != 0L) {
            return pendingRequestId;
        }
        pendingRequestId = ++nextRequestId;
        return pendingRequestId;
    }

    public long pendingRequestId() {
        return pendingRequestId;
    }

    public boolean shouldCaptureAtSafeFrame(boolean acquiredSwapchainImage) {
        return pendingRequestId != 0L && acquiredSwapchainImage;
    }

    public void completeAtSafeFrame(long requestId, boolean acquiredSwapchainImage) {
        requirePending(requestId);
        if (!acquiredSwapchainImage) {
            throw new IllegalStateException("camera capture completed without an acquired swapchain image");
        }
        pendingRequestId = 0L;
        completedRequestId = requestId;
    }

    public void fail(long requestId) {
        requirePending(requestId);
        pendingRequestId = 0L;
        failedRequestId = requestId;
    }

    public Status status(long requestId) {
        if (requestId <= 0L) {
            return Status.UNKNOWN;
        }
        if (requestId == pendingRequestId) {
            return Status.PENDING;
        }
        if (requestId == completedRequestId) {
            return Status.COMPLETED;
        }
        if (requestId == failedRequestId) {
            return Status.FAILED;
        }
        return Status.UNKNOWN;
    }

    private void requirePending(long requestId) {
        if (requestId <= 0L || requestId != pendingRequestId) {
            throw new IllegalArgumentException("camera capture request is not pending: " + requestId);
        }
    }
}
