package net.vulkanmod.integration.opengl;

/**
 * Publishes only the completed cold-switch decision to Forge's script engine.
 * This class must remain independent of client, rendering and native classes.
 */
public final class GlRedirectLaunchState {
    private static final String PREFIX = "vulkanmod.glRedirect.";

    private GlRedirectLaunchState() {
    }

    public static void beginResolution() {
        flag("resolved", false);
    }

    public static void publish(boolean client, boolean vulkanBackend, boolean nativeBridge) {
        flag("resolved", false);
        flag("client", client);
        flag("vulkanBackend", client && vulkanBackend);
        flag("nativeBridge", client && vulkanBackend && nativeBridge);
        // The transformer must never see a new resolved decision with stale component flags.
        flag("resolved", true);
    }

    private static void flag(String name, boolean value) {
        String property = PREFIX + name;
        // Forge 5.2.4 accepts canonical and alias flags; 5.0.1 only reads an indirect property name.
        // Replace stale launch aliases with the canonical property's name, not another decision.
        System.setProperty("coremod." + property, property);
        System.setProperty(property, Boolean.toString(value));
    }
}
