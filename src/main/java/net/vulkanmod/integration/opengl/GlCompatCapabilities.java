package net.vulkanmod.integration.opengl;

import java.util.Set;

/**
 * What the call-site compatibility layer honestly supports, answered in place of the native driver's
 * {@code GLCapabilities} flags for redirected classes. Mods choose their rendering path from these flags, so a flag is
 * only true when every entry point it promises is implemented: claiming more would steer a mod onto a path the layer
 * cannot execute. A version flag ({@code OpenGLxx}) may be added only when the regression suite proves that every
 * function of the matching LWJGL {@code GLxxC} class is mapped. OpenGL30 additionally
 * needs a device that can do transform feedback, OpenGL32 one that has geometry shaders.
 */
public final class GlCompatCapabilities {
    static final Set<String> SUPPORTED = Set.of(
            "OpenGL11", "OpenGL12", "OpenGL13", "OpenGL14", "OpenGL15", "OpenGL20", "OpenGL21",
            "OpenGL31", "OpenGL33",
            // GLSL 3.30 bit-cast builtins; listed in GlCompatStrings.EXTENSION_NAMES as well.
            "GL_ARB_shader_bit_encoding");

    private GlCompatCapabilities() {
    }

    public static boolean isSupported(String name) {
        return SUPPORTED.contains(name)
                || "OpenGL30".equals(name) && net.vulkanmod.vulkan.device.DeviceManager.transformFeedbackEnabled
                || "OpenGL32".equals(name) && net.vulkanmod.vulkan.device.DeviceManager.geometryShaderEnabled();
    }
}
