package net.vulkanmod.api.nativebackend;

import java.util.Objects;

/** Immutable status snapshot for a backend lifecycle operation. */
public record NativeBackendStatus(
        NativeBackendState state,
        NativeBackendFailure failure,
        String message) {
    public NativeBackendStatus {
        state = Objects.requireNonNull(state, "state cannot be null");
        failure = Objects.requireNonNull(failure, "failure cannot be null");
        message = Objects.requireNonNull(message, "message cannot be null").trim();
    }

    public static NativeBackendStatus discovered() {
        return new NativeBackendStatus(
                NativeBackendState.DISCOVERED, NativeBackendFailure.NONE, "Backend discovered");
    }

    public static NativeBackendStatus loading() {
        return new NativeBackendStatus(
                NativeBackendState.LOADING, NativeBackendFailure.NONE, "Backend is loading");
    }

    public static NativeBackendStatus active(String message) {
        return new NativeBackendStatus(
                NativeBackendState.ACTIVE, NativeBackendFailure.NONE, message);
    }

    public static NativeBackendStatus degraded(String message, NativeBackendFailure failure) {
        return new NativeBackendStatus(
                NativeBackendState.DEGRADED, failure, message);
    }

    public static NativeBackendStatus unavailable(String message) {
        return new NativeBackendStatus(
                NativeBackendState.UNAVAILABLE, NativeBackendFailure.BACKEND_UNAVAILABLE, message);
    }

    public static NativeBackendStatus shutdown() {
        return new NativeBackendStatus(
                NativeBackendState.SHUTDOWN, NativeBackendFailure.NONE, "Backend shut down");
    }

    public static NativeBackendStatus failed(NativeBackendFailure failure, String message) {
        if (failure == NativeBackendFailure.NONE) {
            throw new IllegalArgumentException("A failed status needs a failure category");
        }
        return new NativeBackendStatus(NativeBackendState.FAILED, failure, message);
    }

    public boolean isUsable() {
        return state == NativeBackendState.ACTIVE || state == NativeBackendState.DEGRADED;
    }
}
