package net.vulkanmod.internal.device;

import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Physical-device facts collected by the Vulkan implementation. */
public record DeviceCapabilityFacts(
        Set<String> supportedExtensions,
        boolean bufferDeviceAddress,
        boolean accelerationStructure,
        boolean rayQuery,
        boolean rayTracingPipeline,
        boolean discoveryAvailable) {
    /** Creates known physical-device facts. */
    public DeviceCapabilityFacts(
            Set<String> supportedExtensions,
            boolean bufferDeviceAddress,
            boolean accelerationStructure,
            boolean rayQuery,
            boolean rayTracingPipeline) {
        this(supportedExtensions, bufferDeviceAddress, accelerationStructure,
                rayQuery, rayTracingPipeline, true);
    }

    public DeviceCapabilityFacts {
        Objects.requireNonNull(supportedExtensions, "supportedExtensions");
        supportedExtensions = Collections.unmodifiableSet(new HashSet<>(supportedExtensions));
    }

    public boolean supportsExtension(String extension) {
        return supportedExtensions.contains(Objects.requireNonNull(extension, "extension"));
    }

    public static DeviceCapabilityFacts unknown() {
        return new DeviceCapabilityFacts(Set.of(), false, false, false, false, false);
    }
}
