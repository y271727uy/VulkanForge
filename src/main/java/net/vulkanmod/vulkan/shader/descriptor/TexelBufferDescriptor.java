package net.vulkanmod.vulkan.shader.descriptor;

import static org.lwjgl.vulkan.VK10.VK_DESCRIPTOR_TYPE_UNIFORM_TEXEL_BUFFER;
import static org.lwjgl.vulkan.VK10.VK_NULL_HANDLE;

/**
 * A uniform texel buffer (GLSL {@code samplerBuffer}). The owner points it at a
 * {@code VkBufferView} before each bind; descriptor sets are rewritten when the view changes.
 */
public class TexelBufferDescriptor implements Descriptor {
    private final int binding;
    private final int stages;
    public final String name;
    private long view = VK_NULL_HANDLE;

    public TexelBufferDescriptor(int binding, int stages, String name) {
        this.binding = binding;
        this.stages = stages;
        this.name = name;
    }

    @Override
    public int getBinding() {
        return this.binding;
    }

    @Override
    public int getType() {
        return VK_DESCRIPTOR_TYPE_UNIFORM_TEXEL_BUFFER;
    }

    @Override
    public int getStages() {
        return this.stages;
    }

    public long getView() {
        return this.view;
    }

    public void setView(long view) {
        this.view = view;
    }
}
