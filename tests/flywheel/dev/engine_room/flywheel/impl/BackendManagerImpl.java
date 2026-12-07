package dev.engine_room.flywheel.impl;

/** Test-only selection slot; no native GL or visualization implementation. */
public final class BackendManagerImpl {
    static { net.vulkanmod.Initializer.optionalLoads++; }
    public static final Runnable OFF_BACKEND = dev.engine_room.flywheel.api.backend.BackendManager.offBackend();
    private static Runnable backend = () -> {};
    private static void chooseBackend() {}
    public static String getBackendString() { return backend == OFF_BACKEND ? "flywheel:off" : "fixture:gl"; }
}
