package net.vulkanmod.mixin.render.entity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityShadowOverlayM {
    @Inject(method = "renderShadow", at = @At("HEAD"))
    private static void vulkanmod$preserveVanillaEntityShadow(CallbackInfo ci) {
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        // The native shader shadow pass currently renders terrain sections only;
        // retaining vanilla's depth-tested entity overlay prevents entities from
        // disappearing from the shadow result.
    }
}
