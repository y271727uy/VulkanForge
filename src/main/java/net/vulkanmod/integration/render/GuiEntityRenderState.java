package net.vulkanmod.integration.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL11;

/** Entity preview boundary. Prepared lighting is captured by the actual getBuffer call, not here. */
public final class GuiEntityRenderState {
    private GuiEntityRenderState() { }

    public static GuiRenderScope begin() {
        return GuiRenderScope.begin(GuiRenderScope.Kind.ENTITY, () -> {
            VRenderSystem.setGuiRenderPass(true);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            VRenderSystem.colorMask(true, true, true, true);
            VRenderSystem.enableDepthTest();
            VRenderSystem.depthMask(true);
            VRenderSystem.enableBlend();
            VRenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ZERO);
            VRenderSystem.disableCull();
            VRenderSystem.setPolygonModeGL(GL11.GL_FILL);
        });
    }

    public static int activeBoundaryDepth() { return GuiRenderScope.depth(GuiRenderScope.Kind.ENTITY); }
    public static int pendingDepth() { return GuiRenderBatchState.pendingEntities(); }
}
