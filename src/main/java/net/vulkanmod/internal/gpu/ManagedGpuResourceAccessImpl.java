package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.GpuBufferDescriptor;
import net.vulkanmod.api.gpu.GpuCompletion;
import net.vulkanmod.api.gpu.GpuImageDescriptor;
import net.vulkanmod.api.gpu.GpuResourceAccess;
import net.vulkanmod.api.gpu.ManagedGpuBuffer;
import net.vulkanmod.api.gpu.ManagedGpuImage;

import java.nio.ByteBuffer;

/** Owner-bound public service implementation. */
final class ManagedGpuResourceAccessImpl implements GpuResourceAccess {
    private final String ownerId;
    private final ManagedGpuResourceManager manager;

    ManagedGpuResourceAccessImpl(String ownerId, ManagedGpuResourceManager manager) {
        this.ownerId = ownerId;
        this.manager = manager;
    }

    @Override
    public boolean isAvailable() {
        return manager.isAvailable();
    }

    @Override
    public ManagedGpuBuffer createBuffer(GpuBufferDescriptor descriptor) {
        return manager.create(ownerId, descriptor);
    }

    @Override
    public ManagedGpuImage createImage(GpuImageDescriptor descriptor) {
        return manager.createImage(ownerId, descriptor);
    }

    @Override
    public GpuCompletion upload(ManagedGpuBuffer buffer, ByteBuffer source, long destinationOffset) {
        return manager.upload(ownerId, buffer, source, destinationOffset);
    }

    @Override
    public GpuCompletion upload(ManagedGpuImage image, ByteBuffer source) {
        return manager.upload(ownerId, image, source);
    }

    @Override
    public GpuCompletion uploadRegion(ManagedGpuImage image, int mipLevel, int x, int y,
                                      int width, int height, ByteBuffer pixels) {
        return manager.uploadRegion(ownerId, image, mipLevel, x, y, width, height, pixels);
    }

    @Override
    public void close(ManagedGpuBuffer buffer) {
        manager.close(ownerId, buffer);
    }

    @Override
    public void close(ManagedGpuImage image) {
        manager.close(ownerId, image);
    }

    @Override
    public long ownedResourceCount() {
        return manager.ownedResourceCount(ownerId);
    }

    @Override
    public long ownedAllocatedBytes() {
        return manager.ownedAllocatedBytes(ownerId);
    }
}
