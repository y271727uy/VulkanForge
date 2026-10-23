package net.vulkanmod.examples;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.events.EventSubscription;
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
import net.vulkanmod.api.shader.ShaderLoaderRegistration;

import java.nio.ByteBuffer;

/**
 * Public-API-only proof of the 0.8 external-loader image handoff.
 * A real addon can replace pattern() with its own loader output.
 */
@Mod("external_shader_loader_image_example")
public final class ExternalShaderLoaderImageExample implements VulkanExtension {
    private ExtensionContext context;
    private ShaderLoaderRegistration loaderClaim;
    private EventSubscription compositeSubscription;
    private ManagedGpuImage image;
    private GpuCompletion upload;
    private CompositorRegistration compositorRegistration;

    public ExternalShaderLoaderImageExample() {
        VulkanModAPI.register(
                ExtensionMetadata.of("external_shader_loader_image_example",
                        "External Shader Loader Image Example", "1.0.0", VulkanModAPI.API_VERSION), this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        this.context = context;
        loaderClaim = context.shaderLoader().claim();
        compositeSubscription = context.render().registerStage(RenderStage.FINAL_COMPOSITE,
                event -> publishWhenReady(context));
        context.logger().info("EXTERNAL_SHADER_LOADER_EXAMPLE_INIT capabilities={} orientation={}",
                context.shaderLoader().capabilities(),
                context.render().coordinateContract().viewportConvention());
    }

    private void publishWhenReady(ExtensionContext context) {
        GpuResourceAccess gpu = context.gpuResources();
        if (!gpu.isAvailable()) {
            return;
        }
        if (image == null) {
            image = gpu.createImage(GpuImageDescriptor.rgba8(64, 64,
                    GpuImageUsage.SAMPLED, GpuImageUsage.COMPOSITOR_SOURCE));
            upload = gpu.upload(image, pattern(64, 64));
            return;
        }
        if (compositorRegistration == null && upload != null
                && upload.status() == GpuCompletion.Status.COMPLETE) {
            compositorRegistration = context.compositor().setWorldSource(image);
            context.logger().info("EXTERNAL_SHADER_LOADER_EXAMPLE_SOURCE_ACTIVE beforeHandHud=true");
        }
    }

    private static ByteBuffer pattern(int width, int height) {
        ByteBuffer pixels = ByteBuffer.allocate(width * height * 4);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = x < width / 2
                        ? (y < height / 2 ? 0xFF2020E0 : 0xFFE02020)
                        : (y < height / 2 ? 0xFF20E020 : 0xFFE0E020);
                if (x == 14 && y == 45) {
                    color = 0xFFFF20FF;
                }
                pixels.putInt(color);
            }
        }
        pixels.flip();
        return pixels;
    }

    @Override
    public void onShutdown() {
        if (compositeSubscription != null) compositeSubscription.close();
        if (compositorRegistration != null) compositorRegistration.close();
        if (image != null) image.close();
        if (loaderClaim != null) loaderClaim.close();
        if (context != null) context.logger().info("EXTERNAL_SHADER_LOADER_EXAMPLE_SHUTDOWN");
    }
}
