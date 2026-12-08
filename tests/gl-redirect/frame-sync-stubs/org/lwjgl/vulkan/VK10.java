package org.lwjgl.vulkan;
public final class VK10 {
 public static final int VK_SUCCESS=0;
 public static int vkDeviceWaitIdle(Object device){
  if(device!=net.vulkanmod.vulkan.device.DeviceManager.vkDevice||device==null)throw new AssertionError("wrong device");
  net.vulkanmod.integration.opengl.FrameSyncProbe.event("device.idle");
  return net.vulkanmod.integration.opengl.FrameSyncProbe.idleResult;
 }
}
