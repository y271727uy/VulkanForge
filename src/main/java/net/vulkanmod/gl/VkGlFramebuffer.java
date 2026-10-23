package net.vulkanmod.gl;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.VulkanImage;
import net.vulkanmod.compat.opengl.GlCompatErrors;
import net.vulkanmod.compat.opengl.FramebufferAttachmentSemantics;
import net.vulkanmod.compat.opengl.GlAttachmentLifetime;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.EXTFramebufferObject;

import static org.lwjgl.vulkan.VK11.VK_ATTACHMENT_LOAD_OP_CLEAR;
import static org.lwjgl.vulkan.VK11.VK_ATTACHMENT_LOAD_OP_LOAD;
import static org.lwjgl.vulkan.VK11.VK_ATTACHMENT_STORE_OP_STORE;
import static org.lwjgl.vulkan.VK11.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;

public class VkGlFramebuffer {
    private static int idCounter = 1;

    private static final Int2ReferenceOpenHashMap<VkGlFramebuffer> map = new Int2ReferenceOpenHashMap<>();
    private static VkGlFramebuffer boundFramebuffer;
    private static VkGlFramebuffer readFramebuffer;
    private static final GlAttachmentLifetime<VulkanImage> ATTACHMENT_LIFETIME =
            new GlAttachmentLifetime<>(image -> net.vulkanmod.vulkan.memory.MemoryManager.getInstance().addToFreeable(image));

    public static void resetBoundFramebuffer() {
        boundFramebuffer = null;
        VRenderSystem.getCompatState().bindDrawFramebuffer(0);
        VRenderSystem.getCompatState().bindReadFramebuffer(0);
    }

    public static void beginRendering(VkGlFramebuffer glFramebuffer) {
        if (glFramebuffer == null) {
            boundFramebuffer = glFramebuffer;
            return;
        }

        Framebuffer framebuffer = glFramebuffer.framebuffer;
        RenderPass renderPass = glFramebuffer.getRenderPass();
        if (framebuffer == null || renderPass == null) {
            boundFramebuffer = glFramebuffer;
            return;
        }

        boolean begunRendering = Renderer.getInstance().beginRenderPass(renderPass, framebuffer);

        if (begunRendering) {
            int viewWidth = framebuffer.getWidth();
            int viewHeight = framebuffer.getHeight();

            Renderer.setInvertedViewport(0, 0, viewWidth, viewHeight);
            Renderer.setScissor(0, 0, viewWidth, viewHeight);

            // NOTE: invert cull instead of disabling it
            VRenderSystem.disableCull();

            glFramebuffer.clearOnFirstBind = false;
        }

        boundFramebuffer = glFramebuffer;
    }

    public static int genFramebufferId() {
        int id = idCounter;
        map.put(id, new VkGlFramebuffer(id));
        idCounter++;
        return id;
    }

    public static void bindFramebuffer(int target, int id) {
        if (target != GL30.GL_DRAW_FRAMEBUFFER && target != GL30.GL_READ_FRAMEBUFFER && target != GL30.GL_FRAMEBUFFER) {
            VRenderSystem.getCompatState().errors().record(net.vulkanmod.compat.opengl.GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (id == 0) {
            switch (target) {
                case GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_FRAMEBUFFER -> {
                    Renderer.getInstance().endRenderPass();

                    if (Renderer.isRecording()) {
                        Renderer.getInstance().getMainPass().rebindMainTarget();
                    }

                    boundFramebuffer = null;
                    VRenderSystem.getCompatState().bindDrawFramebuffer(0);
                    if (target == GL30.GL_FRAMEBUFFER) {
                        readFramebuffer = null;
                        VRenderSystem.getCompatState().bindReadFramebuffer(0);
                    }
                }
                case GL30.GL_READ_FRAMEBUFFER -> {
                    readFramebuffer = null;
                    VRenderSystem.getCompatState().bindReadFramebuffer(0);
                }
            }
            return;
        }

        VkGlFramebuffer glFramebuffer = map.get(id);

        if (glFramebuffer == null)
            throw new NullPointerException("No Framebuffer with ID: %d ".formatted(id));

        if (glFramebuffer.needsUpdate) {
            glFramebuffer.create();
        }

        switch (target) {
            case GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_FRAMEBUFFER -> {
                if (glFramebuffer.framebuffer != null) {
                    beginRendering(glFramebuffer);
                }

                boundFramebuffer = glFramebuffer;
                VRenderSystem.getCompatState().bindDrawFramebuffer(id);
                if (target == GL30.GL_FRAMEBUFFER) {
                    readFramebuffer = glFramebuffer;
                    VRenderSystem.getCompatState().bindReadFramebuffer(id);
                }
            }
            case GL30.GL_READ_FRAMEBUFFER -> {
                readFramebuffer = glFramebuffer;
                VRenderSystem.getCompatState().bindReadFramebuffer(id);
            }
        }

    }

    public static void deleteFramebuffer(int id) {
        if (id == 0) {
            return;
        }

        VkGlFramebuffer framebuffer = map.remove(id);

        if (framebuffer == null)
            throw new NullPointerException("bound framebuffer is null");

        framebuffer.detachAllAttachments();
        // GL textures/renderbuffers own their Vulkan images; deleting the FBO only
        // releases Vulkan framebuffer/render-pass objects. A deleted GL name is
        // retired separately and remains alive while this FBO held a reference.
        framebuffer.cleanUp(false);

        if (boundFramebuffer == framebuffer) {
            boundFramebuffer = null;
            VRenderSystem.getCompatState().bindDrawFramebuffer(0);
        }
        if (readFramebuffer == framebuffer) {
            readFramebuffer = null;
            VRenderSystem.getCompatState().bindReadFramebuffer(0);
        }
    }

    public static void framebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) {
        if (!isFramebufferAttachmentTarget(target)) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (boundFramebuffer == null) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            return;
        }
        if (!isSupportedAttachment(attachment)) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (texTarget != GL11.GL_TEXTURE_2D) {
            throw new UnsupportedOperationException();
        }
        if (level != 0) {
            throw new UnsupportedOperationException();
        }

        if (texture == 0) {
            boundFramebuffer.clearAttachment(attachment);
        }
        else {
            boundFramebuffer.setAttachmentTexture(attachment, texture);
        }
        boundFramebuffer.create();
    }

    public static void framebufferRenderbuffer(int target, int attachment, int renderbuffertarget, int renderbuffer) {
        if (!isFramebufferAttachmentTarget(target)) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (renderbuffertarget != GL30.GL_RENDERBUFFER || !isSupportedAttachment(attachment)) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (boundFramebuffer == null) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            return;
        }

        if (renderbuffer == 0) {
            boundFramebuffer.clearAttachment(attachment);
        }
        else {
            boundFramebuffer.setAttachmentRenderbuffer(attachment, renderbuffer);
        }
        boundFramebuffer.create();
    }

    private static boolean isFramebufferAttachmentTarget(int target) {
        return target == GL30.GL_FRAMEBUFFER || target == GL30.GL_DRAW_FRAMEBUFFER
                || target == GL30.GL_READ_FRAMEBUFFER;
    }

    private static boolean isSupportedAttachment(int attachment) {
        return attachment == GL30.GL_COLOR_ATTACHMENT0 || attachment == GL30.GL_DEPTH_ATTACHMENT
                || attachment == GL30.GL_STENCIL_ATTACHMENT || attachment == GL30.GL_DEPTH_STENCIL_ATTACHMENT;
    }

    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1,
                                         int dstY1, int mask, int filter) {
        VkGlFramebuffer dstFramebuffer = boundFramebuffer;
        if (dstFramebuffer == null) {
            throw new IllegalStateException("No draw framebuffer is bound");
        }

        VkGlFramebuffer srcFramebuffer = readFramebuffer != null ? readFramebuffer : boundFramebuffer;
        if (srcFramebuffer == null) {
            throw new IllegalStateException("No read framebuffer is bound");
        }

        int supportedMask = GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT;
        if ((mask & ~supportedMask) != 0) {
            throw new UnsupportedOperationException("Only color and depth framebuffer blits are currently supported");
        }

        int width = dstX1 - dstX0;
        int height = dstY1 - dstY0;

        if ((mask & GL11.GL_COLOR_BUFFER_BIT) != 0) {
            if (srcFramebuffer.colorAttachment == null || dstFramebuffer.colorAttachment == null) {
                throw new IllegalStateException("Framebuffer color blit requested without color attachments");
            }

            ImageUtil.copyImage(srcFramebuffer.colorAttachment, dstFramebuffer.colorAttachment,
                                0,
                                dstX0, dstY0,
                                srcX0, srcY0,
                                width, height);
        }

        if ((mask & GL11.GL_DEPTH_BUFFER_BIT) != 0) {
            if (srcFramebuffer.depthAttachment == null || dstFramebuffer.depthAttachment == null) {
                throw new IllegalStateException("Framebuffer depth blit requested without depth attachments");
            }

            ImageUtil.copyImage(srcFramebuffer.depthAttachment, dstFramebuffer.depthAttachment,
                                0,
                                dstX0, dstY0,
                                srcX0, srcY0,
                                width, height);
        }
    }

    public static int glCheckFramebufferStatus(int target) {
        if (target != GL30.GL_FRAMEBUFFER && target != GL30.GL_DRAW_FRAMEBUFFER
                && target != GL30.GL_READ_FRAMEBUFFER) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_ENUM);
            return 0;
        }
        VkGlFramebuffer framebuffer = switch (target) {
            case GL30.GL_FRAMEBUFFER, GL30.GL_DRAW_FRAMEBUFFER -> boundFramebuffer;
            case GL30.GL_READ_FRAMEBUFFER -> readFramebuffer;
            default -> null;
        };

        if (framebuffer == null) {
            return GL30.GL_FRAMEBUFFER_COMPLETE;
        }
        FramebufferAttachmentSemantics.Attachment color = framebuffer.colorAttachment == null ? null
                : new FramebufferAttachmentSemantics.Attachment(VulkanImage.getAspect(framebuffer.colorAttachment.format),
                framebuffer.colorAttachment.width, framebuffer.colorAttachment.height, framebuffer.colorAttachment);
        FramebufferAttachmentSemantics.Attachment depth = framebuffer.depthAttachment == null ? null
                : new FramebufferAttachmentSemantics.Attachment(VulkanImage.getAspect(framebuffer.depthAttachment.format),
                framebuffer.depthAttachment.width, framebuffer.depthAttachment.height, framebuffer.depthAttachment);
        FramebufferAttachmentSemantics.Attachment stencil = framebuffer.stencilAttachment == null ? null
                : new FramebufferAttachmentSemantics.Attachment(VulkanImage.getAspect(framebuffer.stencilAttachment.format),
                framebuffer.stencilAttachment.width, framebuffer.stencilAttachment.height, framebuffer.stencilAttachment);
        return switch (FramebufferAttachmentSemantics.check(color, depth, stencil, !Vulkan.DYNAMIC_RENDERING)) {
            case COMPLETE -> GL30.GL_FRAMEBUFFER_COMPLETE;
            case MISSING_ATTACHMENT -> GL30.GL_FRAMEBUFFER_INCOMPLETE_MISSING_ATTACHMENT;
            case INCOMPLETE_ATTACHMENT -> GL30.GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT;
            case INCOMPLETE_DIMENSIONS -> EXTFramebufferObject.GL_FRAMEBUFFER_INCOMPLETE_DIMENSIONS_EXT;
            case UNSUPPORTED -> GL30.GL_FRAMEBUFFER_UNSUPPORTED;
        };
    }

    public static VkGlFramebuffer getBoundFramebuffer() {
        return boundFramebuffer;
    }

    public static VulkanImage getReadColorAttachment() {
        VkGlFramebuffer framebuffer = readFramebuffer != null ? readFramebuffer : boundFramebuffer;
        if (framebuffer != null) {
            return framebuffer.colorAttachment;
        }

        Renderer renderer = Renderer.getInstance();
        if (renderer == null) {
            return null;
        }

        Framebuffer activeFramebuffer = renderer.getBoundFramebuffer();
        if (activeFramebuffer != null) {
            return activeFramebuffer.getColorAttachment();
        }

        return renderer.getSwapChain() != null ? renderer.getSwapChain().getColorAttachment() : null;
    }

    public static VkGlFramebuffer getFramebuffer(int id) {
        return map.get(id);
    }

    public static void onGlObjectDeleted(VulkanImage image) {
        ATTACHMENT_LIFETIME.retire(image);
    }

    /** Replace storage in every FBO that still references the old GL object. */
    public static void onImageReplaced(VulkanImage oldImage, VulkanImage newImage) {
        if (oldImage == null || oldImage == newImage) {
            return;
        }

        for (VkGlFramebuffer glFramebuffer : map.values()) {
            if (glFramebuffer.replaceAttachmentImage(oldImage, newImage)) {
                glFramebuffer.needsUpdate = true;
                if (glFramebuffer.framebuffer != null) {
                    glFramebuffer.cleanUp(false);
                    glFramebuffer.create();
                }
            }
        }
        ATTACHMENT_LIFETIME.retire(oldImage);
    }

    public final int id;
    Framebuffer framebuffer;
    RenderPass clearRenderPass;
    RenderPass loadRenderPass;

    VulkanImage colorAttachment;
    VulkanImage depthAttachment;
    VulkanImage stencilAttachment;

    boolean needsUpdate;
    boolean clearOnFirstBind;

    VkGlFramebuffer(int i) {
        this.id = i;
    }

    boolean beginRendering() {
        Framebuffer framebuffer = this.framebuffer;
        RenderPass renderPass = this.getRenderPass();
        if (framebuffer == null || renderPass == null) {
            return false;
        }

        boolean beganRendering = Renderer.getInstance().beginRenderPass(renderPass, framebuffer);
        if (beganRendering) {
            this.clearOnFirstBind = false;
        }

        return beganRendering;
    }

    public void setAttachmentTexture(int attachment, int id) {
        VkGlTexture vkGlTexture = VkGlTexture.getTexture(id);

        if (vkGlTexture == null)
            throw new NullPointerException(String.format("Texture %d is null", id));

        setAttachmentImage(attachment, vkGlTexture.getVulkanImage());
    }

    public void setAttachmentRenderbuffer(int attachment, int id) {
        VkGlRenderbuffer renderbuffer = VkGlRenderbuffer.getRenderbuffer(id);

        if (renderbuffer == null)
            throw new NullPointerException(String.format("Texture %d is null", id));

        setAttachmentImage(attachment, renderbuffer.getVulkanImage());
    }

    public void setAttachmentImage(int attachment, VulkanImage image) {
        if (image == null)
            throw new NullPointerException("Image is null");

        switch (attachment) {
            case (GL30.GL_COLOR_ATTACHMENT0) -> this.setColorAttachment(image);
            case (GL30.GL_DEPTH_ATTACHMENT) -> this.setDepthAttachment(image);
            case (GL30.GL_STENCIL_ATTACHMENT) -> this.setStencilAttachment(image);
            case (GL30.GL_DEPTH_STENCIL_ATTACHMENT) -> this.setDepthStencilAttachment(image);

            default -> throw new IllegalStateException("Unexpected value: " + attachment);
        }

        this.needsUpdate = true;
    }

    void clearAttachment(int attachment) {
        switch (attachment) {
            case GL30.GL_COLOR_ATTACHMENT0 -> this.setColorAttachment(null);
            case GL30.GL_DEPTH_ATTACHMENT -> this.setDepthAttachment(null);
            case GL30.GL_STENCIL_ATTACHMENT -> this.setStencilAttachment(null);
            case GL30.GL_DEPTH_STENCIL_ATTACHMENT -> {
                this.setDepthAttachment(null);
                this.setStencilAttachment(null);
            }
            default -> throw new IllegalStateException("Unexpected value: " + attachment);
        }
        this.needsUpdate = true;
    }

    void setColorAttachment(VulkanImage image) {
        replaceSlot(this.colorAttachment, image);
        this.colorAttachment = image;
    }

    void setDepthAttachment(VulkanImage image) {
        if (image != null && !VulkanImage.isDepthFormat(image.format)) {
            throw new IllegalArgumentException("Depth attachment must use a depth-capable Vulkan format");
        }
        replaceSlot(this.depthAttachment, image);
        this.depthAttachment = image;
    }

    void setStencilAttachment(VulkanImage image) {
        if (image != null && !VulkanImage.isStencilFormat(image.format)) {
            throw new IllegalArgumentException("Stencil attachment must use a stencil-capable Vulkan format");
        }
        replaceSlot(this.stencilAttachment, image);
        this.stencilAttachment = image;
    }

    void setDepthStencilAttachment(VulkanImage image) {
        if (!VulkanImage.isDepthFormat(image.format) || !VulkanImage.isStencilFormat(image.format)) {
            throw new IllegalArgumentException("Depth/stencil attachment must use a combined Vulkan format");
        }
        replaceSlot(this.depthAttachment, image);
        replaceSlot(this.stencilAttachment, image);
        this.depthAttachment = image;
        this.stencilAttachment = image;
    }

    public void create() {
        if (this.colorAttachment == null && this.depthAttachment == null && this.stencilAttachment == null)
            return;

        if (this.framebuffer != null) {
            this.cleanUp(false);
        }

        VulkanImage depthImage = this.depthAttachment;

        this.framebuffer = Framebuffer.builder(this.colorAttachment == null ? new VulkanImage[0] : new VulkanImage[] { this.colorAttachment },
                                              depthImage, this.stencilAttachment)
                                      .build();
        this.clearRenderPass = this.vulkanmod$createRenderPass(true);
        this.loadRenderPass = this.vulkanmod$createRenderPass(false);
        this.clearOnFirstBind = true;
        this.needsUpdate = false;
    }

    public Framebuffer getFramebuffer() {
        return framebuffer;
    }

    public RenderPass getRenderPass() {
        return this.clearOnFirstBind ? this.clearRenderPass : this.loadRenderPass;
    }

    void cleanUp(boolean freeAttachments) {
        if (framebuffer != null) {
            this.framebuffer.cleanUp(freeAttachments);
            if (this.clearRenderPass != null) {
                this.clearRenderPass.cleanUp();
            }
            if (this.loadRenderPass != null) {
                this.loadRenderPass.cleanUp();
            }
        }

        this.framebuffer = null;
        this.clearRenderPass = null;
        this.loadRenderPass = null;
    }

    private void replaceSlot(VulkanImage oldImage, VulkanImage newImage) {
        if (oldImage == newImage) {
            return;
        }
        if (oldImage != null) {
            ATTACHMENT_LIFETIME.detach(oldImage);
        }
        if (newImage != null) {
            ATTACHMENT_LIFETIME.attach(newImage);
        }
    }

    private boolean replaceAttachmentImage(VulkanImage oldImage, VulkanImage newImage) {
        boolean replaced = false;
        if (this.colorAttachment == oldImage) {
            replaceSlot(oldImage, newImage);
            this.colorAttachment = newImage;
            replaced = true;
        }
        if (this.depthAttachment == oldImage) {
            replaceSlot(oldImage, newImage);
            this.depthAttachment = newImage;
            replaced = true;
        }
        if (this.stencilAttachment == oldImage) {
            replaceSlot(oldImage, newImage);
            this.stencilAttachment = newImage;
            replaced = true;
        }
        return replaced;
    }

    private void detachAllAttachments() {
        replaceSlot(this.colorAttachment, null);
        replaceSlot(this.depthAttachment, null);
        replaceSlot(this.stencilAttachment, null);
        this.colorAttachment = null;
        this.depthAttachment = null;
        this.stencilAttachment = null;
    }

    private RenderPass vulkanmod$createRenderPass(boolean clearOnLoad) {
        RenderPass.Builder builder = RenderPass.builder(this.framebuffer);

        if (builder.getColorAttachmentInfo() != null) {
            builder.getColorAttachmentInfo()
                   .setLoadOp(clearOnLoad ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD)
                   .setFinalLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        }

        if (builder.getDepthAttachmentInfo() != null) {
            builder.getDepthAttachmentInfo()
                   .setOps(clearOnLoad ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD, VK_ATTACHMENT_STORE_OP_STORE);
        }
        if (builder.getStencilAttachmentInfo() != null) {
            builder.getStencilAttachmentInfo()
                   .setStencilOps(clearOnLoad ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD, VK_ATTACHMENT_STORE_OP_STORE);
        }

        return builder.build();
    }
}
