package net.vulkanmod.internal.device;

import net.vulkanmod.api.device.DeviceCapability;
import net.vulkanmod.api.device.DeviceCapabilitySnapshot;
import net.vulkanmod.api.device.DeviceCapabilityState;
import net.vulkanmod.api.device.DeviceRequirement;
import net.vulkanmod.api.device.DeviceRequirementRegistration;
import net.vulkanmod.api.device.DeviceRequirementStatus;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Internal lifecycle-owned registry shared by the extension context and device manager. */
public final class DeviceRequirementRegistry {
    public static final DeviceRequirementRegistry INSTANCE = new DeviceRequirementRegistry();

    private enum Phase { OPEN, SEALED, PHYSICAL, LOGICAL, FAILED, SHUTDOWN }

    private final Map<Key, Entry> entries = new LinkedHashMap<>();
    private Phase phase = Phase.OPEN;
    private DeviceRequirementPlan plan = DeviceRequirementPlan.empty();
    private DeviceCapabilitySnapshot snapshot = DeviceCapabilitySnapshot.notInitialized();
    private boolean physicalFactsKnown;

    public synchronized DeviceRequirementRegistration register(String ownerId, DeviceRequirement requirement) {
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(requirement, "requirement");
        String owner = ownerId.trim();
        if (owner.isEmpty()) {
            throw new IllegalArgumentException("ownerId cannot be blank");
        }

        if (phase != Phase.OPEN) {
            return new DeviceRequirementRegistration(owner, requirement, DeviceRequirementStatus.REJECTED,
                    "Device requirement registration is closed after pre-device discovery began");
        }

        Key key = new Key(owner, requirement.capability());
        Entry existing = entries.get(key);
        if (existing != null) {
            return existing.view;
        }

        Entry entry = new Entry(owner, requirement);
        entries.put(key, entry);
        return entry.view;
    }

    public synchronized boolean isRegistrationOpen() {
        return phase == Phase.OPEN;
    }

    public synchronized boolean isAvailable() {
        return phase != Phase.SHUTDOWN;
    }

    public synchronized boolean hasRequirements() {
        return !entries.isEmpty();
    }

    public synchronized Optional<DeviceRequirementRegistration> find(
            String ownerId, DeviceCapability capability) {
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(capability, "capability");
        String owner = ownerId.trim();
        if (owner.isEmpty()) {
            return Optional.empty();
        }
        Entry entry = entries.get(new Key(owner, capability));
        return entry == null ? Optional.empty() : Optional.of(entry.view);
    }

    public synchronized void seal() {
        if (phase == Phase.OPEN) {
            phase = Phase.SEALED;
        }
    }

    public synchronized DeviceRequirementPlan resolve(DeviceCapabilityFacts facts) {
        Objects.requireNonNull(facts, "facts");
        if (phase == Phase.SHUTDOWN) {
            return DeviceRequirementPlan.empty();
        }
        if (phase != Phase.SEALED) {
            throw new IllegalStateException(
                    "Device requirements can only be resolved once after sealing");
        }

        EnumSet<DeviceCapability> requested = EnumSet.noneOf(DeviceCapability.class);
        for (Entry entry : entries.values()) {
            requested.add(entry.requirement.capability());
        }
        plan = DeviceRequirementPlan.resolve(requested, facts);
        phase = Phase.PHYSICAL;
        physicalFactsKnown = facts.discoveryAvailable();

        EnumMap<DeviceCapability, DeviceCapabilityState> states = new EnumMap<>(DeviceCapability.class);
        EnumMap<DeviceCapability, Boolean> requestedMap = new EnumMap<>(DeviceCapability.class);
        for (DeviceCapability capability : DeviceCapability.values()) {
            requestedMap.put(capability, requested.contains(capability));
            states.put(capability, !facts.discoveryAvailable()
                    ? DeviceCapabilityState.UNKNOWN
                    : plan.physicallySupported(capability)
                    ? DeviceCapabilityState.SUPPORTED
                    : DeviceCapabilityState.UNSUPPORTED);
        }
        snapshot = new DeviceCapabilitySnapshot(
                DeviceCapabilitySnapshot.Phase.PHYSICAL_DEVICE_DISCOVERED, states, requestedMap);

        for (Entry entry : entries.values()) {
            DeviceCapability capability = entry.requirement.capability();
            entry.status = DeviceRequirementStatus.PENDING;
            entry.diagnostic = plan.physicallySupported(capability)
                    ? "Waiting for logical-device creation"
                    : plan.diagnostic(capability);
        }
        return plan;
    }

    public synchronized void publishLogicalDevice() {
        if (phase != Phase.PHYSICAL) {
            return;
        }
        EnumMap<DeviceCapability, DeviceCapabilityState> states = new EnumMap<>(DeviceCapability.class);
        for (DeviceCapability capability : DeviceCapability.values()) {
            if (!physicalFactsKnown) {
                states.put(capability, DeviceCapabilityState.UNKNOWN);
            } else if (plan.enables(capability)) {
                states.put(capability, DeviceCapabilityState.ENABLED);
            } else if (plan.physicallySupported(capability)) {
                states.put(capability, DeviceCapabilityState.SUPPORTED);
            } else {
                states.put(capability, DeviceCapabilityState.UNSUPPORTED);
            }
        }
        for (Entry entry : entries.values()) {
            DeviceCapability capability = entry.requirement.capability();
            if (plan.physicallySupported(capability)) {
                entry.status = DeviceRequirementStatus.ENABLED;
                entry.diagnostic = "Capability enabled on the logical device";
            } else if (!physicalFactsKnown) {
                entry.status = DeviceRequirementStatus.UNAVAILABLE;
                entry.diagnostic = "Capability discovery was unavailable; support was not established";
            } else {
                entry.status = DeviceRequirementStatus.UNAVAILABLE;
                entry.diagnostic = plan.diagnostic(capability);
            }
        }
        phase = Phase.LOGICAL;
        snapshot = new DeviceCapabilitySnapshot(
                DeviceCapabilitySnapshot.Phase.LOGICAL_DEVICE_CREATED,
                states,
                snapshot.requested());
    }

    public synchronized void fail(String diagnostic) {
        if (phase == Phase.FAILED || phase == Phase.SHUTDOWN) {
            return;
        }
        diagnostic = Objects.requireNonNull(diagnostic, "diagnostic").trim();
        if (diagnostic.isEmpty()) diagnostic = "Logical-device creation failed";
        for (Entry entry : entries.values()) {
            entry.status = DeviceRequirementStatus.FAILED;
            entry.diagnostic = diagnostic;
        }
        phase = Phase.FAILED;
        snapshot = new DeviceCapabilitySnapshot(
                DeviceCapabilitySnapshot.Phase.FAILED, snapshot.states(), snapshot.requested());
    }

    public synchronized void shutdown() {
        if (phase == Phase.SHUTDOWN) {
            return;
        }
        for (Entry entry : entries.values()) {
            entry.status = DeviceRequirementStatus.FAILED;
            entry.diagnostic = "Device requirement access has shut down";
        }
        phase = Phase.SHUTDOWN;
        snapshot = new DeviceCapabilitySnapshot(
                DeviceCapabilitySnapshot.Phase.SHUTDOWN, snapshot.states(), snapshot.requested());
    }

    public synchronized DeviceRequirementPlan plan() {
        return plan;
    }

    public synchronized DeviceCapabilitySnapshot snapshot() {
        return snapshot;
    }

    private final class Entry {
        private final DeviceRequirement requirement;
        private volatile DeviceRequirementStatus status = DeviceRequirementStatus.PENDING;
        private volatile String diagnostic = "Waiting for physical-device discovery";
        private final DeviceRequirementRegistration view;

        private Entry(String ownerId, DeviceRequirement requirement) {
            this.requirement = requirement;
            this.view = new DeviceRequirementRegistration(
                    ownerId,
                    requirement,
                    () -> status,
                    () -> diagnostic);
        }
    }

    private record Key(String ownerId, DeviceCapability capability) {
    }
}
