package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlProgram;
import net.vulkanmod.vulkan.shader.descriptor.UBO;

import java.util.List;

/**
 * A named uniform block a mod declared in a core ShaderInstance shader. At each upload it reads the GL buffer bound to
 * the binding point the mod chose with {@code glUniformBlockBinding} on the ShaderInstance's program id; with nothing
 * bound yet the block reads as zeros instead of failing the draw.
 */
public final class ShaderInstanceUniformBlock extends UBO {
    private final int program;
    private final int index;

    public ShaderInstanceUniformBlock(String name, int descriptorBinding, int stages, int size, int program, int index) {
        super(name, descriptorBinding, stages, size, List.of());
        this.program = program;
        this.index = index;
    }

    @Override
    public void update(long ptr) {
        VkGlBuffer.readUniformBinding(VkGlProgram.uniformBlockBinding(this.program, this.index), getSize(), ptr);
    }
}
