package net.vulkanmod.api.raytracing;

import java.util.Optional;

/** Opaque registration for a core-scheduled ray tracing pass. */
public interface RayTracingPassRegistration extends AutoCloseable {
    RayTracingResourceState state();

    /** Terminal diagnostic, if this registration entered FAILED state. */
    Optional<String> failureDiagnostic();

    /** Idempotently unregisters the pass; referenced resources remain caller-owned. */
    @Override
    void close();
}
