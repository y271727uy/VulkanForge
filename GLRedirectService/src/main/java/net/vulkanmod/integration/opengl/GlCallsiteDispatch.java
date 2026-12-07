package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Java entry points used by the Forge GL call-site coremod. */
public final class GlCallsiteDispatch {
    private static final Logger LOGGER = LogManager.getLogger("VulkanModGLRedirect");
    // Only audited fixed functions are admitted. Call counts never grow a per-call diagnostic map.
    private static final Counters BIND = new Counters();
    private static final Counters STATUS = new Counters();
    private static final Counters SCISSOR = new Counters();

    private static final java.util.Map<String, Counters> SERVICE_COUNTERS = java.util.Map.ofEntries(
            java.util.Map.entry("glEnable", new Counters()),
            java.util.Map.entry("glDisable", new Counters()),
            java.util.Map.entry("glLogicOp", new Counters()),
            java.util.Map.entry("glCreateShader", new Counters()),
            java.util.Map.entry("nglShaderSource", new Counters()),
            java.util.Map.entry("glCompileShader", new Counters()),
            java.util.Map.entry("glGetShaderi", new Counters()),
            java.util.Map.entry("glGetShaderInfoLog", new Counters()),
            java.util.Map.entry("glDeleteShader", new Counters()),
            java.util.Map.entry("glAttachShader", new Counters()),
            java.util.Map.entry("glCreateProgram", new Counters()),
            java.util.Map.entry("glLinkProgram", new Counters()),
            java.util.Map.entry("glGetProgrami", new Counters()),
            java.util.Map.entry("glGetProgramInfoLog", new Counters()),
            java.util.Map.entry("glUseProgram", new Counters()),
            java.util.Map.entry("glDeleteProgram", new Counters()),
            java.util.Map.entry("glGetUniformLocation", new Counters()),
            java.util.Map.entry("glUniform1f", new Counters()),
            java.util.Map.entry("glUniform2f", new Counters()),
            java.util.Map.entry("glUniform3f", new Counters()),
            java.util.Map.entry("glUniform4f", new Counters()),
            java.util.Map.entry("glUniform1i", new Counters()),
            java.util.Map.entry("glUniform2i", new Counters()),
            java.util.Map.entry("glUniform3i", new Counters()),
            java.util.Map.entry("glUniform4i", new Counters()),
            java.util.Map.entry("glUniformMatrix2fv", new Counters()),
            java.util.Map.entry("glUniformMatrix4fv", new Counters()),
            java.util.Map.entry("glReadPixels", new Counters()),
            java.util.Map.entry("glGetIntegerv", new Counters())
    );
    private static final Set<String> REPORTED_REASONS = ConcurrentHashMap.newKeySet();

    private GlCallsiteDispatch() {
    }

    public static void glBindFramebuffer(int target, int framebuffer) {
        BIND.entered.incrementAndGet();
        if (canDispatch("glBindFramebuffer", BIND)) {
            try {
                GlCompatFunctions.bindFramebuffer(target, framebuffer);
                BIND.delegatedReturned.incrementAndGet();
            } catch (RuntimeException e) {
                recordFault("glBindFramebuffer", BIND, e);
            }
        }
    }

    public static int glCheckFramebufferStatus(int target) {
        STATUS.entered.incrementAndGet();
        if (canDispatch("glCheckFramebufferStatus", STATUS)) {
            try {
                int result = GlCompatFunctions.checkFramebufferStatus(target);
                STATUS.delegatedReturned.incrementAndGet();
                return result;
            } catch (RuntimeException e) {
                recordFault("glCheckFramebufferStatus", STATUS, e);
            }
        }
        return 0;
    }

    public static void glScissor(int x, int y, int width, int height) {
        SCISSOR.entered.incrementAndGet();
        if (canDispatch("glScissor", SCISSOR)) {
            try {
                GlCompatFunctions.scissor(x, y, width, height);
                SCISSOR.delegatedReturned.incrementAndGet();
            } catch (RuntimeException e) {
                recordFault("glScissor", SCISSOR, e);
            }
        }
    }

    public static void glEnable(int cap) {
        runService("glEnable", () -> GlCompatFunctions.enable(cap));
    }

    public static void glDisable(int cap) {
        runService("glDisable", () -> GlCompatFunctions.disable(cap));
    }

    public static void glLogicOp(int operation) {
        runService("glLogicOp", () -> VRenderSystem.logicOp(operation));
    }

    public static int glCreateShader(int type) {
        return callService("glCreateShader", () -> GlProgramRuntime.glCreateShader(type));
    }

    public static void nglShaderSource(int shader, int count, long strings, long lengths) {
        runService("nglShaderSource", () -> GlProgramRuntime.nglShaderSource(shader, count, strings, lengths));
    }

    public static void glCompileShader(int shader) {
        runService("glCompileShader", () -> GlProgramRuntime.glCompileShader(shader));
    }

    public static int glGetShaderi(int shader, int pname) {
        return callService("glGetShaderi", () -> GlProgramRuntime.glGetShaderi(shader, pname));
    }

    public static String glGetShaderInfoLog(int shader, int maxLength) {
        return callService("glGetShaderInfoLog", () -> GlProgramRuntime.glGetShaderInfoLog(shader, maxLength));
    }

    public static void glDeleteShader(int shader) {
        runService("glDeleteShader", () -> GlProgramRuntime.glDeleteShader(shader));
    }

    public static void glAttachShader(int program, int shader) {
        runService("glAttachShader", () -> GlProgramRuntime.glAttachShader(program, shader));
    }

    public static int glCreateProgram() {
        return callService("glCreateProgram", () -> GlProgramRuntime.glCreateProgram());
    }

    public static void glLinkProgram(int program) {
        runService("glLinkProgram", () -> GlProgramRuntime.glLinkProgram(program));
    }

    public static int glGetProgrami(int program, int pname) {
        return callService("glGetProgrami", () -> GlProgramRuntime.glGetProgrami(program, pname));
    }

    public static String glGetProgramInfoLog(int program, int maxLength) {
        return callService("glGetProgramInfoLog", () -> GlProgramRuntime.glGetProgramInfoLog(program, maxLength));
    }

    public static void glUseProgram(int program) {
        runService("glUseProgram", () -> GlProgramRuntime.glUseProgram(program));
    }

    public static void glDeleteProgram(int program) {
        runService("glDeleteProgram", () -> GlProgramRuntime.glDeleteProgram(program));
    }

    public static int glGetUniformLocation(int program, CharSequence name) {
        return callService("glGetUniformLocation", () -> GlProgramRuntime.glGetUniformLocation(program, name));
    }

    public static void glUniform1f(int location, float v0) {
        runService("glUniform1f", () -> GlProgramRuntime.glUniform1f(location, v0));
    }

    public static void glUniform2f(int location, float v0, float v1) {
        runService("glUniform2f", () -> GlProgramRuntime.glUniform2f(location, v0, v1));
    }

    public static void glUniform3f(int location, float v0, float v1, float v2) {
        runService("glUniform3f", () -> GlProgramRuntime.glUniform3f(location, v0, v1, v2));
    }

    public static void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        runService("glUniform4f", () -> GlProgramRuntime.glUniform4f(location, v0, v1, v2, v3));
    }

    public static void glUniform1i(int location, int v0) {
        runService("glUniform1i", () -> GlProgramRuntime.glUniform1i(location, v0));
    }

    public static void glUniform2i(int location, int v0, int v1) {
        runService("glUniform2i", () -> GlProgramRuntime.glUniform2i(location, v0, v1));
    }

    public static void glUniform3i(int location, int v0, int v1, int v2) {
        runService("glUniform3i", () -> GlProgramRuntime.glUniform3i(location, v0, v1, v2));
    }

    public static void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        runService("glUniform4i", () -> GlProgramRuntime.glUniform4i(location, v0, v1, v2, v3));
    }

    public static void glUniformMatrix2fv(int location, boolean transpose, java.nio.FloatBuffer values) {
        runService("glUniformMatrix2fv", () -> GlProgramRuntime.glUniformMatrix2fv(location, transpose, values));
    }

    public static void glUniformMatrix4fv(int location, boolean transpose, java.nio.FloatBuffer values) {
        runService("glUniformMatrix4fv", () -> GlProgramRuntime.glUniformMatrix4fv(location, transpose, values));
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, java.nio.FloatBuffer pixels) {
        runService("glReadPixels", () -> GlDepthReadback.readPixels(x, y, width, height, format, type, pixels));
    }

    public static void glGetIntegerv(int pname, java.nio.IntBuffer values) {
        runService("glGetIntegerv", () -> GlProgramRuntime.glGetIntegerv(pname, values));
    }

    /** New audited services must surface failures instead of returning invented GL success. */
    private static <T> T callService(String function, java.util.function.Supplier<T> action) {
        Counters counters = SERVICE_COUNTERS.get(function);
        counters.entered.incrementAndGet();
        if (!canDispatch(function, counters)) {
            throw new IllegalStateException("GL redirect rejected " + function + ": render thread or Renderer not ready");
        }
        try {
            T result = action.get();
            // A real compile/link false status is a normal delegated return, not a dispatch fault.
            counters.delegatedReturned.incrementAndGet();
            return result;
        } catch (RuntimeException | LinkageError failure) {
            recordFault(function, counters, failure);
            throw failure;
        }
    }

    private static void runService(String function, Runnable action) {
        callService(function, () -> { action.run(); return null; });
    }

    private static boolean canDispatch(String function, Counters counters) {
        if (!RenderSystem.isOnRenderThread()) {
            counters.wrongThread.incrementAndGet();
            reportRejection(function, "wrong-thread");
            var provider = GlCompatRuntime.provider();
            if (provider != null) {
                provider.diagnostics().wrongThreadCall();
                provider.diagnostics().recordThreadError(GlCompatErrors.GL_INVALID_OPERATION);
            }
            // Do not mutate the render-thread-owned compatibility state from this thread.
            return false;
        }
        if (Renderer.getInstance() == null) {
            counters.rendererNotReady.incrementAndGet();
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

    private static void recordFault(String function, Counters counters, Throwable exception) {
        counters.faults.incrementAndGet();
        if (REPORTED_REASONS.add(function + ":fault")) {
            LOGGER.error("VULKANMOD_GL_REDIRECT dispatch failed in {}", function, exception);
        }
        VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
    }

    /**
     * Internal diagnostics only. A delegated return is not evidence of semantic or visual success.
     * Counters are sampled individually, not transactionally; in-flight calls may leave entered ahead.
     */
    static Snapshot diagnostics(String function) {
        Counters counters = switch (function) {
            case "glBindFramebuffer" -> BIND;
            case "glCheckFramebufferStatus" -> STATUS;
            case "glScissor" -> SCISSOR;
            default -> SERVICE_COUNTERS.get(function);
        };
        if (counters == null) throw new IllegalArgumentException("Unknown GL dispatch function: " + function);
        return new Snapshot(counters.entered.get(), counters.delegatedReturned.get(),
                counters.wrongThread.get(), counters.rendererNotReady.get(), counters.faults.get());
    }

    record Snapshot(long entered, long delegatedReturned, long wrongThread, long rendererNotReady, long faults) {
    }

    private static final class Counters {
        final AtomicLong entered = new AtomicLong();
        final AtomicLong delegatedReturned = new AtomicLong();
        final AtomicLong wrongThread = new AtomicLong();
        final AtomicLong rendererNotReady = new AtomicLong();
        final AtomicLong faults = new AtomicLong();
    }
}
