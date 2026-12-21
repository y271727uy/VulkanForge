package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Hand-written half of the GL call-site dispatch: the guard every entry point goes through, the diagnostics, and the
 * few entries that cannot follow the generated shape. The generated {@link GlCallsiteDispatch} extends this class, so
 * rewritten call sites (which always name {@code GlCallsiteDispatch}) resolve these statics through it.
 * Every LWJGL-shaped public static here must be listed as {@code special} in tools/glcontracts/gl-functions.contracts.
 */
public class GlDispatchSupport {
    private static final Logger LOGGER = LogManager.getLogger("VulkanModGLRedirect");
    static final String COUNTERS_FLAG = "vulkanmod.glRedirect.counters";
    /**
     * Per-function call counters are diagnostics only: off by default so a redirected GL call costs a thread check
     * and a Renderer check, with no map lookup, atomics or allocation. A static final flag lets the JIT drop them.
     */
    private static final boolean COUNTERS = Boolean.getBoolean(COUNTERS_FLAG);
    // Call counts never grow a per-call diagnostic map: the table is fixed to the generated function set.
    private static final Counters BIND = new Counters();
    private static final Counters STATUS = new Counters();
    private static final Counters SCISSOR = new Counters();
    private static final Set<String> REPORTED_REASONS = ConcurrentHashMap.newKeySet();

    GlDispatchSupport() {
    }

    public static void glBindFramebuffer(int target, int framebuffer) {
        if (COUNTERS) BIND.entered.incrementAndGet();
        if (canDispatch("glBindFramebuffer", false)) {
            try {
                GlCompatFunctions.bindFramebuffer(target, framebuffer);
            } catch (RuntimeException e) {
                recordFault("glBindFramebuffer", e);
            }
        }
    }

    public static int glCheckFramebufferStatus(int target) {
        if (COUNTERS) STATUS.entered.incrementAndGet();
        if (canDispatch("glCheckFramebufferStatus", false)) {
            try {
                return GlCompatFunctions.checkFramebufferStatus(target);
            } catch (RuntimeException e) {
                recordFault("glCheckFramebufferStatus", e);
            }
        }
        return 0;
    }

    public static void glScissor(int x, int y, int width, int height) {
        if (COUNTERS) SCISSOR.entered.incrementAndGet();
        if (canDispatch("glScissor", false)) {
            try {
                GlCompatFunctions.scissor(x, y, width, height);
            } catch (RuntimeException e) {
                recordFault("glScissor", e);
            }
        }
    }

    /**
     * Honest stand-in for LWJGL's capabilities object. Under Vulkan there is no native GL context on any thread, so
     * the real {@code GL.getCapabilities()} throws. Mods typically probe capabilities from class initialisers or mod
     * construction, on any thread, so like {@link #capability} this is pure: no render state and no service gate.
     * Boolean flag reads in redirected classes are answered by {@link #capability}; the object itself has every flag
     * false and every function address 0, so even an unrewritten read cannot claim a feature.
     */
    public static org.lwjgl.opengl.GLCapabilities getCapabilities() {
        if (COUNTERS) counters("getCapabilities").entered.incrementAndGet();
        try {
            return EmptyCapabilities.INSTANCE;
        } catch (RuntimeException | LinkageError failure) {
            recordFault("getCapabilities", failure);
            throw failure;
        }
    }

    /**
     * There is no native context to create capabilities for: a redirected class gets the same honest object as
     * {@link #getCapabilities()}, whose flags it reads through {@link #capability}.
     */
    public static org.lwjgl.opengl.GLCapabilities createCapabilities() {
        if (COUNTERS) counters("createCapabilities").entered.incrementAndGet();
        return EmptyCapabilities.INSTANCE;
    }

    /** LWJGL's own provider (the semantic provider once installed); this class is never redirected itself. */
    public static org.lwjgl.system.FunctionProvider getFunctionProvider() {
        if (COUNTERS) counters("getFunctionProvider").entered.incrementAndGet();
        return org.lwjgl.opengl.GL.getFunctionProvider();
    }

    /** Allocated without running the constructor, which needs a live context: all fields keep their zero value. */
    private static final class EmptyCapabilities {
        static final org.lwjgl.opengl.GLCapabilities INSTANCE = allocate();

        private static org.lwjgl.opengl.GLCapabilities allocate() {
            try {
                java.lang.reflect.Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
                field.setAccessible(true);
                sun.misc.Unsafe unsafe = (sun.misc.Unsafe) field.get(null);
                return (org.lwjgl.opengl.GLCapabilities) unsafe.allocateInstance(org.lwjgl.opengl.GLCapabilities.class);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Cannot create the empty GL capabilities object", failure);
            }
        }
    }

    /**
     * Target of rewritten {@code GLCapabilities} boolean field reads in redirected classes. The answer describes the
     * compatibility layer, never the native driver, whichever capabilities object the mod read the field from.
     * Pure and thread-safe: it reads no render state.
     */
    public static boolean capability(String name) {
        return GlCompatCapabilities.isSupported(name);
    }

    /** LWJGL's unsupported-debug-output result. Safe during bootstrap, before a renderer exists. */
    public static org.lwjgl.system.Callback setupDebugMessageCallback(java.io.PrintStream stream) {
        if (stream != null) stream.println("[VulkanForge] OpenGL driver debug output unavailable; no callback installed.");
        return null;
    }


    // Window setup can read the immutable GL profile. Limits and bindings need the renderer.
    static boolean isContextMetadata(int pname) {
        return switch (pname) {
            case org.lwjgl.opengl.GL30.GL_MAJOR_VERSION, org.lwjgl.opengl.GL30.GL_MINOR_VERSION,
                 org.lwjgl.opengl.GL30.GL_NUM_EXTENSIONS, org.lwjgl.opengl.GL30.GL_CONTEXT_FLAGS,
                 org.lwjgl.opengl.GL32.GL_CONTEXT_PROFILE_MASK -> true;
            default -> false;
        };
    }

    /**
     * Guard for every audited service entry point. New audited services must surface failures instead of
     * returning invented GL success, so a rejected call throws.
     */
    static void enter(String function) {
        enter(function, false);
    }

    static void enter(String function, boolean metadata) {
        if (COUNTERS) counters(function).entered.incrementAndGet();
        if (!canDispatch(function, metadata)) {
            throw new IllegalStateException("GL redirect rejected " + function + ": render thread or Renderer not ready");
        }
    }

    /** Records a failed delegate; the caller rethrows it. A real compile/link false status is not a fault. */
    static void fault(String function, Throwable failure) {
        recordFault(function, failure);
    }

    private static boolean canDispatch(String function, boolean metadata) {
        if (!RenderSystem.isOnRenderThread()) {
            if (COUNTERS) counters(function).wrongThread.incrementAndGet();
            reportRejection(function, "wrong-thread");
            var provider = GlCompatRuntime.provider();
            if (provider != null) {
                provider.diagnostics().wrongThreadCall();
                provider.diagnostics().recordThreadError(GlCompatErrors.GL_INVALID_OPERATION);
            }
            // Do not mutate the render-thread-owned compatibility state from this thread.
            return false;
        }
        if (metadata) return true;
        if (Renderer.getInstance() == null) {
            if (COUNTERS) counters(function).rendererNotReady.incrementAndGet();
            reportRejection(function, "renderer-not-ready");
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            return false;
        }
        return true;
    }

    private static void reportRejection(String function, String reason) {
        if (REPORTED_REASONS.add(function + ':' + reason)) {
            LOGGER.warn("VULKANMOD_GL_REDIRECT dispatch rejected function={} reason={}", function, reason);
        }
    }

    private static void recordFault(String function, Throwable exception) {
        if (COUNTERS) counters(function).faults.incrementAndGet();
        if (REPORTED_REASONS.add(function + ":fault")) {
            LOGGER.error("VULKANMOD_GL_REDIRECT dispatch failed in {}", function, exception);
        }
        VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
    }

    private static Counters counters(String function) {
        return switch (function) {
            case "glBindFramebuffer" -> BIND;
            case "glCheckFramebufferStatus" -> STATUS;
            case "glScissor" -> SCISSOR;
            default -> CounterTable.SERVICE.get(function);
        };
    }

    /** Built on first use only, so with counters off neither the table nor the function set is touched. */
    private static final class CounterTable {
        static final Map<String, Counters> SERVICE = build();

        private static Map<String, Counters> build() {
            Map<String, Counters> table = new HashMap<>();
            for (String function : GlCallsiteDispatch.FUNCTIONS) table.put(function, new Counters());
            return Map.copyOf(table);
        }
    }

    /**
     * Internal diagnostics only, all zero unless -D{@value #COUNTERS_FLAG}=true. A delegated return is not evidence of
     * semantic or visual success. Counters are sampled individually, not transactionally; delegatedReturned is derived
     * (entered minus rejections and faults), so in-flight calls count as returned.
     */
    static Snapshot diagnostics(String function) {
        Counters counters = counters(function);
        if (counters == null) throw new IllegalArgumentException("Unknown GL dispatch function: " + function);
        long entered = counters.entered.get();
        long wrongThread = counters.wrongThread.get();
        long rendererNotReady = counters.rendererNotReady.get();
        long faults = counters.faults.get();
        return new Snapshot(entered, entered - wrongThread - rendererNotReady - faults, wrongThread, rendererNotReady, faults);
    }

    record Snapshot(long entered, long delegatedReturned, long wrongThread, long rendererNotReady, long faults) {
    }

    // --- compatibility-profile commands ---------------------------------------------------------------------------
    // Minecraft runs a 3.2 core, forward-compatible context: a command that exists only in the compatibility profile
    // (glBegin, display lists, client arrays, lighting, ...) generates GL_INVALID_OPERATION and changes nothing
    // (GL 3.0 spec, appendix E). The generator routes every such LWJGL signature here; the zero results match what the
    // caller sees from that context, and the class stays redirectable instead of keeping a call into native GL.
    static void removed() { VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION); }
    static int removed(int none) { removed(); return none; }
    static long removed(long none) { removed(); return none; }
    static float removed(float none) { removed(); return none; }
    static double removed(double none) { removed(); return none; }
    static boolean removed(boolean none) { removed(); return none; }
    static Object removed(Object none) { removed(); return none; }

    private static final class Counters {
        final AtomicLong entered = new AtomicLong();
        final AtomicLong wrongThread = new AtomicLong();
        final AtomicLong rendererNotReady = new AtomicLong();
        final AtomicLong faults = new AtomicLong();
    }
}
