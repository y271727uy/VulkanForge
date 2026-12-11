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
        return supported(formats, states, masks, independentBlend, 0);
    }

    /**
     * As above, plus dual-source blending: a SRC1 factor needs the dualSrcBlend feature, and then only the
     * first {@code dualSourceAttachments} color outputs may exist (GL INVALID_OPERATION when draw buffers
     * exceed MAX_DUAL_SOURCE_DRAW_BUFFERS; Vulkan maxFragmentDualSrcAttachments).
     */
    public static boolean supported(int[] formats, int[] states, int[] masks, boolean independentBlend, int dualSourceAttachments) {
        if (formats == null || states == null || masks == null || formats.length != states.length || formats.length != masks.length) return false;
        boolean dualSource = false;
        for (int i = 0; i < formats.length; i++) dualSource |= effectiveEnable(formats[i], states[i]) && usesSecondSource(states[i]);
        if (dualSource) {
            if (dualSourceAttachments <= 0) return false;
            for (int i = dualSourceAttachments; i < formats.length; i++) if (formats[i] != VK_FORMAT_UNDEFINED) return false;
        }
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

    private static boolean usesSecondSource(int state) {
        return secondSource(PipelineState.BlendState.getSrcRgbFactor(state)) || secondSource(PipelineState.BlendState.getDstRgbFactor(state))
                || secondSource(PipelineState.BlendState.getSrcAlphaFactor(state)) || secondSource(PipelineState.BlendState.getDstAlphaFactor(state));
    }

    private static boolean secondSource(int factor) {
        return factor >= VK_BLEND_FACTOR_SRC1_COLOR && factor <= VK_BLEND_FACTOR_ONE_MINUS_SRC1_ALPHA;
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
