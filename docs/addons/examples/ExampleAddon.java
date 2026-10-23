package example.addon;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.resources.ResourceId;

/** Documentation example only; it intentionally adds no visual feature. */
@Mod("example_addon")
public final class ExampleAddon implements VulkanExtension {
    private boolean loggedWorldStage;

    public ExampleAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("example_addon", "Example Addon", "1.0.0", "1.0.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        context.logger().info("Example addon initialized");

        context.events().client().onReady(event ->
                context.logger().info("VulkanMod API ready: {}", event.apiVersion()));

        EventSubscription worldSubscription = context.events().worldRender().register(event -> {
            if (!loggedWorldStage && "AFTER_LEVEL".equals(event.stageId())) {
                loggedWorldStage = true;
                context.logger().info("Observed world render stage at partial tick {}", event.partialTick());
            }
        });

        if (context.capabilities().vulkan().isSupported()) {
            context.logger().info("Vulkan capability is available");
        }

        ResourceId marker = new ResourceId("example_addon", "example_marker.txt");
        context.logger().info("Marker resource present: {}", context.resources().exists(marker));

        // Keep this handle if the addon later needs to stop observing the world.
        if (worldSubscription == null) {
            throw new IllegalStateException("Event registration returned null");
        }
    }

    @Override
    public void onShutdown() {
        // Release addon-owned resources here.
    }
}
