package net.vulkanmod.api.gpu;

import java.util.Objects;

/** Deterministic public exception for a rejected managed GPU operation. */
public final class GpuResourceException extends RuntimeException {
    private final GpuResourceFailure failure;

    public GpuResourceException(GpuResourceFailure failure, String diagnostic) {
        super(requireDiagnostic(diagnostic));
        this.failure = Objects.requireNonNull(failure, "failure cannot be null");
    }

    public GpuResourceFailure failure() {
        return failure;
    }

    private static String requireDiagnostic(String diagnostic) {
        diagnostic = Objects.requireNonNull(diagnostic, "diagnostic cannot be null").trim();
        return diagnostic.isEmpty() ? "Managed GPU operation failed" : diagnostic;
    }
}
