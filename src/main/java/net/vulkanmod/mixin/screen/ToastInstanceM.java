package net.vulkanmod.mixin.screen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(targets = "net.minecraft.client.gui.components.toasts.ToastComponent$ToastInstance")
public class ToastInstanceM {
    @ModifyConstant(method = "render", constant = @Constant(floatValue = 800.0F))
    private float vulkanmod$renderToastAtGuiDepth(float z) {
        return 0.0F;
    }
}
