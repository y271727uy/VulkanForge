package net.vulkanmod.integration.flywheel;

import net.vulkanmod.Initializer;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.integration.CompatEnvironment;
import net.vulkanmod.integration.opengl.GlCompatRuntime;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Reflection boundary for optional Flywheel versions. Diagnostics never gate the GL provider. */
public final class FlywheelCompatAdapter {
    public static final String GL_COMPAT_CLASS = "dev.engine_room.flywheel.backend.gl.GlCompat";
    public static final String BACKEND_MANAGER_IMPL_CLASS = "dev.engine_room.flywheel.impl.BackendManagerImpl";

    private static boolean prepared;
    private static CompatEnvironment environment;
    private static int backendSelectionsObserved;
    private static int allowedSelections;
    private static int forcedToOff;
    private static int policyFailures;
    private static boolean backendFailureReported;
    private static String lastBackendId = "[not-observed]";

    private FlywheelCompatAdapter() {
    }

    /** Metadata only: do not initialize optional classes in the early Mixin plugin. */
    public static synchronized void observeEnvironment(CompatEnvironment detected) {
        if (BackendSelection.isVulkan()) environment = detected;
    }

    public static synchronized void prepareBeforeProvider(CompatEnvironment detected) {
        if (!BackendSelection.isVulkan()) return;
        environment = detected;
        if (!detected.flywheelLoaded()) return;
        Initializer.LOGGER.info("VULKANMOD_FLYWHEEL_DETECTED createLoaded={} createVersion={} flywheelLoaded=true flywheelVersion={} policy=FORCE_OFF versionGated=false",
                detected.createLoaded(), detected.createVersion(), detected.flywheelVersion());
        // Pre-initialization preserves the old null-caps isolation when possible. A different
        // GlCompat layout or late initialization is diagnostic, not an installation prerequisite.
        diagnoseIsolation("before-provider");
        prepared = true;
        enforceSelectedBackend();
        try {
            managerClass().getDeclaredMethod("chooseBackend");
        } catch (Throwable failure) {
            reportBackendFailure("chooseBackend hook unavailable; future backend reselection cannot be guaranteed", failure);
        }
    }

    public static synchronized void verifyProviderIsolation() {
        if (!BackendSelection.isVulkan() || environment == null || !environment.flywheelLoaded()) return;
        diagnoseIsolation("after-provider");
        enforceSelectedBackend();
    }

    private static void diagnoseIsolation(String stage) {
        try {
            FlywheelGlState state = readGlState();
            boolean isolated = state.capabilities == null && !state.supportsInstancing
                    && !state.supportsIndirect && !state.supportsDsa && "V150".equals(state.maxGlslVersion);
            if (isolated) {
                Initializer.LOGGER.info("VULKANMOD_FLYWHEEL_GL_ISOLATION stage={} isolated=true caps=null instancing=false indirect=false dsa=false glsl={} driver={}",
                        stage, state.maxGlslVersion, state.driver);
            } else {
                policyFailures++;
                Initializer.LOGGER.warn("VULKANMOD_FLYWHEEL_GL_ISOLATION stage={} isolated=false capsPresent={} instancing={} indirect={} dsa={} glsl={} diagnosticOnly=true policy=FORCE_OFF providerUnaffected=true",
                        stage, state.capabilities != null, state.supportsInstancing, state.supportsIndirect,
                        state.supportsDsa, state.maxGlslVersion);
            }
        } catch (Throwable failure) {
            policyFailures++;
            Initializer.LOGGER.warn("VULKANMOD_FLYWHEEL_GL_ISOLATION stage={} unavailable=true diagnosticOnly=true policy=FORCE_OFF providerUnaffected=true",
                    stage, failure);
        }
    }

    /** Called at chooseBackend HEAD (cancel on success) and RETURN (best-effort fallback). */
    public static synchronized boolean enforceSelectedBackend() {
        if (!BackendSelection.isVulkan()) return false;
        backendSelectionsObserved++;
        try {
            Class<?> manager = managerClass();
            Object off = FlywheelBackendAccess.offBackend(manager, FlywheelCompatAdapter.class.getClassLoader());
            Field selected = FlywheelBackendAccess.selectedField(manager, off);
            boolean alreadyOff = selected.get(null) == off;
            // Correctness is based on object identity, not a diagnostic getBackendString method.
            FlywheelBackendAccess.forceOff(manager, off);
            lastBackendId = FlywheelBackendPolicy.OFF_BACKEND_ID;
            if (alreadyOff) allowedSelections++;
            else forcedToOff++;
            if (backendSelectionsObserved == 1 || !alreadyOff || backendFailureReported) {
                Initializer.LOGGER.info("VULKANMOD_FLYWHEEL_BACKEND_POLICY mode=SAFE_FALLBACK selected={} enforced=true providerInstalled={}",
                        lastBackendId, GlCompatRuntime.isInstalled());
            }
            backendFailureReported = false;
            return true;
        } catch (Throwable failure) {
            lastBackendId = "[unknown]";
            reportBackendFailure("Unable to force flywheel:off; this Flywheel layout is unsupported and native GL backends may be unsafe", failure);
            return false;
        }
    }

    private static void reportBackendFailure(String reason, Throwable failure) {
        policyFailures++;
        if (!backendFailureReported) {
            backendFailureReported = true;
            Initializer.LOGGER.warn("VULKANMOD_FLYWHEEL_BACKEND_POLICY enforced=false version={} reason={} providerUnaffected=true",
                    environment == null ? "[unknown]" : environment.flywheelVersion(), reason, failure);
        }
    }

    public static synchronized String currentBackendId() {
        if (!BackendSelection.isVulkan()) return "[opengl-unmodified]";
        if (environment == null || !environment.flywheelLoaded()) return "[flywheel-absent]";
        try {
            Class<?> manager = managerClass();
            Object off = FlywheelBackendAccess.offBackend(manager, FlywheelCompatAdapter.class.getClassLoader());
            if (FlywheelBackendAccess.selectedField(manager, off).get(null) == off) {
                return lastBackendId = FlywheelBackendPolicy.OFF_BACKEND_ID;
            }
            Method method = manager.getDeclaredMethod("getBackendString");
            method.setAccessible(true);
            return lastBackendId = String.valueOf(method.invoke(null));
        } catch (Throwable failure) {
            reportBackendFailure("Unable to inspect Flywheel selected backend", failure);
            return lastBackendId = "[unknown]";
        }
    }

    public static synchronized boolean prepared() { return prepared; }
    public static synchronized boolean flywheelCapabilitiesNull() {
        return environment != null && environment.flywheelLoaded() && readGlState().capabilities == null;
    }
    public static synchronized boolean supportsInstancing() { return readGlState().supportsInstancing; }
    public static synchronized boolean supportsIndirect() { return readGlState().supportsIndirect; }
    public static synchronized boolean supportsDsa() { return readGlState().supportsDsa; }
    public static synchronized String maxGlslVersion() { return readGlState().maxGlslVersion; }
    public static synchronized String lastBackendId() { return lastBackendId; }
    public static synchronized int backendSelectionsObserved() { return backendSelectionsObserved; }
    public static synchronized int allowedSelections() { return allowedSelections; }
    public static synchronized int forcedToOff() { return forcedToOff; }
    public static synchronized int policyFailures() { return policyFailures; }

    private static Class<?> managerClass() throws ClassNotFoundException {
        return Class.forName(BACKEND_MANAGER_IMPL_CLASS, true, FlywheelCompatAdapter.class.getClassLoader());
    }

    private static FlywheelGlState readGlState() {
        if (!BackendSelection.isVulkan()) throw new FlywheelPolicyException("Flywheel inspection is Vulkan-only");
        try {
            Class<?> type = Class.forName(GL_COMPAT_CLASS, true, FlywheelCompatAdapter.class.getClassLoader());
            return new FlywheelGlState(staticField(type, "CAPABILITIES"),
                    booleanField(type, "SUPPORTS_INSTANCING"), booleanField(type, "SUPPORTS_INDIRECT"),
                    booleanField(type, "SUPPORTS_DSA"),
                    normalizeGlslVersion(String.valueOf(staticField(type, "MAX_GLSL_VERSION"))),
                    String.valueOf(staticField(type, "DRIVER")));
        } catch (Throwable failure) {
            throw new FlywheelPolicyException("Unable to inspect Flywheel GlCompat state", failure);
        }
    }

    private static Object staticField(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static boolean booleanField(Class<?> type, String name) throws ReflectiveOperationException {
        return Boolean.TRUE.equals(staticField(type, name));
    }

    private static String normalizeGlslVersion(String value) { return "150".equals(value) ? "V150" : value; }

    private record FlywheelGlState(Object capabilities, boolean supportsInstancing, boolean supportsIndirect,
                                   boolean supportsDsa, String maxGlslVersion, String driver) {
    }

    public static final class FlywheelPolicyException extends IllegalStateException {
        public FlywheelPolicyException(String message) { super(message); }
        public FlywheelPolicyException(String message, Throwable cause) { super(message, cause); }
    }
}
