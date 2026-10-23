package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.raytracing.RayTracingFailure;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import static org.lwjgl.vulkan.KHRAccelerationStructure.*;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceProperties2;

/** Copies device limits; no stack-backed Vulkan structure survives query(). */
final class RayTracingDeviceProperties {
    final long scratchAlignment;
    final int handleSize;
    final long handleAlignment;
    final long baseAlignment;
    final long maxStride;
    final int maxRayRecursionDepth;
    final long maxDispatchInvocations;
    final long maxDispatchWidth;
    final long maxDispatchHeight;
    final long maxPrimitiveCount;
    final long maxInstanceCount;

    private RayTracingDeviceProperties(VkPhysicalDeviceProperties2 base,
                                       VkPhysicalDeviceAccelerationStructurePropertiesKHR as,
                                       VkPhysicalDeviceRayTracingPipelinePropertiesKHR rt) {
        scratchAlignment = Integer.toUnsignedLong(as.minAccelerationStructureScratchOffsetAlignment());
        handleSize = rt.shaderGroupHandleSize();
        handleAlignment = Integer.toUnsignedLong(rt.shaderGroupHandleAlignment());
        baseAlignment = Integer.toUnsignedLong(rt.shaderGroupBaseAlignment());
        maxStride = Integer.toUnsignedLong(rt.maxShaderGroupStride());
        maxRayRecursionDepth = rt.maxRayRecursionDepth();
        maxDispatchInvocations = Integer.toUnsignedLong(rt.maxRayDispatchInvocationCount());
        var limits = base.properties().limits();
        maxDispatchWidth = Integer.toUnsignedLong(limits.maxComputeWorkGroupCount(0))
                * Integer.toUnsignedLong(limits.maxComputeWorkGroupSize(0));
        maxDispatchHeight = Integer.toUnsignedLong(limits.maxComputeWorkGroupCount(1))
                * Integer.toUnsignedLong(limits.maxComputeWorkGroupSize(1));
        maxPrimitiveCount = as.maxPrimitiveCount();
        maxInstanceCount = as.maxInstanceCount();
        if (scratchAlignment == 0 || handleSize <= 0 || handleAlignment == 0 || baseAlignment == 0
                || maxRayRecursionDepth < 1 || as.maxGeometryCount() == 0
                || as.maxDescriptorSetAccelerationStructures() < 1
                || as.maxPerStageDescriptorAccelerationStructures() < 1) {
            throw RayTracingManager.failure(RayTracingFailure.CAPABILITY_NOT_ENABLED,
                    "Device limits do not support the fixed ray tracing contract");
        }
    }

    static RayTracingDeviceProperties query(VkDevice device) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var rt = VkPhysicalDeviceRayTracingPipelinePropertiesKHR.calloc(stack).sType$Default();
            var as = VkPhysicalDeviceAccelerationStructurePropertiesKHR.calloc(stack)
                    .sType$Default().pNext(rt.address());
            var base = VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(as.address());
            vkGetPhysicalDeviceProperties2(device.getPhysicalDevice(), base);
            var format = VkFormatProperties.calloc(stack);
            vkGetPhysicalDeviceFormatProperties(device.getPhysicalDevice(), VK_FORMAT_R32G32B32_SFLOAT, format);
            if ((format.bufferFeatures() & VK_FORMAT_FEATURE_ACCELERATION_STRUCTURE_VERTEX_BUFFER_BIT_KHR) == 0) {
                throw RayTracingManager.failure(RayTracingFailure.CAPABILITY_NOT_ENABLED,
                        "Device cannot build acceleration structures from float3 vertices");
            }
            return new RayTracingDeviceProperties(base, as, rt);
        }
    }

    static long align(long value, long alignment) {
        if (value < 0 || alignment <= 0) {
            throw new IllegalArgumentException("Invalid ray tracing storage alignment");
        }
        long remainder = value % alignment;
        return remainder == 0 ? value : Math.addExact(value, alignment - remainder);
    }
}
