package net.vulkanmod.internal.terrain;

import net.vulkanmod.Initializer;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.terrain.TerrainSurfaceAccess;
import net.vulkanmod.api.terrain.TerrainSurfaceChunkKey;
import net.vulkanmod.api.terrain.TerrainSurfaceChunkSnapshot;
import net.vulkanmod.api.terrain.TerrainSurfaceUpdate;
import net.vulkanmod.api.terrain.TerrainSurfaceWorldInfo;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Render-thread-owned publication manager for accepted semantic surfaces. */
public final class TerrainSurfaceManager {
    public static final TerrainSurfaceManager INSTANCE = new TerrainSurfaceManager();

    private final Object lock = new Object();
    private final TerrainSurfaceAccess access = new AccessImpl();
    private final List<Registration> subscribers = new ArrayList<>();
    private final Map<TerrainSurfaceChunkKey, TerrainSurfaceChunkAccumulator> chunks = new LinkedHashMap<>();
    private final TerrainSurfaceMetrics metrics = new TerrainSurfaceMetrics();

    private volatile boolean active = true;
    private volatile int subscriberCount;
    private long nextEpoch;
    private long nextPublicationGeneration;
    private TerrainSurfaceWorldInfo world;
    private Runnable firstSubscriberCallback = () -> { };
    private TerrainSurfaceColumnProbe columnProbe;

    private TerrainSurfaceManager() {
    }

    public TerrainSurfaceAccess access() {
        return access;
    }

    public TerrainSurfaceMetrics metrics() {
        return metrics;
    }

    public void activate() {
        active = true;
    }

    public void deactivate() {
        synchronized (lock) {
            active = false;
            subscribers.clear();
            subscriberCount = 0;
            chunks.clear();
            world = null;
            columnProbe = null;
        }
    }

    public void beginWorld(String dimensionId) {
        Objects.requireNonNull(dimensionId, "dimensionId");
        TerrainSurfaceUpdate reset = null;
        List<Consumer<TerrainSurfaceUpdate>> callbacks = List.of();
        synchronized (lock) {
            TerrainSurfaceWorldInfo oldWorld = world;
            chunks.clear();
            world = new TerrainSurfaceWorldInfo(dimensionId, nextEpoch());
            if (oldWorld != null && active && !subscribers.isEmpty()) {
                reset = TerrainSurfaceUpdate.worldReset(oldWorld);
                callbacks = callbackSnapshot();
            }
        }
        if (reset != null) {
            metrics.recordWorldReset();
            dispatch(reset, callbacks);
        }
    }

    public void resetWorld() {
        TerrainSurfaceUpdate reset = null;
        List<Consumer<TerrainSurfaceUpdate>> callbacks = List.of();
        synchronized (lock) {
            TerrainSurfaceWorldInfo oldWorld = world;
            world = null;
            chunks.clear();
            if (oldWorld != null && active && !subscribers.isEmpty()) {
                reset = TerrainSurfaceUpdate.worldReset(oldWorld);
                callbacks = callbackSnapshot();
            }
        }
        if (reset != null) {
            metrics.recordWorldReset();
            dispatch(reset, callbacks);
        }
    }

    public void setFirstSubscriberCallback(Runnable callback) {
        firstSubscriberCallback = Objects.requireNonNull(callback, "callback");
    }

    public void setColumnProbe(TerrainSurfaceColumnProbe probe) {
        columnProbe = probe;
    }

    public boolean hasSubscribers() {
        return active && subscriberCount != 0;
    }

    public TerrainSurfaceSectionKey key(int sectionX, int sectionY, int sectionZ) {
        synchronized (lock) {
            if (!active || subscribers.isEmpty() || world == null) {
                return null;
            }
            return new TerrainSurfaceSectionKey(world.epoch(), world.dimensionId(),
                    sectionX, sectionY, sectionZ);
        }
    }

    public boolean isCurrentWorld(TerrainSurfaceSectionKey key) {
        synchronized (lock) {
            return active && world != null && key != null
                    && world.epoch() == key.worldEpoch()
                    && world.dimensionId().equals(key.dimensionId());
        }
    }

    /** Called only from accepted TaskDispatcher section updates. */
    public boolean publishAccepted(TerrainSurfaceSectionKey key, TerrainSectionCapture capture) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(capture, "capture");
        TerrainSurfaceUpdate update = null;
        List<Consumer<TerrainSurfaceUpdate>> callbacks = List.of();
        synchronized (lock) {
            if (!active || subscribers.isEmpty() || world == null || !isCurrentWorldLocked(key)
                    || !key.equals(capture.key())) {
                metrics.recordRejected();
                return false;
            }

            TerrainSurfaceChunkKey chunkKey = key.chunkKey();
            TerrainSurfaceChunkAccumulator accumulator = chunks.computeIfAbsent(
                    chunkKey, TerrainSurfaceChunkAccumulator::new);
            long publicationStart = metrics.enabled() ? System.nanoTime() : 0L;
            long candidateGeneration = nextPublicationGeneration == Long.MAX_VALUE
                    ? Long.MAX_VALUE
                    : nextPublicationGeneration + 1L;
            TerrainSurfaceChunkAccumulator.ApplyResult result = accumulator.apply(
                    capture, columnProbe, candidateGeneration);
            metrics.recordAccepted(result.fallbackColumns(), result.fallbackBlocks(), result.dirtyCount(),
                    metrics.enabled() ? System.nanoTime() - publicationStart : 0L);
            if (!result.changed()) {
                return true;
            }
            nextPublicationGeneration = candidateGeneration;
            update = TerrainSurfaceUpdate.chunkPublished(result.snapshot(), LongBuffer.wrap(result.dirtyMask()));
            callbacks = callbackSnapshot();
        }
        metrics.recordPublication();
        dispatch(update, callbacks);
        return true;
    }

    public boolean removeChunk(int chunkX, int chunkZ) {
        TerrainSurfaceUpdate update = null;
        List<Consumer<TerrainSurfaceUpdate>> callbacks = List.of();
        synchronized (lock) {
            if (!active || subscribers.isEmpty() || world == null) {
                return false;
            }
            TerrainSurfaceChunkKey key = new TerrainSurfaceChunkKey(
                    world.epoch(), world.dimensionId(), chunkX, chunkZ);
            if (chunks.remove(key) == null) {
                return false;
            }
            long generation = nextPublicationGeneration == Long.MAX_VALUE
                    ? Long.MAX_VALUE : ++nextPublicationGeneration;
            update = TerrainSurfaceUpdate.chunkRemoved(key, generation);
            callbacks = callbackSnapshot();
        }
        metrics.recordRemoval();
        dispatch(update, callbacks);
        return true;
    }

    public TerrainSurfaceMetrics.Snapshot metricsSnapshot() {
        synchronized (lock) {
            long bytes = 0L;
            for (TerrainSurfaceChunkAccumulator accumulator : chunks.values()) {
                bytes += accumulator.current().retainedBytes() + 256L * Integer.BYTES;
            }
            return metrics.snapshot(subscribers.size(), chunks.size(), bytes);
        }
    }

    private long nextEpoch() {
        if (nextEpoch == Long.MAX_VALUE) {
            throw new IllegalStateException("terrain surface world epoch exhausted");
        }
        return ++nextEpoch;
    }

    private boolean isCurrentWorldLocked(TerrainSurfaceSectionKey key) {
        return world != null && world.epoch() == key.worldEpoch()
                && world.dimensionId().equals(key.dimensionId());
    }

    private List<Consumer<TerrainSurfaceUpdate>> callbackSnapshot() {
        List<Consumer<TerrainSurfaceUpdate>> callbacks = new ArrayList<>(subscribers.size());
        for (Registration registration : subscribers) {
            callbacks.add(registration.listener);
        }
        return List.copyOf(callbacks);
    }

    private void dispatch(TerrainSurfaceUpdate update, List<Consumer<TerrainSurfaceUpdate>> callbacks) {
        for (Consumer<TerrainSurfaceUpdate> callback : callbacks) {
            try {
                callback.accept(update);
            } catch (RuntimeException exception) {
                Initializer.LOGGER.error("Terrain surface listener failed for {}", update.type(), exception);
            }
        }
    }

    private EventSubscription subscribe(Consumer<TerrainSurfaceUpdate> listener) {
        Objects.requireNonNull(listener, "listener");
        Registration registration = new Registration(listener);
        boolean requestCapture;
        synchronized (lock) {
            if (!active) {
                return () -> { };
            }
            requestCapture = subscribers.isEmpty() && world != null;
            subscribers.add(registration);
            subscriberCount = subscribers.size();
        }
        if (requestCapture) {
            try {
                firstSubscriberCallback.run();
            } catch (RuntimeException exception) {
                Initializer.LOGGER.error("Failed to request initial terrain surface capture", exception);
            }
        }
        return () -> {
            if (!registration.closed.compareAndSet(false, true)) {
                return;
            }
            synchronized (lock) {
                subscribers.remove(registration);
                subscriberCount = subscribers.size();
                if (subscribers.isEmpty()) {
                    chunks.clear();
                }
            }
        };
    }

    private final class AccessImpl implements TerrainSurfaceAccess {
        @Override
        public boolean isAvailable() {
            return active;
        }

        @Override
        public Optional<TerrainSurfaceWorldInfo> currentWorld() {
            synchronized (lock) {
                return active ? Optional.ofNullable(world) : Optional.empty();
            }
        }

        @Override
        public List<TerrainSurfaceChunkSnapshot> currentChunks() {
            synchronized (lock) {
                if (!active) {
                    return List.of();
                }
                List<TerrainSurfaceChunkSnapshot> snapshots = new ArrayList<>(chunks.size());
                for (TerrainSurfaceChunkAccumulator accumulator : chunks.values()) {
                    snapshots.add(accumulator.current());
                }
                return List.copyOf(snapshots);
            }
        }

        @Override
        public EventSubscription subscribe(Consumer<TerrainSurfaceUpdate> listener) {
            return TerrainSurfaceManager.this.subscribe(listener);
        }
    }

    private static final class Registration {
        private final Consumer<TerrainSurfaceUpdate> listener;
        private final AtomicBoolean closed = new AtomicBoolean();

        private Registration(Consumer<TerrainSurfaceUpdate> listener) {
            this.listener = listener;
        }
    }
}
