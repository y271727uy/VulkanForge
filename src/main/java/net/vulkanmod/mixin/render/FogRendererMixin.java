package net.vulkanmod.mixin.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import net.vulkanmod.integration.minecraft.client.renderer.fog.FogData;
import net.vulkanmod.vulkan.VRenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FogRenderer.class)
public class FogRendererMixin {

    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void onSetupFog(Camera camera, FogRenderer.FogMode fogMode, float renderDistance, boolean isFoggy, float partialTick, CallbackInfo ci) {
        FogData fogData = new FogData();
        fogData.renderDistanceStart = RenderSystem.getShaderFogStart();
        fogData.renderDistanceEnd = RenderSystem.getShaderFogEnd();
        fogData.environmentalStart = fogData.renderDistanceStart;
        fogData.environmentalEnd = fogData.renderDistanceEnd;
        fogData.skyEnd = fogMode == FogRenderer.FogMode.FOG_SKY ? fogData.renderDistanceEnd : 0.0f;
        fogData.cloudEnd = fogData.renderDistanceEnd;

        VRenderSystem.fogData = fogData;
        float[] fogColor = RenderSystem.getShaderFogColor();
        VRenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
    }
}
