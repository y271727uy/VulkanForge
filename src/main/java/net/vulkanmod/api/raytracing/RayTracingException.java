package net.vulkanmod.api.raytracing;

import java.util.Objects;

/** Public rejection with a stable category and a human-readable diagnostic. */
public final class RayTracingException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final RayTracingFailure failure;

    public RayTracingException(RayTracingFailure failure, String diagnostic) {
        super(requireDiagnostic(diagnostic));
        this.failure = Objects.requireNonNull(failure, "failure cannot be null");
    }

    public RayTracingFailure failure() {
        return failure;
    }

    private static String requireDiagnostic(String diagnostic) {
        diagnostic = Objects.requireNonNull(diagnostic, "diagnostic cannot be null").trim();
        return diagnostic.isEmpty() ? "Ray tracing operation failed" : diagnostic;
    }
}
