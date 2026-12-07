package net.vulkanmod.vulkan;

import net.vulkanmod.integration.opengl.GlCompatState;

/** Fixed-function state written behind GlStateManager's cache; restore after a scoped draw. */
public record DrawState(boolean blend, int srcRgb, int dstRgb, int srcAlpha, int dstAlpha,
                        boolean depthTest, int depthFunc, boolean depthWrite,
                        boolean red, boolean green, boolean blue, boolean alpha, boolean cull,
                        int topology, int equationRgb, int equationAlpha) {
    public static DrawState capture() {
        GlCompatState state = VRenderSystem.getCompatState();
        return new DrawState(state.blendEnabled(), state.blendSrcRgb(), state.blendDstRgb(),
                state.blendSrcAlpha(), state.blendDstAlpha(), state.depthTestEnabled(), state.depthCompareFunction(),
                state.depthWriteMask(), state.colorMaskRed(), state.colorMaskGreen(), state.colorMaskBlue(),
                state.colorMaskAlpha(), state.cullEnabled(), VRenderSystem.topology,
                state.blendEquationRgb(), state.blendEquationAlpha());
    }

    public void restore() {
        VRenderSystem.blendFuncSeparate(this.srcRgb, this.dstRgb, this.srcAlpha, this.dstAlpha);
        VRenderSystem.blendOpSeparate(this.equationRgb, this.equationAlpha);
        VRenderSystem.depthFunc(this.depthFunc);
        VRenderSystem.depthMask(this.depthWrite);
        VRenderSystem.colorMask(this.red, this.green, this.blue, this.alpha);
        if (this.blend) VRenderSystem.enableBlend(); else VRenderSystem.disableBlend();
        if (this.depthTest) VRenderSystem.enableDepthTest(); else VRenderSystem.disableDepthTest();
        if (this.cull) VRenderSystem.enableCull(); else VRenderSystem.disableCull();
        VRenderSystem.restorePrimitiveTopology(this.topology);
    }
}
