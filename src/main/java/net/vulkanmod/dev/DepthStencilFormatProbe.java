package net.vulkanmod.dev;

import net.vulkanmod.integration.opengl.FormatCapabilitySelector;
import net.vulkanmod.integration.opengl.GlFormatTranslator;
import net.vulkanmod.vulkan.device.DeviceManager;
import org.lwjgl.opengl.GL30;
import org.lwjgl.vulkan.VkFormatProperties;

import java.util.LinkedHashMap;
import java.util.Map;

import static net.vulkanmod.vulkan.device.DeviceManager.deviceProperties;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK11.VK_FORMAT_FEATURE_TRANSFER_DST_BIT;
import static org.lwjgl.vulkan.VK11.VK_FORMAT_FEATURE_TRANSFER_SRC_BIT;

/** Deterministic device-side format matrix for the Phase 2.5 acceptance run. */
public final class DepthStencilFormatProbe {
    private DepthStencilFormatProbe() {
    }

    public static void run() {
        if (DeviceManager.physicalDevice == null || deviceProperties == null) {
            throw new IllegalStateException("Depth/stencil format probe requires a selected physical device");
        }

        Map<Integer, Integer> features = new LinkedHashMap<>();
        int[] formats = {
                VK_FORMAT_D16_UNORM,
                VK_FORMAT_X8_D24_UNORM_PACK32,
                VK_FORMAT_D32_SFLOAT,
                VK_FORMAT_S8_UINT,
                VK_FORMAT_D24_UNORM_S8_UINT,
                VK_FORMAT_D32_SFLOAT_S8_UINT
        };
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            VkFormatProperties properties = VkFormatProperties.calloc(stack);
            for (int format : formats) {
                vkGetPhysicalDeviceFormatProperties(DeviceManager.physicalDevice, format, properties);
                features.put(format, properties.optimalTilingFeatures());
            }
        }

        System.out.println("VULKANMOD_DEPTH_STENCIL_FORMAT_PROBE");
        System.out.println("GPU: " + deviceProperties.deviceNameString());
        System.out.println("driver: 0x" + Integer.toHexString(deviceProperties.driverVersion()));
        System.out.println("Vulkan API: " + VK_VERSION_MAJOR(deviceProperties.apiVersion()) + "."
                + VK_VERSION_MINOR(deviceProperties.apiVersion()) + "."
                + VK_VERSION_PATCH(deviceProperties.apiVersion()));
        for (int format : formats) {
            int available = features.get(format);
            System.out.println(formatName(format));
            System.out.println("  depthStencilAttachment=" + has(available, VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT));
            System.out.println("  sampled=" + has(available, VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT));
            System.out.println("  transferSrc=" + has(available, VK_FORMAT_FEATURE_TRANSFER_SRC_BIT));
            System.out.println("  transferDst=" + has(available, VK_FORMAT_FEATURE_TRANSFER_DST_BIT));
            System.out.println("  optimalTilingFeatures=0x" + Integer.toHexString(available));
        }

        System.out.println("Semantic selection:");
        selection("DEPTH16", GlFormatTranslator.translate(GL30.GL_DEPTH_COMPONENT16), features);
        selection("DEPTH24", GlFormatTranslator.translate(GL30.GL_DEPTH_COMPONENT24), features);
        selection("DEPTH32", GlFormatTranslator.translate(GL30.GL_DEPTH_COMPONENT32), features);
        selection("DEPTH32F", GlFormatTranslator.translate(GL30.GL_DEPTH_COMPONENT32F), features);
        selection("STENCIL8", GlFormatTranslator.translate(GL30.GL_STENCIL_INDEX8), features);
        selection("DEPTH24_STENCIL8", GlFormatTranslator.translate(GL30.GL_DEPTH24_STENCIL8), features);
        selection("DEPTH32F_STENCIL8", GlFormatTranslator.translate(GL30.GL_DEPTH32F_STENCIL8), features);
    }

    private static void selection(String label, GlFormatTranslator.FormatRequest request,
                                  Map<Integer, Integer> features) {
        int required = FormatCapabilitySelector.COMPATIBILITY_DEPTH_STENCIL_FEATURES;
        FormatCapabilitySelector.Selection selected = FormatCapabilitySelector.select(
                request, format -> features.getOrDefault(format, 0), required);
        System.out.println("  " + label + " -> preferred=" + formatName(request.preferredFormats()[0])
                + " supported=" + selected.supported()
                + " selected=" + formatName(selected.format())
                + " fallback=" + selected.fallback()
                + " requiredBits=0x" + Integer.toHexString(required)
                + " reason=" + selected.reason());
        if (selected.supported()) {
            int available = features.getOrDefault(selected.format(), 0);
            if ((available & required) != required) {
                throw new IllegalStateException("Selected format lacks required features: " + label
                        + " " + formatName(selected.format()));
            }
        }
    }

    private static boolean has(int features, int bit) {
        return (features & bit) == bit;
    }

    public static String formatName(int format) {
        return switch (format) {
            case VK_FORMAT_D16_UNORM -> "VK_FORMAT_D16_UNORM";
            case VK_FORMAT_X8_D24_UNORM_PACK32 -> "VK_FORMAT_X8_D24_UNORM_PACK32";
            case VK_FORMAT_D32_SFLOAT -> "VK_FORMAT_D32_SFLOAT";
            case VK_FORMAT_S8_UINT -> "VK_FORMAT_S8_UINT";
            case VK_FORMAT_D24_UNORM_S8_UINT -> "VK_FORMAT_D24_UNORM_S8_UINT";
            case VK_FORMAT_D32_SFLOAT_S8_UINT -> "VK_FORMAT_D32_SFLOAT_S8_UINT";
            case VK_FORMAT_UNDEFINED -> "VK_FORMAT_UNDEFINED";
            default -> "VK_FORMAT_" + format;
        };
    }
}
