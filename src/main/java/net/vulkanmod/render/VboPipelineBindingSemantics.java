package net.vulkanmod.render;

/** Shared identity rule for preserving an explicit VBO pipeline bind through draw(). */
public final class VboPipelineBindingSemantics {
    private VboPipelineBindingSemantics() {
    }

    public static boolean isExplicitBindingCurrent(Object explicitPipeline, Object rendererBoundPipeline) {
        return explicitPipeline != null && explicitPipeline == rendererBoundPipeline;
    }
}
