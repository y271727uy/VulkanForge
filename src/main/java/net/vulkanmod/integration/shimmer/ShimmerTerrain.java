package net.vulkanmod.integration.shimmer;

import net.vulkanmod.Initializer;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.render.PipelineManager;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.StorageBuffer;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.descriptor.StorageBufferDescriptor;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.vulkan.VK10.VK_SHADER_STAGE_VERTEX_BIT;

/**
 * The {@code terrain_shimmer} pipelines and the storage buffer they read: a 32-byte header that is Shimmer's "Env"
 * block (light counts, camera position) with the lightmap flag in its padding, then Shimmer's "Lights" array. One
 * buffer per frame in flight, refilled once per frame from Shimmer's GL buffers right after it uploads them.
 * Render thread only.
 */
final class ShimmerTerrain {
    private static final int BINDING = 4;
    private static final int HEADER_BYTES = 32;
    private static final int LIGHT_BYTES = 32;
    /** Shimmer's MAXIMUM_LIGHT_SUPPORT: the size of its Lights block. */
    private static final int MAX_LIGHTS = 2048;
    private static final int BUFFER_BYTES = HEADER_BYTES + MAX_LIGHTS * LIGHT_BYTES;

    private static StorageBuffer[] buffers;
    private static GraphicsPipeline terrain, terrainEarlyZ;
    /** Opaque terrain again, keeping only bloom-marked geometry: {@link ShimmerBloom}. Null if it failed to build. */
    private static GraphicsPipeline bloom;
    private static boolean failed;

    private ShimmerTerrain() {
    }

    /** Copies Shimmer's freshly uploaded light data for this frame; installs the pipelines on first use. */
    static void upload(int lightBuffer, int envBuffer, boolean useLightMap) {
        if (failed || !ensurePipelines()) return;
        StorageBuffer buffer = frameBuffer();
        long dst = buffer.getDataPtr();

        if (!VkGlBuffer.readStore(envBuffer, 0, dst, HEADER_BYTES)) {
            MemoryUtil.memSet(dst, 0, HEADER_BYTES);
        } else {
            int uv = Math.max(0, MemoryUtil.memGetInt(dst));
            int noUv = Math.max(0, MemoryUtil.memGetInt(dst + 4));
            int count = Math.min(uv + noUv, MAX_LIGHTS);
            if (count == 0 || !VkGlBuffer.readStore(lightBuffer, 0, dst + HEADER_BYTES, (long) count * LIGHT_BYTES)) {
                MemoryUtil.memPutInt(dst, 0);
                MemoryUtil.memPutInt(dst + 4, 0);
            } else if (uv + noUv > MAX_LIGHTS) {
                MemoryUtil.memPutInt(dst, Math.min(uv, MAX_LIGHTS));
                MemoryUtil.memPutInt(dst + 4, MAX_LIGHTS - Math.min(uv, MAX_LIGHTS));
            }
            MemoryUtil.memPutInt(dst + 8, useLightMap ? 1 : 0);
        }

        point(terrain, buffer);
        point(terrainEarlyZ, buffer);
        if (bloom != null) point(bloom, buffer);
    }

    static GraphicsPipeline bloomPipeline() {
        return ensurePipelines() ? bloom : null;
    }

    private static void point(GraphicsPipeline pipeline, StorageBuffer buffer) {
        for (StorageBufferDescriptor descriptor : pipeline.getStorageBuffers()) {
            if (descriptor.getBinding() == BINDING) descriptor.setBuffer(buffer);
        }
    }

    private static StorageBuffer frameBuffer() {
        int frames = Math.max(1, Renderer.getFramesNum());
        if (buffers == null || buffers.length != frames) {
            if (buffers != null) {
                for (StorageBuffer old : buffers) old.scheduleFree();
            }
            buffers = new StorageBuffer[frames];
            for (int i = 0; i < frames; i++) {
                buffers[i] = new StorageBuffer(BUFFER_BYTES, MemoryTypes.HOST_MEM);
                MemoryUtil.memSet(buffers[i].getDataPtr(), 0, BUFFER_BYTES);
            }
        }
        return buffers[Renderer.getCurrentFrame() % buffers.length];
    }

    private static boolean ensurePipelines() {
        // A renderer reinit destroys extra pipelines and restores the default getter: build them again.
        if (failed) return false;
        if (terrain != null && PipelineManager.getTerrainShader(TerrainRenderType.SOLID) == terrain) return true;
        terrain = terrainEarlyZ = bloom = null;
        StorageBuffer initial = frameBuffer();
        try {
            terrain = PipelineManager.createExtraPipeline("basic", "terrain_shimmer", PipelineManager.terrainVertexFormat,
                    builder -> builder.addStorageBuffer(BINDING, VK_SHADER_STAGE_VERTEX_BIT, initial));
            terrainEarlyZ = PipelineManager.createExtraPipeline("basic", "terrain_shimmer_early_z",
                    PipelineManager.terrainVertexFormat,
                    builder -> builder.addStorageBuffer(BINDING, VK_SHADER_STAGE_VERTEX_BIT, initial));
        } catch (RuntimeException e) {
            failed = true;
            terrain = terrainEarlyZ = null;
            Initializer.LOGGER.error("VULKANMOD_SHIMMER terrain pipelines failed; terrain keeps the default shaders", e);
            return false;
        }
        try {
            bloom = PipelineManager.createExtraPipeline("basic", "terrain_shimmer_bloom",
                    PipelineManager.terrainVertexFormat,
                    builder -> builder.addStorageBuffer(BINDING, VK_SHADER_STAGE_VERTEX_BIT, initial));
        } catch (RuntimeException e) {
            bloom = null;
            Initializer.LOGGER.error("VULKANMOD_SHIMMER terrain_shimmer_bloom pipeline failed; block bloom stays off", e);
        }
        GraphicsPipeline solid = terrain, translucent = terrainEarlyZ;
        PipelineManager.setShaderGetter(renderType ->
                (renderType == TerrainRenderType.TRANSLUCENT || renderType == TerrainRenderType.WATER) ? translucent : solid);
        Initializer.LOGGER.info("VULKANMOD_SHIMMER terrain_shimmer pipelines installed");
        return true;
    }
}
