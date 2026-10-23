package example;

import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.gpu.GpuImageUsage;
import net.vulkanmod.api.gpu.ManagedGpuImage;
import net.vulkanmod.api.gpu.GpuImageDescriptor;
import net.vulkanmod.api.overlay.OverlayBatch;
import net.vulkanmod.api.overlay.OverlayBatchDescriptor;
import net.vulkanmod.api.overlay.OverlayInstanceLayout;
import net.vulkanmod.api.overlay.OverlayStage;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/** Illustrative standard-batch usage; addon-specific image timing is omitted. */
public final class OverlayBatchAddon implements VulkanExtension {
    private ExtensionContext context;
    private ManagedGpuImage atlas;
    private OverlayBatch batch;
    private EventSubscription hudLayer;
    private final AtomicInteger visibleInstances = new AtomicInteger();

    public OverlayBatchAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("overlay_batch_example", "Overlay Batch Example", "1.0.0", "1.7.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        this.context = context;
        // Defer createImage/createBatch to a render-thread callback after the
        // managed services report isAvailable().
        hudLayer = context.overlays().registerLayer(OverlayStage.HUD, (frame, draws) -> {
            if (batch != null) {
                draws.draw(batch, visibleInstances.get());
            }
        });
    }

    private void createRenderResourcesOnRenderThread() {
        if (!context.gpuResources().isAvailable() || batch != null) {
            return;
        }
        atlas = context.gpuResources().createImage(GpuImageDescriptor.rgba8(
                1024, 1024, GpuImageUsage.SAMPLED));
        batch = context.overlays().createBatch(new OverlayBatchDescriptor(atlas, 4096, "example-atlas"));
        ByteBuffer instances = ByteBuffer.allocateDirect(OverlayInstanceLayout.byteSize(1));
        // Write one rectangle/UV/color/transform instance using the documented
        // 64-byte layout. The transform is zero rotation around the origin.
        instances.putFloat(20).putFloat(20).putFloat(64).putFloat(64);
        instances.putFloat(0).putFloat(0).putFloat(1).putFloat(1);
        instances.putFloat(1).putFloat(1).putFloat(1).putFloat(1);
        instances.putFloat(0).putFloat(0).putFloat(0).putFloat(0).flip();
        batch.updateInstances(instances, 1);
        visibleInstances.set(1);
    }

    @Override
    public void onShutdown() {
        if (hudLayer != null) hudLayer.close();
        if (batch != null) batch.close();
        if (atlas != null) atlas.close();
    }
}
