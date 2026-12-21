package net.vulkanmod.render;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.build.thread.ThreadBuilderPack;
import net.vulkanmod.render.shader.ShaderLoadUtil;
import net.vulkanmod.render.vertex.CustomVertexFormat;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.Pipeline;

import java.util.function.Function;

public abstract class PipelineManager {
    public static VertexFormat terrainVertexFormat;

    public static void setTerrainVertexFormat(VertexFormat format) {
        terrainVertexFormat = format;
    }

    static GraphicsPipeline
            terrainShader, terrainShaderEarlyZ,
            fastBlitPipeline, targetBlitPipeline, cloudsPipeline,
            positionPipeline, positionTexPipeline,
            positionColorPipeline, positionColorNormalPipeline, positionColorLightmapPipeline,
            positionTexColorPipeline, positionColorTexPipeline,
            positionColorTexLightmapPipeline, positionTexLightmapColorPipeline, positionTexColorNormalPipeline,
            particlePipeline;

    private static Function<TerrainRenderType, GraphicsPipeline> shaderGetter;

    public static void init() {
        setTerrainVertexFormat(CustomVertexFormat.COMPRESSED_TERRAIN);
        createBasicPipelines();
        setDefaultShader();
        ThreadBuilderPack.defaultTerrainBuilderConstructor();
    }

    public static void setDefaultShader() {
        setShaderGetter(
                renderType -> (renderType == TerrainRenderType.TRANSLUCENT || renderType == TerrainRenderType.WATER)
                        ? terrainShaderEarlyZ : terrainShader);
    }

    private static void createBasicPipelines() {
        terrainShaderEarlyZ = createPipeline("terrain_earlyZ", terrainVertexFormat);
        terrainShader = createPipeline("terrain", terrainVertexFormat);
        fastBlitPipeline = createPipeline("blit", CustomVertexFormat.NONE);
        targetBlitPipeline = createPipeline("blit_target", CustomVertexFormat.NONE);
        cloudsPipeline = createPipeline("clouds", DefaultVertexFormat.POSITION_COLOR);
        positionPipeline = createCorePipeline("position", DefaultVertexFormat.POSITION);
        positionTexPipeline = createCorePipeline("position_tex", DefaultVertexFormat.POSITION_TEX);
        positionColorPipeline = createCorePipeline("position_color", DefaultVertexFormat.POSITION_COLOR);
        positionColorNormalPipeline = createPipeline("minecraft/core", "position_color_normal", DefaultVertexFormat.POSITION_COLOR_NORMAL);
        positionColorLightmapPipeline = createCorePipeline("position_color_lightmap", DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
        positionTexColorPipeline = createCorePipeline("position_tex_color", DefaultVertexFormat.POSITION_TEX_COLOR);
        positionColorTexPipeline = createCorePipeline("position_color_tex", DefaultVertexFormat.POSITION_COLOR_TEX);
        positionColorTexLightmapPipeline = createCorePipeline("position_color_tex_lightmap", DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        positionTexLightmapColorPipeline = createCorePipeline("position_tex_lightmap_color", DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
        positionTexColorNormalPipeline = createPipeline("minecraft/core", "position_tex_color_normal", DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
        particlePipeline = createPipeline("minecraft/core", "particle", DefaultVertexFormat.PARTICLE);
    }

    private static GraphicsPipeline createPipeline(String configName, VertexFormat vertexFormat) {
        return createPipeline("basic", configName, vertexFormat);
    }

    private static GraphicsPipeline createCorePipeline(String configName, VertexFormat vertexFormat) {
        return createPipeline("core", configName, vertexFormat);
    }

    private static final java.util.List<GraphicsPipeline> extraPipelines = new java.util.ArrayList<>();

    /**
     * Creates a pipeline from a bundled config under {@code shaderRoot} like the built-in ones, letting the caller add
     * bindings (e.g. a storage buffer) before it is built. Destroyed with the built-in pipelines.
     */
    public static GraphicsPipeline createExtraPipeline(String shaderRoot, String configName, VertexFormat vertexFormat,
                                                       java.util.function.Consumer<Pipeline.Builder> configure) {
        GraphicsPipeline pipeline = createPipeline(shaderRoot, configName, vertexFormat, configure);
        extraPipelines.add(pipeline);
        return pipeline;
    }

    private static GraphicsPipeline createPipeline(String shaderRoot, String configName, VertexFormat vertexFormat) {
        return createPipeline(shaderRoot, configName, vertexFormat, null);
    }

    private static GraphicsPipeline createPipeline(String shaderRoot, String configName, VertexFormat vertexFormat,
                                                   java.util.function.Consumer<Pipeline.Builder> configure) {
        Pipeline.Builder pipelineBuilder = new Pipeline.Builder(vertexFormat, configName);

        final String path = ShaderLoadUtil.resolveShaderPath(shaderRoot);
        JsonObject config = ShaderLoadUtil.getJsonConfig(path, configName);
        pipelineBuilder.parseBindings(config);

        ShaderLoadUtil.loadShaders(pipelineBuilder, config, configName, path);
        if (configure != null) configure.accept(pipelineBuilder);

        var pipeline = pipelineBuilder.createGraphicsPipeline();

        for (var buffer : pipeline.getBuffers()) {
            buffer.setUseGlobalBuffer(true);
        }

        return pipeline;
    }

    public static GraphicsPipeline getTerrainShader(TerrainRenderType renderType) {
        return shaderGetter.apply(renderType);
    }

    public static void setShaderGetter(Function<TerrainRenderType, GraphicsPipeline> consumer) {
        shaderGetter = consumer;
    }

    public static GraphicsPipeline getTerrainDirectShader(RenderType renderType) {
        return terrainShader;
    }

    public static GraphicsPipeline getTerrainIndirectShader(RenderType renderType) {
        return terrainShaderEarlyZ;
    }

    public static GraphicsPipeline getFastBlitPipeline() {
        return fastBlitPipeline;
    }

    /** {@link #getFastBlitPipeline()} with the rows flipped, for blitting offscreen render targets. */
    public static GraphicsPipeline getTargetBlitPipeline() {
        return targetBlitPipeline;
    }

    public static GraphicsPipeline getCloudsPipeline() {
        return cloudsPipeline;
    }

    public static GraphicsPipeline getImmediatePipeline(VertexFormat format) {
        if (format == DefaultVertexFormat.POSITION) {
            return positionPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_TEX) {
            return positionTexPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_COLOR) {
            return positionColorPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_COLOR_NORMAL) {
            return positionColorNormalPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_COLOR_LIGHTMAP) {
            return positionColorLightmapPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_TEX_COLOR) {
            return positionTexColorPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_COLOR_TEX) {
            return positionColorTexPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP) {
            return positionColorTexLightmapPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR) {
            return positionTexLightmapColorPipeline;
        }

        if (format == DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL) {
            return positionTexColorNormalPipeline;
        }

        if (format == DefaultVertexFormat.PARTICLE) {
            return particlePipeline;
        }

        return null;
    }

    public static void destroyPipelines() {
        for (GraphicsPipeline pipeline : extraPipelines) pipeline.cleanUp();
        extraPipelines.clear();
        terrainShaderEarlyZ.cleanUp();
        terrainShader.cleanUp();
        fastBlitPipeline.cleanUp();
        targetBlitPipeline.cleanUp();
        cloudsPipeline.cleanUp();
        positionPipeline.cleanUp();
        positionTexPipeline.cleanUp();
        positionColorPipeline.cleanUp();
        positionColorNormalPipeline.cleanUp();
        positionColorLightmapPipeline.cleanUp();
        positionTexColorPipeline.cleanUp();
        positionColorTexPipeline.cleanUp();
        positionColorTexLightmapPipeline.cleanUp();
        positionTexLightmapColorPipeline.cleanUp();
        positionTexColorNormalPipeline.cleanUp();
        particlePipeline.cleanUp();
    }
}
