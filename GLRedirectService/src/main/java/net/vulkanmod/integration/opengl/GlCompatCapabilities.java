package net.vulkanmod.integration.opengl;

import java.util.Set;

/**
 * What the call-site compatibility layer honestly supports, answered in place of the native driver's
 * {@code GLCapabilities} flags for redirected classes. Mods choose their rendering path from these flags, so a flag is
 * only true when every entry point it promises is implemented: claiming more would steer a mod onto a path the layer
 * cannot execute. A version flag ({@code OpenGLxx}) may be added only when the regression suite proves that every
 * function of the matching LWJGL {@code GLxxC} class is mapped. Today no GL version or extension is complete, so
 * every query answers false and mods take their own fallbacks.
 */
public final class GlCompatCapabilities {
    static final Set<String> SUPPORTED = Set.of();

    private GlCompatCapabilities() {
    }

    public static boolean isSupported(String name) {
        return SUPPORTED.contains(name);
    }

    public static Set<String> supported() {
        return SUPPORTED;
    }
}
