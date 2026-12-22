package net.vulkanmod.integration.opengl;

/** Picks the clear path for the OpenGL stencil-write-mask contract. */
public final class GlStencilClear {
    public enum Mode { NO_OP, FULL_CLEAR, MASKED }

    private GlStencilClear() {
    }

    public static Mode mode(int writeMask, int stencilBits) {
        if (stencilBits <= 0 || stencilBits > 31) {
            throw new IllegalArgumentException("Unsupported stencil bit width: " + stencilBits);
        }
        int fullMask = (1 << stencilBits) - 1;
        int effectiveMask = writeMask & fullMask;
        if (effectiveMask == 0) return Mode.NO_OP;
        return effectiveMask == fullMask ? Mode.FULL_CLEAR : Mode.MASKED;
    }
}
