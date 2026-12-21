package net.vulkanmod.vulkan.shader;

import net.vulkanmod.integration.opengl.GlSmallState;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkSpecializationInfo;
import org.lwjgl.vulkan.VkSpecializationMapEntry;

import java.nio.ByteBuffer;

import static org.lwjgl.vulkan.VK10.*;

/**
 * GL context state that translated GL programs read as specialization constants (ids in {@link GlSmallState}):
 * <ul>
 *     <li>{@link GlSmallState#SPEC_CLIP_MASK}: enabled GL_CLIP_DISTANCEi planes. Vulkan clips against every written
 *     clip distance, so the shader replaces disabled planes' distances with a non-clipping value.</li>
 *     <li>{@link GlSmallState#SPEC_SRGB_RAW}: color outputs whose attachment is sRGB while GL_FRAMEBUFFER_SRGB is
 *     disabled. GL then stores the value unencoded; Vulkan always encodes, so the shader decodes first.</li>
 *     <li>{@link GlSmallState#SPEC_POINT_SIZE} / {@link GlSmallState#SPEC_PROGRAM_POINT_SIZE}: glPointSize, clamped to
 *     the device range, and whether GL_PROGRAM_POINT_SIZE lets the program's own gl_PointSize through.</li>
 * </ul>
 */
final class GlSpecialization {
    private GlSpecialization() { }

    static VkSpecializationInfo describe(PipelineState state, MemoryStack stack) {
        int flags = state.rasterFlags;
        int srgbRaw = 0;
        if ((flags & GlSmallState.FLAG_FRAMEBUFFER_SRGB) == 0) {
            for (int i = 0; i < state.colorFormats.length && i < 32; i++) {
                if (isSrgb(state.colorFormats[i])) srgbRaw |= 1 << i;
            }
        }
        VkSpecializationMapEntry.Buffer entries = VkSpecializationMapEntry.calloc(4, stack);
        entries.get(0).constantID(GlSmallState.SPEC_CLIP_MASK).offset(0).size(4);
        entries.get(1).constantID(GlSmallState.SPEC_SRGB_RAW).offset(4).size(4);
        entries.get(2).constantID(GlSmallState.SPEC_POINT_SIZE).offset(8).size(4);
        entries.get(3).constantID(GlSmallState.SPEC_PROGRAM_POINT_SIZE).offset(12).size(4);
        ByteBuffer data = stack.malloc(16);
        data.putInt(0, (flags >>> GlSmallState.CLIP_SHIFT) & ((1 << GlSmallState.MAX_CLIP_DISTANCES) - 1));
        data.putInt(4, srgbRaw);
        data.putFloat(8, state.pointSize);
        data.putInt(12, state.programPointSize ? 1 : 0);
        return VkSpecializationInfo.calloc(stack).pMapEntries(entries).pData(data);
    }

    static boolean isSrgb(int format) {
        return switch (format) {
            case VK_FORMAT_R8_SRGB, VK_FORMAT_R8G8_SRGB, VK_FORMAT_R8G8B8_SRGB, VK_FORMAT_B8G8R8_SRGB,
                 VK_FORMAT_R8G8B8A8_SRGB, VK_FORMAT_B8G8R8A8_SRGB, VK_FORMAT_A8B8G8R8_SRGB_PACK32 -> true;
            default -> false;
        };
    }
}
