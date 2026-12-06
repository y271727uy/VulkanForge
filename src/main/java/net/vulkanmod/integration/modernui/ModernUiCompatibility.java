package net.vulkanmod.integration.modernui;

import com.bawnorton.mixinsquared.canceller.MixinCancellerRegistrar;

/** The early backend decision must be usable on clients without Modern UI. */
public final class ModernUiCompatibility {
    public static final String ENABLE_PROPERTY = "vulkanmod.modernUiBridge";
    private static boolean enabled;

    private ModernUiCompatibility() {
    }

    public static void enable() {
        // The vanilla font replacement passes Arc3D OpenGL texture names to Minecraft draws.
        // Modern UI evaluates this switch while its mixin plugin is preparing its configs.
        try {
            Class<?> mod = Class.forName("icyllis.modernui.mc.ModernUIMod", true,
                    ModernUiCompatibility.class.getClassLoader());
            var textEngine = mod.getDeclaredField("sTextEngineEnabled");
            textEngine.setAccessible(true);
            textEngine.set(null, Boolean.FALSE);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unsupported Modern UI version for the Vulkan bridge", e);
        }
        MixinCancellerRegistrar.register((targets, mixin) -> mixin.startsWith("icyllis.modernui.mc.text.mixin."));
        enabled = true;
    }

    public static boolean isEnabled() {
        return enabled;
    }
}
