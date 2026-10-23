package net.vulkanmod.internal.device;

import net.vulkanmod.api.device.DeviceCapability;

import java.util.Collections;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.lwjgl.vulkan.KHRAccelerationStructure.VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRDeferredHostOperations.VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRRayQuery.VK_KHR_RAY_QUERY_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME;

/** Pure, deterministic resolution of typed optional device requirements. */
public final class DeviceRequirementPlan {
    private final EnumSet<DeviceCapability> requested;
    private final EnumSet<DeviceCapability> physicallySupported;
    private final EnumSet<DeviceCapability> enabled;
    private final Set<String> optionalExtensions;
    private final Map<DeviceCapability, String> diagnostics;

    private DeviceRequirementPlan(
            EnumSet<DeviceCapability> requested,
            EnumSet<DeviceCapability> physicallySupported,
            EnumSet<DeviceCapability> enabled,
            Set<String> optionalExtensions,
            Map<DeviceCapability, String> diagnostics) {
        this.requested = copy(requested);
        this.physicallySupported = copy(physicallySupported);
        this.enabled = copy(enabled);
        this.optionalExtensions = Collections.unmodifiableSet(new LinkedHashSet<>(optionalExtensions));
        this.diagnostics = Collections.unmodifiableMap(new EnumMap<>(diagnostics));
    }

    public static DeviceRequirementPlan resolve(
            Set<DeviceCapability> requested,
            DeviceCapabilityFacts facts) {
        Objects.requireNonNull(requested, "requested");
        Objects.requireNonNull(facts, "facts");

        EnumSet<DeviceCapability> requestedCopy = requested.isEmpty()
                ? EnumSet.noneOf(DeviceCapability.class)
                : EnumSet.copyOf(requested);
        EnumSet<DeviceCapability> supported = EnumSet.noneOf(DeviceCapability.class);
        EnumSet<DeviceCapability> enabled = EnumSet.noneOf(DeviceCapability.class);
        EnumMap<DeviceCapability, String> diagnostics = new EnumMap<>(DeviceCapability.class);

        boolean baseAccelerationStructure = facts.bufferDeviceAddress()
                && facts.accelerationStructure()
                && facts.supportsExtension(VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME)
                && facts.supportsExtension(VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME);
        if (facts.bufferDeviceAddress()) {
            supported.add(DeviceCapability.BUFFER_DEVICE_ADDRESS);
            diagnostics.put(DeviceCapability.BUFFER_DEVICE_ADDRESS, "Vulkan 1.2 buffer device address is supported");
        } else {
            diagnostics.put(DeviceCapability.BUFFER_DEVICE_ADDRESS,
                    "The selected physical device does not support Vulkan 1.2 buffer device address");
        }

        if (baseAccelerationStructure) {
            supported.add(DeviceCapability.ACCELERATION_STRUCTURE);
            diagnostics.put(DeviceCapability.ACCELERATION_STRUCTURE,
                    "Acceleration structures and their dependencies are supported");
        } else {
            diagnostics.put(DeviceCapability.ACCELERATION_STRUCTURE,
                    missingBaseReason(facts));
        }

        boolean rayQuerySupported = baseAccelerationStructure
                && facts.rayQuery()
                && facts.supportsExtension(VK_KHR_RAY_QUERY_EXTENSION_NAME);
        if (rayQuerySupported) {
            supported.add(DeviceCapability.RAY_QUERY);
            diagnostics.put(DeviceCapability.RAY_QUERY, "Ray queries and their dependencies are supported");
        } else {
            diagnostics.put(DeviceCapability.RAY_QUERY, missingProfileReason(
                    baseAccelerationStructure, facts.rayQuery(), facts.supportsExtension(VK_KHR_RAY_QUERY_EXTENSION_NAME), "ray query"));
        }

        boolean rayTracingPipelineSupported = baseAccelerationStructure
                && facts.rayTracingPipeline()
                && facts.supportsExtension(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME);
        if (rayTracingPipelineSupported) {
            supported.add(DeviceCapability.RAY_TRACING_PIPELINE);
            diagnostics.put(DeviceCapability.RAY_TRACING_PIPELINE,
                    "Ray-tracing pipelines and their dependencies are supported");
        } else {
            diagnostics.put(DeviceCapability.RAY_TRACING_PIPELINE, missingProfileReason(
                    baseAccelerationStructure, facts.rayTracingPipeline(),
                    facts.supportsExtension(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME), "ray-tracing pipeline"));
        }

        for (DeviceCapability capability : requestedCopy) {
            if (!supported.contains(capability)) {
                continue;
            }
            enabled.add(capability);
            if (capability == DeviceCapability.RAY_QUERY
                    || capability == DeviceCapability.RAY_TRACING_PIPELINE
                    || capability == DeviceCapability.ACCELERATION_STRUCTURE) {
                enabled.add(DeviceCapability.ACCELERATION_STRUCTURE);
                enabled.add(DeviceCapability.BUFFER_DEVICE_ADDRESS);
            }
        }

        LinkedHashSet<String> extensions = new LinkedHashSet<>();
        if (enabled.contains(DeviceCapability.ACCELERATION_STRUCTURE)) {
            extensions.add(VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME);
            extensions.add(VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME);
        }
        if (enabled.contains(DeviceCapability.RAY_QUERY)) {
            extensions.add(VK_KHR_RAY_QUERY_EXTENSION_NAME);
        }
        if (enabled.contains(DeviceCapability.RAY_TRACING_PIPELINE)) {
            extensions.add(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME);
        }

        if (!facts.discoveryAvailable()) {
            for (DeviceCapability capability : DeviceCapability.values()) {
                diagnostics.put(capability,
                        "Capability discovery was unavailable; physical support was not established");
            }
        }

        return new DeviceRequirementPlan(requestedCopy, supported, enabled, extensions, diagnostics);
    }

    public static DeviceRequirementPlan empty() {
        return resolve(Set.of(), DeviceCapabilityFacts.unknown());
    }

    public boolean requested(DeviceCapability capability) {
        return requested.contains(Objects.requireNonNull(capability, "capability"));
    }

    public boolean physicallySupported(DeviceCapability capability) {
        return physicallySupported.contains(Objects.requireNonNull(capability, "capability"));
    }

    public boolean enables(DeviceCapability capability) {
        return enabled.contains(Objects.requireNonNull(capability, "capability"));
    }

    public Set<DeviceCapability> requested() {
        return Collections.unmodifiableSet(requested);
    }

    public Set<DeviceCapability> physicallySupported() {
        return Collections.unmodifiableSet(physicallySupported);
    }

    public Set<DeviceCapability> enabled() {
        return Collections.unmodifiableSet(enabled);
    }

    public Set<String> optionalExtensions() {
        return optionalExtensions;
    }

    /** Merges optional extensions into a caller-supplied core set without duplicates. */
    public Set<String> mergeExtensions(Collection<String> coreExtensions) {
        Objects.requireNonNull(coreExtensions, "coreExtensions");
        LinkedHashSet<String> merged = new LinkedHashSet<>(coreExtensions);
        merged.addAll(optionalExtensions);
        return Collections.unmodifiableSet(merged);
    }

    public String diagnostic(DeviceCapability capability) {
        return diagnostics.getOrDefault(capability, "No capability resolution was performed");
    }

    private static String missingBaseReason(DeviceCapabilityFacts facts) {
        StringBuilder reason = new StringBuilder("Acceleration-structure dependencies unavailable:");
        if (!facts.bufferDeviceAddress()) reason.append(" bufferDeviceAddress");
        if (!facts.accelerationStructure()) reason.append(" accelerationStructureFeature");
        if (!facts.supportsExtension(VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME)) reason.append(" VK_KHR_acceleration_structure");
        if (!facts.supportsExtension(VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME)) reason.append(" VK_KHR_deferred_host_operations");
        return reason.toString();
    }

    private static String missingProfileReason(
            boolean baseSupported,
            boolean featureSupported,
            boolean extensionSupported,
            String profileName) {
        if (!baseSupported) {
            return profileName + " unavailable because acceleration-structure dependencies are unavailable";
        }
        if (!featureSupported) {
            return "The selected physical device does not support the " + profileName + " feature";
        }
        if (!extensionSupported) {
            return "The selected physical device does not expose the " + profileName + " extension";
        }
        return "The selected physical device does not support " + profileName;
    }

    private static EnumSet<DeviceCapability> copy(Set<DeviceCapability> values) {
        return values.isEmpty()
                ? EnumSet.noneOf(DeviceCapability.class)
                : EnumSet.copyOf(values);
    }
}
