package net.vulkanmod.api.extension;

/** Small logging facade so addons do not depend on VulkanMod's logger type. */
public interface ExtensionLogger {
    void info(String message, Object... arguments);

    void warn(String message, Object... arguments);

    void error(String message, Throwable cause, Object... arguments);
}
