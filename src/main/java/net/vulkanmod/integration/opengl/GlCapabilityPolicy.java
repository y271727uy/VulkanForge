package net.vulkanmod.integration.opengl;

/**
 * Separates native OpenGL availability from the presence of a semantic
 * compatibility provider.  A non-null LWJGL capabilities object is never
 * used as the native-context predicate.
 */
public final class GlCapabilityPolicy {
    private static final boolean NATIVE_OPENGL_AVAILABLE = false;

    private static volatile boolean semanticProviderAvailable = true;
    private static volatile boolean semanticProviderInstalled;

    private GlCapabilityPolicy() {
    }

    public static boolean nativeOpenGlAvailable() {
        return NATIVE_OPENGL_AVAILABLE;
    }

    public static boolean semanticGlProviderAvailable() {
        return semanticProviderAvailable;
    }

    public static boolean semanticGlProviderInstalled() {
        return semanticProviderInstalled;
    }

    public static void markProviderInstalled() {
        semanticProviderAvailable = true;
        semanticProviderInstalled = true;
    }

    public static void markProviderAvailable() {
        semanticProviderAvailable = true;
    }

    public static void markProviderUninstalled() {
        semanticProviderInstalled = false;
    }

    public static void markProviderUnavailable() {
        semanticProviderAvailable = false;
        semanticProviderInstalled = false;
    }
}
