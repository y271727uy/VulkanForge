package net.vulkanmod.mixin.render;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.vulkanmod.interfaces.EffectMixed;
import net.vulkanmod.render.PostGpuRouting;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.descriptor.UBO;
import net.vulkanmod.vulkan.shader.parser.GlslConverter;
import net.vulkanmod.vulkan.util.MappedBuffer;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

@Mixin(EffectInstance.class)
public abstract class EffectInstanceM implements EffectMixed {
    @Unique
    private static final Logger VULKANMOD$LOGGER = LogUtils.getLogger();

    @Shadow @Final private Map<String, Uniform> uniformMap;
    @Shadow @Final private String name;
    @Shadow @Final private Map<String, IntSupplier> samplerMap;
    @Unique private PostGpuRouting.Effect vulkanmod$gpuPostEffect;

    @Unique
    private GraphicsPipeline vulkanmod$pipeline;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vulkanmod$createPipeline(ResourceManager resourceManager, String effectName, CallbackInfo ci) {
        try {
            this.vulkanmod$pipeline = this.vulkanmod$compilePipeline(resourceManager, effectName);
        } catch (Exception ignored) {
            VULKANMOD$LOGGER.warn("Failed to compile Vulkan post-effect pipeline for {}", effectName, ignored);
            this.vulkanmod$pipeline = null;
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void vulkanmod$closePipeline(CallbackInfo ci) {
        if (this.vulkanmod$gpuPostEffect != null) {
            this.vulkanmod$gpuPostEffect.close();
            this.vulkanmod$gpuPostEffect = null;
        }
        if (this.vulkanmod$pipeline != null) {
            this.vulkanmod$pipeline.scheduleCleanUp();
            this.vulkanmod$pipeline = null;
        }
    }

    @Override
    public GraphicsPipeline getPipeline() {
        return this.vulkanmod$pipeline;
    }

    @Override
    public PostGpuRouting.Effect getGpuPostEffect() {
        return this.vulkanmod$gpuPostEffect;
    }

    @Override
    public IntSupplier getPostSampler(String name) {
        return this.samplerMap.get(name);
    }

    @Unique
    private GraphicsPipeline vulkanmod$compilePipeline(ResourceManager resourceManager, String effectName) throws IOException {
        ResourceLocation effectLocation = ResourceLocation.tryParse(effectName);
        if (effectLocation == null) {
            throw new IOException("Invalid effect resource location: " + effectName);
        }

        JsonObject config;
        ResourceLocation configLocation = ResourceLocation.tryBuild(effectLocation.getNamespace(),
                "shaders/program/" + effectLocation.getPath() + ".json");
        var program = resourceManager.getResourceOrThrow(configLocation);
        try (Reader reader = program.openAsReader()) {
            config = GsonHelper.parse(reader);
        }

        String vertexName = GsonHelper.getAsString(config, "vertex");
        String fragmentName = GsonHelper.getAsString(config, "fragment");
        if (PostGpuRouting.ENABLED) {
            try {
                this.vulkanmod$gpuPostEffect = PostGpuRouting.describe(effectName, config, vertexName, fragmentName,
                        program.sourcePackId().equals("vanilla"));
            } catch (RuntimeException failure) {
                VULKANMOD$LOGGER.warn("Using the legacy Vulkan post effect for {}", effectName, failure);
            }
        }
        String vertexSource = this.vulkanmod$readShaderSource(resourceManager, vertexName, ".vsh");
        String fragmentSource = this.vulkanmod$readShaderSource(resourceManager, fragmentName, ".fsh");

        GlslConverter converter = new GlslConverter();
        converter.process(vertexSource, fragmentSource);

        UBO ubo = converter.getUBO();
        this.vulkanmod$setUniformSuppliers(ubo);

        Pipeline.Builder builder = new Pipeline.Builder(DefaultVertexFormat.POSITION, this.name);
        builder.setUniforms(Collections.singletonList(ubo), converter.getSamplerList());
        builder.compileShaders(this.name, converter.getVshConverted(), converter.getFshConverted());
        return builder.createGraphicsPipeline();
    }

    @Unique
    private String vulkanmod$readShaderSource(ResourceManager resourceManager, String shaderName, String extension) throws IOException {
        ResourceLocation shaderLocation = ResourceLocation.tryParse(shaderName);
        if (shaderLocation == null) {
            throw new IOException("Invalid effect shader resource location: " + shaderName);
        }

        ResourceLocation sourceLocation = ResourceLocation.tryBuild(shaderLocation.getNamespace(),
                "shaders/program/" + shaderLocation.getPath() + extension);
        try (Reader reader = resourceManager.getResourceOrThrow(sourceLocation).openAsReader()) {
            StringBuilder builder = new StringBuilder();
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) >= 0) {
                builder.append(buffer, 0, read);
            }
            return builder.toString();
        }
    }

    @Unique
    private void vulkanmod$setUniformSuppliers(UBO ubo) {
        for (var uniform : ubo.getUniforms()) {
            Uniform vanillaUniform = this.uniformMap.get(uniform.getName());
            if (vanillaUniform == null) {
                continue;
            }

            ByteBuffer byteBuffer;
            if (vanillaUniform.getType() <= 3) {
                byteBuffer = MemoryUtil.memByteBuffer(vanillaUniform.getIntBuffer());
            } else if (vanillaUniform.getType() <= 10) {
                byteBuffer = MemoryUtil.memByteBuffer(vanillaUniform.getFloatBuffer());
            } else {
                continue;
            }

            MappedBuffer mappedBuffer = MappedBuffer.createFromBuffer(byteBuffer);
            Supplier<MappedBuffer> supplier = () -> mappedBuffer;
            uniform.setSupplier(supplier);
        }
    }
}
