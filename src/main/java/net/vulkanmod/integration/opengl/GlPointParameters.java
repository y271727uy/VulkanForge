package net.vulkanmod.integration.opengl;

import net.vulkanmod.Initializer;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * Core-profile point parameters (GL 1.4/2.0) and GL 3.2 sample positions.
 * <p>
 * Point parameters are context state with GL validation and queries. Rendering is limited: Vulkan's
 * {@code gl_PointCoord} origin is fixed at the upper left, which is GL's default, so a LOWER_LEFT origin is
 * stored and queryable but not applied to shaders (reported once). The fade threshold only affects
 * multisampled point rasterization, which the shader point-size implementation does not perform.
 */
public final class GlPointParameters {
    public static final int FADE_THRESHOLD_SIZE = 0x8128;
    public static final int SPRITE_COORD_ORIGIN = 0x8CA0;
    private static final int LOWER_LEFT = 0x8CA1, UPPER_LEFT = 0x8CA2;
    private static final int SAMPLE_POSITION = 0x8E50;

    private static boolean lowerLeftReported;

    private GlPointParameters() {
    }

    public static void parameterf(int pname, float value) {
        switch (pname) {
            case FADE_THRESHOLD_SIZE -> {
                if (value < 0.0f || Float.isNaN(value)) error(GlCompatErrors.GL_INVALID_VALUE);
                else VRenderSystem.getCompatState().setPointFadeThresholdSize(value);
            }
            case SPRITE_COORD_ORIGIN -> origin((int) value);
            default -> error(GlCompatErrors.GL_INVALID_ENUM);
        }
    }

    public static void parameteri(int pname, int value) {
        switch (pname) {
            case FADE_THRESHOLD_SIZE -> parameterf(pname, value);
            case SPRITE_COORD_ORIGIN -> origin(value);
            default -> error(GlCompatErrors.GL_INVALID_ENUM);
        }
    }

    // Every core point parameter is a single value, so the vector forms read exactly one element.
    public static void parameterfv(int pname, long values) {
        if (values == 0L) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        parameterf(pname, MemoryUtil.memGetFloat(values));
    }
    public static void parameterfv(int pname, FloatBuffer values) {
        if (values == null || !values.hasRemaining()) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        parameterf(pname, values.get(values.position()));
    }
    public static void parameterfv(int pname, float[] values) {
        if (values == null || values.length == 0) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        parameterf(pname, values[0]);
    }
    public static void parameteriv(int pname, long values) {
        if (values == 0L) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        parameteri(pname, MemoryUtil.memGetInt(values));
    }
    public static void parameteriv(int pname, IntBuffer values) {
        if (values == null || !values.hasRemaining()) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        parameteri(pname, values.get(values.position()));
    }
    public static void parameteriv(int pname, int[] values) {
        if (values == null || values.length == 0) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        parameteri(pname, values[0]);
    }

    private static void origin(int value) {
        if (value != LOWER_LEFT && value != UPPER_LEFT) {
            error(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        VRenderSystem.getCompatState().setPointSpriteCoordOrigin(value);
        if (value == LOWER_LEFT && !lowerLeftReported) {
            lowerLeftReported = true;
            Initializer.LOGGER.warn("GL_POINT_SPRITE_COORD_ORIGIN=GL_LOWER_LEFT is stored but not applied: "
                    + "Vulkan gl_PointCoord keeps the upper-left origin");
        }
    }

    // --- glGetMultisamplefv(GL_SAMPLE_POSITION) -------------------------------------------------------------------

    /**
     * Writes the x/y position of one sample of the current draw framebuffer, in GL pixel space (origin at the
     * lower left). Positions are Vulkan's standard sample locations; Vulkan's y runs downwards, so it is
     * flipped unless the target is rendered in GL row order.
     *
     * @return false (with a GL error recorded) when nothing was written
     */
    public static boolean samplePosition(int pname, int index, float[] out) {
        if (pname != SAMPLE_POSITION) { error(GlCompatErrors.GL_INVALID_ENUM); return false; }
        float[] table = StandardLocations.forCount(VkGlFramebuffer.drawSamples());
        if (table == null || index < 0 || index >= table.length / 2) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return false;
        }
        var properties = net.vulkanmod.vulkan.device.DeviceManager.deviceProperties;
        if (properties != null && !properties.limits().standardSampleLocations() && StandardLocations.reportNonStandard()) {
            Initializer.LOGGER.warn("Device does not use standard sample locations; GL_SAMPLE_POSITION reports the standard pattern");
        }
        float x = table[index * 2], y = table[index * 2 + 1];
        out[0] = x;
        out[1] = Renderer.hasInvertedViewport() ? y : 1.0f - y;
        return true;
    }

    public static void samplePosition(int pname, int index, long out) {
        float[] value = new float[2];
        if (!samplePosition(pname, index, value)) return;
        if (out == 0L) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        MemoryUtil.memPutFloat(out, value[0]);
        MemoryUtil.memPutFloat(out + 4L, value[1]);
    }

    public static void samplePosition(int pname, int index, FloatBuffer out) {
        float[] value = new float[2];
        if (!samplePosition(pname, index, value)) return;
        if (out == null || out.remaining() < 2) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        out.put(out.position(), value);
    }

    public static void samplePositionArray(int pname, int index, float[] out) {
        float[] value = new float[2];
        if (!samplePosition(pname, index, value)) return;
        if (out == null || out.length < 2) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        out[0] = value[0];
        out[1] = value[1];
    }

    /** Vulkan standard sample locations (x, y pairs; y downwards), by sample count. */
    private static final class StandardLocations {
        private static final float[] S1 = {0.5f, 0.5f};
        private static final float[] S2 = {0.75f, 0.75f, 0.25f, 0.25f};
        private static final float[] S4 = {0.375f, 0.125f, 0.875f, 0.375f, 0.125f, 0.625f, 0.625f, 0.875f};
        private static final float[] S8 = {0.5625f, 0.3125f, 0.4375f, 0.6875f, 0.8125f, 0.5625f, 0.3125f, 0.1875f,
                0.1875f, 0.8125f, 0.0625f, 0.4375f, 0.6875f, 0.9375f, 0.9375f, 0.0625f};
        private static final float[] S16 = {0.5625f, 0.5625f, 0.4375f, 0.3125f, 0.3125f, 0.625f, 0.75f, 0.4375f,
                0.1875f, 0.375f, 0.625f, 0.8125f, 0.8125f, 0.6875f, 0.6875f, 0.1875f,
                0.375f, 0.875f, 0.5f, 0.0625f, 0.25f, 0.125f, 0.125f, 0.75f,
                0.0f, 0.5f, 0.9375f, 0.25f, 0.875f, 0.9375f, 0.0625f, 0.0f};
        private static boolean nonStandardReported;

        /** GL_SAMPLES is 0 for single-sampled targets, where no sample index is valid. */
        static float[] forCount(int samples) {
            return switch (samples) {
                case 1 -> S1;
                case 2 -> S2;
                case 4 -> S4;
                case 8 -> S8;
                case 16 -> S16;
                default -> null;
            };
        }

        static boolean reportNonStandard() {
            if (nonStandardReported) return false;
            nonStandardReported = true;
            return true;
        }
    }

    private static void error(int code) {
        VRenderSystem.getCompatState().errors().record(code);
    }
}
