package net.vulkanmod.mixin.compatibility;

import me.srrapero720.chloride.impl.SettingsScreens;
import net.minecraft.client.gui.screens.Screen;
import net.vulkanmod.integration.chloride.ChlorideCompat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

/**
 * Appends VulkanMod's settings screen to Chloride's settings designs. Last in the list: the saved names and order of
 * Chloride's designs do not change, and cycling from it leads back to the first design. If VulkanMod is removed,
 * Chloride reads the unknown saved name as its default design.
 */
@Pseudo
@Mixin(value = SettingsScreens.Style.class, remap = false)
abstract class ChlorideSettingsStyleMixin {
    @Shadow @Final @Mutable
    private static SettingsScreens.Style[] $VALUES;

    @Invoker("<init>")
    private static SettingsScreens.Style vulkanmod$create(String name, int ordinal) {
        throw new AssertionError();
    }

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void vulkanmod$addVulkanDesign(CallbackInfo ci) {
        SettingsScreens.Style[] styles = Arrays.copyOf($VALUES, $VALUES.length + 1);
        styles[styles.length - 1] = vulkanmod$create(ChlorideCompat.STYLE, styles.length - 1);
        $VALUES = styles;
    }

    // Before Chloride's switch, which has no case for the added constant, and before its corrupted-config screen,
    // which is about Embeddium's settings file that VulkanMod's screen does not use.
    @Inject(method = "screen(Lnet/minecraft/client/gui/screens/Screen;)Lnet/minecraft/client/gui/screens/Screen;",
            at = @At("HEAD"), cancellable = true)
    private void vulkanmod$vulkanScreen(Screen prev, CallbackInfoReturnable<Screen> cir) {
        if (((Enum<?>) (Object) this).name().equals(ChlorideCompat.STYLE)) {
            cir.setReturnValue(ChlorideCompat.vulkanScreen(prev));
        }
    }
}
