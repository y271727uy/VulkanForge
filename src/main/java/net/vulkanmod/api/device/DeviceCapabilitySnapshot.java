package net.vulkanmod.api.device;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** Immutable snapshot separating physical-device support from enablement. */
public final class DeviceCapabilitySnapshot {
    public enum Phase {
        NOT_INITIALIZED,
        PHYSICAL_DEVICE_DISCOVERED,
        LOGICAL_DEVICE_CREATED,
        FAILED,
        SHUTDOWN
    }

    private final Phase phase;
    private final Map<DeviceCapability, DeviceCapabilityState> states;
    private final Map<DeviceCapability, Boolean> requested;

    public DeviceCapabilitySnapshot(
            Phase phase,
            Map<DeviceCapability, DeviceCapabilityState> states,
            Map<DeviceCapability, Boolean> requested) {
        this.phase = Objects.requireNonNull(phase, "phase cannot be null");
        EnumMap<DeviceCapability, DeviceCapabilityState> stateCopy = new EnumMap<>(DeviceCapability.class);
        stateCopy.putAll(Objects.requireNonNull(states, "states cannot be null"));
        for (DeviceCapability capability : DeviceCapability.values()) {
            stateCopy.putIfAbsent(capability, DeviceCapabilityState.UNKNOWN);
        }
        this.states = Collections.unmodifiableMap(stateCopy);

        EnumMap<DeviceCapability, Boolean> requestedCopy = new EnumMap<>(DeviceCapability.class);
        requestedCopy.putAll(Objects.requireNonNull(requested, "requested cannot be null"));
        for (DeviceCapability capability : DeviceCapability.values()) {
            requestedCopy.putIfAbsent(capability, false);
        }
        this.requested = Collections.unmodifiableMap(requestedCopy);
    }

    public static DeviceCapabilitySnapshot notInitialized() {
        return new DeviceCapabilitySnapshot(Phase.NOT_INITIALIZED, Map.of(), Map.of());
    }

    public Phase phase() {
        return phase;
    }

    public DeviceCapabilityState state(DeviceCapability capability) {
        return states.get(Objects.requireNonNull(capability, "capability cannot be null"));
    }

    public boolean isPhysicalSupported(DeviceCapability capability) {
        DeviceCapabilityState state = state(capability);
        return state == DeviceCapabilityState.SUPPORTED || state == DeviceCapabilityState.ENABLED;
    }

    public boolean isEnabled(DeviceCapability capability) {
        return state(capability) == DeviceCapabilityState.ENABLED;
    }

    public boolean isRequested(DeviceCapability capability) {
        return requested.get(Objects.requireNonNull(capability, "capability cannot be null"));
    }

    public Map<DeviceCapability, DeviceCapabilityState> states() {
        return states;
    }

    public Map<DeviceCapability, Boolean> requested() {
        return requested;
    }
}
