package net.vulkanmod.api.advanced;

import java.util.Optional;

/**
 * Read-only advanced device information. Values are high-level queries and
 * native Vulkan handles deliberately remain outside this API.
 */
public interface AdvancedVulkanAccess {
    boolean isAvailable();

    Optional<DeviceInfo> device();

    Optional<QueueInfo> queues();

    boolean supportsFormat(String format);

    boolean supportsFeature(String feature);

    Optional<MemoryInfo> memory();

    static AdvancedVulkanAccess unavailable() {
        return new AdvancedVulkanAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public Optional<DeviceInfo> device() {
                return Optional.empty();
            }

            @Override
            public Optional<QueueInfo> queues() {
                return Optional.empty();
            }

            @Override
            public boolean supportsFormat(String format) {
                return false;
            }

            @Override
            public boolean supportsFeature(String feature) {
                return false;
            }

            @Override
            public Optional<MemoryInfo> memory() {
                return Optional.empty();
            }
        };
    }

    record DeviceInfo(String name, String vendor, String driverVersion, String apiVersion) {
    }

    record QueueInfo(boolean graphics, boolean present, boolean transfer, boolean compute) {
    }

    record MemoryInfo(long deviceLocalBytes, long hostVisibleBytes,
                      long allocatedDeviceBytes, long allocatedHostBytes) {
        public MemoryInfo {
            if (deviceLocalBytes < 0 || hostVisibleBytes < 0
                    || allocatedDeviceBytes < 0 || allocatedHostBytes < 0) {
                throw new IllegalArgumentException("Memory values cannot be negative");
            }
        }
    }
}
