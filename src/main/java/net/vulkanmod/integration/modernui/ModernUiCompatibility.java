package net.vulkanmod.integration.modernui;

/** The early backend decision must be usable on clients without Modern UI. */
public final class ModernUiCompatibility {
    public static final String ENABLE_PROPERTY = "vulkanmod.modernUiBridge";
    private static boolean enabled;

    private ModernUiCompatibility() {
    }

    /**
     * On demand: the bridge is used whenever Modern UI is installed on a Vulkan client.
     * Only an explicit {@code -Dvulkanmod.modernUiBridge=false} opts out.
     */
    public static boolean isOptedOut() {
        return "false".equalsIgnoreCase(System.getProperty(ENABLE_PROPERTY));
    }

    public static void enable() {
        // MUI's own bootstrap setting decides whether its Minecraft text mixins are enabled.
        // Native glyph textures are mirrored by ModernUiTextBridge before Vulkan text draws.
        enabled = true;
    }

    public static boolean isEnabled() {
        return enabled;
    }
}
