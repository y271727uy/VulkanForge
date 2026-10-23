package net.vulkanmod.api.gpu;

import java.nio.ByteBuffer;

/** Owner-bound access to VulkanMod-managed fixed-size GPU buffers. */
public interface GpuResourceAccess {
    boolean isAvailable();

    ManagedGpuBuffer createBuffer(GpuBufferDescriptor descriptor);

    /** Creates one fixed-size, core-owned 2D image. */
    default ManagedGpuImage createImage(GpuImageDescriptor descriptor) {
        throw new GpuResourceException(GpuResourceFailure.SERVICE_UNAVAILABLE,
                "Managed GPU images are unavailable from this resource access object");
    }

    /** Owner-checked equivalent of {@link ManagedGpuBuffer#upload(ByteBuffer, long)}. */
    GpuCompletion upload(ManagedGpuBuffer buffer, ByteBuffer source, long destinationOffset);

    /** Owner-checked equivalent of {@link ManagedGpuImage#upload(ByteBuffer)}. */
    default GpuCompletion upload(ManagedGpuImage image, ByteBuffer source) {
        throw new GpuResourceException(GpuResourceFailure.SERVICE_UNAVAILABLE,
                "Managed GPU image uploads are unavailable from this resource access object");
    }

    /** Owner-checked equivalent of {@link ManagedGpuImage#uploadRegion(int, int, int, int, int, ByteBuffer)}. */
    default GpuCompletion uploadRegion(ManagedGpuImage image, int mipLevel, int x, int y,
                                       int width, int height, ByteBuffer pixels) {
        throw new GpuResourceException(GpuResourceFailure.SERVICE_UNAVAILABLE,
                "Managed GPU image region uploads are unavailable from this resource access object");
    }

    /** Owner-checked equivalent of {@link ManagedGpuBuffer#close()}. */
    void close(ManagedGpuBuffer buffer);

    /** Owner-checked equivalent of {@link ManagedGpuImage#close()}. */
    default void close(ManagedGpuImage image) {
        throw new GpuResourceException(GpuResourceFailure.SERVICE_UNAVAILABLE,
                "Managed GPU image close is unavailable from this resource access object");
    }

    /** Number of logically active resources owned by this access object. */
    long ownedResourceCount();

    /** Bytes in logically active resources owned by this access object. */
    long ownedAllocatedBytes();

    static GpuResourceAccess unavailable() {
        return new GpuResourceAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public ManagedGpuBuffer createBuffer(GpuBufferDescriptor descriptor) {
                throw unavailableFailure();
            }

            @Override
            public GpuCompletion upload(ManagedGpuBuffer buffer, ByteBuffer source, long destinationOffset) {
                throw unavailableFailure();
            }

            @Override
            public void close(ManagedGpuBuffer buffer) {
                throw unavailableFailure();
            }

            @Override
            public long ownedResourceCount() {
                return 0;
            }

            @Override
            public long ownedAllocatedBytes() {
                return 0;
            }

            private GpuResourceException unavailableFailure() {
                return new GpuResourceException(
                        GpuResourceFailure.SERVICE_UNAVAILABLE,
                        "Managed GPU resources are unavailable before renderer readiness or after shutdown");
            }
        };
    }
}
