package net.vulkanmod.mixin.wayland;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.platform.IconSet;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackResources;
import net.vulkanmod.config.Platform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
public class MinecraftMixin {

    /**
     * Only KWin supports setting the Icon on Wayland.
     */
    @WrapWithCondition(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;setIcon(Lnet/minecraft/server/packs/PackResources;Lcom/mojang/blaze3d/platform/IconSet;)V"))
    private boolean bypassWaylandIcon(Window instance, PackResources packResources, IconSet iconSet) {
        return !Platform.isWayLand();
    }
}
