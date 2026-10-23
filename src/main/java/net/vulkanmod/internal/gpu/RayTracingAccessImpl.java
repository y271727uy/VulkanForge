package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.ManagedGpuImage;
import net.vulkanmod.api.raytracing.*;

import java.util.List;

/** Owner identity is captured by the core, never supplied with an operation. */
final class RayTracingAccessImpl implements RayTracingAccess {
    private final String owner;
    private final RayTracingManager manager;

    RayTracingAccessImpl(String owner, RayTracingManager manager) {
        this.owner = owner;
        this.manager = manager;
    }

    @Override
    public boolean isAvailable() {
        return manager.available(owner);
    }

    @Override
    public ManagedAccelerationStructure createBottomLevel(RayTracingTriangleGeometry geometry) {
        manager.requireAccess(owner);
        return ManagedAccelerationStructureImpl.bottomLevel(manager, owner, geometry);
    }

    @Override
    public ManagedAccelerationStructure createTopLevel(List<RayTracingInstance> instances) {
        manager.requireAccess(owner);
        return ManagedAccelerationStructureImpl.topLevel(manager, owner, instances);
    }

    @Override
    public ManagedRayTracingPipeline createPipeline(RayTracingPipelineDescriptor descriptor) {
        manager.requireAccess(owner);
        return ManagedRayTracingPipelineImpl.create(manager, owner, descriptor);
    }

    @Override
    public RayTracingPassRegistration registerPass(ManagedRayTracingPipeline pipeline,
                                                  ManagedAccelerationStructure topLevel,
                                                  ManagedGpuImage output) {
        manager.requireAccess(owner);
        return manager.register(owner, pipeline, topLevel, output);
    }
}
