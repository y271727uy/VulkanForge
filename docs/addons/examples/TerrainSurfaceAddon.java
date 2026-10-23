package example;

import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.terrain.TerrainSurfaceAccess;
import net.vulkanmod.api.terrain.TerrainSurfaceUpdate;
import net.vulkanmod.api.terrain.TerrainSurfaceUpdateType;

/** Documentation-only shape for a future Phase 2B addon consumer. */
public final class TerrainSurfaceAddon implements VulkanExtension {
    private EventSubscription subscription;

    public TerrainSurfaceAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("terrain_surface_example", "Terrain Surface Example", "1.0.0", "1.8.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        TerrainSurfaceAccess terrain = context.terrainSurface();
        this.subscription = terrain.subscribe(this::onTerrainUpdate);
    }

    private void onTerrainUpdate(TerrainSurfaceUpdate update) {
        if (update.type() == TerrainSurfaceUpdateType.CHUNK_PUBLISHED) {
            // Enqueue update.snapshot() and update.dirtyColumns() for an addon worker.
        }
    }

    @Override
    public void onShutdown() {
        if (subscription != null) {
            subscription.close();
        }
    }
}
