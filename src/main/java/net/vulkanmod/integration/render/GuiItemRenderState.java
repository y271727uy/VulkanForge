package net.vulkanmod.integration.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL11;

/** GUI item preparation; deferred state itself is owned by each BufferSource. */
public final class GuiItemRenderState {
    private GuiItemRenderState() { }

    public static GuiRenderScope begin(boolean gui3dPreview) {
        return GuiRenderScope.begin(GuiRenderScope.Kind.ITEM, () -> prepare(gui3dPreview));
    }

    private static void prepare(boolean gui3dPreview) {
        VRenderSystem.setGuiRenderPass(true);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        VRenderSystem.colorMask(true, true, true, true);
        if (isTooltipOverlayActive()) {
            VRenderSystem.disableDepthTest();
            VRenderSystem.depthMask(false);
            VRenderSystem.disableCull();
        } else {
            VRenderSystem.enableDepthTest();
            VRenderSystem.depthMask(true);
            if (gui3dPreview) VRenderSystem.disableCull(); else VRenderSystem.enableCull();
        }
        VRenderSystem.enableBlend();
        VRenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO);
        VRenderSystem.setPolygonModeGL(GL11.GL_FILL);
    }

    public static GuiRenderScope beginTooltipOverlay() {
        return GuiRenderScope.begin(GuiRenderScope.Kind.TOOLTIP, () -> { });
    }

    public static boolean isTooltipOverlayActive() { return tooltipDepth() > 0; }
    public static int tooltipDepth() { return GuiRenderScope.depth(GuiRenderScope.Kind.TOOLTIP); }
    public static int activeBoundaryDepth() { return GuiRenderScope.depth(GuiRenderScope.Kind.ITEM); }
    public static int pendingDepth() { return GuiRenderBatchState.pendingItems(); }

    static RenderStateSnapshot mergePrepared(RenderStateSnapshot firstSnapshot, RenderStateSnapshot secondSnapshot) {
        RenderStateSnapshot.State first = firstSnapshot.state();
        RenderStateSnapshot.State second = secondSnapshot.state();
        // Task 13A deliberately retains the existing merge policy.
        return RenderStateSnapshot.capture(second.toBuilder()
                .cullEnabled(first.cullEnabled() && second.cullEnabled())
                .depthTestEnabled(first.depthTestEnabled() && second.depthTestEnabled())
                .depthWriteMask(first.depthWriteMask() && second.depthWriteMask())
                .build());
    }
}
