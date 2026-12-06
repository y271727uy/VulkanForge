package net.vulkanmod.integration.blaze3d.systems;

import net.vulkanmod.integration.blaze3d.buffers.GpuBuffer;
import net.vulkanmod.integration.blaze3d.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.vulkanmod.integration.blaze3d.shaders.ShaderType;
import net.vulkanmod.integration.blaze3d.textures.GpuTexture;
import net.vulkanmod.integration.blaze3d.textures.GpuTextureView;
import net.vulkanmod.integration.blaze3d.textures.TextureFormat;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

public interface GpuDevice extends AutoCloseable {
    CommandEncoder createCommandEncoder();

    GpuTexture createTexture(@Nullable Supplier<String> supplier, int usage, TextureFormat textureFormat, int width, int height, int layers, int mipLevels);

    GpuTexture createTexture(@Nullable String label, int usage, TextureFormat textureFormat, int width, int height, int layers, int mipLevels);

    GpuTextureView createTextureView(GpuTexture gpuTexture);

    GpuTextureView createTextureView(GpuTexture gpuTexture, int startLevel, int levels);

    GpuBuffer createBuffer(@Nullable Supplier<String> supplier, int usage, int size);

    GpuBuffer createBuffer(@Nullable Supplier<String> supplier, int usage, ByteBuffer byteBuffer);

    String getImplementationInformation();

    List<String> getLastDebugMessages();

    boolean isDebuggingEnabled();

    String getRenderer();

    String getVendor();

    String getBackendName();

    String getVersion();

    int getMaxTextureSize();

    int getUniformOffsetAlignment();

    void clearPipelineCache();

    List<String> getEnabledExtensions();

    CompiledRenderPipeline precompilePipeline(RenderPipeline renderPipeline, @Nullable BiFunction<ResourceLocation, ShaderType, String> shaderSourceGetter);

    @Override
    void close();
}


