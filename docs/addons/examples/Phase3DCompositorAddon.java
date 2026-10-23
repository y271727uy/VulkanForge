package net.vulkanmod.examples;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.gpu.CompositorRegistration;
import net.vulkanmod.api.gpu.GpuCompletion;
import net.vulkanmod.api.gpu.GpuImageDescriptor;
import net.vulkanmod.api.gpu.GpuImageUsage;
import net.vulkanmod.api.gpu.GpuResourceAccess;
import net.vulkanmod.api.gpu.ManagedGpuImage;
import net.vulkanmod.api.render.RenderStage;

import java.nio.ByteBuffer;
import java.util.EnumSet;

/** Compile-tested public-only Phase 3D world-source example. */
@Mod("phase3d_compositor_example")
public final class Phase3DCompositorAddon implements VulkanExtension {
    private ExtensionContext context;
    private net.vulkanmod.api.events.EventSubscription compositeSubscription;
    private ManagedGpuImage image;
    private GpuCompletion upload;
    private CompositorRegistration registration;
    private int worldFrames;
    private int compositeFrames;
    private boolean firstCompositeLogged;

    public Phase3DCompositorAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("phase3d_compositor_example", "Phase 3D Compositor Example",
                        "1.0.0", "1.4.0"), this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        this.context = context;
        compositeSubscription = context.render().registerStage(RenderStage.FINAL_COMPOSITE, event -> {
            compositeFrames++;
            worldFrames++;
            GpuResourceAccess gpu = context.gpuResources();
            if (image == null && gpu.isAvailable()) {
                image = gpu.createImage(new GpuImageDescriptor(640, 360,
                        net.vulkanmod.api.gpu.GpuImageFormat.RGBA8_UNORM,
                        EnumSet.of(GpuImageUsage.COMPOSITOR_SOURCE), "phase3d-test-pattern"));
                upload = gpu.upload(image, pattern(640, 360));
                context.logger().info("PHASE3D_IMAGE_CREATED extent={}x{} upload={} thread={}",
                        image.width(), image.height(), upload.status(), Thread.currentThread().getName());
            } else if (registration == null && upload != null
                    && upload.status() == GpuCompletion.Status.COMPLETE) {
                registration = context.compositor().setWorldSource(image);
                context.logger().info("PHASE3D_SOURCE_ACTIVE frame={} thread={}",
                        worldFrames, Thread.currentThread().getName());
            }
            if (!firstCompositeLogged) {
                firstCompositeLogged = true;
                context.logger().info("PHASE3D_FINAL_COMPOSITE frame={} active={} thread={}",
                        event.context().frame().frameNumber(), registration != null && registration.isActive(),
                        Thread.currentThread().getName());
            }
        });
        context.logger().info("PHASE3D_PROBE_INIT api={} thread={}",
                VulkanModAPI.API_VERSION, Thread.currentThread().getName());
    }

    private static ByteBuffer pattern(int width, int height) {
        ByteBuffer pixels = ByteBuffer.allocate(width * height * 4);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = (x < width / 2 ? (y < height / 2 ? 0xFF0000FF : 0xFFFF0000)
                        : (y < height / 2 ? 0xFF00FF00 : 0xFFFFFFFF));
                pixels.putInt(color);
            }
        }
        pixels.flip();
        return pixels;
    }

    @Override
    public void onShutdown() {
        if (compositeSubscription != null) compositeSubscription.close();
        if (registration != null) registration.close();
        if (image != null) image.close();
        if (context != null) {
            context.logger().info("PHASE3D_PROBE_SHUTDOWN compositeFrames={}", compositeFrames);
        }
    }
}
