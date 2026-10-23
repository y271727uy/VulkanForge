package net.vulkanmod.vulkan.shader;

import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;
import net.vulkanmod.vulkan.texture.VulkanImage;

import static org.lwjgl.vulkan.VK10.*;

/** Builds attachment blend state without querying or initializing a Vulkan device. */
final class ColorBlendAttachmentState {
    private ColorBlendAttachmentState() {
    }

    static void configure(VkPipelineColorBlendAttachmentState target, int format, int blendState, int colorMask) {
        target.colorWriteMask(colorMask);
        // Integer color attachments cannot blend (VUID-vkCmdDrawIndexed-blendEnable-04727).
        // Preserve the selected pack state for normalized/float attachment formats.
        if (PipelineState.BlendState.enable(blendState) && !VulkanImage.isIntegerFormat(format)) {
            target.blendEnable(true);
            target.srcColorBlendFactor(PipelineState.BlendState.getSrcRgbFactor(blendState));
            target.dstColorBlendFactor(PipelineState.BlendState.getDstRgbFactor(blendState));
            target.colorBlendOp(PipelineState.BlendState.blendOp(blendState));
            target.srcAlphaBlendFactor(PipelineState.BlendState.getSrcAlphaFactor(blendState));
            target.dstAlphaBlendFactor(PipelineState.BlendState.getDstAlphaFactor(blendState));
            target.alphaBlendOp(PipelineState.BlendState.blendAlphaOp(blendState));
        }
        else {
            target.blendEnable(false);
        }
    }

}
