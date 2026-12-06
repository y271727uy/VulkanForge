package net.vulkanmod.integration;

/** User-selectable semantic provider activation policy. */
public enum GlProviderActivationMode {
    AUTO,
    ON,
    OFF;

    public static GlProviderActivationMode parse(String value, GlProviderActivationMode defaultMode) {
        if (value == null || value.isBlank()) {
            return defaultMode;
        }
        return switch (value.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "auto" -> AUTO;
            case "on", "true", "yes", "1" -> ON;
            case "off", "false", "no", "0" -> OFF;
            default -> throw new IllegalArgumentException("Unknown semantic GL provider mode: " + value);
        };
    }
}
