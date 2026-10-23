package net.vulkanmod.interfaces;

import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;

public interface ShaderMixed {

    static ShaderMixed of(ShaderInstance shaderInstance) {
        return (ShaderMixed) shaderInstance;
    }

    GraphicsPipeline getPipeline();
}
