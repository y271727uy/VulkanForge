package net.vulkanmod.api.raytracing;

import java.util.Optional;

/** Opaque, core-owned acceleration structure. */
public interface ManagedAccelerationStructure extends AutoCloseable {
    AccelerationStructureType type();

    RayTracingResourceState state();

    /** Terminal diagnostic, if this resource entered FAILED state. */
    Optional<String> failureDiagnostic();

    /** Idempotent logical close; destruction remains core-managed and deferred. */
    @Override
    void close();
}
