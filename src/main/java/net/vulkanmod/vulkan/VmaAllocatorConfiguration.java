package net.vulkanmod.vulkan;

import net.vulkanmod.api.device.DeviceCapability;
import net.vulkanmod.api.device.DeviceCapabilitySnapshot;

import java.util.Objects;

import static org.lwjgl.util.vma.Vma.VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT;

/** Internal translation of the frozen Phase 3A logical capability snapshot to VMA flags. */
final class VmaAllocatorConfiguration {
    private VmaAllocatorConfiguration() {
    }

    static int flagsFor(DeviceCapabilitySnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot cannot be null");
        return snapshot.phase() == DeviceCapabilitySnapshot.Phase.LOGICAL_DEVICE_CREATED
                && snapshot.isEnabled(DeviceCapability.BUFFER_DEVICE_ADDRESS)
                ? VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT
                : 0;
    }
}
