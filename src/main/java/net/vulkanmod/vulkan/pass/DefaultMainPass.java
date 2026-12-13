package net.vulkanmod.vulkan.pass;

import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.gpu.blaze3d.systems.GpuDevice;
import net.vulkanmod.gpu.blaze3d.textures.GpuTexture;
import net.vulkanmod.gpu.blaze3d.textures.GpuTextureView;
import net.vulkanmod.gpu.blaze3d.vulkan.VulkanTextures;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.framebuffer.SwapChain;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRect2D;

import static org.lwjgl.vulkan.KHRSwapchain.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
import static org.lwjgl.vulkan.VK10.*;

public class DefaultMainPass implements MainPass {

    public static DefaultMainPass create() {
        return new DefaultMainPass();
    }

    private final Framebuffer mainFramebuffer;

    private RenderPass mainRenderPass;
    private RenderPass auxRenderPass;

    /** Borrowed GL names of the swapchain images, by image index; kept across resizes and retargeted. */
    private int[] colorAttachmentGlIds = new int[0];
    /** Borrowed GL name of the swapchain depth image; 0 = not allocated yet. */
    private int depthAttachmentGlId;
    /** GL name aliasing the current swapchain image; allocated on first request (0 = none handed out). */
    private int colorAliasId;

    DefaultMainPass() {
        this.mainFramebuffer = Renderer.getInstance().getSwapChain();

        createRenderPasses();
        createAttachmentTextures();
    }

    private void createRenderPasses() {
        RenderPass.Builder builder = RenderPass.builder(this.mainFramebuffer);
        builder.getColorAttachmentInfo().setFinalLayout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
        // The main swapchain pass must start from a defined framebuffer state each frame.
        // DONT_CARE here leaves color/depth contents undefined, which shows up in-world as
        // ghosted movement trails and unstable terrain coloration while menus can still look fine
        // because they redraw most of the screen every frame.
        builder.getColorAttachmentInfo().setOps(VK_ATTACHMENT_LOAD_OP_CLEAR, VK_ATTACHMENT_STORE_OP_STORE);
        builder.getDepthAttachmentInfo().setOps(VK_ATTACHMENT_LOAD_OP_CLEAR, VK_ATTACHMENT_STORE_OP_STORE);

        this.mainRenderPass = builder.build();

        // Create an auxiliary RenderPass needed in case of main target rebinding
        builder = RenderPass.builder(this.mainFramebuffer);
        builder.getColorAttachmentInfo().setOps(VK_ATTACHMENT_LOAD_OP_LOAD, VK_ATTACHMENT_STORE_OP_STORE);
        builder.getDepthAttachmentInfo().setOps(VK_ATTACHMENT_LOAD_OP_LOAD, VK_ATTACHMENT_STORE_OP_STORE);
        builder.getColorAttachmentInfo().setFinalLayout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);

        this.auxRenderPass = builder.build();
    }

    @Override
    public void begin(VkCommandBuffer commandBuffer, MemoryStack stack) {
        SwapChain framebuffer = Renderer.getInstance().getSwapChain();

        VulkanImage colorAttachment = framebuffer.getColorAttachment();
        colorAttachment.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);

        Renderer.getInstance().beginRenderPass(this.mainRenderPass, framebuffer);

        Renderer.setViewport(0, 0, framebuffer.getWidth(), framebuffer.getHeight(), stack);

        VkRect2D.Buffer pScissor = framebuffer.scissor(stack);
        { long commandStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_SCISSOR);
        try { if (net.vulkanmod.dev.Phase4Commands.ENABLED) net.vulkanmod.dev.Phase4Commands.vkCmdSetScissor(commandBuffer, 0, pScissor); else vkCmdSetScissor(commandBuffer, 0, pScissor); }
        finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_SCISSOR, commandStart); } }
    }

    @Override
    public void resume(VkCommandBuffer commandBuffer, MemoryStack stack) {
        // Same as begin(), but with the LOAD pass: begin() clears colour and depth, so resuming with it after a
        // mid-frame flush (screenshot, texture readback, fence) wiped everything drawn so far and presented only
        // the clear colour: a full-screen white/black flash when screens that read back textures open.
        SwapChain framebuffer = Renderer.getInstance().getSwapChain();
        framebuffer.getColorAttachment().transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
        Renderer.getInstance().beginRenderPass(this.auxRenderPass, framebuffer);
        Renderer.setViewport(0, 0, framebuffer.getWidth(), framebuffer.getHeight(), stack);
        Renderer.resetScissor();
    }

    @Override
    public void end(VkCommandBuffer commandBuffer) {
        Renderer.getInstance().endRenderPass(commandBuffer);
        Renderer.getInstance().recordSafeDevCaptureBeforePresent(commandBuffer);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            SwapChain framebuffer = Renderer.getInstance().getSwapChain();
            framebuffer.getColorAttachment().transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);
        }

        net.vulkanmod.dev.PerformanceProbe.gpuEnd(commandBuffer, Renderer.getCurrentFrame());
        int result = vkEndCommandBuffer(commandBuffer);
        if (result != VK_SUCCESS) {
            throw new RuntimeException("Failed to record command buffer:" + result);
        }
    }

    @Override
    public void cleanUp() {
        this.mainRenderPass.cleanUp();
        this.auxRenderPass.cleanUp();
    }

    @Override
    public void onResize() {
        this.createAttachmentTextures();
    }

    public void rebindMainTarget() {
        SwapChain swapChain = Renderer.getInstance().getSwapChain();
        VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();

        // Do not rebind if the framebuffer is already bound
        RenderPass boundRenderPass = Renderer.getInstance().getBoundRenderPass();
        if (boundRenderPass == this.mainRenderPass || boundRenderPass == this.auxRenderPass) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                Renderer.setViewport(0, 0, swapChain.getWidth(), swapChain.getHeight(), stack);
                Renderer.resetScissor();
            }
            return;
        }

        Renderer.getInstance().endRenderPass(commandBuffer);
        Renderer.getInstance().beginRenderPass(this.auxRenderPass, swapChain);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            Renderer.setViewport(0, 0, swapChain.getWidth(), swapChain.getHeight(), stack);
            Renderer.resetScissor();
        }
    }

    @Override
    public void bindAsTexture() {
        SwapChain swapChain = Renderer.getInstance().getSwapChain();
        VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();

        // Check if render pass is using the framebuffer
        RenderPass boundRenderPass = Renderer.getInstance().getBoundRenderPass();
        if (boundRenderPass == this.mainRenderPass || boundRenderPass == this.auxRenderPass)
            Renderer.getInstance().endRenderPass(commandBuffer);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            swapChain.getColorAttachment().transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        }

        VTextureSelector.bindTexture(swapChain.getColorAttachment());
    }

    @Override
    public int stableColorTextureId() {
        if (this.colorAliasId == 0) {
            this.colorAliasId = net.vulkanmod.gl.VkGlTexture.genTextureId();
            this.onImageAcquired();
        }
        return this.colorAliasId;
    }

    @Override
    public void onImageAcquired() {
        if (this.colorAliasId == 0 || !Renderer.hasAcquiredSwapchainImage()) return;
        var images = Renderer.getInstance().getSwapChain().getImages();
        int index = Renderer.getCurrentImage();
        if (index >= 0 && index < images.size()) {
            net.vulkanmod.gl.VkGlTexture.retargetBorrowed(this.colorAliasId, images.get(index));
        }
    }

    @Override
    public GpuTexture getColorAttachment() {
        VulkanImage image = currentColorImage();
        return image == null ? null : VulkanTextures.texture(image);
    }

    @Override
    public GpuTextureView getColorAttachmentView() {
        GpuTexture texture = this.getColorAttachment();
        return texture == null ? null : GpuDevice.get().createTextureView(texture);
    }

    @Override
    public GpuTexture getDepthAttachment() {
        VulkanImage image = Renderer.getInstance().getSwapChain().getDepthAttachment();
        return image == null ? null : VulkanTextures.texture(image);
    }

    @Override
    public int colorAttachmentGlId() {
        int index = Renderer.getCurrentImage();
        return index >= 0 && index < this.colorAttachmentGlIds.length && this.colorAttachmentGlIds[index] != 0
                ? this.colorAttachmentGlIds[index] : -1;
    }

    @Override
    public int depthAttachmentGlId() {
        return this.depthAttachmentGlId != 0 ? this.depthAttachmentGlId : -1;
    }

    private static VulkanImage currentColorImage() {
        var images = Renderer.getInstance().getSwapChain().getImages();
        int index = Renderer.getCurrentImage();
        return index >= 0 && index < images.size() ? images.get(index) : null;
    }

    private void createAttachmentTextures() {
        SwapChain swapChain = Renderer.getInstance().getSwapChain();
        var swapChainImages = swapChain.getImages();

        if (swapChain.getWidth() == 0 && swapChain.getHeight() == 0)
            return;

        int imageCount = swapChainImages.size();
        if (this.colorAttachmentGlIds.length != imageCount) {
            this.colorAttachmentGlIds = java.util.Arrays.copyOf(this.colorAttachmentGlIds, imageCount);
        }
        for (int i = 0; i < imageCount; ++i) {
            this.colorAttachmentGlIds[i] = bindGlName(this.colorAttachmentGlIds[i], swapChainImages.get(i));
        }

        this.depthAttachmentGlId = bindGlName(this.depthAttachmentGlId, swapChain.getDepthAttachment());
    }

    /**
     * Points a GL name at a swapchain-owned image without taking ownership: deleting the name never frees the
     * image. The name survives resizes, so GL code that cached it follows the recreated image.
     */
    private static int bindGlName(int id, VulkanImage image) {
        if (id == 0) {
            id = VkGlTexture.genTextureId();
            VkGlTexture.bindBorrowedImage(id, image);
        } else {
            VkGlTexture.retargetBorrowed(id, image);
        }
        return id;
    }
}
