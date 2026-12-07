package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * The one set of identification strings the compatibility layer reports, shared by the semantic function provider
 * (native glGetString) and the call-site dispatch (LWJGL's String-returning glGetString), so a mod sees the same
 * answer on either path. No extension is advertised.
 */
public final class GlCompatStrings {
    public static final String VENDOR = "VulkanMod";
    public static final String RENDERER = "VulkanMod Vulkan Compatibility Renderer";
    public static final String VERSION = "3.0 VulkanMod Compatibility";
    public static final String SHADING_LANGUAGE_VERSION = "1.50 VulkanMod Compatibility";
    public static final String EXTENSIONS = "";

    private GlCompatStrings() {
    }

    /** The reported string, or null for a name glGetString does not accept. */
    public static String get(int name) {
        return switch (name) {
            case GL11.GL_VENDOR -> VENDOR;
            case GL11.GL_RENDERER -> RENDERER;
            case GL11.GL_VERSION -> VERSION;
            case GL20.GL_SHADING_LANGUAGE_VERSION -> SHADING_LANGUAGE_VERSION;
            case GL11.GL_EXTENSIONS -> EXTENSIONS;
            default -> null;
        };
    }
}
