package net.vulkanmod.internal.gpu;

import net.vulkanmod.Initializer;
import net.vulkanmod.api.raytracing.RayTracingException;
import net.vulkanmod.api.raytracing.RayTracingFailure;
import net.vulkanmod.api.raytracing.RayTracingPassRegistration;
import net.vulkanmod.api.raytracing.RayTracingResourceState;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkStridedDeviceAddressRegionKHR;

import java.util.Optional;

import static org.lwjgl.vulkan.KHRAccelerationStructure.*;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.*;
import static org.lwjgl.vulkan.VK10.*;

/** One typed trace scheduled at the core world boundary. */
final class RayTracingPassRegistrationImpl implements RayTracingPassRegistration {
    private static final boolean DIAGNOSTIC_ONE_SHOT = Boolean.getBoolean("vulkanmod.rt.oneShot");
    private static final int DIAGNOSTIC_WIDTH = Integer.getInteger("vulkanmod.rt.dispatchWidth", 0);
    private static final int DIAGNOSTIC_HEIGHT = Integer.getInteger("vulkanmod.rt.dispatchHeight", 0);
    final RayTracingManager manager;
    final String owner;
    final ManagedRayTracingPipelineImpl pipeline;
    final ManagedAccelerationStructureImpl topLevel;
    final ManagedGpuImageImpl output;
    private volatile RayTracingResourceState state = RayTracingResourceState.READY;
    private String diagnostic = "";
    private ManagedRayTracingPipelineImpl.DescriptorSet descriptorSet;
    private long lastFrame = Long.MIN_VALUE;
    private boolean diagnosticTraceIssued;
    private boolean retirementScheduled;

    private RayTracingPassRegistrationImpl(RayTracingManager manager, String owner,
                                            ManagedRayTracingPipelineImpl pipeline,
                                            ManagedAccelerationStructureImpl topLevel,
                                            ManagedGpuImageImpl output) {
        this.manager = manager;
        this.owner = owner;
        this.pipeline = pipeline;
        this.topLevel = topLevel;
        this.output = output;
    }

    static RayTracingPassRegistrationImpl create(RayTracingManager manager, String owner,
                                                  ManagedRayTracingPipelineImpl pipeline,
                                                  ManagedAccelerationStructureImpl topLevel,
                                                  ManagedGpuImageImpl output) {
        var result = new RayTracingPassRegistrationImpl(manager, owner, pipeline, topLevel, output);
        try {
            result.descriptorSet = pipeline.createDescriptorSet(topLevel, output);
            manager.passes.add(result);
            Initializer.LOGGER.info("[RT_PASS_REGISTERED] owner={} extent={}x{}", owner,
                    output.width(), output.height());
            return result;
        } catch (RuntimeException cause) {
            if (result.descriptorSet != null) pipeline.destroyDescriptorSet(result.descriptorSet);
            throw RayTracingManager.failure(RayTracingFailure.TRACE_FAILED,
                    "Create typed ray tracing pass", cause);
        }
    }

    boolean execute(long frame) {
        if (state != RayTracingResourceState.READY || lastFrame == frame
                || (DIAGNOSTIC_ONE_SHOT && diagnosticTraceIssued)) return false;
        boolean renderPassEnded = false;
        try {
            RayTracingManager.requireReady(pipeline.state(), "Ray tracing pipeline");
            RayTracingManager.requireReady(topLevel.state(), "Ray tracing TLAS");
            RayTracingManager.requireActive(output.state(), output.pendingOperations(), "Ray tracing output image");
            long invocations = Math.multiplyExact((long) output.width(), (long) output.height());
            if (invocations > manager.properties().maxDispatchInvocations) {
                throw RayTracingManager.failure(RayTracingFailure.INVALID_RESOURCE,
                        "Trace extent exceeds the selected device ray-dispatch invocation limit");
            }
            int dispatchWidth = dispatchDimension(DIAGNOSTIC_WIDTH, output.width());
            int dispatchHeight = dispatchDimension(DIAGNOSTIC_HEIGHT, output.height());
            long dispatchInvocations = Math.multiplyExact((long) dispatchWidth, (long) dispatchHeight);
            if (dispatchInvocations > manager.properties().maxDispatchInvocations) {
                throw RayTracingManager.failure(RayTracingFailure.INVALID_RESOURCE,
                        "Diagnostic trace extent exceeds the selected device ray-dispatch invocation limit");
            }
            VkCommandBuffer command = Renderer.getCommandBuffer();
            if (command == null) return false;
            Renderer.getInstance().endRenderPass(command);
            renderPassEnded = true;
            recordTrace(command, dispatchWidth, dispatchHeight);
            output.markContentReady();
            lastFrame = frame;
            diagnosticTraceIssued = true;
            Initializer.LOGGER.info("[RT_TRACE] owner={} frame={} extent={}x{} oneShot={}",
                    owner, frame, dispatchWidth, dispatchHeight, DIAGNOSTIC_ONE_SHOT);
            return renderPassEnded;
        } catch (RuntimeException cause) {
            disable("Typed ray tracing dispatch failed: " + cause.getMessage());
            Initializer.LOGGER.error("[RT_TRACE_FAILED] owner={} frame={}", owner, frame, cause);
            // Only the normal trace can require restoration of the world render pass.
            return renderPassEnded;
        }
    }

    private void recordTrace(VkCommandBuffer command, int dispatchWidth, int dispatchHeight) {
            RayTracingManager.checkpoint(command, RayTracingManager.CHECKPOINT_RT_FRAME_BEGIN);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VulkanImage image = output.vulkanImage();
                int oldLayout = image.getCurrentLayout();
                int sourceStage;
                int sourceAccess;
                if (oldLayout == VK_IMAGE_LAYOUT_UNDEFINED) {
                    sourceStage = VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT;
                    sourceAccess = 0;
                } else if (oldLayout == VK_IMAGE_LAYOUT_GENERAL) {
                    sourceStage = VK_PIPELINE_STAGE_RAY_TRACING_SHADER_BIT_KHR;
                    sourceAccess = VK_ACCESS_SHADER_WRITE_BIT;
                } else {
                    sourceStage = VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
                    sourceAccess = VK_ACCESS_SHADER_READ_BIT;
                }
                RayTracingManager.checkpoint(command, RayTracingManager.CHECKPOINT_BEFORE_IMAGE_BARRIER);
                VulkanImage.transitionLayout(stack, command, image, oldLayout, VK_IMAGE_LAYOUT_GENERAL,
                        sourceStage, sourceAccess, VK_PIPELINE_STAGE_RAY_TRACING_SHADER_BIT_KHR,
                        VK_ACCESS_SHADER_WRITE_BIT);
                RayTracingManager.checkpoint(command, RayTracingManager.CHECKPOINT_AFTER_IMAGE_BARRIER);
                RayTracingManager.checkpoint(command, RayTracingManager.CHECKPOINT_BEFORE_RT_BIND);
                vkCmdBindPipeline(command, VK_PIPELINE_BIND_POINT_RAY_TRACING_KHR, pipeline.pipeline());
                vkCmdBindDescriptorSets(command, VK_PIPELINE_BIND_POINT_RAY_TRACING_KHR,
                        pipeline.pipelineLayout(), 0, stack.longs(descriptorSet.set()), null);
                RayTracingManager.checkpoint(command, RayTracingManager.CHECKPOINT_AFTER_RT_BIND);

                var raygen = region(stack, pipeline.sbtBaseAddress(), pipeline.sbtLayout().raygen());
                var miss = region(stack, pipeline.sbtBaseAddress(), pipeline.sbtLayout().miss());
                var hit = region(stack, pipeline.sbtBaseAddress(), pipeline.sbtLayout().triangleHit());
                var callable = VkStridedDeviceAddressRegionKHR.calloc(stack)
                        .deviceAddress(0).stride(0).size(0);
                // The TLAS was built by an earlier graphics submission. Keep
                // the object-read dependency at the actual traversal consumer;
                // the build-side barrier cannot name a later submission's
                // ray-tracing shader access.
                RayTracingManager.barrier(command, stack,
                        VK_PIPELINE_STAGE_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                        VK_ACCESS_ACCELERATION_STRUCTURE_WRITE_BIT_KHR,
                        VK_PIPELINE_STAGE_RAY_TRACING_SHADER_BIT_KHR,
                        VK_ACCESS_ACCELERATION_STRUCTURE_READ_BIT_KHR);
                // SBT records are host-written mapped memory. Coherency
                // removes the explicit flush requirement, not the Vulkan
                // producer/consumer execution dependency.
                RayTracingManager.barrier(command, stack,
                        VK_PIPELINE_STAGE_HOST_BIT, VK_ACCESS_HOST_WRITE_BIT,
                        VK_PIPELINE_STAGE_RAY_TRACING_SHADER_BIT_KHR,
                        VK_ACCESS_SHADER_READ_BIT);
                RayTracingManager.checkpoint(command, RayTracingManager.CHECKPOINT_BEFORE_TRACE);
                vkCmdTraceRaysKHR(command, raygen, miss, hit, callable,
                        dispatchWidth, dispatchHeight, 1);
                RayTracingManager.checkpoint(command, RayTracingManager.CHECKPOINT_AFTER_TRACE);
                VulkanImage.transitionLayout(stack, command, image, VK_IMAGE_LAYOUT_GENERAL,
                        VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                        VK_PIPELINE_STAGE_RAY_TRACING_SHADER_BIT_KHR, VK_ACCESS_SHADER_WRITE_BIT,
                        VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, VK_ACCESS_SHADER_READ_BIT);
            }
    }

    private static int dispatchDimension(int override, int fallback) {
        if (override == 0) return fallback;
        if (override < 1) throw RayTracingManager.failure(RayTracingFailure.INVALID_RESOURCE,
                "Diagnostic trace dimensions must be positive");
        return override;
    }

    private static VkStridedDeviceAddressRegionKHR region(MemoryStack stack, long base,
                                                            net.vulkanmod.internal.raytracing.ShaderBindingTableLayout.Region region) {
        return VkStridedDeviceAddressRegionKHR.calloc(stack).deviceAddress(base + region.offset())
                .stride(region.stride()).size(region.size());
    }

    void disable(String message) {
        if (state == RayTracingResourceState.CLOSED || state == RayTracingResourceState.CLOSING
                || state == RayTracingResourceState.FAILED) return;
        state = RayTracingResourceState.FAILED;
        diagnostic = message == null || message.isBlank() ? "Ray tracing pass failed" : message;
        output.invalidateContent();
        WorldCompositorManager.INSTANCE.invalidateImage(output);
        manager.passes.remove(this);
        if (!retirementScheduled) {
            retirementScheduled = true;
            manager.retire(() -> {
                pipeline.destroyDescriptorSet(descriptorSet);
                descriptorSet = null;
            });
        }
    }

    @Override public RayTracingResourceState state() { return state; }
    @Override public Optional<String> failureDiagnostic() {
        return diagnostic.isEmpty() ? Optional.empty() : Optional.of(diagnostic);
    }

    @Override public void close() {
        RayTracingManager.requireRenderThread();
        if (state == RayTracingResourceState.CLOSED || state == RayTracingResourceState.CLOSING
                || state == RayTracingResourceState.FAILED) return;
        state = RayTracingResourceState.CLOSING;
        output.invalidateContent();
        WorldCompositorManager.INSTANCE.invalidateImage(output);
        manager.passes.remove(this);
        if (!retirementScheduled) {
            retirementScheduled = true;
            manager.retire(() -> {
                pipeline.destroyDescriptorSet(descriptorSet);
                descriptorSet = null;
                state = RayTracingResourceState.CLOSED;
            });
        }
    }
}
