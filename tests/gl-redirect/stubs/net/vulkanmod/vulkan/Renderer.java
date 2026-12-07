package net.vulkanmod.vulkan;
public final class Renderer {
    public static boolean ready = true;
    private static final Renderer INSTANCE = new Renderer();
    public static Renderer getInstance() { return ready ? INSTANCE : null; }
}
