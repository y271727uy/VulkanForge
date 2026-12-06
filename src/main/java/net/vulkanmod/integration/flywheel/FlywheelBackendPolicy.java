package net.vulkanmod.integration.flywheel;

import java.util.Locale;

/**
 * Runtime backend allow-policy.  It is ID-based so a future Vulkan Flywheel
 * backend can be admitted without weakening the current native-GL denial.
 */
public final class FlywheelBackendPolicy {
    public static final String OFF_BACKEND_ID = "flywheel:off";
    public static final String INSTANCING_BACKEND_ID = "flywheel:instancing";
    public static final String INDIRECT_BACKEND_ID = "flywheel:indirect";
    public static final String RESERVED_VULKAN_BACKEND_ID = "vulkanmod:vulkan";

    public enum Mode {
        SAFE_FALLBACK,
        VULKAN_NATIVE
    }

    private FlywheelBackendPolicy() {
    }

    public static boolean isBackendAllowed(String backendId) {
        return OFF_BACKEND_ID.equals(normalize(backendId));
    }

    public static boolean isNativeGlBackend(String backendId) {
        String normalized = normalize(backendId);
        return INSTANCING_BACKEND_ID.equals(normalized) || INDIRECT_BACKEND_ID.equals(normalized);
    }

    public static boolean isReservedVulkanBackend(String backendId) {
        return RESERVED_VULKAN_BACKEND_ID.equals(normalize(backendId));
    }

    private static String normalize(String backendId) {
        return backendId == null ? "" : backendId.trim().toLowerCase(Locale.ROOT);
    }
}
