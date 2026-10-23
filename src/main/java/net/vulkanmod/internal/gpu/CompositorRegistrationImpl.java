package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.CompositorRegistration;

/** Internal owner-bound compositor registration. */
final class CompositorRegistrationImpl implements CompositorRegistration {
    private final WorldCompositorManager manager;
    private final String ownerId;
    private final ManagedGpuImageImpl image;
    private boolean active = true;

    CompositorRegistrationImpl(WorldCompositorManager manager, String ownerId, ManagedGpuImageImpl image) {
        this.manager = manager;
        this.ownerId = ownerId;
        this.image = image;
    }

    @Override
    public synchronized boolean isActive() {
        return active && manager.isCurrent(this) && image.state() == net.vulkanmod.api.gpu.GpuResourceState.ACTIVE;
    }

    @Override
    public void close() {
        synchronized (this) {
            if (!active) {
                return;
            }
        }
        manager.release(this, ownerId, image);
        synchronized (this) {
            active = false;
        }
    }

    synchronized void deactivate() {
        active = false;
    }

    ManagedGpuImageImpl image() {
        return image;
    }

    String ownerId() {
        return ownerId;
    }
}
