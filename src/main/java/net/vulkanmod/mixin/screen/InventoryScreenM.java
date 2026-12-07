package net.vulkanmod.mixin.screen;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import net.vulkanmod.integration.render.GuiEntityRenderState;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(InventoryScreen.class)
public class InventoryScreenM {
    @WrapMethod(method = "renderEntityInInventory(Lnet/minecraft/client/gui/GuiGraphics;IIILorg/joml/Quaternionf;Lorg/joml/Quaternionf;Lnet/minecraft/world/entity/LivingEntity;)V")
    private static void vulkanmod$scopeEntityPreview(GuiGraphics graphics, int x, int y, int size,
                                                    Quaternionf bodyRotation, Quaternionf cameraRotation,
                                                    LivingEntity entity, Operation<Void> original) {
        var poses = graphics.pose();
        var callerPose = poses.last();
        try (var boundary = GuiEntityRenderState.begin()) {
            try {
                original.call(graphics, x, y, size, bodyRotation, cameraRotation, entity);
            } catch (RuntimeException | Error failure) {
                boundary.failed();
                throw failure;
            } finally {
                while (poses.last() != callerPose && !poses.clear()) poses.popPose();
            }
        }
    }
}
