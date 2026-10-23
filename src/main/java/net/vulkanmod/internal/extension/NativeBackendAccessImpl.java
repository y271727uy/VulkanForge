package net.vulkanmod.internal.extension;

import net.vulkanmod.api.advanced.AdvancedVulkanAccess;
import net.vulkanmod.api.extension.ExtensionLogger;
import net.vulkanmod.api.nativebackend.NativeBackend;
import net.vulkanmod.api.nativebackend.NativeBackendAccess;
import net.vulkanmod.api.nativebackend.NativeBackendApiVersion;
import net.vulkanmod.api.nativebackend.NativeBackendContext;
import net.vulkanmod.api.nativebackend.NativeBackendException;
import net.vulkanmod.api.nativebackend.NativeBackendFailure;
import net.vulkanmod.api.nativebackend.NativeBackendLifecycle;
import net.vulkanmod.api.nativebackend.NativeBackendMetadata;
import net.vulkanmod.api.nativebackend.NativeBackendRegistration;
import net.vulkanmod.api.nativebackend.NativeBackendStatus;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

final class NativeBackendAccessImpl implements NativeBackendAccess {
    private final ExtensionLogger logger;
    private final AdvancedVulkanAccess advancedVulkan;
    private final NativeBackendApiVersion apiVersion;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private boolean active = true;

    NativeBackendAccessImpl(ExtensionLogger logger) {
        this(logger, new AdvancedVulkanAccessImpl(), NativeBackendApiVersion.CURRENT);
    }

    NativeBackendAccessImpl(ExtensionLogger logger,
                            AdvancedVulkanAccess advancedVulkan,
                            NativeBackendApiVersion apiVersion) {
        this.logger = Objects.requireNonNull(logger, "logger");
        this.advancedVulkan = Objects.requireNonNull(advancedVulkan, "advancedVulkan");
        this.apiVersion = Objects.requireNonNull(apiVersion, "apiVersion");
    }

    @Override
    public synchronized NativeBackendApiVersion apiVersion() {
        return apiVersion;
    }

    @Override
    public synchronized NativeBackendRegistration register(NativeBackend backend) {
        Objects.requireNonNull(backend, "backend");
        if (!active) {
            throw new NativeBackendException(
                    NativeBackendFailure.REGISTRATION_REJECTED,
                    "Native backend access is inactive");
        }

        NativeBackendMetadata metadata = Objects.requireNonNull(
                backend.metadata(), "backend metadata cannot be null");
        if (!metadata.apiVersion().isCompatibleWith(apiVersion)) {
            throw new NativeBackendException(
                    NativeBackendFailure.API_INCOMPATIBLE,
                    "Backend " + metadata.id() + " targets API " + metadata.apiVersion()
                            + " but installed API is " + apiVersion);
        }
        if (entries.containsKey(metadata.id())) {
            throw new NativeBackendException(
                    NativeBackendFailure.DUPLICATE_ID,
                    "Duplicate native backend id: " + metadata.id());
        }
        Objects.requireNonNull(backend.capabilities(), "backend capabilities cannot be null");
        Objects.requireNonNull(backend.lifecycle(), "backend lifecycle cannot be null");
        entries.put(metadata.id(), new Entry(backend));
        return new RegistrationImpl(this, metadata.id());
    }

    @Override
    public synchronized Optional<NativeBackend> backend(String id) {
        Entry entry = entries.get(id);
        return entry == null ? Optional.empty() : Optional.of(entry.backend);
    }

    @Override
    public synchronized Collection<NativeBackendMetadata> registeredBackends() {
        ArrayList<NativeBackendMetadata> metadata = new ArrayList<>();
        for (Entry entry : entries.values()) {
            metadata.add(entry.backend.metadata());
        }
        return Collections.unmodifiableList(metadata);
    }

    @Override
    public synchronized Optional<NativeBackendStatus> status(String id) {
        Entry entry = entries.get(id);
        return entry == null ? Optional.empty() : Optional.of(entry.status);
    }

    @Override
    public synchronized NativeBackendStatus initialize(String id) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return NativeBackendStatus.unavailable("Backend is not registered: " + id);
        }
        if (!active) {
            return NativeBackendStatus.unavailable("Native backend access is inactive");
        }
        if (entry.status.isUsable()) {
            return entry.status;
        }

        entry.status = NativeBackendStatus.loading();
        NativeBackendLifecycle lifecycle = entry.backend.lifecycle();
        try {
            NativeBackendStatus result = lifecycle.initialize(context(entry.backend.metadata()));
            entry.status = requireLifecycleStatus(result, "initialize");
        } catch (Throwable throwable) {
            logger.error("Native backend '{}' initialization failed", throwable, id);
            entry.status = NativeBackendStatus.failed(
                    NativeBackendFailure.INITIALIZATION_FAILED,
                    "Backend initialization failed");
        }
        return entry.status;
    }

    @Override
    public synchronized NativeBackendStatus shutdown(String id) {
        if (!active) {
            return NativeBackendStatus.unavailable("Native backend access is inactive");
        }
        return shutdownInternal(id);
    }

    private NativeBackendStatus shutdownInternal(String id) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return NativeBackendStatus.unavailable("Backend is not registered: " + id);
        }
        if (entry.status.state() == net.vulkanmod.api.nativebackend.NativeBackendState.SHUTDOWN
                || entry.status.state() == net.vulkanmod.api.nativebackend.NativeBackendState.DISCOVERED) {
            entry.status = NativeBackendStatus.shutdown();
            return entry.status;
        }

        entry.status = new NativeBackendStatus(
                net.vulkanmod.api.nativebackend.NativeBackendState.SHUTTING_DOWN,
                NativeBackendFailure.NONE,
                "Backend is shutting down");
        try {
            NativeBackendStatus result = entry.backend.lifecycle().shutdown();
            entry.status = requireLifecycleStatus(result, "shutdown");
        } catch (Throwable throwable) {
            logger.error("Native backend '{}' shutdown failed", throwable, id);
            entry.status = NativeBackendStatus.failed(
                    NativeBackendFailure.SHUTDOWN_FAILURE,
                    "Backend shutdown failed");
        }
        return entry.status;
    }

    synchronized boolean unregister(String id) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return false;
        }
        NativeBackendStatus status = shutdown(id);
        if (status.failure() == NativeBackendFailure.SHUTDOWN_FAILURE) {
            return false;
        }
        entries.remove(id);
        return true;
    }

    synchronized boolean isRegistered(String id) {
        return active && entries.containsKey(id);
    }

    synchronized void activate() {
        active = true;
    }

    synchronized void deactivate() {
        active = false;
        for (String id : new ArrayList<>(entries.keySet())) {
            shutdownInternal(id);
        }
        entries.clear();
    }

    private NativeBackendContext context(NativeBackendMetadata metadata) {
        return new NativeBackendContext(
                apiVersion,
                advancedVulkan,
                hostPlatform(),
                hostArchitecture());
    }

    private static String hostPlatform() {
        String os = System.getProperty("os.name", "unknown").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return "windows";
        }
        if (os.contains("linux")) {
            return "linux";
        }
        if (os.contains("mac")) {
            return "macos";
        }
        return "unknown";
    }

    private static String hostArchitecture() {
        String architecture = System.getProperty("os.arch", "unknown").toLowerCase(Locale.ROOT);
        if (architecture.equals("amd64") || architecture.equals("x86_64")) {
            return "x86_64";
        }
        if (architecture.equals("aarch64") || architecture.equals("arm64")) {
            return "arm64";
        }
        return architecture.replaceAll("[^a-z0-9_.-]", "_");
    }

    private static NativeBackendStatus requireLifecycleStatus(
            NativeBackendStatus status, String operation) {
        if (status == null) {
            return NativeBackendStatus.failed(
                    operation.equals("shutdown")
                            ? NativeBackendFailure.SHUTDOWN_FAILURE
                            : NativeBackendFailure.INITIALIZATION_FAILED,
                    "Backend returned no status from " + operation);
        }
        return status;
    }

    private static final class Entry {
        private final NativeBackend backend;
        private NativeBackendStatus status = NativeBackendStatus.discovered();

        private Entry(NativeBackend backend) {
            this.backend = backend;
        }
    }

    private static final class RegistrationImpl implements NativeBackendRegistration {
        private final NativeBackendAccessImpl owner;
        private final String id;

        private RegistrationImpl(NativeBackendAccessImpl owner, String id) {
            this.owner = owner;
            this.id = id;
        }

        @Override
        public String backendId() {
            return id;
        }

        @Override
        public boolean isRegistered() {
            return owner.isRegistered(id);
        }

        @Override
        public void close() {
            owner.unregister(id);
        }
    }
}
