package net.vulkanmod.interfaces;

import net.minecraft.client.renderer.EffectInstance;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.render.PostGpuRouting;
import java.util.function.IntSupplier;

public interface EffectMixed {
    static EffectMixed of(EffectInstance effectInstance) {
        return (EffectMixed) effectInstance;
    }

    GraphicsPipeline getPipeline();

    PostGpuRouting.Effect getGpuPostEffect();

    IntSupplier getPostSampler(String name);
}
