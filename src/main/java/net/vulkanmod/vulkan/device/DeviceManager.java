package net.vulkanmod.vulkan.device;

import net.vulkanmod.api.device.DeviceCapability;
import net.vulkanmod.internal.device.DeviceCapabilityFacts;
import net.vulkanmod.internal.device.DeviceRequirementPlan;
import net.vulkanmod.internal.device.DeviceRequirementRegistry;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.Config;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.queue.*;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static java.util.stream.Collectors.toSet;
import static net.vulkanmod.vulkan.queue.Queue.findQueueFamilies;
import static net.vulkanmod.vulkan.util.VUtil.asPointerBuffer;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSurface.*;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK12.VK_API_VERSION_1_2;

public abstract class DeviceManager {
    public static List<Device> availableDevices;
    public static List<Device> suitableDevices;

    public static VkPhysicalDevice physicalDevice;
    public static VkDevice vkDevice;
    private static boolean compressionBCEnabled, compressionETC2Enabled;
    private static boolean fillModeNonSolidEnabled;
    private static boolean depthClampEnabled;
    private static int maxClipDistances;
    private static float pointSizeMin = 1f, pointSizeMax = 1f;

    /** GL_ALIASED_POINT_SIZE_RANGE: the device's pointSizeRange with largePoints enabled, else [1, 1]. */
    public static float pointSizeMin() { return pointSizeMin; }
    public static float pointSizeMax() { return pointSizeMax; }
    /** GL clamps the rasterized point size to the implementation range. */
    public static float clampPointSize(float size) { return Math.max(pointSizeMin, Math.min(pointSizeMax, size)); }

    /** Actual successfully-created logical-device features, not physical support guesses. */
    public static boolean fillModeNonSolidEnabled() { return vkDevice != null && fillModeNonSolidEnabled; }
    /** GL_DEPTH_CLAMP is applied only when the logical device enabled depthClamp. */
    public static boolean depthClampEnabled() { return vkDevice != null && depthClampEnabled; }
    /** GL_MAX_CLIP_DISTANCES: min(8, maxClipDistances) with shaderClipDistance enabled, else 0. */
    public static int maxClipDistances() { return vkDevice != null ? maxClipDistances : 0; }
    public static boolean textureCompressionBCEnabled() { return vkDevice != null && compressionBCEnabled; }
    public static boolean textureCompressionETC2Enabled() { return vkDevice != null && compressionETC2Enabled; }

    public static Device device;

    public static VkPhysicalDeviceProperties deviceProperties;
    public static VkPhysicalDeviceMemoryProperties memoryProperties;

    public static SurfaceProperties surfaceProperties;

    static GraphicsQueue graphicsQueue;
    static PresentQueue presentQueue;
    static TransferQueue transferQueue;
    static ComputeQueue computeQueue;

    public static void init(VkInstance instance) {
        try {
            DeviceRequirementRegistry.INSTANCE.seal();
            Initializer.LOGGER.debug("DeviceManager: getSuitableDevices");
            DeviceManager.getSuitableDevices(instance);
            Initializer.LOGGER.debug("DeviceManager: pickPhysicalDevice");
            DeviceManager.pickPhysicalDevice();
            DeviceCapabilityFacts capabilityFacts = DeviceRequirementRegistry.INSTANCE.hasRequirements()
                    ? DeviceCapabilityDiscovery.query(device)
                    : DeviceCapabilityFacts.unknown();
            DeviceRequirementRegistry.INSTANCE.resolve(capabilityFacts);
            Initializer.LOGGER.debug("DeviceManager: createLogicalDevice");
            DeviceManager.createLogicalDevice();
            DeviceRequirementRegistry.INSTANCE.publishLogicalDevice();
            Initializer.LOGGER.info("DeviceManager: init complete");
        } catch (Throwable t) {
            DeviceRequirementRegistry.INSTANCE.fail(t.getMessage() == null
                    ? "Logical-device initialization failed"
                    : t.getMessage());
            Initializer.LOGGER.info(getAvailableDevicesInfo());
            Initializer.LOGGER.error("DeviceManager: init failed", t);
            throw new RuntimeException(t);
        }
    }

    static List<Device> getAvailableDevices(VkInstance instance) {
        try (MemoryStack stack = stackPush()) {
            List<Device> devices = new ObjectArrayList<>();

            IntBuffer deviceCount = stack.ints(0);

            Initializer.LOGGER.debug("DeviceManager: enumerate physical devices count");
            int countResult = vkEnumeratePhysicalDevices(instance, deviceCount, null);
            Vulkan.checkResult(countResult, "Failed to enumerate physical device count");
            Initializer.LOGGER.debug("DeviceManager: physical device count={}", deviceCount.get(0));

            if (deviceCount.get(0) == 0) {
                return List.of();
            }

            PointerBuffer ppPhysicalDevices = stack.mallocPointer(deviceCount.get(0));
            Initializer.LOGGER.debug("DeviceManager: enumerate physical devices handles");
            int enumerateResult = vkEnumeratePhysicalDevices(instance, deviceCount, ppPhysicalDevices);
            Vulkan.checkResult(enumerateResult, "Failed to enumerate physical devices");
            Initializer.LOGGER.debug("DeviceManager: enumerated {} physical device handles", ppPhysicalDevices.capacity());

            VkPhysicalDevice currentDevice;

            for (int i = 0; i < ppPhysicalDevices.capacity(); i++) {
                Initializer.LOGGER.debug("DeviceManager: wrap physical device index={}", i);
                currentDevice = new VkPhysicalDevice(ppPhysicalDevices.get(i), instance);

                Initializer.LOGGER.debug("DeviceManager: inspect physical device index={}", i);
                Device device = new Device(currentDevice);
                devices.add(device);
                Initializer.LOGGER.debug("DeviceManager: discovered device '{}' (vendor={})", device.deviceName, device.vendorIdString);
            }

            return devices;
        }
    }

    static void getSuitableDevices(VkInstance instance) {
        availableDevices = getAvailableDevices(instance);

        List<Device> devices = new ObjectArrayList<>();
        for (Device device : availableDevices) {
            if (isDeviceSuitable(device.physicalDevice)) {
                devices.add(device);
            }
        }

        suitableDevices = devices;
    }

    public static void pickPhysicalDevice() {
        try (MemoryStack stack = stackPush()) {
            Config config = Initializer.CONFIG != null ? Initializer.CONFIG : new Config();

            int deviceIdx = config.device;
            if (deviceIdx >= 0 && deviceIdx < suitableDevices.size())
                DeviceManager.device = suitableDevices.get(deviceIdx);
            else {
                DeviceManager.device = autoPickDevice();
                if (Initializer.CONFIG != null) {
                    Initializer.CONFIG.device = -1;
                }
            }

            physicalDevice = DeviceManager.device.physicalDevice;

            // Get device properties
            deviceProperties = device.properties;

            memoryProperties = VkPhysicalDeviceMemoryProperties.malloc();
            vkGetPhysicalDeviceMemoryProperties(physicalDevice, memoryProperties);

            surfaceProperties = querySurfaceProperties(physicalDevice, stack);
        }
    }

    static Device autoPickDevice() {
        ArrayList<Device> integratedGPUs = new ArrayList<>();
        ArrayList<Device> otherDevices = new ArrayList<>();

        boolean flag = false;

        Device currentDevice = null;
        for (Device device : suitableDevices) {
            currentDevice = device;

            int deviceType = device.properties.deviceType();
            if (deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU) {
                flag = true;
                break;
            } else if (deviceType == VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU)
                integratedGPUs.add(device);
            else
                otherDevices.add(device);
        }

        if (!flag) {
            if (!integratedGPUs.isEmpty())
                currentDevice = integratedGPUs.get(0);
            else if (!otherDevices.isEmpty())
                currentDevice = otherDevices.get(0);
            else {
                throw new IllegalStateException("Failed to find a suitable GPU");
            }
        }

        return currentDevice;
    }

    /** Query features actually enabled on the logical device (GL query objects). */
    public static boolean occlusionQueryPreciseEnabled, pipelineStatisticsQueryEnabled, hostQueryResetEnabled;
    /** GL_MAX_DUAL_SOURCE_DRAW_BUFFERS: 0 unless dualSrcBlend is enabled, else maxFragmentDualSrcAttachments. */
    public static int dualSourceDrawBuffers;
    /** timestampValidBits of the graphics queue family; 0 means timestamps are unsupported there. */
    public static int graphicsTimestampValidBits;

    private static boolean supportsHostQueryReset(MemoryStack stack) {
        if (Vulkan.isCompatibilityInstanceMode()) return false;
        int api = device.properties.apiVersion();
        if (VK_VERSION_MAJOR(api) == 1 && VK_VERSION_MINOR(api) < 2) return false;
        VkPhysicalDeviceVulkan12Features features12 = VkPhysicalDeviceVulkan12Features.calloc(stack).sType$Default();
        VkPhysicalDeviceFeatures2 features = VkPhysicalDeviceFeatures2.calloc(stack).sType$Default();
        features.pNext(features12.address());
        org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceFeatures2(physicalDevice, features);
        return features12.hostQueryReset();
    }

    private static int timestampValidBits(MemoryStack stack, int family) {
        var count = stack.mallocInt(1);
        vkGetPhysicalDeviceQueueFamilyProperties(physicalDevice, count, null);
        var properties = org.lwjgl.vulkan.VkQueueFamilyProperties.malloc(count.get(0), stack);
        vkGetPhysicalDeviceQueueFamilyProperties(physicalDevice, count, properties);
        return family >= 0 && family < properties.capacity() ? properties.get(family).timestampValidBits() : 0;
    }

    public static void createLogicalDevice() {
        compressionBCEnabled = compressionETC2Enabled = fillModeNonSolidEnabled = depthClampEnabled = false;
        maxClipDistances = 0;
        pointSizeMin = pointSizeMax = 1f;
        occlusionQueryPreciseEnabled = pipelineStatisticsQueryEnabled = hostQueryResetEnabled = false;
        dualSourceDrawBuffers = 0;
        graphicsTimestampValidBits = 0;
        try (MemoryStack stack = stackPush()) {

            DeviceRequirementPlan requirementPlan = DeviceRequirementRegistry.INSTANCE.plan();

            net.vulkanmod.vulkan.queue.Queue.QueueFamilyIndices indices = findQueueFamilies(physicalDevice);

            int[] uniqueQueueFamilies = indices.unique();

            VkDeviceQueueCreateInfo.Buffer queueCreateInfos = VkDeviceQueueCreateInfo.calloc(uniqueQueueFamilies.length, stack);

            for (int i = 0; i < uniqueQueueFamilies.length; i++) {
                VkDeviceQueueCreateInfo queueCreateInfo = queueCreateInfos.get(i);
                queueCreateInfo.sType(VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO);
                queueCreateInfo.queueFamilyIndex(uniqueQueueFamilies[i]);
                queueCreateInfo.pQueuePriorities(stack.floats(1.0f));
            }

            VkPhysicalDeviceVulkan11Features deviceVulkan11Features = VkPhysicalDeviceVulkan11Features.calloc(stack);
            deviceVulkan11Features.sType$Default();
            deviceVulkan11Features.shaderDrawParameters(device.isDrawIndirectSupported());

            long featureChainTail = deviceVulkan11Features.address();
            VkPhysicalDeviceVulkan12Features deviceVulkan12Features = null;
            VkPhysicalDeviceAccelerationStructureFeaturesKHR accelerationStructureFeatures = null;
            VkPhysicalDeviceRayQueryFeaturesKHR rayQueryFeatures = null;
            VkPhysicalDeviceRayTracingPipelineFeaturesKHR rayTracingPipelineFeatures = null;
            Set<String> availableExtensions = Vulkan.isCompatibilityInstanceMode()
                    ? Set.of() : extensionNames(stack, physicalDevice);
            Set<String> diagnosticExtensions = diagnosticExtensions(availableExtensions);

            if (requirementPlan.enables(DeviceCapability.BUFFER_DEVICE_ADDRESS)) {
                deviceVulkan12Features = VkPhysicalDeviceVulkan12Features.calloc(stack);
                deviceVulkan12Features.sType$Default();
                deviceVulkan12Features.bufferDeviceAddress(true);
                deviceVulkan11Features.pNext(deviceVulkan12Features.address());
                featureChainTail = deviceVulkan12Features.address();
            }

            // GL query objects reset Vulkan query slots from the host (no reset inside a render pass).
            boolean hostQueryReset = supportsHostQueryReset(stack);
            if (hostQueryReset) {
                if (deviceVulkan12Features == null) {
                    deviceVulkan12Features = VkPhysicalDeviceVulkan12Features.calloc(stack);
                    deviceVulkan12Features.sType$Default();
                    deviceVulkan11Features.pNext(deviceVulkan12Features.address());
                    featureChainTail = deviceVulkan12Features.address();
                }
                deviceVulkan12Features.hostQueryReset(true);
            }

            if (requirementPlan.enables(DeviceCapability.ACCELERATION_STRUCTURE)) {
                accelerationStructureFeatures = VkPhysicalDeviceAccelerationStructureFeaturesKHR.calloc(stack);
                accelerationStructureFeatures.sType$Default();
                accelerationStructureFeatures.accelerationStructure(true);
                org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(
                        featureChainTail, accelerationStructureFeatures.address());
                featureChainTail = accelerationStructureFeatures.address();
            }

            if (requirementPlan.enables(DeviceCapability.RAY_QUERY)) {
                rayQueryFeatures = VkPhysicalDeviceRayQueryFeaturesKHR.calloc(stack);
                rayQueryFeatures.sType$Default();
                rayQueryFeatures.rayQuery(true);
                org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(
                        featureChainTail, rayQueryFeatures.address());
                featureChainTail = rayQueryFeatures.address();
            }

            if (requirementPlan.enables(DeviceCapability.RAY_TRACING_PIPELINE)) {
                rayTracingPipelineFeatures = VkPhysicalDeviceRayTracingPipelineFeaturesKHR.calloc(stack);
                rayTracingPipelineFeatures.sType$Default();
                rayTracingPipelineFeatures.rayTracingPipeline(true);
                org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(
                        featureChainTail, rayTracingPipelineFeatures.address());
                featureChainTail = rayTracingPipelineFeatures.address();
            }

            VkPhysicalDeviceDiagnosticsConfigFeaturesNV diagnosticsConfigFeatures = null;
            if (diagnosticExtensions.contains(NVDeviceDiagnosticsConfig.VK_NV_DEVICE_DIAGNOSTICS_CONFIG_EXTENSION_NAME)) {
                diagnosticsConfigFeatures = VkPhysicalDeviceDiagnosticsConfigFeaturesNV.calloc(stack)
                        .sType$Default().diagnosticsConfig(true);
                org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(
                        featureChainTail, diagnosticsConfigFeatures.address());
                featureChainTail = diagnosticsConfigFeatures.address();
            }

            VkPhysicalDeviceFeatures2 deviceFeatures = VkPhysicalDeviceFeatures2.calloc(stack);
            deviceFeatures.sType$Default();
            deviceFeatures.features().samplerAnisotropy(device.availableFeatures.features().samplerAnisotropy());
            // Format-property support is insufficient unless compression was
            // actually enabled on the logical device. Never request absent features.
            deviceFeatures.features().textureCompressionBC(device.availableFeatures.features().textureCompressionBC());
            deviceFeatures.features().textureCompressionETC2(device.availableFeatures.features().textureCompressionETC2());
            deviceFeatures.features().logicOp(device.availableFeatures.features().logicOp());
            // GL occlusion (exact SAMPLES_PASSED) and PRIMITIVES_GENERATED queries.
            deviceFeatures.features().occlusionQueryPrecise(device.availableFeatures.features().occlusionQueryPrecise());
            deviceFeatures.features().pipelineStatisticsQuery(device.availableFeatures.features().pipelineStatisticsQuery());
            deviceFeatures.features().dualSrcBlend(device.availableFeatures.features().dualSrcBlend());
            deviceFeatures.features().fillModeNonSolid(device.availableFeatures.features().fillModeNonSolid());
            // GL point sizes other than 1.0 (glPointSize / gl_PointSize).
            deviceFeatures.features().largePoints(device.availableFeatures.features().largePoints());
            // gl_SampleID: blits between multisample images, GL_ARB_sample_shading.
            deviceFeatures.features().sampleRateShading(device.availableFeatures.features().sampleRateShading());
            // GL 3.2 GL_DEPTH_CLAMP and GL 3.0 gl_ClipDistance.
            deviceFeatures.features().depthClamp(device.availableFeatures.features().depthClamp());
            deviceFeatures.features().shaderClipDistance(device.availableFeatures.features().shaderClipDistance());
            deviceFeatures.features().shaderStorageImageExtendedFormats(
                    device.availableFeatures.features().shaderStorageImageExtendedFormats());
            deviceFeatures.features().geometryShader(device.availableFeatures.features().geometryShader());
            boolean geometryPointSize = device.availableFeatures.features().shaderTessellationAndGeometryPointSize();
            deviceFeatures.features().shaderTessellationAndGeometryPointSize(geometryPointSize);
            net.vulkanmod.integration.opengl.shader.GlShaderSpecialization.setGeometryPointSize(geometryPointSize);
            deviceFeatures.features().tessellationShader(device.availableFeatures.features().tessellationShader());
            // Preserve independent per-attachment blend state whenever the
            // selected device exposes it instead of silently disabling it.
            deviceFeatures.features().independentBlend(device.availableFeatures.features().independentBlend());
            // Preserve writable image/SSBO stores in geometry-stage programs
            // when the selected device exposes the feature; otherwise Vulkan
            // requires every such resource to be NonWritable.
            deviceFeatures.features().vertexPipelineStoresAndAtomics(
                    device.availableFeatures.features().vertexPipelineStoresAndAtomics());

            boolean indirectDrawEnabled = device.isDrawIndirectSupported();
            deviceFeatures.features().multiDrawIndirect(indirectDrawEnabled);
            // Terrain commands carry the section offset in firstInstance.
            deviceFeatures.features().drawIndirectFirstInstance(indirectDrawEnabled);

            if (!indirectDrawEnabled && Initializer.CONFIG != null && Initializer.CONFIG.indirectDraw) {
                Initializer.LOGGER.warn("Disabling indirect draw because the selected Vulkan device does not support it.");
                Initializer.CONFIG.indirectDraw = false;
            }

            // Must not set line width to anything other than 1.0 if this is not supported
            if (device.availableFeatures.features().wideLines()) {
                deviceFeatures.features().wideLines(true);
                VRenderSystem.canSetLineWidth = true;
            }

            VkDeviceCreateInfo createInfo = VkDeviceCreateInfo.calloc(stack);
            createInfo.sType$Default();
            createInfo.sType(VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO);
            createInfo.pQueueCreateInfos(queueCreateInfos);
            // Put the complete feature chain behind VkPhysicalDeviceFeatures2.
            // Use the raw address setter below: the LWJGL object overload
            // rewrites the nested pNext field while prepending and silently
            // disconnects the feature chain from VkDeviceCreateInfo.
            deviceFeatures.pNext(deviceVulkan11Features.address());
            createInfo.pEnabledFeatures(null);
            VkDeviceDiagnosticsConfigCreateInfoNV diagnosticsConfigCreateInfo = null;
            if (diagnosticExtensions.contains(NVDeviceDiagnosticsConfig.VK_NV_DEVICE_DIAGNOSTICS_CONFIG_EXTENSION_NAME)) {
                diagnosticsConfigCreateInfo = VkDeviceDiagnosticsConfigCreateInfoNV.calloc(stack).sType$Default()
                        .flags(NVDeviceDiagnosticsConfig.VK_DEVICE_DIAGNOSTICS_CONFIG_ENABLE_SHADER_DEBUG_INFO_BIT_NV
                                | NVDeviceDiagnosticsConfig.VK_DEVICE_DIAGNOSTICS_CONFIG_ENABLE_RESOURCE_TRACKING_BIT_NV
                                | NVDeviceDiagnosticsConfig.VK_DEVICE_DIAGNOSTICS_CONFIG_ENABLE_AUTOMATIC_CHECKPOINTS_BIT_NV)
                        .pNext(deviceFeatures.address());
                // The LWJGL struct overload rewrites the value's pNext field
                // while prepending it.  Use the raw address setter here so
                // the feature-chain link already stored in diagnosticsConfig
                // remains intact.
                createInfo.pNext(diagnosticsConfigCreateInfo.address());
            } else {
                // Likewise, preserve VkPhysicalDeviceFeatures2.pNext.  The
                // object overload would replace it with createInfo.pNext().
                createInfo.pNext(deviceFeatures.address());
            }

            if (Vulkan.DYNAMIC_RENDERING) {
                VkPhysicalDeviceDynamicRenderingFeaturesKHR dynamicRenderingFeaturesKHR = VkPhysicalDeviceDynamicRenderingFeaturesKHR.calloc(stack);
                dynamicRenderingFeaturesKHR.sType$Default();
                dynamicRenderingFeaturesKHR.dynamicRendering(true);

                org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(
                        featureChainTail, dynamicRenderingFeaturesKHR.address());
                featureChainTail = dynamicRenderingFeaturesKHR.address();

//                //Vulkan 1.3 dynamic rendering
//                VkPhysicalDeviceVulkan13Features deviceVulkan13Features = VkPhysicalDeviceVulkan13Features.calloc(stack);
//                deviceVulkan13Features.sType$Default();
//                if(!deviceInfo.availableFeatures13.dynamicRendering())
//                    throw new RuntimeException("Device does not support dynamic rendering feature.");
//
//                deviceVulkan13Features.dynamicRendering(true);
//                createInfo.pNext(deviceVulkan13Features);
//                deviceVulkan13Features.pNext(deviceVulkan11Features.address());
            }

            // GL clip space keeps z in [-w, w]; Vulkan keeps [0, w]. Matrices built by
            // GL callers (vanilla, mods, raw GL) therefore lose everything nearer than
            // the GL midpoint. Depth clip control makes the pipelines use GL's range.
            boolean depthClipControl = supportsDepthClipControl(physicalDevice, stack, availableExtensions);
            if (depthClipControl) {
                VkPhysicalDeviceDepthClipControlFeaturesEXT clipControlFeatures =
                        VkPhysicalDeviceDepthClipControlFeaturesEXT.calloc(stack).sType$Default().depthClipControl(true);
                org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(featureChainTail, clipControlFeatures.address());
                featureChainTail = clipControlFeatures.address();
            }

            // GL's default provoking vertex is the last one; Vulkan's is the first. flat varyings need GL's choice.
            boolean provokingVertex = supportsProvokingVertexLast(physicalDevice, stack, availableExtensions);
            if (provokingVertex) {
                VkPhysicalDeviceProvokingVertexFeaturesEXT provokingFeatures =
                        VkPhysicalDeviceProvokingVertexFeaturesEXT.calloc(stack).sType$Default().provokingVertexLast(true);
                org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(featureChainTail, provokingFeatures.address());
                featureChainTail = provokingFeatures.address();
            }

            // GL 3.0 transform feedback (GlTransformFeedback).
            boolean transformFeedback = supportsTransformFeedback(physicalDevice, stack, availableExtensions);
            if (transformFeedback) {
                VkPhysicalDeviceTransformFeedbackFeaturesEXT feedbackFeatures =
                        VkPhysicalDeviceTransformFeedbackFeaturesEXT.calloc(stack).sType$Default().transformFeedback(true);
                org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(featureChainTail, feedbackFeatures.address());
                featureChainTail = feedbackFeatures.address();
            }

            Set<String> enabledExtensions = new LinkedHashSet<>(
                    requirementPlan.mergeExtensions(Vulkan.REQUIRED_EXTENSION));
            enabledExtensions.addAll(diagnosticExtensions);
            if (depthClipControl) {
                enabledExtensions.add(EXTDepthClipControl.VK_EXT_DEPTH_CLIP_CONTROL_EXTENSION_NAME);
            }
            if (transformFeedback) {
                enabledExtensions.add(EXTTransformFeedback.VK_EXT_TRANSFORM_FEEDBACK_EXTENSION_NAME);
            }
            if (provokingVertex) {
                enabledExtensions.add(EXTProvokingVertex.VK_EXT_PROVOKING_VERTEX_EXTENSION_NAME);
            }
            createInfo.ppEnabledExtensionNames(asPointerBuffer(enabledExtensions));

//            Configuration.DEBUG_FUNCTIONS.set(true);

            // Validation layers are instance layers. Vulkan 1.0+ rejects
            // enabling them again on VkDeviceCreateInfo; the instance created
            // by Vulkan owns the VK_LAYER_KHRONOS_validation messenger.
            createInfo.ppEnabledLayerNames(null);

            PointerBuffer pDevice = stack.pointers(VK_NULL_HANDLE);

            int res = vkCreateDevice(physicalDevice, createInfo, null, pDevice);
            Vulkan.checkResult(res, "Failed to create logical device");

            vkDevice = new VkDevice(pDevice.get(0), physicalDevice, createInfo, VK_API_VERSION_1_2);

            graphicsQueue = new GraphicsQueue(stack, indices.graphicsFamily);
            transferQueue = new TransferQueue(stack, indices.transferFamily);
            presentQueue = new PresentQueue(stack, indices.presentFamily);
            computeQueue = new ComputeQueue(stack, indices.computeFamily);
            compressionBCEnabled = deviceFeatures.features().textureCompressionBC();
            compressionETC2Enabled = deviceFeatures.features().textureCompressionETC2();
            fillModeNonSolidEnabled = deviceFeatures.features().fillModeNonSolid();
            depthClampEnabled = deviceFeatures.features().depthClamp();
            if (deviceFeatures.features().largePoints() && deviceProperties != null) {
                java.nio.FloatBuffer range = deviceProperties.limits().pointSizeRange();
                pointSizeMin = Math.min(1f, range.get(0));
                pointSizeMax = Math.max(1f, range.get(1));
            }
            maxClipDistances = deviceFeatures.features().shaderClipDistance() && deviceProperties != null
                    ? Math.min(net.vulkanmod.integration.opengl.GlSmallState.MAX_CLIP_DISTANCES,
                    deviceProperties.limits().maxClipDistances()) : 0;
            net.vulkanmod.integration.opengl.shader.GlShaderSpecialization.setMaxClipDistances(maxClipDistances);
            occlusionQueryPreciseEnabled = deviceFeatures.features().occlusionQueryPrecise();
            pipelineStatisticsQueryEnabled = deviceFeatures.features().pipelineStatisticsQuery();
            dualSourceDrawBuffers = deviceFeatures.features().dualSrcBlend() && deviceProperties != null
                    ? Math.max(0, deviceProperties.limits().maxFragmentDualSrcAttachments()) : 0;
            hostQueryResetEnabled = hostQueryReset;
            graphicsTimestampValidBits = timestampValidBits(stack, indices.graphicsFamily);
            VRenderSystem.getCompatState().configureDrawBufferLimit(Math.min(
                    net.vulkanmod.integration.opengl.GlCompatState.MAX_DRAW_BUFFERS,
                    deviceProperties.limits().maxColorAttachments()));
        }
    }

    /** True after device creation when pipelines may select GL's last-vertex provoking convention. */
    public static boolean provokingVertexLastEnabled;

    private static boolean supportsProvokingVertexLast(VkPhysicalDevice physicalDevice, MemoryStack stack, Set<String> extensions) {
        provokingVertexLastEnabled = false;
        if (Vulkan.isCompatibilityInstanceMode()) return false;
        if (!extensions.contains(EXTProvokingVertex.VK_EXT_PROVOKING_VERTEX_EXTENSION_NAME)) {
            Initializer.LOGGER.warn("VK_EXT_provoking_vertex unavailable: GL flat varyings use the first vertex.");
            return false;
        }
        VkPhysicalDeviceProvokingVertexFeaturesEXT query = VkPhysicalDeviceProvokingVertexFeaturesEXT.calloc(stack).sType$Default();
        VkPhysicalDeviceFeatures2 features = VkPhysicalDeviceFeatures2.calloc(stack).sType$Default();
        features.pNext(query.address());
        VK11.vkGetPhysicalDeviceFeatures2(physicalDevice, features);
        provokingVertexLastEnabled = query.provokingVertexLast();
        return provokingVertexLastEnabled;
    }

    /** True after device creation when vertex shaders may capture their outputs (GL transform feedback). */
    public static boolean transformFeedbackEnabled;

    private static boolean supportsTransformFeedback(VkPhysicalDevice physicalDevice, MemoryStack stack, Set<String> extensions) {
        transformFeedbackEnabled = false;
        if (Vulkan.isCompatibilityInstanceMode()) return false;
        if (!extensions.contains(EXTTransformFeedback.VK_EXT_TRANSFORM_FEEDBACK_EXTENSION_NAME)) {
            Initializer.LOGGER.warn("VK_EXT_transform_feedback unavailable: GL transform feedback is not supported.");
            return false;
        }
        VkPhysicalDeviceTransformFeedbackFeaturesEXT query = VkPhysicalDeviceTransformFeedbackFeaturesEXT.calloc(stack).sType$Default();
        VkPhysicalDeviceFeatures2 features = VkPhysicalDeviceFeatures2.calloc(stack).sType$Default();
        features.pNext(query.address());
        VK11.vkGetPhysicalDeviceFeatures2(physicalDevice, features);
        transformFeedbackEnabled = query.transformFeedback();
        return transformFeedbackEnabled;
    }

    public static boolean sampleRateShadingEnabled() {
        return device != null && device.availableFeatures.features().sampleRateShading();
    }

    /** Whether pipelines may have a geometry stage; the feature is enabled wherever the device has it. */
    public static boolean geometryShaderEnabled() {
        return device != null && device.availableFeatures.features().geometryShader();
    }

    /** True after device creation when pipelines may request GL's [-1, 1] clip-space depth. */
    public static boolean depthClipControlEnabled;

    private static boolean supportsDepthClipControl(VkPhysicalDevice physicalDevice, MemoryStack stack, Set<String> extensions) {
        depthClipControlEnabled = false;
        if (Vulkan.isCompatibilityInstanceMode()) return false;
        if (!extensions.contains(EXTDepthClipControl.VK_EXT_DEPTH_CLIP_CONTROL_EXTENSION_NAME)) {
            Initializer.LOGGER.warn("VK_EXT_depth_clip_control unavailable: GL clip-space depth below 0 will be clipped.");
            return false;
        }
        VkPhysicalDeviceDepthClipControlFeaturesEXT query = VkPhysicalDeviceDepthClipControlFeaturesEXT.calloc(stack).sType$Default();
        VkPhysicalDeviceFeatures2 features = VkPhysicalDeviceFeatures2.calloc(stack).sType$Default();
        features.pNext(query.address());
        VK11.vkGetPhysicalDeviceFeatures2(physicalDevice, features);
        depthClipControlEnabled = query.depthClipControl();
        return depthClipControlEnabled;
    }

    private static boolean isDeviceSuitable(VkPhysicalDevice device) {
        try (MemoryStack stack = stackPush()) {
            Initializer.LOGGER.debug("DeviceManager: isDeviceSuitable start");
            Queue.QueueFamilyIndices indices = findQueueFamilies(device);
            Initializer.LOGGER.debug(
                    "DeviceManager: queue families graphics={}, present={}, transfer={}, compute={}",
                    indices.graphicsFamily, indices.presentFamily, indices.transferFamily, indices.computeFamily
            );

            Initializer.LOGGER.debug("DeviceManager: enumerate device extensions");
            boolean extensionsSupported;
            if (Vulkan.isCompatibilityInstanceMode()) {
                Initializer.LOGGER.warn("DeviceManager: skipping device extension enumeration in compatibility instance mode");
                extensionsSupported = true;
            } else {
                extensionsSupported = extensionNames(stack, device).containsAll(Vulkan.REQUIRED_EXTENSION);
            }
            Initializer.LOGGER.debug("DeviceManager: extensionsSupported={}", extensionsSupported);

            boolean swapChainAdequate = false;

            if (extensionsSupported) {
                Initializer.LOGGER.debug("DeviceManager: query surface properties");
                SurfaceProperties surfaceProperties = querySurfaceProperties(device, stack);
                swapChainAdequate = surfaceProperties.formats.hasRemaining() && surfaceProperties.presentModes.hasRemaining();
                Initializer.LOGGER.debug(
                        "DeviceManager: surface formats remaining={}, present modes remaining={}",
                        surfaceProperties.formats.remaining(),
                        surfaceProperties.presentModes.remaining()
                );
            }

            Initializer.LOGGER.debug("DeviceManager: isDeviceSuitable result={}", indices.isSuitable() && extensionsSupported && swapChainAdequate);
            return indices.isSuitable() && extensionsSupported && swapChainAdequate;
        }
    }

    static Set<String> extensionNames(MemoryStack stack, VkPhysicalDevice device) {
        IntBuffer extensionCount = stack.ints(0);
        Initializer.LOGGER.debug("DeviceManager: enumerate device extensions count");
        int countResult = vkEnumerateDeviceExtensionProperties(device, (String) null, extensionCount, null);
        Initializer.LOGGER.debug(
                "DeviceManager: enumerate device extensions count result={} count={}",
                countResult,
                extensionCount.get(0)
        );
        Vulkan.checkResult(countResult, "Failed to enumerate device extension count");

        if (extensionCount.get(0) == 0) return Set.of();

        // Driver-sized extension tables can exceed the entire LWJGL thread stack.
        // Copy the names before freeing the native table, including on query failure.
        try (var properties = VkExtensionProperties.malloc(extensionCount.get(0))) {
            int result = vkEnumerateDeviceExtensionProperties(device, (String) null, extensionCount, properties);
            Vulkan.checkResult(result, "Failed to enumerate device extensions");
            properties.limit(extensionCount.get(0));
            return properties.stream().map(VkExtensionProperties::extensionNameString).collect(toSet());
        }
    }

    private static Set<String> diagnosticExtensions(Set<String> available) {
        if (!Boolean.getBoolean("vulkanmod.rt.diagnostics") || Vulkan.isCompatibilityInstanceMode()) {
            return Set.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (String name : available) {
            if (name.equals(NVDeviceDiagnosticCheckpoints.VK_NV_DEVICE_DIAGNOSTIC_CHECKPOINTS_EXTENSION_NAME)
                    || name.equals(NVDeviceDiagnosticsConfig.VK_NV_DEVICE_DIAGNOSTICS_CONFIG_EXTENSION_NAME)) {
                names.add(name);
            }
        }
        Initializer.LOGGER.info("[RT_DIAGNOSTICS_EXTENSIONS] checkpoints={} config={}",
                names.contains(NVDeviceDiagnosticCheckpoints.VK_NV_DEVICE_DIAGNOSTIC_CHECKPOINTS_EXTENSION_NAME),
                names.contains(NVDeviceDiagnosticsConfig.VK_NV_DEVICE_DIAGNOSTICS_CONFIG_EXTENSION_NAME));
        return names;
    }

    // Use the optimal most performant depth format for the specific GPU
    // Nvidia performs best with 24 bit depth, while AMD is most performant with 32-bit float
    public static int findDepthFormat(boolean use24BitsDepthFormat) {
        int[] formats = use24BitsDepthFormat ? new int[]
                {VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_X8_D24_UNORM_PACK32, VK_FORMAT_D32_SFLOAT, VK_FORMAT_D32_SFLOAT_S8_UINT}
                : new int[]{VK_FORMAT_D32_SFLOAT, VK_FORMAT_D32_SFLOAT_S8_UINT};

        return findSupportedFormat(
                VK_IMAGE_TILING_OPTIMAL,
                VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT,
                formats);
    }

    private static int findSupportedFormat(int tiling, int features, int... formatCandidates) {
        try (MemoryStack stack = stackPush()) {

            VkFormatProperties props = VkFormatProperties.calloc(stack);

            for (int format : formatCandidates) {

                vkGetPhysicalDeviceFormatProperties(physicalDevice, format, props);

                if (tiling == VK_IMAGE_TILING_LINEAR && (props.linearTilingFeatures() & features) == features) {
                    return format;
                } else if (tiling == VK_IMAGE_TILING_OPTIMAL && (props.optimalTilingFeatures() & features) == features) {
                    return format;
                }

            }
        }

        throw new RuntimeException("Failed to find supported format");
    }

    public static String getAvailableDevicesInfo() {
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("\n");

        if (availableDevices == null) {
            stringBuilder.append("\tDevice Manager not initialized");
            return stringBuilder.toString();
        }

        if (availableDevices.isEmpty()) {
            stringBuilder.append("\tNo available device found");
        }

        for (Device device : availableDevices) {
            stringBuilder.append("\tDevice: %s\n".formatted(device.deviceName));

            stringBuilder.append("\t\tVulkan Version: %s\n".formatted(device.vkVersion));

            stringBuilder.append("\t\t");
            if (Vulkan.isCompatibilityInstanceMode()) {
                stringBuilder.append("Device extension check skipped in compatibility instance mode\n");
            } else {
                var unsupportedExtensions = device.getUnsupportedExtensions(Vulkan.REQUIRED_EXTENSION);
                if (unsupportedExtensions.isEmpty()) {
                    stringBuilder.append("All required extensions are supported\n");
                } else {
                    stringBuilder.append("Unsupported extension: %s\n".formatted(unsupportedExtensions));
                }
            }
        }

        return stringBuilder.toString();
    }

    public static void destroy() {
        compressionBCEnabled = compressionETC2Enabled = fillModeNonSolidEnabled = depthClampEnabled = false;
        maxClipDistances = 0;
        graphicsQueue.cleanUp();
        transferQueue.cleanUp();
        computeQueue.cleanUp();

        vkDestroyDevice(vkDevice, null);
        DeviceRequirementRegistry.INSTANCE.shutdown();
    }

    public static GraphicsQueue getGraphicsQueue() {
        return graphicsQueue;
    }

    public static PresentQueue getPresentQueue() {
        return presentQueue;
    }

    public static TransferQueue getTransferQueue() {
        return transferQueue;
    }

    public static ComputeQueue getComputeQueue() {
        return computeQueue;
    }

    public static SurfaceProperties querySurfaceProperties(VkPhysicalDevice device, MemoryStack stack) {

        long surface = Vulkan.getSurface();
        SurfaceProperties details = new SurfaceProperties();

        Initializer.LOGGER.debug("DeviceManager: querySurfaceProperties capabilities");
        details.capabilities = VkSurfaceCapabilitiesKHR.malloc(stack);
        int capabilitiesResult = vkGetPhysicalDeviceSurfaceCapabilitiesKHR(device, surface, details.capabilities);
        Initializer.LOGGER.debug("DeviceManager: surface capabilities result={}", capabilitiesResult);
        Vulkan.checkResult(capabilitiesResult, "Failed to get physical device surface capabilities");

        IntBuffer count = stack.ints(0);

        Initializer.LOGGER.debug("DeviceManager: querySurfaceProperties formats count");
        int formatCountResult = vkGetPhysicalDeviceSurfaceFormatsKHR(device, surface, count, null);
        Initializer.LOGGER.debug(
                "DeviceManager: surface format count result={} count={}",
                formatCountResult,
                count.get(0)
        );
        Vulkan.checkResult(formatCountResult, "Failed to get physical device surface format count");
        Initializer.LOGGER.debug("DeviceManager: surface format count={}", count.get(0));

        if (count.get(0) != 0) {
            details.formats = VkSurfaceFormatKHR.malloc(count.get(0), stack);
            int formatsResult = vkGetPhysicalDeviceSurfaceFormatsKHR(device, surface, count, details.formats);
            Initializer.LOGGER.debug(
                    "DeviceManager: surface formats result={} count={}",
                    formatsResult,
                    count.get(0)
            );
            Vulkan.checkResult(formatsResult, "Failed to get physical device surface formats");
        }

        Initializer.LOGGER.debug("DeviceManager: querySurfaceProperties present mode count");
        int presentModeCountResult = vkGetPhysicalDeviceSurfacePresentModesKHR(device, surface, count, null);
        Initializer.LOGGER.debug(
                "DeviceManager: present mode count result={} count={}",
                presentModeCountResult,
                count.get(0)
        );
        Vulkan.checkResult(presentModeCountResult, "Failed to get physical device present mode count");
        Initializer.LOGGER.debug("DeviceManager: present mode count={}", count.get(0));

        if (count.get(0) != 0) {
            details.presentModes = stack.mallocInt(count.get(0));
            int presentModesResult = vkGetPhysicalDeviceSurfacePresentModesKHR(device, surface, count, details.presentModes);
            Initializer.LOGGER.debug(
                    "DeviceManager: present modes result={} count={}",
                    presentModesResult,
                    count.get(0)
            );
            Vulkan.checkResult(presentModesResult, "Failed to get physical device present modes");
        }

        return details;
    }

    public static class SurfaceProperties {
        public VkSurfaceCapabilitiesKHR capabilities;
        public VkSurfaceFormatKHR.Buffer formats;
        public IntBuffer presentModes;
    }

}
