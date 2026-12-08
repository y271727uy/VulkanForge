package net.vulkanmod.vulkan.device;
/** External device facts only. No GL query or storage implementation. */
public final class DeviceManager {
    public static Properties deviceProperties=new Properties();
    public static final class Properties {public Limits limits(){return new Limits();}}
    public static final class Limits {public int maxImageDimension2D(){return 8192;}public int maxFramebufferWidth(){return 4096;}public int maxFramebufferHeight(){return 2048;}}
}
