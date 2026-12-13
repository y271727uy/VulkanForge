package net.vulkanmod.api.gpu.render;

import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.internal.gpu.GpuRenderDispatcher;
import org.jetbrains.annotations.ApiStatus;

import java.util.function.Consumer;

/**
 * Draw into the game's main image at fixed points of the frame, with the GPU API, on either backend.
 *
 * <p><b>Experimental.</b> Listeners run on the render thread. An exception from a listener is logged and the frame
 * continues.</p>
 */
@ApiStatus.Experimental
public final class GpuRenderEvents {
    private GpuRenderEvents() {
    }

    /** Adds a listener for one stage; close the returned subscription to remove it. */
    public static EventSubscription register(GpuRenderStage stage, Consumer<GpuRenderContext> listener) {
        return GpuRenderDispatcher.register(stage, listener);
    }
}
