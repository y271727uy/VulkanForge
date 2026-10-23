package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.GpuBufferDescriptor;
import net.vulkanmod.api.gpu.GpuBufferUsage;
import net.vulkanmod.api.gpu.GpuCompletion;
import net.vulkanmod.api.gpu.GpuResourceState;
import net.vulkanmod.api.gpu.ManagedGpuBuffer;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/** Internal owner-bound implementation of the public logical buffer view. */
final class ManagedGpuBufferImpl implements ManagedGpuBuffer {
    private final ManagedGpuResourceManager manager;
    private final String ownerId;
    private final long size;
    private final Set<GpuBufferUsage> usage;
    private final String debugLabel;
    private final Object backendBuffer;
    private final Set<ManagedGpuCompletion> pendingCompletions = new HashSet<>();

    private volatile GpuResourceState state = GpuResourceState.ACTIVE;
    private volatile String failureDiagnostic = "";
    private int pendingOperations;
    private boolean retirementScheduled;

    ManagedGpuBufferImpl(ManagedGpuResourceManager manager, String ownerId,
                         GpuBufferDescriptor descriptor, Object backendBuffer) {
        this.manager = manager;
        this.ownerId = ownerId;
        this.size = descriptor.size();
        this.usage = descriptor.usage();
        this.debugLabel = descriptor.debugLabel();
        this.backendBuffer = backendBuffer;
    }

    @Override
    public long size() {
        return size;
    }

    @Override
    public Set<GpuBufferUsage> usage() {
        return usage;
    }

    @Override
    public String debugLabel() {
        return debugLabel;
    }

    @Override
    public GpuResourceState state() {
        return state;
    }

    @Override
    public Optional<String> failureDiagnostic() {
        return failureDiagnostic.isBlank() ? Optional.empty() : Optional.of(failureDiagnostic);
    }

    @Override
    public GpuCompletion upload(ByteBuffer source, long destinationOffset) {
        return manager.upload(ownerId, this, source, destinationOffset);
    }

    @Override
    public void close() {
        manager.close(ownerId, this);
    }

    String ownerId() {
        return ownerId;
    }

    ManagedGpuResourceManager manager() {
        return manager;
    }

    Object backendBuffer() {
        return backendBuffer;
    }

    int pendingOperations() {
        return pendingOperations;
    }

    boolean retirementScheduled() {
        return retirementScheduled;
    }

    void addPending(ManagedGpuCompletion completion) {
        pendingCompletions.add(completion);
        pendingOperations++;
    }

    boolean complete(ManagedGpuCompletion completion) {
        if (!pendingCompletions.remove(completion)) {
            return false;
        }
        pendingOperations--;
        completion.complete();
        return true;
    }

    boolean fail(ManagedGpuCompletion completion, String diagnostic) {
        if (!pendingCompletions.remove(completion)) {
            return false;
        }
        pendingOperations--;
        completion.fail(diagnostic);
        state = GpuResourceState.FAILED;
        failureDiagnostic = diagnostic;
        return true;
    }

    void failPending(String diagnostic) {
        for (ManagedGpuCompletion completion : pendingCompletions) {
            completion.fail(diagnostic);
        }
        pendingCompletions.clear();
        pendingOperations = 0;
        state = GpuResourceState.CLOSED;
        failureDiagnostic = diagnostic;
    }

    void markClosing() {
        if (state == GpuResourceState.ACTIVE) {
            state = GpuResourceState.CLOSING;
        }
    }

    void markRetirementScheduled() {
        retirementScheduled = true;
        if (state != GpuResourceState.FAILED) {
            state = GpuResourceState.CLOSED;
        }
    }

    void markShutdown(String diagnostic) {
        failureDiagnostic = diagnostic;
        state = GpuResourceState.CLOSED;
    }
}
