package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.Initializer;
import net.vulkanmod.integration.CompatEnvironment;
import net.vulkanmod.integration.CompatModDetection;
import net.vulkanmod.integration.GlProviderActivationMode;
import net.vulkanmod.integration.flywheel.FlywheelCompatAdapter;
import net.vulkanmod.integration.modernui.ModernUiCompatibility;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

/** Process/render-runtime ownership for the semantic provider. */
public final class GlCompatRuntime {
    public static final String PROVIDER_PROPERTY = "vulkanmod.glCompatProvider";
    public static final String PROBE_PROPERTY = "vulkanmod.devGlProviderProbe";
    /** AUTO installs independently of optional-mod versions; Flywheel is forced off separately. */
    public static final GlProviderActivationMode DEFAULT_ACTIVATION_MODE = GlProviderActivationMode.AUTO;

    private static SemanticGlFunctionProvider provider;
    private static GLCapabilities capabilities;
    private static int installCount;
    private static long generation;
    private static CompatEnvironment environment;
    private static GlProviderActivationMode activationMode = DEFAULT_ACTIVATION_MODE;

    private GlCompatRuntime() {
    }

    public static void installIfEnabled() {
        installAccordingToPolicy();
    }

    /**
     * Resolve activation mode and install the semantic provider independently of optional-mod versions.
     * Flywheel preparation is best-effort; only provider installation failures disable it.
     */
    public static void installAccordingToPolicy() {
        if (!BackendSelection.isVulkan()) return;
        if (ModernUiCompatibility.isEnabled()) {
            // Modern UI needs native capabilities for its offscreen context. Create them while LWJGL still uses
            // its native function provider; the bridge swaps them in per scope, so the semantic provider can
            // serve every other raw GL caller (mods not covered by the GL redirect) at the same time.
            try {
                net.vulkanmod.integration.modernui.ModernUiBridge.prepareNativeContext();
                Initializer.LOGGER.info("Modern UI bridge: native offscreen context prepared; semantic GL provider stays enabled");
            } catch (Throwable failure) {
                activationMode = GlProviderActivationMode.OFF;
                Initializer.LOGGER.error("Modern UI native context could not be prepared; retaining LWJGL's native GL "
                        + "function provider (raw GL calls outside the GL redirect will fail)", failure);
                return;
            }
        }
        String configured = System.getProperty(PROVIDER_PROPERTY);
        boolean developmentProbe = Boolean.getBoolean(PROBE_PROPERTY);
        try {
            activationMode = GlProviderActivationMode.parse(configured, DEFAULT_ACTIVATION_MODE);
            // Preserve Phase 4's development probe ergonomics when no explicit
            // mode was supplied. An explicit off/false always wins.
            if (configured == null && developmentProbe) {
                activationMode = GlProviderActivationMode.ON;
            }
        } catch (IllegalArgumentException invalidMode) {
            Initializer.LOGGER.error("Invalid {} value; semantic GL provider remains disabled: {}",
                    PROVIDER_PROPERTY, configured, invalidMode.getMessage());
            activationMode = GlProviderActivationMode.OFF;
            return;
        }

        if (activationMode == GlProviderActivationMode.OFF) {
            Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_ACTIVATION mode=OFF installed=false reason=explicit-off");
            return;
        }

        environment = CompatModDetection.snapshot();
        logEnvironment(environment);
        if (environment.detectionFailed()) {
            Initializer.LOGGER.warn("VulkanMod compatibility detection was incomplete; continuing semantic GL provider installation independently of optional-mod metadata");
        }
        if (environment.flywheelLoaded()) {
            try {
                FlywheelCompatAdapter.prepareBeforeProvider(environment);
            } catch (Throwable failure) {
                Initializer.LOGGER.warn("Flywheel preparation failed; semantic GL provider installation will continue", failure);
            }
        }

        try {
            install();
        } catch (Throwable failure) {
            Initializer.LOGGER.error("VulkanMod semantic GL provider activation failed; disabling provider", failure);
            shutdown();
            return;
        }
        if (environment.flywheelLoaded()) {
            try {
                FlywheelCompatAdapter.verifyProviderIsolation();
            } catch (Throwable failure) {
                Initializer.LOGGER.warn("Flywheel isolation diagnostics failed; installed semantic GL provider is retained", failure);
            }
        }
        Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_ACTIVATION mode={} installed={} nativeOpenGl={} flywheelLoaded={} flywheelVersion={}",
                activationMode, isInstalled(), GlCapabilityPolicy.nativeOpenGlAvailable(),
                environment.flywheelLoaded(), environment.flywheelVersion());
        if (developmentProbe) {
            GlProviderRuntimeProbe.run();
        }
    }

    private static void logEnvironment(CompatEnvironment detected) {
        Initializer.LOGGER.info("VULKANMOD_COMPAT_ENV createLoaded={} createVersion={} flywheelLoaded={} flywheelVersion={} flywheelPolicy={} connectorLoaded={} connectorVersion={} indigoLoaded={} indigoVersion={}",
                detected.createLoaded(), detected.createVersion(), detected.flywheelLoaded(), detected.flywheelVersion(),
                detected.flywheelPolicyCompatibility(), detected.connectorLoaded(), detected.connectorVersion(),
                detected.indigoLoaded(), detected.indigoVersion());
    }

    public static void install() {
        if (!BackendSelection.isVulkan()) return;
        if (provider != null) return;
        if (!RenderSystem.isOnRenderThread()) {
            throw new IllegalStateException("Semantic GL provider installation requires the render thread");
        }
        if (GlCapabilityPolicy.nativeOpenGlAvailable()) {
            throw new IllegalStateException("Native OpenGL availability policy was unexpectedly enabled");
        }
        long window = VRenderSystem.windowHandle();
        if (window == 0L || GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_CLIENT_API) != GLFW.GLFW_NO_API) {
            throw new IllegalStateException("Semantic GL provider requires a GLFW_NO_API window");
        }
        if (GLFW.glfwGetCurrentContext() != 0L) {
            throw new IllegalStateException("Semantic GL provider cannot install with a current OpenGL context");
        }

        GlCapabilityPolicy.markProviderAvailable();
        if (GL.getFunctionProvider() != null) {
            GL.setCapabilities(null);
            GL.destroy();
        }

        SemanticGlFunctionProvider candidate = new SemanticGlFunctionProvider();
        try {
            GL.create(candidate);
            // Forward-compatible: LWJGL checks a version's deprecated entry points before its core ones with a
            // short-circuit (fc || deprecated) && core, so a missing glBegin left every core GL11..GL30 address
            // (glGetError, glBindTexture, ...) at 0 and raw calls aborted the JVM. The layer emulates no deprecated
            // fixed-function entry point, so skipping them describes it honestly.
            capabilities = GL.createCapabilities(true);
            provider = candidate;
            installCount++;
            generation++;
            GlCapabilityPolicy.markProviderInstalled();
            Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_INSTALLED generation={} advertised={} version={}",
                    generation, provider.registry().advertisedCount(), GlProviderRuntimeProbe.versionString(capabilities));
            lifecycleCheckpoint("post-install");
        } catch (Throwable throwable) {
            GL.setCapabilities(null);
            GL.destroy();
            GlCapabilityPolicy.markProviderUnavailable();
            throw new IllegalStateException("Semantic GL provider installation failed", throwable);
        }
    }

    public static void shutdown() {
        if (RenderSystem.isOnRenderThread() && net.minecraftforge.fml.ModList.get().isLoaded("sdmcore"))
            net.vulkanmod.integration.sdmcore.SdmCoreBridge.shutdown();
        if (RenderSystem.isOnRenderThread()) GlProgramRuntime.shutdown();
        if (provider == null) return;
        if (!RenderSystem.isOnRenderThread()) {
            Initializer.LOGGER.warn("Semantic GL provider shutdown requested off render thread; deferring cleanup");
            return;
        }
        SemanticGlFunctionProvider closingProvider = provider;
        lifecycleCheckpoint("pre-shutdown");
        GL.setCapabilities(null);
        GL.destroy();
        provider = null;
        capabilities = null;
        GlCapabilityPolicy.markProviderUninstalled();
        Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_SHUTDOWN liveTrampolines={} livePinnedStrings={} callbackFaults={}",
                closingProvider.registry().liveTrampolineCount(), closingProvider.pinnedStringCount(),
                closingProvider.diagnostics().callbackFaults());
    }

    /** Development lifecycle evidence without coupling the harness to provider internals. */
    public static void lifecycleCheckpoint(String stage) {
        if (provider == null && activationMode == GlProviderActivationMode.OFF) {
            return;
        }
        Initializer.LOGGER.info(
                "VULKANMOD_GL_PROVIDER_CHECKPOINT stage={} installed={} installCount={} generation={} nativeOpenGlAvailable={} capabilitiesPresent={} advertised={} providerMode={} flywheelBackend={}",
                stage, isInstalled(), installCount, generation, GlCapabilityPolicy.nativeOpenGlAvailable(),
                capabilities != null, provider == null ? 0 : provider.registry().advertisedCount(), activationMode,
                environment != null && environment.flywheelLoaded() ? FlywheelCompatAdapter.lastBackendId() : "[flywheel-absent]");
    }

    public static boolean isInstalled() {
        return provider != null && capabilities != null && GlCapabilityPolicy.semanticGlProviderInstalled();
    }

    public static SemanticGlFunctionProvider provider() {
        return provider;
    }

    public static GLCapabilities capabilities() {
        return capabilities;
    }

    public static int installCount() {
        return installCount;
    }

    public static long generation() {
        return generation;
    }

    public static CompatEnvironment environment() {
        return environment;
    }

    public static GlProviderActivationMode activationMode() {
        return activationMode;
    }
}
