package net.vulkanmod.integration.opengl;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VK10;

import static net.vulkanmod.vulkan.device.DeviceManager.physicalDevice;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.vkGetPhysicalDeviceFormatProperties;

/** Device-independent format selection with injectable feature queries for contract tests. */
public final class FormatCapabilitySelector {
    /**
     * Features required by the compatibility depth/stencil images.  The GL
     * texture/renderbuffer path exposes sampled images and uses transfer
     * operations for deterministic readback and resource retirement probes.
     */
    public static final int COMPATIBILITY_DEPTH_STENCIL_FEATURES =
            VK10.VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT
                    | VK10.VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT
                    | org.lwjgl.vulkan.VK11.VK_FORMAT_FEATURE_TRANSFER_SRC_BIT
                    | org.lwjgl.vulkan.VK11.VK_FORMAT_FEATURE_TRANSFER_DST_BIT;

    @FunctionalInterface
    public interface SupportQuery {
        int features(int format);
    }

    public record Selection(int format, boolean supported, boolean fallback, String reason) {
        public static Selection unsupported(String reason) {
            return new Selection(VK10.VK_FORMAT_UNDEFINED, false, false, reason);
        }
    }

    private FormatCapabilitySelector() {
    }

    public static Selection select(GlFormatTranslator.FormatRequest request,
                                   SupportQuery supportQuery,
                                   int requiredFeatures) {
        int[] candidates = request.preferredFormats();
        for (int i = 0; i < candidates.length; i++) {
            int candidate = candidates[i];
            int availableFeatures = supportQuery.features(candidate);
            if ((availableFeatures & requiredFeatures) == requiredFeatures) {
                String reason = i == 0
                        ? "preferred candidate supports requested usage"
                        : "preferred candidate unavailable; selected semantic fallback candidate";
                return new Selection(candidate, true, i != 0, reason);
            }
        }

        return Selection.unsupported("no candidate supports required Vulkan format features");
    }

    /** Performs the same injectable selection against the currently selected Vulkan physical device. */
    public static Selection selectForDevice(GlFormatTranslator.FormatRequest request, int requiredFeatures) {
        if (physicalDevice == null) {
            return Selection.unsupported("Vulkan physical device is not initialized");
        }

        try (MemoryStack stack = stackPush()) {
            VkFormatProperties properties = VkFormatProperties.calloc(stack);
            return select(request, format -> {
                vkGetPhysicalDeviceFormatProperties(physicalDevice, format, properties);
                return properties.optimalTilingFeatures();
            }, requiredFeatures);
        }
    }
}
