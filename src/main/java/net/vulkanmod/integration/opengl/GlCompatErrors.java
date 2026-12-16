package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;

/** First-error ledger for the supported Vulkan-backed OpenGL compatibility surface. */
public final class GlCompatErrors {
    public static final int GL_NO_ERROR = GL11.GL_NO_ERROR;
    public static final int GL_INVALID_ENUM = GL11.GL_INVALID_ENUM;
    public static final int GL_INVALID_VALUE = GL11.GL_INVALID_VALUE;
    public static final int GL_INVALID_OPERATION = GL11.GL_INVALID_OPERATION;

    private int pendingError = GL_NO_ERROR;

    /** Each distinct (error, caller) pair is logged once with its stack: the culprit behind a mod's glGetError check. */
    private static final java.util.Set<String> REPORTED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Installed by the client initializer; null in isolated tests. */
    public static volatile java.util.function.Consumer<Throwable> reporter;

    private java.util.function.IntConsumer debugSink;
    void debugSink(java.util.function.IntConsumer sink) { debugSink = sink; }

    public void record(int error) {
        if (debugSink != null) debugSink.accept(error);
        if (pendingError == GL_NO_ERROR) {
            pendingError = error;
        }
        java.util.function.Consumer<Throwable> sink = reporter;
        if (sink != null && REPORTED.size() < 64) {
            Throwable where = new Throwable("GL error 0x" + Integer.toHexString(error));
            StackTraceElement[] stack = where.getStackTrace();
            StringBuilder key = new StringBuilder().append(error);
            for (int i = 1; i < Math.min(stack.length, 5); i++) key.append('<').append(stack[i]);
            if (REPORTED.add(key.toString())) sink.accept(where);
        }
    }

    public int getAndClear() {
        int error = pendingError;
        pendingError = GL_NO_ERROR;
        return error;
    }

    public int peek() {
        return pendingError;
    }

    public void clear() {
        pendingError = GL_NO_ERROR;
    }
}
