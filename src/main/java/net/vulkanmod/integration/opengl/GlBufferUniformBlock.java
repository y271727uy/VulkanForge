package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.vulkan.shader.descriptor.UBO;

import java.util.List;
import java.util.function.IntSupplier;

/** A compatibility UBO snapshots the currently selected CPU buffer only when it is uploaded. */
public final class GlBufferUniformBlock extends UBO {
    private final IntSupplier bindingPoint;

    public GlBufferUniformBlock(String name, int descriptorBinding, int stages, int size, IntSupplier bindingPoint) {
        super(name, descriptorBinding, stages, size, List.of());
        this.bindingPoint = bindingPoint;
    }

    public boolean validate() {
        return VkGlBuffer.validateUniformBinding(bindingPoint.getAsInt(), getSize());
    }

    @Override public void update(long ptr) {
        // Neither the binding point, object, CPU address nor bytes are captured at pipeline creation time.
        if (!VkGlBuffer.copyUniformBinding(bindingPoint.getAsInt(), getSize(), ptr))
            throw new IllegalStateException("Uniform buffer binding became invalid during upload: " + name);
    }
}
