package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.GlSamplerObjects;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;

/** Pointer/count and scalar conveniences over the same context sampler store used by Java calls. */
public final class GlSamplerFunctions {
    private GlSamplerFunctions() { }

    private static void error(int code) { VRenderSystem.getCompatState().errors().record(code); }

    private static boolean array(int count, long address) {
        if (count < 0 || count != 0 && address == 0) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return false;
        }
        return true;
    }

    public static void gen(GlSamplerObjects store, int count, long names) {
        if (!array(count, names)) return;
        for (int i = 0; i < count; i++) MemoryUtil.memPutInt(names + 4L * i, store.gen());
    }

    public static void delete(GlSamplerObjects store, int count, long names) {
        if (!array(count, names)) return;
        for (int i = 0; i < count; i++) store.delete(MemoryUtil.memGetInt(names + 4L * i));
    }

    /** Validate before creating/dereferencing a native view. Invalid queries never touch the destination. */
    private static int pointerComponents(GlSamplerObjects store, int sampler, int pname, long address) {
        if (store.parameters(sampler) == null) return 0;
        if (!GlSamplerParameters.accepts(pname)) {
            error(GlCompatErrors.GL_INVALID_ENUM);
            return 0;
        }
        if (address == 0) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return 0;
        }
        return GlSamplerParameters.components(pname);
    }

    /** kind 0: ordinary signed normalized border, 1: signed integer, 2: unsigned integer. */
    public static void setInts(GlSamplerObjects store, int sampler, int pname, long address, int kind) {
        int count = pointerComponents(store, sampler, pname, address);
        if (count == 0) return;
        var values = MemoryUtil.memIntBuffer(address, count);
        switch (kind) {
            case 0 -> store.parameteriv(sampler, pname, values);
            case 1 -> store.parameterIiv(sampler, pname, values);
            case 2 -> store.parameterIuiv(sampler, pname, values);
            default -> throw new IllegalArgumentException("Internal sampler integer kind");
        }
    }

    public static void setFloats(GlSamplerObjects store, int sampler, int pname, long address) {
        int count = pointerComponents(store, sampler, pname, address);
        if (count != 0) store.parameterfv(sampler, pname, MemoryUtil.memFloatBuffer(address, count));
    }

    public static void getInts(GlSamplerObjects store, int sampler, int pname, long address, int kind) {
        int count = pointerComponents(store, sampler, pname, address);
        if (count == 0) return;
        var values = MemoryUtil.memIntBuffer(address, count);
        switch (kind) {
            case 0 -> store.getParameteriv(sampler, pname, values);
            case 1 -> store.getParameterIiv(sampler, pname, values);
            case 2 -> store.getParameterIuiv(sampler, pname, values);
            default -> throw new IllegalArgumentException("Internal sampler integer kind");
        }
    }

    public static void getFloats(GlSamplerObjects store, int sampler, int pname, long address) {
        int count = pointerComponents(store, sampler, pname, address);
        if (count != 0) store.getParameterfv(sampler, pname, MemoryUtil.memFloatBuffer(address, count));
    }

    /** Allocate all components even for a scalar convenience query of a vector pname. */
    public static int getInteger(GlSamplerObjects store, int sampler, int pname, int kind) {
        int[] out = new int[GlSamplerParameters.components(pname)];
        switch (kind) {
            case 0 -> store.getParameteriv(sampler, pname, out);
            case 1 -> store.getParameterIiv(sampler, pname, out);
            case 2 -> store.getParameterIuiv(sampler, pname, out);
            default -> throw new IllegalArgumentException("Internal sampler integer kind");
        }
        return out[0];
    }

    public static float getFloat(GlSamplerObjects store, int sampler, int pname) {
        float[] out = new float[GlSamplerParameters.components(pname)];
        store.getParameterfv(sampler, pname, out);
        return out[0];
    }
}
