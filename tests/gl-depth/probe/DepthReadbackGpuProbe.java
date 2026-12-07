package net.vulkanmod.dev;

import net.vulkanmod.integration.opengl.GlDepthReadback;
import java.nio.FloatBuffer;

/** Compile only in the lead's independent development sourceSet. Invoke on its sole client render thread. */
public final class DepthReadbackGpuProbe {
    private DepthReadbackGpuProbe() {}

    /** Caller first clears/draws a real bound read-FBO to independently known depth at this GL pixel. */
    public static GlDepthReadback.ReadResult assertKnownDepth(int glX, int glY, float expected, float tolerance) {
        if (!Float.isFinite(expected) || tolerance <= 0f) throw new IllegalArgumentException("Expected real finite depth");
        long before = GlDepthReadback.diagnostics().get("readsCompleted");
        FloatBuffer destination = FloatBuffer.allocate(5);
        destination.put(0, -123f); destination.put(1, -456f); destination.put(3, -789f);
        destination.position(2).limit(3);
        GlDepthReadback.readPixels(glX, glY, 1, 1, 0x1902, 0x1406, destination);
        GlDepthReadback.ReadResult result = GlDepthReadback.lastRead();
        float actual = destination.get(2);
        if (!Float.isFinite(actual) || Math.abs(actual - expected) > tolerance)
            throw new AssertionError("GPU depth expected=" + expected + " actual=" + actual + " metadata=" + result);
        if (destination.position() != 2 || destination.limit() != 3 || destination.get(0) != -123f || destination.get(1) != -456f)
            throw new AssertionError("Destination range/position changed");
        if (GlDepthReadback.diagnostics().get("readsCompleted") != before + 1 || result == null || result.depth() != actual)
            throw new AssertionError("No matching real completed depth copy metadata");
        return result;
    }
}
