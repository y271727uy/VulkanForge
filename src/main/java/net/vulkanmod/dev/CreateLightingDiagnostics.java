package net.vulkanmod.dev;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.vulkanmod.Initializer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.texture.VulkanImage;

import java.util.HashSet;
import java.util.Set;

/** Bounded render-thread diagnostics for Phase 8.6.2 lighting evidence. */
public final class CreateLightingDiagnostics {
    private static final boolean ENABLED = Boolean.getBoolean("vulkanmod.devCreateLightingDiagnostics");
    private static final Set<String> ITEM_CONTEXTS = new HashSet<>();
    private static final Set<String> SAMPLER_EVENTS = new HashSet<>();
    private static final Set<String> WORLD_BIND_EVENTS = new HashSet<>();

    private CreateLightingDiagnostics() {
    }

    public static void recordItemBoundary(ItemDisplayContext context, int packedLight) {
        if (!ENABLED || context == null) return;
        String key = context.name() + ":" + VRenderSystem.isGuiRenderPass();
        if (!ITEM_CONTEXTS.add(key)) return;
        Initializer.LOGGER.info("CREATE_ITEM_LIGHT_CONTEXT displayContext={} guiRenderPass={} incomingPackedLight={} blockLight={} skyLight={} shaderTexture2Id={} slot2ImageIdentity={} whiteLightTexture={}",
                context, VRenderSystem.isGuiRenderPass(), packedLight, LightTexture.block(packedLight),
                LightTexture.sky(packedLight), RenderSystem.getShaderTexture(2),
                imageIdentity(VTextureSelector.getBoundTexture(2)),
                VTextureSelector.isWhiteLightTextureBound());
    }

    public static void recordSampler2(String pipelineName, boolean guiRenderPass,
                                      int shaderTexture2Id, VulkanImage selectedImage) {
        if (!ENABLED) return;
        String key = String.valueOf(pipelineName) + ":" + guiRenderPass + ":"
                + VTextureSelector.isWhiteLightTexture(selectedImage);
        if (!SAMPLER_EVENTS.add(key)) return;
        Initializer.LOGGER.info("CREATE_LIGHT_SAMPLER2 pipeline={} guiRenderPass={} shaderTexture2Id={} slot2ImageIdentity={} whiteLightTexture={}",
                pipelineName, guiRenderPass, shaderTexture2Id, imageIdentity(selectedImage),
                VTextureSelector.isWhiteLightTexture(selectedImage));
    }

    public static void recordWorldLightBinding(boolean bound, int textureId, VulkanImage image) {
        if (!ENABLED) return;
        String key = bound + ":" + VTextureSelector.isWhiteLightTexture(image);
        if (!WORLD_BIND_EVENTS.add(key)) return;
        Initializer.LOGGER.info("CREATE_WORLD_LIGHTMAP_BIND bound={} guiRenderPass={} shaderTexture2Id={} slot2ImageIdentity={} whiteLightTexture={}",
                bound, VRenderSystem.isGuiRenderPass(), textureId, imageIdentity(image),
                VTextureSelector.isWhiteLightTexture(image));
    }

    private static int imageIdentity(VulkanImage image) {
        return image == null ? 0 : System.identityHashCode(image);
    }
}
