package net.vulkanmod.mixin.compatibility.gl;

import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlRenderbuffer;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.NativeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(GL30C.class)
public class GL30CM {


    /**
     * @author
     * @reason Route direct LWJGL GL30C framebuffer calls into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glGenerateMipmap(@NativeType("GLenum") int target) {
        VkGlTexture.generateMipmap(target);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C framebuffer calls into the Vulkan-backed compatibility layer.
     */
    @NativeType("void")
    @Overwrite(remap = false)
    public static int glGenFramebuffers() {
        return VkGlFramebuffer.genFramebufferId();
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C vertex-array calls into the shared VAO compatibility semantics.
     */
    @Overwrite(remap = false)
    public static int glGenVertexArrays() {
        return net.vulkanmod.gl.VkGlVertexArray.gen();
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C vertex-array calls into the shared VAO compatibility semantics.
     */
    @Overwrite(remap = false)
    public static void glBindVertexArray(@NativeType("GLuint") int array) {
        net.vulkanmod.gl.VkGlVertexArray.bind(array);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C vertex-array calls into the shared VAO compatibility semantics.
     */
    @Overwrite(remap = false)
    public static void glDeleteVertexArrays(@NativeType("GLuint const *") int array) {
        net.vulkanmod.gl.VkGlVertexArray.delete(array);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C framebuffer calls into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glBindFramebuffer(@NativeType("GLenum") int target, @NativeType("GLuint") int framebuffer) {
        VkGlFramebuffer.glBindFramebuffer(target, framebuffer);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C framebuffer calls into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glFramebufferTexture2D(@NativeType("GLenum") int target, @NativeType("GLenum") int attachment, @NativeType("GLenum") int textarget, @NativeType("GLuint") int texture, @NativeType("GLint") int level) {
        VkGlFramebuffer.framebufferTexture2D(target, attachment, textarget, texture, level);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C framebuffer calls into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glFramebufferRenderbuffer(@NativeType("GLenum") int target, @NativeType("GLenum") int attachment, @NativeType("GLenum") int renderbuffertarget, @NativeType("GLuint") int renderbuffer) {
        VkGlFramebuffer.framebufferRenderbuffer(target, attachment, renderbuffertarget, renderbuffer);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C framebuffer calls into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glDeleteFramebuffers(@NativeType("GLuint const *") int framebuffer) {
        VkGlFramebuffer.deleteFramebuffer(framebuffer);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C framebuffer calls into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    @NativeType("GLenum")
    public static int glCheckFramebufferStatus(@NativeType("GLenum") int target) {
        return VkGlFramebuffer.glCheckFramebufferStatus(target);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C framebuffer blits into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glBlitFramebuffer(@NativeType("GLint") int srcX0, @NativeType("GLint") int srcY0, @NativeType("GLint") int srcX1, @NativeType("GLint") int srcY1, @NativeType("GLint") int dstX0, @NativeType("GLint") int dstY0, @NativeType("GLint") int dstX1, @NativeType("GLint") int dstY1, @NativeType("GLbitfield") int mask, @NativeType("GLenum") int filter) {
        VkGlFramebuffer.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C renderbuffer calls into the Vulkan-backed compatibility layer.
     */
    @NativeType("void")
    @Overwrite(remap = false)
    public static int glGenRenderbuffers() {
        return VkGlRenderbuffer.genId();
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C renderbuffer calls into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glBindRenderbuffer(@NativeType("GLenum") int target, @NativeType("GLuint") int framebuffer) {
        VkGlRenderbuffer.bindRenderbuffer(target, framebuffer);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C renderbuffer calls into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glRenderbufferStorage(@NativeType("GLenum") int target, @NativeType("GLenum") int internalformat, @NativeType("GLsizei") int width, @NativeType("GLsizei") int height) {
        VkGlRenderbuffer.renderbufferStorage(target, internalformat, width, height);
    }

    /**
     * @author
     * @reason Route direct LWJGL GL30C renderbuffer cleanup into the Vulkan-backed compatibility layer.
     */
    @Overwrite(remap = false)
    public static void glDeleteRenderbuffers(@NativeType("GLuint const *") int renderbuffer) {
        VkGlRenderbuffer.deleteRenderbuffer(renderbuffer);
    }
}
