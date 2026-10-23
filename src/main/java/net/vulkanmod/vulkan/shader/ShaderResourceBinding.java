package net.vulkanmod.vulkan.shader;

/** Internal descriptor-binding description used by the generic Vulkan shader parser. */
public record ShaderResourceBinding(String name, int set, int binding, String type,
                                    String stage, int logicalIndex) {
}
