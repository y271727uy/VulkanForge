package net.vulkanmod.mixin.texture.update;

import net.minecraft.client.renderer.LightTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightTexture.class)
public class MLightTexture {
    @Shadow @Final private DynamicTexture lightTexture;

    @Inject(method = "turnOnLightLayer", at = @At("HEAD"))
    private void vulkanmod$bindLightTexture(CallbackInfo ci) {
        RenderSystem.setShaderTexture(2, this.lightTexture.getId());

        VkGlTexture texture = VkGlTexture.getTexture(this.lightTexture.getId());
        if (texture != null && texture.getVulkanImage() != null) {
            VTextureSelector.bindTexture(2, texture.getVulkanImage());
        }
    }
}
