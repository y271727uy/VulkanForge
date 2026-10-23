package net.vulkanmod.examples;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.device.DeviceCapability;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.gpu.GpuBufferDescriptor;
import net.vulkanmod.api.gpu.GpuBufferUsage;
import net.vulkanmod.api.gpu.GpuCompletion;
import net.vulkanmod.api.gpu.GpuResourceAccess;
import net.vulkanmod.api.gpu.ManagedGpuBuffer;

import java.nio.ByteBuffer;
import java.util.EnumSet;

/** Compile-only example of the Phase 3B safe managed-buffer lifecycle. */
@Mod("gpu_resources_example")
public final class GpuResourcesAddon implements VulkanExtension {
    private ExtensionContext context;
    private EventSubscription worldSubscription;
    private ManagedGpuBuffer buffer;
    private GpuCompletion upload;

    public GpuResourcesAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of("gpu_resources_example", "GPU Resources Example", "1.0.0", "1.2.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        this.context = context;
        context.events().client().onReady(event -> {
            if (!context.gpuResources().isAvailable()) {
                context.logger().info("GPU resources will be created from the first render-thread callback");
            }
        });

        worldSubscription = context.events().worldRender().register(event -> {
            if (buffer != null || !"AFTER_LEVEL".equals(event.stageId())) {
                return;
            }
            GpuResourceAccess gpu = context.gpuResources();
            if (!gpu.isAvailable()) {
                return;
            }

            buffer = gpu.createBuffer(new GpuBufferDescriptor(
                    4096, EnumSet.of(GpuBufferUsage.STORAGE), "gpu-resources-example"));
            ByteBuffer data = ByteBuffer.allocate(4096);
            for (int i = 0; i < data.capacity(); i++) {
                data.put(i, (byte) (i & 0xFF));
            }
            upload = gpu.upload(buffer, data, 0);
            worldSubscription.close();
        });

        // This descriptor demonstrates the future RT input shape only. It is
        // not allocated and does not create an acceleration structure.
        context.deviceRequirements().find(DeviceCapability.RAY_TRACING_PIPELINE)
                .ifPresent(registration -> context.logger().info(
                        "RT descriptor may be used only when status is {}", registration.status()));
        GpuBufferDescriptor futureRtInput = new GpuBufferDescriptor(
                4096, EnumSet.of(GpuBufferUsage.ACCELERATION_STRUCTURE_BUILD_INPUT), "future-rt-input");
        if (futureRtInput.size() == 0) {
            throw new IllegalStateException("unreachable example descriptor");
        }
    }

    @Override
    public void onShutdown() {
        if (buffer != null) {
            buffer.close();
        }
        if (worldSubscription != null) {
            worldSubscription.close();
        }
    }
}
