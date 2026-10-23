package net.vulkanmod.api.nativebackend;

/** Stable public exception for registration and contract validation failures. */
public class NativeBackendException extends RuntimeException {
    private final NativeBackendFailure failure;

    public NativeBackendException(NativeBackendFailure failure, String message) {
        super(message);
        this.failure = requireFailure(failure);
    }

    public NativeBackendException(NativeBackendFailure failure, String message, Throwable cause) {
        super(message, cause);
        this.failure = requireFailure(failure);
    }

    public NativeBackendFailure failure() {
        return failure;
    }

    private static NativeBackendFailure requireFailure(NativeBackendFailure failure) {
        if (failure == null || failure == NativeBackendFailure.NONE) {
            throw new IllegalArgumentException("Native backend exception needs a failure category");
        }
        return failure;
    }
}
