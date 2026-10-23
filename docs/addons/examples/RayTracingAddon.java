package net.vulkanmod.examples;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.gpu.GpuBufferDescriptor;
import net.vulkanmod.api.gpu.GpuBufferUsage;
import net.vulkanmod.api.gpu.GpuCompletion;
import net.vulkanmod.api.gpu.CompositorRegistration;
import net.vulkanmod.api.gpu.GpuImageDescriptor;
import net.vulkanmod.api.gpu.GpuImageUsage;
import net.vulkanmod.api.gpu.ManagedGpuBuffer;
import net.vulkanmod.api.gpu.ManagedGpuImage;
import net.vulkanmod.api.raytracing.ManagedAccelerationStructure;
import net.vulkanmod.api.raytracing.ManagedRayTracingPipeline;
import net.vulkanmod.api.raytracing.RayTracingInstance;
import net.vulkanmod.api.raytracing.RayTracingPassRegistration;
import net.vulkanmod.api.raytracing.RayTracingPipelineDescriptor;
import net.vulkanmod.api.raytracing.RayTracingShaderCode;
import net.vulkanmod.api.raytracing.RayTracingTriangleGeometry;
import net.vulkanmod.api.raytracing.RayTracingResourceState;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.EnumSet;
import java.util.List;

/**
 * Compile-only public API example for the Phase 3D.5 bridge.
 *
 * <p>The containing Forge mod must declare
 * {@code vulkanmod_device_requirements="ray_tracing_pipeline"} in its
 * {@code mods.toml}. Shader resources are intentionally represented by the
 * placeholder loader below; the future VulkanRT addon packages real SPIR-V.</p>
 */
@Mod("raytracing_api_example")
public final class RayTracingAddon implements VulkanExtension {
    private ManagedGpuBuffer vertices;
    private ManagedGpuBuffer indices;
    private ManagedGpuImage output;
    private ManagedAccelerationStructure blas;
    private ManagedAccelerationStructure tlas;
    private ManagedRayTracingPipeline pipeline;
    private RayTracingPassRegistration pass;
    private CompositorRegistration compositor;
    private GpuCompletion vertexUpload;
    private GpuCompletion indexUpload;

    public RayTracingAddon() {
        VulkanModAPI.register(ExtensionMetadata.of(
                "raytracing_api_example", "Ray-Tracing API Example", "1.0.0", "1.5.0"), this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        context.events().worldRender().register(event -> {
            if (pass != null || !context.rayTracing().isAvailable()
                    || !"AFTER_LEVEL".equals(event.stageId())) {
                return;
            }

            var rt = context.rayTracing();
            if (vertices == null) {
                var gpu = context.gpuResources();
                vertices = gpu.createBuffer(new GpuBufferDescriptor(36,
                        EnumSet.of(GpuBufferUsage.ACCELERATION_STRUCTURE_BUILD_INPUT), "rt-example-vertices"));
                indices = gpu.createBuffer(new GpuBufferDescriptor(12,
                        EnumSet.of(GpuBufferUsage.ACCELERATION_STRUCTURE_BUILD_INPUT), "rt-example-indices"));
                vertexUpload = vertices.upload(vertexBytes(), 0);
                indexUpload = indices.upload(indexBytes(), 0);
                return;
            }
            if (blas == null) {
                if (!complete(vertexUpload) || !complete(indexUpload)) return;
                blas = rt.createBottomLevel(new RayTracingTriangleGeometry(
                        vertices, 0, 3, 12, indices, 0, 3));
                return;
            }
            if (tlas == null) {
                if (blas.state() != RayTracingResourceState.READY) return;
                tlas = rt.createTopLevel(List.of(new RayTracingInstance(
                        blas, new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, 0xFF, 0)));
                return;
            }
            if (pipeline == null) {
                pipeline = rt.createPipeline(new RayTracingPipelineDescriptor(
                        shader("raygen.spv"), shader("miss.spv"), shader("closesthit.spv")));
                return;
            }
            if (output == null) {
                output = context.gpuResources().createImage(GpuImageDescriptor.rgba8(640, 360,
                        GpuImageUsage.STORAGE, GpuImageUsage.COMPOSITOR_SOURCE));
                return;
            }
            if (pass == null && tlas.state() == RayTracingResourceState.READY
                    && pipeline.state() == RayTracingResourceState.READY) {
                pass = rt.registerPass(pipeline, tlas, output);
                compositor = context.compositor().setWorldSource(output);
            }
        });
    }

    private static boolean complete(GpuCompletion completion) {
        return completion != null && completion.status() == GpuCompletion.Status.COMPLETE;
    }

    private static RayTracingShaderCode shader(String resourceName) {
        throw new UnsupportedOperationException("Load packaged SPIR-V resource " + resourceName);
    }

    private static ByteBuffer vertexBytes() {
        return ByteBuffer.allocateDirect(36).order(ByteOrder.nativeOrder())
                .putFloat(0, 0).putFloat(4, -1).putFloat(8, 0)
                .putFloat(12, 1).putFloat(16, 1).putFloat(20, 0)
                .putFloat(24, -1).putFloat(28, 1).putFloat(32, 0);
    }

    private static ByteBuffer indexBytes() {
        return ByteBuffer.allocateDirect(12).order(ByteOrder.nativeOrder())
                .putInt(0, 0).putInt(4, 1).putInt(8, 2);
    }

    @Override
    public void onShutdown() {
        if (compositor != null) compositor.close();
        if (pass != null) pass.close();
        if (pipeline != null) pipeline.close();
        if (tlas != null) tlas.close();
        if (blas != null) blas.close();
        if (vertices != null) vertices.close();
        if (indices != null) indices.close();
        if (output != null) output.close();
    }
}
