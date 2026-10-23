package net.vulkanmod.mixin.compatibility.gl;

import net.vulkanmod.gl.VkGlBuffer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL15;
import org.lwjgl.system.NativeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

@Mixin(GL15.class)
public class GL15M {

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    @NativeType("void")
    public static int glGenBuffers() {
        return VkGlBuffer.glGenBuffers();
    }

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    public static void glBindBuffer(@NativeType("GLenum") int target, @NativeType("GLuint") int buffer) {
        VkGlBuffer.glBindBuffer(target, buffer);
    }

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    public static void glBufferData(@NativeType("GLenum") int target, @NativeType("void const *") ByteBuffer data, @NativeType("GLenum") int usage) {
        VkGlBuffer.glBufferData(target, data, usage);
    }

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    public static void glBufferData(int i, long l, int j) {
        VkGlBuffer.glBufferData(i, l, j);
    }

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    @NativeType("void *")
    public static ByteBuffer glMapBuffer(@NativeType("GLenum") int target, @NativeType("GLenum") int access) {
        return VkGlBuffer.glMapBuffer(target, access);
    }

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    @Nullable
    @NativeType("void *")
    public static ByteBuffer glMapBuffer(@NativeType("GLenum") int target, @NativeType("GLenum") int access, long length, @Nullable ByteBuffer old_buffer) {
        return VkGlBuffer.glMapBuffer(target, access);
    }

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    @NativeType("GLboolean")
    public static boolean glUnmapBuffer(@NativeType("GLenum") int target) {
        return VkGlBuffer.glUnmapBuffer(target);
    }

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    public static void glDeleteBuffers(int i) {
        VkGlBuffer.glDeleteBuffers(i);
    }

    /**
     * @author
     * @reason Redirect OpenGL entry points to Vulkan-compatible implementations.
     */
    @Overwrite(remap = false)
    public static void glDeleteBuffers(@NativeType("GLuint const *") IntBuffer buffers) {
        VkGlBuffer.glDeleteBuffers(buffers);
    }
}
