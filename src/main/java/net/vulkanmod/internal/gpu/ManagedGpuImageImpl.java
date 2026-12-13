package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.GpuCompletion;
import net.vulkanmod.api.gpu.GpuImageDescriptor;
import net.vulkanmod.api.gpu.GpuImageFormat;
import net.vulkanmod.api.gpu.GpuImageUsage;
import net.vulkanmod.api.gpu.GpuResourceState;
import net.vulkanmod.api.gpu.ManagedGpuImage;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/** Internal owner-bound implementation of the public logical image view. */
final class ManagedGpuImageImpl implements ManagedGpuImage {
    private final ManagedGpuResourceManager manager;
    private final String ownerId;
    private final int width;
    private final int height;
    private final GpuImageFormat format;
    private final Set<GpuImageUsage> usage;
    private final String debugLabel;
    private final Object backendImage;
    private final Set<ManagedGpuCompletion> pendingCompletions = new HashSet<>();

    private volatile GpuResourceState state = GpuResourceState.ACTIVE;
    private volatile String failureDiagnostic = "";
    private boolean initialUploadComplete;
    private volatile boolean contentReady;
    private int pendingOperations;
    private boolean retirementScheduled;

    ManagedGpuImageImpl(ManagedGpuResourceManager manager, String ownerId,
                        GpuImageDescriptor descriptor, Object backendImage) {
        this.manager = manager;
        this.ownerId = ownerId;
        this.width = descriptor.width();
        this.height = descriptor.height();
        this.format = descriptor.format();
        this.usage = descriptor.usage();
        this.debugLabel = descriptor.debugLabel();
        this.backendImage = backendImage;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public GpuImageFormat format() {
        return format;
    }

    @Override
    public Set<GpuImageUsage> usage() {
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
    public GpuCompletion upload(ByteBuffer source) {
        return manager.upload(ownerId, this, source);
    }

    @Override
    public GpuCompletion uploadRegion(int mipLevel, int x, int y, int width, int height, ByteBuffer pixels) {
        return manager.uploadRegion(ownerId, this, mipLevel, x, y, width, height, pixels);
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

    Object backendImage() {
        return backendImage;
    }

    net.vulkanmod.gpu.blaze3d.textures.GpuTexture texture() {
        return (net.vulkanmod.gpu.blaze3d.textures.GpuTexture) backendImage;
    }

    /** The Vulkan image behind the texture, for the Vulkan-only compositor and ray-tracing services. */
    net.vulkanmod.vulkan.texture.VulkanImage vulkanImage() {
        return net.vulkanmod.gpu.blaze3d.vulkan.VulkanTextures.image(texture());
    }

    boolean initialUploadComplete() {
        return initialUploadComplete;
    }

    /** Internal readiness shared by CPU uploads and validated GPU producers. */
    boolean contentReady() {
        return contentReady;
    }

    void markContentReady() {
        contentReady = true;
    }

    void invalidateContent() {
        contentReady = false;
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
        initialUploadComplete = true;
        contentReady = true;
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
