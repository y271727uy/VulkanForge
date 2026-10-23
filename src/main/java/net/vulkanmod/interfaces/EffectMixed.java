package net.vulkanmod.interfaces;

import net.minecraft.client.renderer.EffectInstance;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;

public interface EffectMixed {
    static EffectMixed of(EffectInstance effectInstance) {
        return (EffectMixed) effectInstance;
    }

    GraphicsPipeline getPipeline();
}
