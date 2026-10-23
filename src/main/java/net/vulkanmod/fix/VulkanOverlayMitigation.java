package net.vulkanmod.fix;

import net.vulkanmod.Initializer;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.Platform;
import org.lwjgl.system.windows.WinBase;

import static org.lwjgl.system.MemoryUtil.NULL;
import static org.lwjgl.system.MemoryUtil.memAddress;

public final class VulkanOverlayMitigation {
    private static final String[] VULKAN_HOOK_DISABLE_ENV = {
            "DISABLE_VULKAN_OW_OBS_CAPTURE",
            "DISABLE_VULKAN_OW_OVERLAY_LAYER",
            "DISABLE_VULKAN_OBS_CAPTURE"
    };

    private static final String[] KNOWN_HOOK_MODULES = {
            "graphics-hook64.dll",
            "ow-graphics-hook64.dll",
            "ow-graphics-vulkan.dll",
            "owclient.dll",
            "nvspcap64.dll"
    };

    private VulkanOverlayMitigation() {
    }

    public static void applyEarly() {
        if (Platform.get() != Platform.WINDOWS) {
            return;
        }

        for (String name : VULKAN_HOOK_DISABLE_ENV) {
            setEnvironmentVariable(name, getEnvironmentValue(name));
        }

        warnIfKnownHooksAreAlreadyLoaded();
    }

    private static String getEnvironmentValue(String name) {
        return "1";
    }

    private static void setEnvironmentVariable(String name, String value) {
        long kernel32 = WinBase.GetModuleHandle("kernel32.dll");
        if (kernel32 == NULL) {
            kernel32 = WinBase.LoadLibrary("kernel32.dll");
        }

        long setEnvironmentVariable = WinBase.GetProcAddress(kernel32, "SetEnvironmentVariableW");
        if (setEnvironmentVariable == NULL) {
            Initializer.LOGGER.warn("Unable to locate SetEnvironmentVariableW while applying Vulkan overlay mitigation");
            return;
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            int result = JNI.invokePPI(
                    memAddress(stack.UTF16(name)),
                    memAddress(stack.UTF16(value)),
                    setEnvironmentVariable
            );

            if (result == 0) {
                Initializer.LOGGER.warn("Unable to set {}={} for Vulkan overlay mitigation, Win32 error {}", name, value, WinBase.getLastError());
            }
        }
    }

    private static void warnIfKnownHooksAreAlreadyLoaded() {
        StringBuilder loadedModules = new StringBuilder();

        for (String module : KNOWN_HOOK_MODULES) {
            if (WinBase.GetModuleHandle(module) != NULL) {
                if (!loadedModules.isEmpty()) {
                    loadedModules.append(", ");
                }
                loadedModules.append(module);
            }
        }

        if (!loadedModules.isEmpty()) {
            Initializer.LOGGER.warn(
                    "Detected injected graphics hook module(s): {}. Vulkan initialization will continue with the injected module present; this is diagnostic information only.",
                    loadedModules
            );
        }
    }
}
