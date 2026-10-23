package net.vulkanmod.api.raytracing;

/** One bottom-level instance with a row-major 3x4 affine transform. */
public record RayTracingInstance(
        ManagedAccelerationStructure bottomLevel, float[] transform, int mask, int customIndex) {

    public RayTracingInstance {
        if (bottomLevel == null) {
            throw new RayTracingException(RayTracingFailure.INVALID_RESOURCE,
                    "A bottom-level acceleration structure is required");
        }
        if (bottomLevel.type() != AccelerationStructureType.BOTTOM_LEVEL) {
            throw new RayTracingException(RayTracingFailure.INVALID_GEOMETRY,
                    "Instances must reference a bottom-level acceleration structure");
        }
        if (transform == null || transform.length != 12) {
            throw new RayTracingException(RayTracingFailure.INVALID_GEOMETRY,
                    "Transform must contain exactly 12 row-major floats");
        }
        transform = transform.clone();
        for (float value : transform) {
            if (!Float.isFinite(value)) {
                throw new RayTracingException(RayTracingFailure.INVALID_GEOMETRY,
                        "Transform values must be finite");
            }
        }
        if (mask < 0 || mask > 255 || customIndex < 0 || customIndex > 0xFFFFFF) {
            throw new RayTracingException(RayTracingFailure.INVALID_GEOMETRY,
                    "Mask must be 0..255 and custom index must be 0..16777215");
        }
    }

    @Override
    public float[] transform() {
        return transform.clone();
    }
}
