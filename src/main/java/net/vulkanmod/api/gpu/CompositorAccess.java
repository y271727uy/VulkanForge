package net.vulkanmod.api.gpu;

/** Owner-bound access to VulkanMod's controlled world-image compositor. */
public interface CompositorAccess {
    boolean isAvailable();

    /** Registers one uploaded compositor-compatible image as the exclusive world source. */
    CompositorRegistration setWorldSource(ManagedGpuImage image);

    static CompositorAccess unavailable() {
        return new CompositorAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public CompositorRegistration setWorldSource(ManagedGpuImage image) {
                throw new GpuResourceException(
                        GpuResourceFailure.SERVICE_UNAVAILABLE,
                        "The world compositor is unavailable before renderer readiness or after shutdown");
            }
        };
    }
}
