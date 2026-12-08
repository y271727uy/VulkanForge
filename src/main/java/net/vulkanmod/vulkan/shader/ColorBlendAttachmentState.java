package net.vulkanmod.vulkan.shader;

import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;
import net.vulkanmod.integration.opengl.GlSamplerBindings;

import static org.lwjgl.vulkan.VK10.*;

/** Builds attachment blend state without querying or initializing a Vulkan device. */
public final class ColorBlendAttachmentState {
    private ColorBlendAttachmentState() {
    }

    public static void configure(VkPipelineColorBlendAttachmentState target, int format, int blendState, int colorMask) {
        target.colorWriteMask(format == VK_FORMAT_UNDEFINED ? 0 : colorMask & 15);
        // Integer color attachments cannot blend (VUID-vkCmdDrawIndexed-blendEnable-04727).
        // Preserve the selected pack state for normalized/float attachment formats.
        if (format != VK_FORMAT_UNDEFINED && PipelineState.BlendState.enable(blendState) && !integerFormat(format)) {
            target.blendEnable(true);
            target.srcColorBlendFactor(PipelineState.BlendState.getSrcRgbFactor(blendState));
            target.dstColorBlendFactor(PipelineState.BlendState.getDstRgbFactor(blendState));
            target.colorBlendOp(PipelineState.BlendState.blendOp(blendState));
            target.srcAlphaBlendFactor(PipelineState.BlendState.getSrcAlphaFactor(blendState));
            target.dstAlphaBlendFactor(PipelineState.BlendState.getDstAlphaFactor(blendState));
            target.alphaBlendOp(PipelineState.BlendState.blendAlphaOp(blendState));
        }
        else {
            target.blendEnable(false).srcColorBlendFactor(VK_BLEND_FACTOR_ZERO).dstColorBlendFactor(VK_BLEND_FACTOR_ZERO)
                    .colorBlendOp(VK_BLEND_OP_ADD).srcAlphaBlendFactor(VK_BLEND_FACTOR_ZERO)
                    .dstAlphaBlendFactor(VK_BLEND_FACTOR_ZERO).alphaBlendOp(VK_BLEND_OP_ADD);
        }
    }
    /** Mirrors the exact fields written by configure, without device access.
     * DeviceManager enables independentBlend iff the reported available feature is true.
     * The Vulkan no-independentBlend requirement includes unused output entries.
     */
    public static boolean supported(int[] formats, int[] states, int[] masks, boolean independentBlend) {
        if (formats == null || states == null || masks == null || formats.length != states.length || formats.length != masks.length) return false;
        if (independentBlend || formats.length < 2) return true;
        boolean firstEnabled = effectiveEnable(formats[0], states[0]);
        int firstMask = formats[0] == VK_FORMAT_UNDEFINED ? 0 : masks[0] & 15;
        for (int i = 1; i < formats.length; i++) {
            if ((formats[i] == VK_FORMAT_UNDEFINED ? 0 : masks[i] & 15) != firstMask
                    || effectiveEnable(formats[i], states[i]) != firstEnabled) return false;
            if (firstEnabled && (PipelineState.BlendState.getSrcRgbFactor(states[i]) != PipelineState.BlendState.getSrcRgbFactor(states[0])
                    || PipelineState.BlendState.getDstRgbFactor(states[i]) != PipelineState.BlendState.getDstRgbFactor(states[0])
                    || PipelineState.BlendState.blendOp(states[i]) != PipelineState.BlendState.blendOp(states[0])
                    || PipelineState.BlendState.getSrcAlphaFactor(states[i]) != PipelineState.BlendState.getSrcAlphaFactor(states[0])
                    || PipelineState.BlendState.getDstAlphaFactor(states[i]) != PipelineState.BlendState.getDstAlphaFactor(states[0])
                    || PipelineState.BlendState.blendAlphaOp(states[i]) != PipelineState.BlendState.blendAlphaOp(states[0]))) return false;
        }
        return true;
    }

    private static boolean integerFormat(int format) {
        // Preserve the pre-existing engine's 64-bit integer classification too.
        return GlSamplerBindings.isIntegerFormat(format) || switch (format) {
            case VK_FORMAT_R64_UINT, VK_FORMAT_R64_SINT, VK_FORMAT_R64G64_UINT, VK_FORMAT_R64G64_SINT,
                    VK_FORMAT_R64G64B64_UINT, VK_FORMAT_R64G64B64_SINT,
                    VK_FORMAT_R64G64B64A64_UINT, VK_FORMAT_R64G64B64A64_SINT -> true;
            default -> false;
        };
    }

    private static boolean effectiveEnable(int format, int state) {
        return format != VK_FORMAT_UNDEFINED && PipelineState.BlendState.enable(state) && !integerFormat(format);
    }

}
