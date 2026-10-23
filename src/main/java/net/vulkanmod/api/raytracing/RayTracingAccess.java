package net.vulkanmod.api.raytracing;

import net.vulkanmod.api.gpu.ManagedGpuImage;

import java.util.List;

/**
 * Owner-bound access to managed ray tracing. Operations reject invalid ownership,
 * unavailable capabilities, resource lifecycle violations and wrong-thread use
 * with {@link RayTracingException}.
 */
public interface RayTracingAccess {
    boolean isAvailable();

    ManagedAccelerationStructure createBottomLevel(RayTracingTriangleGeometry geometry);

    /** Snapshots the instance list before returning; referenced resources remain caller-owned. */
    ManagedAccelerationStructure createTopLevel(List<RayTracingInstance> instances);

    ManagedRayTracingPipeline createPipeline(RayTracingPipelineDescriptor descriptor);

    /** Registers a pass using a ready pipeline, top-level structure and compatible output image. */
    RayTracingPassRegistration registerPass(ManagedRayTracingPipeline pipeline,
                                          ManagedAccelerationStructure topLevel,
                                          ManagedGpuImage output);

    /** Safe default: discovery returns false and every operation rejects without side effects. */
    static RayTracingAccess unavailable() {
        return new RayTracingAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public ManagedAccelerationStructure createBottomLevel(RayTracingTriangleGeometry geometry) {
                throw unavailableFailure();
            }

            @Override
            public ManagedAccelerationStructure createTopLevel(List<RayTracingInstance> instances) {
                throw unavailableFailure();
            }

            @Override
            public ManagedRayTracingPipeline createPipeline(RayTracingPipelineDescriptor descriptor) {
                throw unavailableFailure();
            }

            @Override
            public RayTracingPassRegistration registerPass(ManagedRayTracingPipeline pipeline,
                                                           ManagedAccelerationStructure topLevel,
                                                           ManagedGpuImage output) {
                throw unavailableFailure();
            }

            private RayTracingException unavailableFailure() {
                return new RayTracingException(RayTracingFailure.SERVICE_UNAVAILABLE,
                        "Ray tracing access is unavailable");
            }
        };
    }
}
