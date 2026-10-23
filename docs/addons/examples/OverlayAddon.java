package example.addon;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.render.RenderStage;

/** Demonstrates an overlay boundary without drawing or changing UI behavior. */
@Mod("overlay_addon")
public final class OverlayAddon implements VulkanExtension {
    public OverlayAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("overlay_addon", "Overlay Addon", "1.0.0", "1.1.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        context.render().registerStage(RenderStage.AFTER_UI, event ->
                context.logger().info("Overlay boundary observed at frame {}",
                        event.frame().frameNumber()));
    }
}
