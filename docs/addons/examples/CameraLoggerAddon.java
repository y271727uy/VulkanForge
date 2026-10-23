package example.addon;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.render.RenderStage;

/** Demonstrates read-only camera access; it does not mutate matrices. */
@Mod("camera_logger_addon")
public final class CameraLoggerAddon implements VulkanExtension {
    public CameraLoggerAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("camera_logger_addon", "Camera Logger Addon", "1.0.0", "1.1.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        context.render().registerStage(RenderStage.BEFORE_WORLD, event ->
                event.frame().camera().ifPresent(camera ->
                        context.logger().info("Camera at {}, {}, {}",
                                camera.x(), camera.y(), camera.z())));
    }
}
