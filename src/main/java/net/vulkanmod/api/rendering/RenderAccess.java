package net.vulkanmod.api.rendering;

import net.vulkanmod.api.render.RenderHooks;
import net.vulkanmod.api.render.RenderCoordinateContract;

/** Read-only renderer status and optional stage hooks. */
@FunctionalInterface
public interface RenderAccess extends RenderHooks {
    boolean isAvailable();

    /**
     * Returns the renderer-facing coordinate contract. Older addon
     * implementations receive the stock contract through this default.
     */
    default RenderCoordinateContract coordinateContract() {
        return RenderCoordinateContract.stock();
    }
}
