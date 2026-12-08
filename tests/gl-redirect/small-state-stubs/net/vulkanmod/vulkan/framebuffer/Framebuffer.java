package net.vulkanmod.vulkan.framebuffer;
/** Only physical framebuffer shape, not pipeline selection or GL semantics. */
public final class Framebuffer {
    private final int samples;
    public Framebuffer(int samples){this.samples=samples;}
    public int getSamples(){return samples;}
    public int getColorOutputCount(){return 1;}
    public int getColorOutputFormat(int index){return 37;}
}
