package net.vulkanmod.examples;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.scene.SceneAccess;
import net.vulkanmod.api.scene.SceneGeometryLayer;
import net.vulkanmod.api.scene.SceneLayer;
import net.vulkanmod.api.scene.SceneSectionSnapshot;
import net.vulkanmod.api.scene.SceneUpdate;
import net.vulkanmod.api.scene.SceneUpdateType;

import java.nio.FloatBuffer;

/**
 * Compile-only Phase 3C consumer using only the public ExtensionContext.scene()
 * service.
 */
@Mod("scene_extraction_example")
public final class SceneExtractionAddon implements VulkanExtension {
    private EventSubscription sceneSubscription;

    public SceneExtractionAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("scene_extraction_example", "Scene Extraction Example", "1.0.0", "1.3.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        attach(context.scene());
    }

    /** Starts observing scene snapshots when the optional service is present. */
    private void attach(SceneAccess scenes) {
        if (!scenes.isAvailable()) {
            return;
        }

        sceneSubscription = scenes.subscribe(this::onSceneUpdate);
        for (SceneSectionSnapshot section : scenes.currentSections()) {
            inspect(section);
        }
    }

    /** Stops observation; the subscription is safe to close more than once. */
    public void detach() {
        if (sceneSubscription != null) {
            sceneSubscription.close();
            sceneSubscription = null;
        }
    }

    private void onSceneUpdate(SceneUpdate update) {
        if (update.type() == SceneUpdateType.SECTION_PUBLISHED) {
            update.snapshot().ifPresent(this::inspect);
        }
    }

    private void inspect(SceneSectionSnapshot section) {
        for (SceneGeometryLayer geometry : section.layers()) {
            SceneLayer semanticLayer = geometry.layer();
            FloatBuffer positions = geometry.positions();
            while (positions.hasRemaining()) {
                float x = positions.get();
                float y = positions.get();
                float z = positions.get();
                // Positions are local to section.key(); consume as needed.
                useVertex(semanticLayer, x, y, z);
            }
        }
    }

    private void useVertex(SceneLayer layer, float x, float y, float z) {
        // Replace with addon-owned analysis; no renderer or GPU access is implied.
    }

    @Override
    public void onShutdown() {
        detach();
    }
}
