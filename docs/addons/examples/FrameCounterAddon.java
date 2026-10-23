package example.addon;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.render.RenderStage;

import java.util.concurrent.atomic.AtomicLong;

/** Demonstrates frame observation without introducing a render pass. */
@Mod("frame_counter_addon")
public final class FrameCounterAddon implements VulkanExtension {
    private final AtomicLong frames = new AtomicLong();

    public FrameCounterAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("frame_counter_addon", "Frame Counter Addon", "1.0.0", "1.1.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        context.render().registerStage(RenderStage.AFTER_WORLD, event -> {
            long count = frames.incrementAndGet();
            if (count % 100L == 0L) {
                context.logger().info("Observed {} world frames", count);
            }
        });
    }
}
