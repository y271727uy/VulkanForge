package net.vulkanmod.integration.opengl;

import net.vulkanmod.Initializer;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlProgram;
import net.vulkanmod.vulkan.shader.descriptor.UBO;
import org.lwjgl.system.MemoryUtil;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A named uniform block a mod declared in a core ShaderInstance shader. At each upload it reads the GL buffer bound to
 * the binding point the mod chose with {@code glUniformBlockBinding} on the ShaderInstance's program id; with nothing
 * bound yet the block reads as zeros instead of failing the draw.
 */
public final class ShaderInstanceUniformBlock extends UBO {
    // TEMP diagnostics (Shimmer entity lights).
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    private final int program;
    private final int index;

    public ShaderInstanceUniformBlock(String name, int descriptorBinding, int stages, int size, int program, int index) {
        super(name, descriptorBinding, stages, size, List.of());
        this.program = program;
        this.index = index;
    }

    @Override
    public void update(long ptr) {
        int binding = VkGlProgram.uniformBlockBinding(this.program, this.index);
        VkGlBuffer.readUniformBinding(binding, getSize(), ptr);
        if (LOGGED.add(this.name + "@" + this.program)) {
            Initializer.LOGGER.info("VULKANMOD_UBO_DEBUG first block={} program={} index={} glBinding={} ints=[{},{},{},{}] floats=[{},{},{},{}]",
                    this.name, this.program, this.index, binding,
                    MemoryUtil.memGetInt(ptr), MemoryUtil.memGetInt(ptr + 4), MemoryUtil.memGetInt(ptr + 8), MemoryUtil.memGetInt(ptr + 12),
                    MemoryUtil.memGetFloat(ptr + 16), MemoryUtil.memGetFloat(ptr + 20), MemoryUtil.memGetFloat(ptr + 24), MemoryUtil.memGetFloat(ptr + 28));
        }
        if (this.name.equals("Env") && MemoryUtil.memGetInt(ptr) + MemoryUtil.memGetInt(ptr + 4) > 0
                && LOGGED.add("nonzero@" + this.program)) {
            Initializer.LOGGER.info("VULKANMOD_UBO_DEBUG nonzero Env program={} uv={} nouv={} cam=({},{},{})", this.program,
                    MemoryUtil.memGetInt(ptr), MemoryUtil.memGetInt(ptr + 4),
                    MemoryUtil.memGetFloat(ptr + 16), MemoryUtil.memGetFloat(ptr + 20), MemoryUtil.memGetFloat(ptr + 24));
        }
    }
}
