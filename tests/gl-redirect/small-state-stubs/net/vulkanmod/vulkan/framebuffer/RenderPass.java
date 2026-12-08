package net.vulkanmod.vulkan.framebuffer;
/** Render-pass identity/shape boundary only. */
public final class RenderPass {
    private final Framebuffer framebuffer;
    public RenderPass(int samples){framebuffer=new Framebuffer(samples);}
    public Framebuffer getFramebuffer(){return framebuffer;}
}
