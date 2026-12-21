package net.vulkanmod.mixin.compatibility.shimmer;

import com.lowdragmc.shimmer.client.light.LightManager;
import com.lowdragmc.shimmer.client.shader.ShaderUBO;
import net.vulkanmod.integration.shimmer.ShimmerCompat;
import net.vulkanmod.integration.shimmer.ShimmerFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shimmer's LevelRendererMixin fills the block-light part of the light buffer from vanilla's frustum chunk list,
 * which VulkanMod leaves empty, then calls {@code renderLevelPre}. Here the visible VulkanMod sections' lights are
 * appended first, and once Shimmer has uploaded its Env and Lights blocks they are copied for the terrain shader.
 */
@Mixin(value = LightManager.class, remap = false)
abstract class ShimmerLightManagerMixin {
    @Shadow ShaderUBO lightUBO;
    @Shadow ShaderUBO envUBO;

    @ModifyVariable(method = "renderLevelPre", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int vulkanmod$appendSectionLights(int blockLightSize) {
        return ShimmerCompat.active() ? blockLightSize + ShimmerFrame.appendVisible(blockLightSize) : blockLightSize;
    }

    @Inject(method = "renderLevelPre", at = @At("TAIL"))
    private void vulkanmod$copyForTerrain(int blockLightSize, float camX, float camY, float camZ, CallbackInfo ci) {
        if (ShimmerCompat.active() && this.lightUBO != null && this.envUBO != null) {
            ShimmerFrame.upload(this.lightUBO.id, this.envUBO.id);
        }
    }
}
