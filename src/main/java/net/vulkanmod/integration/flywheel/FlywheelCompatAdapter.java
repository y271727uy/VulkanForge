package net.vulkanmod.integration.flywheel;

import net.vulkanmod.Initializer;
import net.vulkanmod.integration.CompatEnvironment;
import net.vulkanmod.integration.opengl.GlCapabilityPolicy;
import net.vulkanmod.integration.opengl.GlCompatRuntime;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Narrow reflection boundary for the audited Flywheel 1.0.5 surface.  The
 * main VulkanMod runtime has no Flywheel linkage; all optional-class access is
 * centralized here and every failure is surfaced to activation policy.
 */
public final class FlywheelCompatAdapter {
    public static final String GL_COMPAT_CLASS = "dev.engine_room.flywheel.backend.gl.GlCompat";
    public static final String BACKEND_MANAGER_IMPL_CLASS = "dev.engine_room.flywheel.impl.BackendManagerImpl";

    private static final String BACKEND_MANAGER_GET_STRING = "getBackendString";

    private static boolean prepared;
    private static CompatEnvironment environment;
    private static int backendSelectionsObserved;
    private static int allowedSelections;
    private static int forcedToOff;
    private static int policyFailures;
    private static String lastBackendId = "[not-observed]";

    private FlywheelCompatAdapter() {
    }

    /** Records loader metadata for the optional enforcement mixin even when the provider is OFF. */
    public static synchronized void observeEnvironment(CompatEnvironment detected) {
        environment = detected;
    }

    public static synchronized void prepareBeforeProvider(CompatEnvironment detected) {
        if (!detected.flywheelLoaded()) {
            environment = detected;
            return;
        }
        if (detected.detectionFailed() || !detected.flywheelVersionSupported()) {
            throw new FlywheelPolicyException("Flywheel version is not verified: " + detected.flywheelVersion()
                    + " (supported=" + CompatEnvironment.VALIDATED_FLYWHEEL_VERSION + ")");
        }
        requireProviderAbsent();
        requireNoNativeContext();

        try {
            Class.forName(GL_COMPAT_CLASS, true, FlywheelCompatAdapter.class.getClassLoader());
            FlywheelGlState state = readGlState();
            require(state.capabilities == null, "Flywheel GlCompat.CAPABILITIES was not null before provider installation");
            require(!state.supportsInstancing, "Flywheel instancing support was enabled unexpectedly");
            require(!state.supportsIndirect, "Flywheel indirect support was enabled unexpectedly");
            require(!state.supportsDsa, "Flywheel DSA support was enabled unexpectedly");
            require("V150".equals(state.maxGlslVersion), "Flywheel GLSL fallback was not V150: " + state.maxGlslVersion);

            environment = detected;
            prepared = true;
            Initializer.LOGGER.info("VULKANMOD_FLYWHEEL_DETECTED createLoaded={} createVersion={} flywheelLoaded={} flywheelVersion={} supported=true",
                    detected.createLoaded(), detected.createVersion(), detected.flywheelLoaded(), detected.flywheelVersion());
            Initializer.LOGGER.info("VULKANMOD_FLYWHEEL_GL_ISOLATION caps=null instancing=false indirect=false dsa=false glsl={} driver={}",
                    state.maxGlslVersion, state.driver);
        } catch (FlywheelPolicyException failure) {
            policyFailures++;
            throw failure;
        } catch (Throwable failure) {
            policyFailures++;
            throw new FlywheelPolicyException("Flywheel 1.0.5 compatibility bootstrap failed", failure);
        }
    }

    public static synchronized void verifyProviderIsolation() {
        if (environment == null || !environment.flywheelLoaded()) {
            return;
        }
        if (!prepared) {
            throw new FlywheelPolicyException("Flywheel provider isolation was requested before bootstrap");
        }
        try {
            require(GlCompatRuntime.isInstalled(), "semantic provider is not installed");
            require(org.lwjgl.opengl.GL.getCapabilities() != null, "global GLCapabilities is absent after provider installation");
            FlywheelGlState state = readGlState();
            require(state.capabilities == null, "Flywheel cached capabilities changed after provider installation");
            require(!state.supportsInstancing && !state.supportsIndirect && !state.supportsDsa,
                    "Flywheel support flags changed after provider installation");
            require("V150".equals(state.maxGlslVersion), "Flywheel GLSL fallback changed after provider installation");
            Initializer.LOGGER.info("VULKANMOD_FLYWHEEL_CAPABILITY_ISOLATION_PASS globalCapsPresent=true flywheelCaps=null instancing=false indirect=false dsa=false glsl={}",
                    state.maxGlslVersion);
        } catch (FlywheelPolicyException failure) {
            policyFailures++;
            throw failure;
        } catch (Throwable failure) {
            policyFailures++;
            throw new FlywheelPolicyException("Flywheel capability isolation verification failed", failure);
        }
    }

    /** Called from the optional BackendManagerImpl mixin at chooseBackend return. */
    public static synchronized void enforceSelectedBackend() {
        if (environment == null || !environment.flywheelLoaded()) {
            return;
        }
        backendSelectionsObserved++;
        String selected = readBackendId();
        lastBackendId = selected;
        if (FlywheelBackendPolicy.isBackendAllowed(selected)) {
            allowedSelections++;
            Initializer.LOGGER.debug("VULKANMOD_FLYWHEEL_BACKEND_POLICY mode=SAFE_FALLBACK selected={} allowed=true", selected);
            return;
        }

        forcedToOff++;
        setOffBackend();
        lastBackendId = FlywheelBackendPolicy.OFF_BACKEND_ID;
        Initializer.LOGGER.warn("VULKANMOD_FLYWHEEL_BACKEND_POLICY mode=SAFE_FALLBACK selected={} allowed=false forcedTo={}",
                selected, FlywheelBackendPolicy.OFF_BACKEND_ID);
    }

    public static synchronized String currentBackendId() {
        if (environment == null || !environment.flywheelLoaded()) {
            return "[flywheel-absent]";
        }
        String selected = readBackendId();
        lastBackendId = selected;
        return selected;
    }

    public static synchronized boolean prepared() {
        return prepared;
    }

    public static synchronized boolean flywheelCapabilitiesNull() {
        return environment != null && environment.flywheelLoaded() && readGlState().capabilities == null;
    }

    public static synchronized boolean supportsInstancing() {
        return readGlState().supportsInstancing;
    }

    public static synchronized boolean supportsIndirect() {
        return readGlState().supportsIndirect;
    }

    public static synchronized boolean supportsDsa() {
        return readGlState().supportsDsa;
    }

    public static synchronized String maxGlslVersion() {
        return readGlState().maxGlslVersion;
    }

    public static synchronized String lastBackendId() {
        return lastBackendId;
    }

    public static synchronized int backendSelectionsObserved() {
        return backendSelectionsObserved;
    }

    public static synchronized int allowedSelections() {
        return allowedSelections;
    }

    public static synchronized int forcedToOff() {
        return forcedToOff;
    }

    public static synchronized int policyFailures() {
        return policyFailures;
    }

    private static void requireProviderAbsent() {
        if (GlCompatRuntime.isInstalled() || GlCapabilityPolicy.semanticGlProviderInstalled()) {
            throw new FlywheelPolicyException("Flywheel must initialize before the semantic provider");
        }
    }

    private static void requireNoNativeContext() {
        if (GlCapabilityPolicy.nativeOpenGlAvailable()) {
            throw new FlywheelPolicyException("nativeOpenGlAvailable became true during Flywheel bootstrap");
        }
        long window = VRenderSystem.windowHandle();
        if (window == 0L || GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_CLIENT_API) != GLFW.GLFW_NO_API) {
            throw new FlywheelPolicyException("Flywheel bootstrap requires a GLFW_NO_API window");
        }
        if (GLFW.glfwGetCurrentContext() != 0L) {
            throw new FlywheelPolicyException("Flywheel bootstrap found a current native OpenGL context");
        }
    }

    private static FlywheelGlState readGlState() {
        try {
            Class<?> type = Class.forName(GL_COMPAT_CLASS, false, FlywheelCompatAdapter.class.getClassLoader());
            return new FlywheelGlState(
                    staticField(type, "CAPABILITIES"),
                    booleanField(type, "SUPPORTS_INSTANCING"),
                    booleanField(type, "SUPPORTS_INDIRECT"),
                    booleanField(type, "SUPPORTS_DSA"),
                    normalizeGlslVersion(String.valueOf(staticField(type, "MAX_GLSL_VERSION"))),
                    String.valueOf(staticField(type, "DRIVER")));
        } catch (Throwable failure) {
            throw new FlywheelPolicyException("Unable to inspect Flywheel GlCompat state", failure);
        }
    }

    private static String readBackendId() {
        try {
            Class<?> manager = Class.forName(BACKEND_MANAGER_IMPL_CLASS, true,
                    FlywheelCompatAdapter.class.getClassLoader());
            Method method = manager.getDeclaredMethod(BACKEND_MANAGER_GET_STRING);
            method.setAccessible(true);
            return String.valueOf(method.invoke(null));
        } catch (Throwable failure) {
            throw new FlywheelPolicyException("Unable to inspect Flywheel selected backend", failure);
        }
    }

    private static void setOffBackend() {
        try {
            Class<?> manager = Class.forName(BACKEND_MANAGER_IMPL_CLASS, false,
                    FlywheelCompatAdapter.class.getClassLoader());
            Field backend = manager.getDeclaredField("backend");
            Field offBackend = manager.getDeclaredField("OFF_BACKEND");
            backend.setAccessible(true);
            offBackend.setAccessible(true);
            Object selected = backend.get(null);
            Object off = offBackend.get(null);
            if (selected != off) {
                backend.set(null, off);
            }
        } catch (Throwable failure) {
            policyFailures++;
            throw new FlywheelPolicyException("Unable to enforce Flywheel safe fallback backend", failure);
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

    private static String normalizeGlslVersion(String value) {
        return "150".equals(value) ? "V150" : value;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new FlywheelPolicyException(message);
        }
    }

    private record FlywheelGlState(Object capabilities, boolean supportsInstancing, boolean supportsIndirect,
                                   boolean supportsDsa, String maxGlslVersion, String driver) {
    }

    public static final class FlywheelPolicyException extends IllegalStateException {
        public FlywheelPolicyException(String message) {
            super(message);
        }

        public FlywheelPolicyException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
