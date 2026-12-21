package net.vulkanmod.mixin.compatibility;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.vulkanmod.integration.chloride.ChlorideCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(value = me.srrapero720.chloride.impl.SettingsScreens.class, remap = false)
abstract class ChlorideSettingsScreensMixin {
    /** VulkanMod's design builds no Chloride screen: Chloride lays out its pages as for Embeddium's screen. */
    @ModifyReturnValue(method = "extended()Z", at = @At("RETURN"))
    private static boolean vulkanmod$notExtendedForVulkan(boolean extended) {
        return extended && !ChlorideCompat.vulkanDesignSelected();
    }
}
