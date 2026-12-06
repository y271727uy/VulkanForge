package net.vulkanmod.vulkan.shader.descriptor;

import net.vulkanmod.vulkan.memory.buffer.Buffer;

import static org.lwjgl.vulkan.VK10.*;

public class StorageBufferDescriptor implements Descriptor {
    private final int binding;
    private final int stages;
    private Buffer buffer;

    public StorageBufferDescriptor(int binding, int stages, Buffer buffer) {
        this.binding = binding;
        this.stages = stages;
        this.buffer = buffer;
    }

    @Override
    public int getBinding() {
        return this.binding;
    }

    @Override
    public int getType() {
        return VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
    }

    @Override
    public int getStages() {
        return this.stages;
    }

    public Buffer getBuffer() {
        return this.buffer;
    }

    /** Points the binding at another buffer; descriptor sets pick up the change on the next bind. */
    public void setBuffer(Buffer buffer) {
        this.buffer = java.util.Objects.requireNonNull(buffer, "buffer");
    }
}
