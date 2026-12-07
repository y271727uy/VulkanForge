package net.vulkanmod.integration.create;

import net.vulkanmod.Initializer;
import net.vulkanmod.integration.CompatEnvironment;
import net.vulkanmod.integration.CompatModDetection;
import net.vulkanmod.integration.flywheel.FlywheelBackendPolicy;
import net.vulkanmod.integration.flywheel.FlywheelCompatAdapter;
import net.vulkanmod.integration.opengl.GlCapabilityPolicy;
import net.vulkanmod.vulkan.Renderer;

import java.util.Locale;
import java.util.Objects;

/**
 * The single production admission policy for the narrow Create water-wheel
 * optimization.  This class deliberately has a pure evaluator so safety
 * gates remain testable without loading Minecraft or optional Create classes.
 */
public final class CreateKineticOptimizationPolicy {
    public static final String PROPERTY = "vulkanmod.createKineticOptimization";

    public enum Mode {
        AUTO, ON, OFF
    }

    public enum Reason {
        DISABLED_BY_DEFAULT,
        DISABLED_BY_USER,
        ENABLED_AUTO,
        ENABLED_FORCED,
        CREATE_ABSENT,
        UNSUPPORTED_CREATE_VERSION,
        FLYWHEEL_ABSENT,
        UNSUPPORTED_FLYWHEEL_VERSION,
        DETECTION_FAILED,
        NATIVE_OPENGL_PRESENT,
        FLYWHEEL_BACKEND_UNSAFE,
        RENDERER_INACTIVE,
        RUNTIME_CIRCUIT_BREAKER
    }

    /** Inputs used by the pure policy evaluator. */
    public record Environment(
            boolean createLoaded,
            boolean createVersionSupported,
            boolean flywheelLoaded,
            boolean flywheelVersionSupported,
            boolean detectionHealthy,
            boolean nativeOpenGlAvailable,
            boolean flywheelBackendAllowed,
            boolean rendererActive) {

        public static Environment supported() {
            return new Environment(true, true, true, true, true,
                    false, true, true);
        }

        public Environment withCreateLoaded(boolean value) {
            return new Environment(value, createVersionSupported, flywheelLoaded,
                    flywheelVersionSupported, detectionHealthy, nativeOpenGlAvailable,
                    flywheelBackendAllowed, rendererActive);
        }

        public Environment withCreateVersionSupported(boolean value) {
            return new Environment(createLoaded, value, flywheelLoaded,
                    flywheelVersionSupported, detectionHealthy, nativeOpenGlAvailable,
                    flywheelBackendAllowed, rendererActive);
        }

        public Environment withFlywheelLoaded(boolean value) {
            return new Environment(createLoaded, createVersionSupported, value,
                    flywheelVersionSupported, detectionHealthy, nativeOpenGlAvailable,
                    flywheelBackendAllowed, rendererActive);
        }

        public Environment withFlywheelVersionSupported(boolean value) {
            return new Environment(createLoaded, createVersionSupported, flywheelLoaded,
                    value, detectionHealthy, nativeOpenGlAvailable,
                    flywheelBackendAllowed, rendererActive);
        }

        public Environment withDetectionHealthy(boolean value) {
            return new Environment(createLoaded, createVersionSupported, flywheelLoaded,
                    flywheelVersionSupported, value, nativeOpenGlAvailable,
                    flywheelBackendAllowed, rendererActive);
        }

        public Environment withNativeOpenGlAvailable(boolean value) {
            return new Environment(createLoaded, createVersionSupported, flywheelLoaded,
                    flywheelVersionSupported, detectionHealthy, value,
                    flywheelBackendAllowed, rendererActive);
        }

        public Environment withFlywheelBackendAllowed(boolean value) {
            return new Environment(createLoaded, createVersionSupported, flywheelLoaded,
                    flywheelVersionSupported, detectionHealthy, nativeOpenGlAvailable,
                    value, rendererActive);
        }

        public Environment withRendererActive(boolean value) {
            return new Environment(createLoaded, createVersionSupported, flywheelLoaded,
                    flywheelVersionSupported, detectionHealthy, nativeOpenGlAvailable,
                    flywheelBackendAllowed, value);
        }
    }

    public record Decision(Mode configuredMode, boolean enabled, Reason reason) {
    }

    private static volatile RuntimeState runtimeState;
    private static volatile boolean circuitBroken;
    private static volatile String circuitBreakerReason;
    private static volatile String lastPolicyMarker;
    private static boolean invalidValueWarningReported;

    private CreateKineticOptimizationPolicy() {
    }

    /** Null means the property was absent: this opt-in optimization defaults to OFF. */
    public static Mode parseMode(String value) {
        if (value == null) {
            return Mode.OFF;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "auto" -> Mode.AUTO;
            case "on" -> Mode.ON;
            case "off" -> Mode.OFF;
            default -> Mode.OFF;
        };
    }

    public static boolean isValidModeValue(String value) {
        if (value == null) {
            return true;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "auto", "on", "off" -> true;
            default -> false;
        };
    }

    /** Retains the distinction between an absent property and an explicit OFF. */
    public static Decision evaluateConfigured(String raw, Environment environment, boolean circuitBroken) {
        if (raw == null) {
            return new Decision(Mode.OFF, false, Reason.DISABLED_BY_DEFAULT);
        }
        return evaluate(parseMode(raw), environment, circuitBroken);
    }

    /** Pure evaluation order: explicit OFF first, then hard environment gates. */
    public static Decision evaluate(Mode mode, Environment environment, boolean circuitBroken) {
        Mode configured = mode == null ? Mode.OFF : mode;
        if (configured == Mode.OFF) {
            return new Decision(configured, false, Reason.DISABLED_BY_USER);
        }
        if (circuitBroken) {
            return new Decision(configured, false, Reason.RUNTIME_CIRCUIT_BREAKER);
        }
        if (!environment.detectionHealthy()) {
            return new Decision(configured, false, Reason.DETECTION_FAILED);
        }
        if (!environment.createLoaded()) {
            return new Decision(configured, false, Reason.CREATE_ABSENT);
        }
        if (!environment.createVersionSupported()) {
            return new Decision(configured, false, Reason.UNSUPPORTED_CREATE_VERSION);
        }
        if (!environment.flywheelLoaded()) {
            return new Decision(configured, false, Reason.FLYWHEEL_ABSENT);
        }
        if (!environment.flywheelVersionSupported()) {
            return new Decision(configured, false, Reason.UNSUPPORTED_FLYWHEEL_VERSION);
        }
        if (environment.nativeOpenGlAvailable()) {
            return new Decision(configured, false, Reason.NATIVE_OPENGL_PRESENT);
        }
        if (!environment.flywheelBackendAllowed()) {
            return new Decision(configured, false, Reason.FLYWHEEL_BACKEND_UNSAFE);
        }
        if (!environment.rendererActive()) {
            return new Decision(configured, false, Reason.RENDERER_INACTIVE);
        }
        return new Decision(configured, true,
                configured == Mode.AUTO ? Reason.ENABLED_AUTO : Reason.ENABLED_FORCED);
    }

    /** Runtime decision, cached after renderer initialization and invalidated only by the session breaker. */
    public static Decision currentDecision() {
        RuntimeState cached = runtimeState;
        if (cached != null && !circuitBroken) {
            return cached.decision;
        }
        synchronized (CreateKineticOptimizationPolicy.class) {
            cached = runtimeState;
            if (cached == null) {
                CompatEnvironment detected = CompatModDetection.snapshot();
                String backend = "[not-observed]";
                boolean backendAllowed = false;
                if (detected.flywheelLoaded() && detected.flywheelVersionSupported()
                        && !detected.detectionFailed()) {
                    try {
                        backend = FlywheelCompatAdapter.currentBackendId();
                        backendAllowed = FlywheelBackendPolicy.isBackendAllowed(backend);
                    } catch (Throwable failure) {
                        Initializer.LOGGER.warn(
                                "Create optimization could not inspect Flywheel backend; AUTO will fail safe", failure);
                    }
                }
                Environment environment = new Environment(
                        detected.createLoaded(), detected.createVersionSupported(),
                        detected.flywheelLoaded(), detected.flywheelVersionSupported(),
                        !detected.detectionFailed(), GlCapabilityPolicy.nativeOpenGlAvailable(),
                        backendAllowed, Renderer.getInstance() != null);
                cached = new RuntimeState(detected, backend, environment,
                        evaluateConfigured(configuredValue(), environment, circuitBroken));
                runtimeState = cached;
            } else if (circuitBroken) {
                cached = new RuntimeState(cached.detected, cached.backend,
                        cached.environment, evaluateConfigured(configuredValue(), cached.environment, true));
                runtimeState = cached;
            }
            logDecision(cached);
            return cached.decision;
        }
    }

    public static Mode configuredMode() {
        return parseMode(configuredValue());
    }

    private static String configuredValue() {
        String raw = System.getProperty(PROPERTY);
        if (!isValidModeValue(raw) && !invalidValueWarningReported) {
            invalidValueWarningReported = true;
            Initializer.LOGGER.warn("Invalid {}='{}'; using OFF for this session", PROPERTY, raw);
        }
        return raw;
    }

    public static boolean effectiveEnabled() {
        return currentDecision().enabled();
    }

    public static Reason effectiveReason() {
        return currentDecision().reason();
    }

    public static boolean sessionCircuitBroken() {
        return circuitBroken;
    }

    /** Latches production optimization off until process restart. */
    public static void tripCircuitBreaker(String reason, Throwable failure) {
        if (circuitBroken) {
            return;
        }
        synchronized (CreateKineticOptimizationPolicy.class) {
            if (circuitBroken) {
                return;
            }
            circuitBroken = true;
            circuitBreakerReason = reason == null || reason.isBlank()
                    ? "unexpected optimized-path failure" : reason;
            Initializer.LOGGER.warn("CREATE_KINETIC_OPTIMIZATION_DISABLED_FOR_SESSION reason={} ",
                    circuitBreakerReason, failure);
            runtimeState = null;
        }
    }

    public static String circuitBreakerReason() {
        return circuitBreakerReason;
    }

    private static void logDecision(RuntimeState state) {
        String marker = state.decision.configuredMode() + "|" + state.decision.enabled()
                + "|" + state.decision.reason() + "|" + state.detected.createVersion()
                + "|" + state.detected.flywheelVersion() + "|" + state.backend
                + "|" + state.environment.nativeOpenGlAvailable();
        if (Objects.equals(lastPolicyMarker, marker)) {
            return;
        }
        lastPolicyMarker = marker;
        String effective = state.decision.enabled() ? "ENABLED"
                : state.decision.reason() == Reason.DISABLED_BY_DEFAULT
                ? "DISABLED_BY_DEFAULT"
                : state.decision.reason() == Reason.DISABLED_BY_USER ? "DISABLED_BY_USER" : "FALLBACK";
        Initializer.LOGGER.info("CREATE_KINETIC_OPTIMIZATION_POLICY configured={} effective={} reason={} "
                        + "create={} flywheel={} flywheelBackend={} nativeOpenGl={} persistentMesh={} batching={}",
                state.decision.configuredMode(), effective, state.decision.reason(),
                state.detected.createVersion(), state.detected.flywheelVersion(), state.backend,
                state.environment.nativeOpenGlAvailable(), state.decision.enabled(), state.decision.enabled());
    }

    private record RuntimeState(CompatEnvironment detected, String backend,
                                Environment environment, Decision decision) {
    }
}
