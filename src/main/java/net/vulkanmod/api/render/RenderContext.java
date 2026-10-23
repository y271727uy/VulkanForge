package net.vulkanmod.api.render;

import java.util.Objects;

/** Read-only render information associated with one stage callback. */
public record RenderContext(
        FrameContext frame,
        RenderStage stage,
        RenderPassType passType,
        RenderTarget target,
        RenderCapabilities capabilities) {
    public RenderContext {
        Objects.requireNonNull(frame, "frame cannot be null");
        Objects.requireNonNull(stage, "stage cannot be null");
        Objects.requireNonNull(passType, "passType cannot be null");
        Objects.requireNonNull(target, "target cannot be null");
        Objects.requireNonNull(capabilities, "capabilities cannot be null");
    }
}
