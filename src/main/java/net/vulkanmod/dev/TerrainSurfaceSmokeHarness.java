package net.vulkanmod.dev;

import net.vulkanmod.Initializer;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.terrain.TerrainSurfaceAccess;
import net.vulkanmod.api.terrain.TerrainSurfaceChunkSnapshot;
import net.vulkanmod.api.terrain.TerrainSurfaceUpdate;
import net.vulkanmod.api.terrain.TerrainSurfaceUpdateType;
import net.vulkanmod.internal.terrain.TerrainSurfaceManager;
import net.vulkanmod.internal.terrain.TerrainSurfaceMetrics;

import java.nio.IntBuffer;

/** Property-gated public-API terrain publication observer; disabled by default. */
public final class TerrainSurfaceSmokeHarness {
    private static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("vulkanmod.devTerrainSurface", "false"));
    private static final boolean METRICS_ENABLED = ENABLED || Boolean.parseBoolean(
            System.getProperty("vulkanmod.debug.terrainSurfaceMetrics", "false"));
    private static EventSubscription subscription;
    private static long events;
    private static long lastMetricsFrame = Long.MIN_VALUE;

    private TerrainSurfaceSmokeHarness() {
    }

    public static void install() {
        if (!ENABLED || subscription != null) {
            return;
        }
        TerrainSurfaceAccess access = TerrainSurfaceManager.INSTANCE.access();
        subscription = access.subscribe(TerrainSurfaceSmokeHarness::onUpdate);
        Initializer.LOGGER.info("TERRAIN_SURFACE_HARNESS subscribed available={} replayChunks={}",
                access.isAvailable(), access.currentChunks().size());
    }

    public static void onUploadFrame(long frame) {
        if (!METRICS_ENABLED || frame == lastMetricsFrame || (frame & 63L) != 0L) {
            return;
        }
        lastMetricsFrame = frame;
        TerrainSurfaceMetrics.Snapshot metrics = TerrainSurfaceManager.INSTANCE.metricsSnapshot();
        Initializer.LOGGER.info(
                "TERRAIN_SURFACE_METRICS frame={} subscribers={} sectionCaptures={} accepted={} rejected={} publications={} removals={} dirtyColumns={} fallbackColumns={} fallbackProbeBlocks={} liveSurfaceChunks={} liveSurfaceBytes={} captureAllocations={} captureBytes={} captureNanos={} acceptedPublicationNanos={}",
                frame, metrics.subscribers(), metrics.sectionCaptures(), metrics.acceptedSectionCaptures(),
                metrics.rejectedSectionCaptures(), metrics.chunkSurfacePublications(),
                metrics.chunkSurfaceRemovals(), metrics.dirtyColumns(), metrics.fallbackColumns(),
                metrics.fallbackProbeBlocks(), metrics.liveSurfaceChunks(), metrics.liveSurfaceBytes(),
                metrics.captureAllocations(), metrics.sectionCaptureBytes(), metrics.sectionCaptureNanos(),
                metrics.acceptedPublicationNanos());
    }

    public static void shutdown() {
        if (subscription != null) {
            subscription.close();
            subscription = null;
            Initializer.LOGGER.info("TERRAIN_SURFACE_HARNESS unsubscribed events={}", events);
        }
    }

    private static void onUpdate(TerrainSurfaceUpdate update) {
        events++;
        if (update.type() == TerrainSurfaceUpdateType.CHUNK_PUBLISHED) {
            TerrainSurfaceChunkSnapshot snapshot = update.snapshot().orElseThrow();
            IntBuffer states = snapshot.stateIds();
            IntBuffer heights = snapshot.heights();
            int minHeight = Integer.MAX_VALUE;
            int maxHeight = Integer.MIN_VALUE;
            int present = 0;
            for (int i = 0; i < TerrainSurfaceChunkSnapshot.COLUMNS; i++) {
                int state = states.get(i);
                if (state >= 0) {
                    int height = heights.get(i);
                    minHeight = Math.min(minHeight, height);
                    maxHeight = Math.max(maxHeight, height);
                    present++;
                }
            }
            if (events <= 8 || (events & 63L) == 0L) {
                Initializer.LOGGER.info(
                        "TERRAIN_SURFACE_EVENT type=CHUNK_PUBLISHED epoch={} dimension={} chunk={} {} generation={} dirtyColumns={} present={} heightRange={}..{}",
                        snapshot.worldEpoch(), snapshot.dimensionId(), snapshot.chunkX(), snapshot.chunkZ(),
                        snapshot.generation(), countDirty(update), present,
                        present == 0 ? "empty" : Integer.toString(minHeight),
                        present == 0 ? "empty" : Integer.toString(maxHeight));
            }
        } else {
            Initializer.LOGGER.info("TERRAIN_SURFACE_EVENT type={} world={} chunk={} generation={}",
                    update.type(), update.world().map(Object::toString).orElse("none"),
                    update.chunk().map(Object::toString).orElse("none"), update.generation());
        }
    }

    private static int countDirty(TerrainSurfaceUpdate update) {
        int count = 0;
        for (int word = 0; word < 4; word++) {
            count += Long.bitCount(update.dirtyColumns().get(word));
        }
        return count;
    }
}
