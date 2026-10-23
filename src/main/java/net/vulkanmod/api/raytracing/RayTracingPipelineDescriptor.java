package net.vulkanmod.api.raytracing;

/** Exactly one shader per role; entry-point stage compatibility is checked at creation. */
public record RayTracingPipelineDescriptor(
        RayTracingShaderCode raygen, RayTracingShaderCode miss, RayTracingShaderCode closestHit) {

    public RayTracingPipelineDescriptor {
        if (raygen == null || miss == null || closestHit == null) {
            throw new RayTracingException(RayTracingFailure.INVALID_SHADER,
                    "One raygen, one miss and one triangle closest-hit shader are required");
        }
    }
}
