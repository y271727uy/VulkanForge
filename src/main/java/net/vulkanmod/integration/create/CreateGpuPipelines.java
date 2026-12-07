package net.vulkanmod.integration.create;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.gpu.DepthTestFunction;
import net.vulkanmod.gpu.RenderPipeline;
import net.vulkanmod.gpu.UniformType;

/** GPU API descriptions for the opt-in Create water-wheel path; no backend objects are owned here. */
public final class CreateGpuPipelines {
    private static final ResourceLocation SHADER = new ResourceLocation("vulkanmod", "create/kinetic_solid");

    /**
     * Same 32-byte packed geometry as the existing Create adapter, but the fourth normal byte is an attribute,
     * not padding: Catnip's diffuse-enabled flag must reach Normal.w on both backends.
     */
    public static final VertexFormat FORMAT = new VertexFormat(ImmutableMap.<String, VertexFormatElement>builder()
            .put("Position", DefaultVertexFormat.ELEMENT_POSITION)
            .put("Color", DefaultVertexFormat.ELEMENT_COLOR)
            .put("UV0", DefaultVertexFormat.ELEMENT_UV0)
            .put("UV2", DefaultVertexFormat.ELEMENT_UV2)
            .put("Normal", new VertexFormatElement(0, VertexFormatElement.Type.BYTE,
                    VertexFormatElement.Usage.NORMAL, 4))
            .build());

    public static final RenderPipeline SINGLE = create("kinetic_solid_single");
    public static final RenderPipeline BATCHED = create("kinetic_solid_batched");

    private CreateGpuPipelines() {
    }

    private static RenderPipeline create(String identity) {
        return RenderPipeline.builder(new ResourceLocation("vulkanmod", "create/" + identity))
                .withVertexShader(SHADER)
                .withFragmentShader(SHADER)
                .withVertexFormat(FORMAT, VertexFormat.Mode.TRIANGLES)
                .withUniform("ProjMat", UniformType.MAT4)
                .withUniform("ModelViewMat", UniformType.MAT4)
                .withUniform("ColorModulator", UniformType.VEC4)
                .withUniform("Light0_Direction", UniformType.VEC3)
                .withUniform("Light1_Direction", UniformType.VEC3)
                .withUniform("InstanceBase", UniformType.INT)
                .withUniform("FogStart", UniformType.FLOAT)
                .withUniform("FogEnd", UniformType.FLOAT)
                .withUniform("FogColor", UniformType.VEC4)
                .withSampler("BlockAtlas")
                .withSampler("Lightmap")
                .withStorageBuffer("CreateInstances")
                .withoutBlend()
                .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                .withDepthWrite(true)
                .withColorWrite(true, true)
                .withCull(true)
                .build();
    }
}
