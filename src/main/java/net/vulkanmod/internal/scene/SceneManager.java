package net.vulkanmod.internal.scene;

import net.vulkanmod.Initializer;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.scene.SceneAccess;
import net.vulkanmod.api.scene.SceneSectionKey;
import net.vulkanmod.api.scene.SceneSectionSnapshot;
import net.vulkanmod.api.scene.SceneUpdate;
import net.vulkanmod.api.scene.SceneWorldInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Render-thread-owned scene publication state. Synchronization only protects
 * read-only accessors and subscription changes; renderer publication itself is
 * performed from the upload-completion boundary.
 */
public final class SceneManager {
    public static final SceneManager INSTANCE = new SceneManager();

    private final Object lock = new Object();
    private final SceneAccess access = new AccessImpl();
    private final List<Consumer<SceneUpdate>> subscribers = new ArrayList<>();
    private final Map<SceneSectionKey, SceneSectionSnapshot> current = new LinkedHashMap<>();
    private final Map<SceneSectionKey, Long> latestGenerations = new LinkedHashMap<>();

    private long nextEpoch;
    private long publishedCount;
    private long droppedCompletionCount;
    private boolean active = true;
    private SceneWorldInfo world;
    private Runnable firstSubscriberCallback = () -> { };

    public SceneAccess access() {
        return access;
    }

    public void activate() {
        synchronized (lock) {
            active = true;
        }
    }

    public void deactivate() {
        synchronized (lock) {
            active = false;
            subscribers.clear();
            current.clear();
            latestGenerations.clear();
            world = null;
        }
    }

    public void beginWorld(String dimensionId) {
        Objects.requireNonNull(dimensionId, "dimensionId");
        SceneUpdate reset;
        List<Consumer<SceneUpdate>> callbacks;
        synchronized (lock) {
            SceneWorldInfo oldWorld = this.world;
            current.clear();
            latestGenerations.clear();
            long epoch = nextEpoch();
            this.world = new SceneWorldInfo(dimensionId, epoch);
            if (oldWorld == null || !active || subscribers.isEmpty()) {
                return;
            }
            reset = SceneUpdate.worldReset(oldWorld);
            callbacks = List.copyOf(subscribers);
        }
        dispatch(reset, callbacks);
    }

    public void resetWorld() {
        List<Consumer<SceneUpdate>> callbacks;
        SceneUpdate reset;
        synchronized (lock) {
            SceneWorldInfo oldWorld = world;
            world = null;
            current.clear();
            latestGenerations.clear();
            if (oldWorld == null || !active || subscribers.isEmpty()) {
                return;
            }
            reset = SceneUpdate.worldReset(oldWorld);
            callbacks = List.copyOf(subscribers);
        }
        dispatch(reset, callbacks);
    }

    public SceneSectionKey key(int sectionX, int sectionY, int sectionZ) {
        synchronized (lock) {
            if (world == null) {
                return null;
            }
            return new SceneSectionKey(world.epoch(), world.dimensionId(), sectionX, sectionY, sectionZ);
        }
    }

    public long lastKnownGeneration(SceneSectionKey key) {
        synchronized (lock) {
            if (!active || subscribers.isEmpty() || key == null) {
                return 0L;
            }
            return latestGenerations.getOrDefault(key, 0L);
        }
    }

    public boolean hasSubscribers() {
        synchronized (lock) {
            return active && !subscribers.isEmpty();
        }
    }

    /**
     * Installs the renderer-owned request used when the first consumer joins
     * an already active world. This keeps currentSections() useful without
     * retaining canonical geometry while there are no consumers.
     */
    public void setFirstSubscriberCallback(Runnable callback) {
        Objects.requireNonNull(callback, "callback");
        boolean requestCapture;
        synchronized (lock) {
            firstSubscriberCallback = callback;
            requestCapture = active && world != null && !subscribers.isEmpty();
        }
        if (requestCapture) {
            try {
                callback.run();
            } catch (RuntimeException exception) {
                Initializer.LOGGER.error("Failed to request the initial scene capture", exception);
            }
        }
    }

    public void recordDroppedCompletion() {
        synchronized (lock) {
            droppedCompletionCount++;
        }
    }

    public boolean isCurrentWorld(SceneSectionKey key) {
        synchronized (lock) {
            return active && isCurrentWorldLocked(key);
        }
    }

    public boolean publishIfCurrent(SceneSectionKey key, long generation, SceneSectionSnapshot snapshot) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(snapshot, "snapshot");
        List<Consumer<SceneUpdate>> callbacks;
        SceneUpdate update;
        synchronized (lock) {
            if (!active || world == null || subscribers.isEmpty()
                    || !key.equals(snapshot.key())
                    || generation != snapshot.generation()
                    || !isCurrentWorldLocked(key)) {
                return false;
            }
            long previousGeneration = latestGenerations.getOrDefault(key, 0L);
            if (generation <= previousGeneration) {
                droppedCompletionCount++;
                return false;
            }
            latestGenerations.put(key, generation);
            current.put(key, snapshot);
            publishedCount++;
            update = SceneUpdate.sectionPublished(snapshot);
            callbacks = List.copyOf(subscribers);
        }
        dispatch(update, callbacks);
        return true;
    }

    public boolean invalidate(SceneSectionKey key, long generation) {
        if (key == null) {
            return false;
        }
        List<Consumer<SceneUpdate>> callbacks = List.of();
        SceneUpdate update = null;
        synchronized (lock) {
            if (!active || subscribers.isEmpty() || !isCurrentWorldLocked(key)) {
                return false;
            }
            long previousGeneration = latestGenerations.getOrDefault(key, 0L);
            if (generation < previousGeneration) {
                droppedCompletionCount++;
                return false;
            }
            latestGenerations.put(key, generation);
            SceneSectionSnapshot removed = current.remove(key);
            if (removed == null) {
                return false;
            }
            update = SceneUpdate.sectionRemoved(key, removed.generation());
            callbacks = List.copyOf(subscribers);
        }
        dispatch(update, callbacks);
        return true;
    }

    public boolean remove(SceneSectionKey key, long generation) {
        return invalidate(key, generation);
    }

    public long publishedCount() {
        synchronized (lock) {
            return publishedCount;
        }
    }

    public long droppedCompletionCount() {
        synchronized (lock) {
            return droppedCompletionCount;
        }
    }

    public long cachedGeometryBytes() {
        synchronized (lock) {
            long bytes = 0L;
            for (SceneSectionSnapshot snapshot : current.values()) {
                bytes += snapshot.memoryBytes();
            }
            return bytes;
        }
    }

    private long nextEpoch() {
        if (nextEpoch == Long.MAX_VALUE) {
            throw new IllegalStateException("Scene world epoch exhausted");
        }
        return ++nextEpoch;
    }

    private boolean isCurrentWorldLocked(SceneSectionKey key) {
        return world != null
                && world.epoch() == key.worldEpoch()
                && world.dimensionId().equals(key.dimensionId());
    }

    private void dispatch(SceneUpdate update, List<Consumer<SceneUpdate>> callbacks) {
        for (Consumer<SceneUpdate> callback : callbacks) {
            try {
                callback.accept(update);
            } catch (RuntimeException exception) {
                Initializer.LOGGER.error("Scene subscriber failed for {}", update.type(), exception);
            }
        }
    }

    private EventSubscription subscribe(Consumer<SceneUpdate> listener) {
        Objects.requireNonNull(listener, "listener");
        boolean requestCapture;
        synchronized (lock) {
            if (!active) {
                return () -> { };
            }
            requestCapture = subscribers.isEmpty() && world != null;
            subscribers.add(listener);
        }
        if (requestCapture) {
            try {
                firstSubscriberCallback.run();
            } catch (RuntimeException exception) {
                Initializer.LOGGER.error("Failed to request the initial scene capture", exception);
            }
        }
        return () -> {
            synchronized (lock) {
                subscribers.remove(listener);
                if (subscribers.isEmpty()) {
                    current.clear();
                    latestGenerations.clear();
                }
            }
        };
    }

    private final class AccessImpl implements SceneAccess {
        @Override
        public boolean isAvailable() {
            synchronized (lock) {
                return active && world != null;
            }
        }

        @Override
        public Optional<SceneWorldInfo> currentWorld() {
            synchronized (lock) {
                return active ? Optional.ofNullable(world) : Optional.empty();
            }
        }

        @Override
        public List<SceneSectionSnapshot> currentSections() {
            synchronized (lock) {
                return active ? List.copyOf(current.values()) : List.of();
            }
        }

        @Override
        public EventSubscription subscribe(Consumer<SceneUpdate> listener) {
            return SceneManager.this.subscribe(listener);
        }
    }
}
