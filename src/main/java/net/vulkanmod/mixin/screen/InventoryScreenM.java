package net.vulkanmod.mixin.screen;

import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import net.vulkanmod.integration.render.GuiEntityRenderState;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
public class InventoryScreenM {
    @Inject(method = "renderEntityInInventory(Lnet/minecraft/client/gui/GuiGraphics;IIILorg/joml/Quaternionf;Lorg/joml/Quaternionf;Lnet/minecraft/world/entity/LivingEntity;)V",
            at = @At("HEAD"))
    private static void vulkanmod$fixPreviewFacing(net.minecraft.client.gui.GuiGraphics guiGraphics, int x, int y, int size,
                                                   Quaternionf bodyRotation, Quaternionf cameraRotation, LivingEntity livingEntity,
                                                   CallbackInfo ci) {
        GuiEntityRenderState.begin();
    }

    @Inject(method = "renderEntityInInventory(Lnet/minecraft/client/gui/GuiGraphics;IIILorg/joml/Quaternionf;Lorg/joml/Quaternionf;Lnet/minecraft/world/entity/LivingEntity;)V",
            at = @At("RETURN"))
    private static void vulkanmod$restorePreviewCull(net.minecraft.client.gui.GuiGraphics guiGraphics, int x, int y, int size,
                                                     Quaternionf bodyRotation, Quaternionf cameraRotation, LivingEntity livingEntity,
                                                     CallbackInfo ci) {
        GuiEntityRenderState.end();
    }
}
