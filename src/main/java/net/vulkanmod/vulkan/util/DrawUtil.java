package net.vulkanmod.vulkan.util;

import net.vulkanmod.render.PipelineManager;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import org.lwjgl.opengl.GL11;
import org.lwjgl.vulkan.VK11;
import org.lwjgl.vulkan.VkCommandBuffer;

public class DrawUtil {

    public static void blitToScreen() {
        fastBlit(PipelineManager.getFastBlitPipeline());
    }

    /** Blits an offscreen render target (a GL framebuffer), whose rows are stored the other way up. */
    public static void blitTargetToScreen() {
        fastBlit(PipelineManager.getTargetBlitPipeline());
    }

    private static void fastBlit(GraphicsPipeline blitPipeline) {

        boolean previousCull = VRenderSystem.cull;
        VRenderSystem.disableCull();
        VRenderSystem.setPrimitiveTopologyGL(GL11.GL_TRIANGLES);

        Renderer renderer = Renderer.getInstance();
        renderer.bindGraphicsPipeline(blitPipeline);
        renderer.uploadAndBindUBOs(blitPipeline);

        VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
        net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.DRAWS);
        { long commandStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_DRAW);
        try { if (Renderer.isDrawReady()) VK11.vkCmdDraw(commandBuffer, 3, 1, 0, 0); }
        finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_DRAW, commandStart); } }

        if (previousCull) {
            VRenderSystem.enableCull();
        } else {
            VRenderSystem.disableCull();
        }
    }
}
