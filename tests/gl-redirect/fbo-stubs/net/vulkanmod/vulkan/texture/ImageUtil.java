package net.vulkanmod.vulkan.texture;import java.util.*;import net.vulkanmod.integration.opengl.*;
public final class ImageUtil {public static boolean allowed=true;public static int preflights;public static final List<GlBlitPlan.Transfer> submitted=new ArrayList<>();public static boolean canExecuteFramebufferBlit(GlBlitPlan.Transfer p,VulkanImage a,VulkanImage b){preflights++;return allowed;}public static void executeFramebufferBlit(GlBlitPlan.Transfer p,VulkanImage a,VulkanImage b){GlFrameSync.event("blit");submitted.add(p);}}

