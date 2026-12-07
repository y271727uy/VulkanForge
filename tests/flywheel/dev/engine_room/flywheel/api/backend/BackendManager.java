package dev.engine_room.flywheel.api.backend;

/** Test-only public API fixture, never included in the mod artifact. */
public final class BackendManager {
    private static final Runnable OFF = () -> {};

    public static Runnable offBackend() {
        return OFF;
    }
}
