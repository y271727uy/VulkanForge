package net.vulkanmod.api.extension;

import net.vulkanmod.api.capabilities.CapabilityAccess;
import net.vulkanmod.api.config.ConfigAccess;
import net.vulkanmod.api.advanced.AdvancedVulkanAccess;
import net.vulkanmod.api.device.DeviceRequirementAccess;
import net.vulkanmod.api.events.VulkanModEvents;
import net.vulkanmod.api.gpu.GpuResourceAccess;
import net.vulkanmod.api.gpu.CompositorAccess;
import net.vulkanmod.api.nativebackend.NativeBackendAccess;
import net.vulkanmod.api.rendering.RenderAccess;
import net.vulkanmod.api.resources.ResourceAccess;
import net.vulkanmod.api.vulkan.VulkanAccess;
import net.vulkanmod.api.scene.SceneAccess;
import net.vulkanmod.api.raytracing.RayTracingAccess;
import net.vulkanmod.api.overlay.OverlayRenderAccess;
import net.vulkanmod.api.terrain.TerrainSurfaceAccess;
import net.vulkanmod.api.shader.ShaderLoaderAccess;

/**
 * The single discovery point for services intentionally supported by the
 * public API.
 */
public interface ExtensionContext {
    ExtensionMetadata metadata();

    VulkanAccess vulkan();

    RenderAccess render();

    ResourceAccess resources();

    VulkanModEvents events();

    CapabilityAccess capabilities();

    ConfigAccess config();

    ExtensionLogger logger();

    /**
     * Read-only advanced device information. Native handles are never returned.
     * The default keeps older context implementations source-compatible.
     */
    default AdvancedVulkanAccess advancedVulkan() {
        return AdvancedVulkanAccess.unavailable();
    }

    /**
     * Optional native backend discovery and lifecycle access. Registering a
     * backend does not load native code; older context implementations return
     * an unavailable access object.
     */
    default NativeBackendAccess nativeBackend() {
        return NativeBackendAccess.unavailable();
    }

    /**
     * Runtime view of metadata-discovered typed device requirements and their
     * lifecycle results.
     *
     * <p>Forge addons declare requirements in {@code mods.toml}; during normal
     * {@link VulkanExtension#onInitialize(ExtensionContext)}, this access is
     * for consuming status, diagnostics, and capability snapshots. Legacy
     * runtime registration is deprecated, rejected after sealing, and cannot
     * recreate the logical device.</p>
     */
    default DeviceRequirementAccess deviceRequirements() {
        return DeviceRequirementAccess.unavailable();
    }

    /**
     * Owner-bound, core-managed GPU resource access. The default keeps older
     * external context implementations source-compatible.
     */
    default GpuResourceAccess gpuResources() {
        return GpuResourceAccess.unavailable();
    }

    /** Owner-bound controlled world-image composition; older contexts remain compatible. */
    default CompositorAccess compositor() {
        return CompositorAccess.unavailable();
    }

    /** Optional immutable terrain-section scene extraction. */
    default SceneAccess scene() {
        return SceneAccess.unavailable();
    }

    /** Optional owner-bound typed ray-tracing execution access. */
    default RayTracingAccess rayTracing() {
        return RayTracingAccess.unavailable();
    }

    /** Owner-bound standard-pipeline Vulkan-native 2D overlay access. */
    default OverlayRenderAccess overlays() {
        return OverlayRenderAccess.unavailable();
    }

    /** Optional immutable accepted terrain-surface publications. */
    default TerrainSurfaceAccess terrainSurface() {
        return TerrainSurfaceAccess.unavailable();
    }

    /**
     * Optional ownership gate for an addon-provided shader loader. VulkanMod
     * never performs shader-pack discovery or compilation itself.
     */
    default ShaderLoaderAccess shaderLoader() {
        return ShaderLoaderAccess.unavailable();
    }
}
