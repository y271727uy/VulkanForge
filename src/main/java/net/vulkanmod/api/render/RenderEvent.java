package net.vulkanmod.api.render;

import java.util.Objects;

/** Immutable notification delivered to an addon render-stage callback. */
public record RenderEvent(RenderContext context) {
    public RenderEvent {
        Objects.requireNonNull(context, "context cannot be null");
    }

    public RenderStage stage() {
        return context.stage();
    }

    public RenderPassType passType() {
        return context.passType();
    }

    public FrameContext frame() {
        return context.frame();
    }
}
