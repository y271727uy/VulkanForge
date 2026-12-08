package net.vulkanmod.vulkan.framebuffer;
/** Target state only; no native framebuffer allocation. */
public class Framebuffer {
    public boolean glRowOrder;
    public int height;
    public Framebuffer(int height, boolean glRowOrder) { this.height=height; this.glRowOrder=glRowOrder; }
    public int getHeight() { return height; }
}
