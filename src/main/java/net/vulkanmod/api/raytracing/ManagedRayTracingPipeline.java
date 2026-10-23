package net.vulkanmod.api.raytracing;

import java.util.Optional;

/** Opaque pipeline containing one raygen, one miss and one triangle closest-hit shader. */
public interface ManagedRayTracingPipeline extends AutoCloseable {
    RayTracingResourceState state();

    /** Terminal diagnostic, if this resource entered FAILED state. */
    Optional<String> failureDiagnostic();

    /** Idempotent logical close; destruction remains core-managed and deferred. */
    @Override
    void close();
}
