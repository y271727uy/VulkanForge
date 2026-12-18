package net.vulkanmod.internal.extension;

import net.vulkanmod.api.capabilities.CapabilityAccess;
import net.vulkanmod.api.capabilities.VulkanCapabilities;
import net.vulkanmod.api.config.ConfigAccess;
import net.vulkanmod.api.events.VulkanModEvents;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionLogger;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.nativebackend.NativeBackendAccess;
import net.vulkanmod.api.gpu.GpuResourceAccess;
import net.vulkanmod.api.gpu.CompositorAccess;
import net.vulkanmod.api.rendering.RenderAccess;
import net.vulkanmod.api.resources.ResourceAccess;
import net.vulkanmod.api.vulkan.VulkanAccess;
import net.vulkanmod.internal.device.DeviceRequirementAccessImpl;
import net.vulkanmod.internal.device.DeviceRequirementRegistry;
import net.vulkanmod.internal.gpu.ManagedGpuResourceManager;
import net.vulkanmod.api.scene.SceneAccess;
import net.vulkanmod.api.raytracing.RayTracingAccess;
import net.vulkanmod.api.overlay.OverlayRenderAccess;
import net.vulkanmod.api.terrain.TerrainSurfaceAccess;
import net.vulkanmod.api.shader.ShaderLoaderAccess;
import net.vulkanmod.internal.scene.SceneManager;
import net.vulkanmod.internal.gpu.WorldCompositorManager;
import net.vulkanmod.internal.gpu.RayTracingManager;
import net.vulkanmod.internal.overlay.OverlayManager;
import net.vulkanmod.internal.terrain.TerrainSurfaceManager;

import java.nio.file.Path;

final class DefaultExtensionContextFactory implements ExtensionContextFactory {
    @Override
    public ExtensionContext create(ExtensionMetadata metadata, VulkanModEventsImpl events, Path configDirectory) {
        ExtensionLogger logger = new Log4jExtensionLogger(net.vulkanmod.Initializer.LOGGER);
        VulkanAccess vulkan = new VulkanAccessImpl();
        Path addonConfigDirectory = net.vulkanmod.config.ConfigPaths.addons(configDirectory)
                .resolve(metadata.id()).toAbsolutePath().normalize();
        return new DefaultExtensionContext(
                metadata,
                vulkan,
                new RenderAccessImpl(events.renderHooks()),
                new ResourceAccessImpl(),
                events,
                new CapabilityAccessImpl(vulkan),
                new ConfigAccessImpl(addonConfigDirectory),
                logger,
                new AdvancedVulkanAccessImpl(),
                events.nativeBackend(),
                new DeviceRequirementAccessImpl(metadata.id(), DeviceRequirementRegistry.INSTANCE),
                ManagedGpuResourceManager.productionAccess(metadata.id()),
                OverlayManager.productionAccess(metadata.id()),
                WorldCompositorManager.productionAccess(metadata.id()),
                SceneManager.INSTANCE.access(),
                RayTracingManager.productionAccess(metadata.id()),
                TerrainSurfaceManager.INSTANCE.access(),
                ShaderLoaderManager.productionAccess(metadata.id()));
    }

    private record DefaultExtensionContext(
            ExtensionMetadata metadata,
            VulkanAccess vulkan,
            RenderAccess render,
            ResourceAccess resources,
            VulkanModEvents events,
            CapabilityAccess capabilities,
            ConfigAccess config,
            ExtensionLogger logger,
            net.vulkanmod.api.advanced.AdvancedVulkanAccess advancedVulkan,
            NativeBackendAccess nativeBackend,
            net.vulkanmod.api.device.DeviceRequirementAccess deviceRequirements,
            GpuResourceAccess gpuResources,
            OverlayRenderAccess overlays,
            CompositorAccess compositor,
            SceneAccess scene,
            RayTracingAccess rayTracing,
            TerrainSurfaceAccess terrainSurface,
            ShaderLoaderAccess shaderLoader) implements ExtensionContext {
        @Override
        public net.vulkanmod.api.advanced.AdvancedVulkanAccess advancedVulkan() {
            return advancedVulkan;
        }

        @Override
        public NativeBackendAccess nativeBackend() {
            return nativeBackend;
        }

        @Override
        public net.vulkanmod.api.device.DeviceRequirementAccess deviceRequirements() {
            return deviceRequirements;
        }

        @Override
        public GpuResourceAccess gpuResources() {
            return gpuResources;
        }

        @Override
        public OverlayRenderAccess overlays() {
            return overlays;
        }

        @Override
        public CompositorAccess compositor() {
            return compositor;
        }

        @Override
        public SceneAccess scene() {
            return scene;
        }

        @Override
        public RayTracingAccess rayTracing() {
            return rayTracing;
        }

        @Override
        public TerrainSurfaceAccess terrainSurface() {
            return terrainSurface;
        }

        @Override
        public ShaderLoaderAccess shaderLoader() {
            return shaderLoader;
        }
    }

    private static final class CapabilityAccessImpl implements CapabilityAccess {
        private final VulkanAccess vulkan;

        private CapabilityAccessImpl(VulkanAccess vulkan) {
            this.vulkan = vulkan;
        }

        @Override
        public VulkanCapabilities vulkan() {
            return new VulkanCapabilities() {
                @Override
                public boolean isSupported() {
                    return vulkan.isInitialized();
                }

                @Override
                public boolean isCompatibilityMode() {
                    return vulkan.isCompatibilityMode();
                }
            };
        }
    }

    private record ConfigAccessImpl(Path directory) implements ConfigAccess {
        private ConfigAccessImpl {
            directory = directory.toAbsolutePath().normalize();
        }
    }
}
