package net.vulkanmod.render.shader;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class CustomRenderPipelines {

    public static final List<RenderPipeline> pipelines = new ArrayList<>();

    // 1.20.1 renders GUI helper polygons through the immediate BufferUploader path instead
    // of the 1.21 render-pipeline submission API, so there is no custom pipeline to register.
    public static final @Nullable RenderPipeline GUI_TRIANGLES = null;

    static RenderPipeline register(RenderPipeline pipeline) {
        pipelines.add(pipeline);
        return pipeline;
    }
}
