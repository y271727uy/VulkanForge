package net.vulkanmod.integration.opengl;

import com.mojang.logging.LogUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWErrorCallbackI;
import org.slf4j.Logger;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Under the Vulkan backend the Minecraft window is created with {@code GLFW_NO_API}, so there is never a current
 * OpenGL context. Code written for OpenGL (vanilla, or any mod) may still call context-bound GLFW functions such as
 * {@code glfwMakeContextCurrent(window)}, {@code glfwSwapInterval} or {@code glfwExtensionSupported}. GLFW rejects
 * those calls without changing any state and only reports an error. Vanilla's boot callback turns every GLFW error
 * into a fatal "update your drivers" dialog, so such a call would end the game although nothing went wrong.
 *
 * <p>This filter treats the two "no context" errors as the expected outcome on this backend: they are logged once
 * per call site and not passed on. Every other error reaches the wrapped callback unchanged.
 */
public final class GlfwNoContextErrors {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private static final StackWalker WALKER = StackWalker.getInstance();

    private GlfwNoContextErrors() {
    }

    public static boolean isNoContextError(int error) {
        return error == GLFW.GLFW_NO_WINDOW_CONTEXT || error == GLFW.GLFW_NO_CURRENT_CONTEXT;
    }

    /** Wraps {@code delegate} so that "no context" errors are logged instead of forwarded. */
    public static GLFWErrorCallbackI wrap(GLFWErrorCallbackI delegate) {
        if (delegate == null) {
            return null;
        }
        return (error, description) -> {
            if (isNoContextError(error)) {
                report(error, description);
                return;
            }
            delegate.invoke(error, description);
        };
    }

    private static void report(int error, long description) {
        String caller = WALKER.walk(frames -> frames
                .filter(frame -> !frame.getClassName().startsWith("org.lwjgl.")
                        && !frame.getClassName().equals(GlfwNoContextErrors.class.getName())
                        && !frame.getClassName().startsWith(GlfwNoContextErrors.class.getName() + "$"))
                .findFirst()
                .map(frame -> frame.getClassName() + "." + frame.getMethodName())
                .orElse("<unknown>"));
        if (!REPORTED.add(error + "@" + caller)) {
            return;
        }
        String message = description == 0L ? "" : GLFWErrorCallback.getDescription(description);
        LOGGER.info("VULKANMOD_GLFW_NO_CONTEXT error={} caller={} message=\"{}\" (ignored: the Vulkan window has no OpenGL context)",
                error, caller, message);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("VULKANMOD_GLFW_NO_CONTEXT stack for error={} caller={}", error, caller, new Throwable("call site"));
        }
    }
}
