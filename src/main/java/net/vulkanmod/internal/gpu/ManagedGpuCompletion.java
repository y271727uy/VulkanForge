package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.GpuCompletion;

/** Internal completion token whose native synchronization details never escape. */
final class ManagedGpuCompletion implements GpuCompletion {
    private volatile Status status = Status.PENDING;
    private volatile String diagnostic = "";

    @Override
    public Status status() {
        return status;
    }

    @Override
    public String diagnostic() {
        return diagnostic;
    }

    synchronized void complete() {
        if (status == Status.PENDING) {
            status = Status.COMPLETE;
        }
    }

    synchronized void fail(String diagnostic) {
        if (status == Status.PENDING) {
            this.diagnostic = diagnostic == null || diagnostic.isBlank()
                    ? "Managed GPU operation failed"
                    : diagnostic;
            status = Status.FAILED;
        }
    }
}
