package net.vulkanmod.api.render;

import java.util.Optional;

/**
 * Immutable snapshot of frame data at one render-stage boundary.
 *
 * <p>The frame number is an adapter token, not a Vulkan submission or
 * synchronization identifier.</p>
 */
public interface FrameContext {
    long frameNumber();

    float partialTick();

    Optional<CameraInfo> camera();

    WindowSize windowSize();

    Optional<WorldInfo> world();

    Optional<EntityInfo> player();
}
