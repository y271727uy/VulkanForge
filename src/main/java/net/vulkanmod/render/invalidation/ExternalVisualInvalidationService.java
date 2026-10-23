package net.vulkanmod.render.invalidation;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.WorldRenderer;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.Collections;

/**
 * Generic client-world invalidation queue for external visual owners.
 *
 * <p>The queue contains only section coordinates. It never mutates renderer state
 * from a caller thread; {@link #drain(WorldRenderer)} is the render-thread boundary.</p>
 */
public final class ExternalVisualInvalidationService {
    private static final int MAX_SECTIONS_PER_REQUEST = 4096;
    private static final int MAX_DIAGNOSTIC_LOGS = 64;
    private static final Object LOCK = new Object();
    private static final Map<ClientLevel, PendingWorld> PENDING = new IdentityHashMap<>();
    private static final Set<BlockEntity> STALE_INVALIDATION_REQUESTED =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private static ClientLevel currentLevel;
    private static BlockPos diagnosticCenter;
    private static long currentEpoch;
    private static long diagnosticDrainLogs;
    private static long diagnosticStaleLogs;
    private static long diagnosticLifecycleLogs;

    private static long requestsBlock;
    private static long requestsSection;
    private static long requestsArea;
    private static long requestsBlockEntity;
    private static long requestsChunk;
    private static long deduplicatedRequests;
    private static long residentSectionsDirtied;
    private static long notResidentSections;
    private static long staleWorldRequestsDropped;
    private static long staleBeRenderAttempts;
    private static long staleBeRendersSuppressed;
    private static long fullRebuildFallbacks;
    private static long drainCount;
    private static long maxQueueSize;
    private static long nonRenderThreadDrainAttempts;
    private static long virtualWorldIgnored;

    private ExternalVisualInvalidationService() {
    }

    public static void onWorldChanged(ClientLevel level) {
        synchronized (LOCK) {
            currentLevel = level;
            currentEpoch++;
            STALE_INVALIDATION_REQUESTED.clear();
        }
    }

    /** Development-only locality filter for the active fixture trace. */
    public static void setDiagnosticCenter(BlockPos center) {
        synchronized (LOCK) {
            diagnosticCenter = center;
            diagnosticLifecycleLogs = 0;
        }
    }

    public static void invalidateBlock(Level level, BlockPos pos) {
        if (!(level instanceof ClientLevel clientLevel)) {
            synchronized (LOCK) {
                virtualWorldIgnored++;
            }
            return;
        }

        synchronized (LOCK) {
            requestsBlock++;
            enqueueBoundsLocked(clientLevel, SectionInvalidationRange.forBlock(
                    pos.getX(), pos.getY(), pos.getZ()));
        }
    }

    public static void invalidateBlockEntity(Level level, BlockPos pos) {
        if (!(level instanceof ClientLevel clientLevel)) {
            synchronized (LOCK) {
                virtualWorldIgnored++;
            }
            return;
        }

        synchronized (LOCK) {
            requestsBlockEntity++;
            enqueueSectionLocked(clientLevel,
                    Math.floorDiv(pos.getX(), 16),
                    Math.floorDiv(pos.getY(), 16),
                    Math.floorDiv(pos.getZ(), 16));
        }
    }

    public static void invalidateSection(Level level, int sectionX, int sectionY, int sectionZ) {
        if (!(level instanceof ClientLevel clientLevel)) {
            synchronized (LOCK) {
                virtualWorldIgnored++;
            }
            return;
        }

        synchronized (LOCK) {
            requestsSection++;
            enqueueSectionLocked(clientLevel, sectionX, sectionY, sectionZ);
        }
    }

    public static void invalidateArea(Level level, BlockPos min, BlockPos max) {
        if (!(level instanceof ClientLevel clientLevel)) {
            synchronized (LOCK) {
                virtualWorldIgnored++;
            }
            return;
        }

        synchronized (LOCK) {
            requestsArea++;
            enqueueBoundsLocked(clientLevel, SectionInvalidationRange.forBlockRange(
                    Math.min(min.getX(), max.getX()) - 1,
                    Math.min(min.getY(), max.getY()) - 1,
                    Math.min(min.getZ(), max.getZ()) - 1,
                    Math.max(min.getX(), max.getX()) + 1,
                    Math.max(min.getY(), max.getY()) + 1,
                    Math.max(min.getZ(), max.getZ()) + 1));
        }
    }

    public static void invalidateChunk(ClientLevel level, int chunkX, int chunkZ) {
        synchronized (LOCK) {
            requestsChunk++;
            int minSectionY = SectionPos.blockToSectionCoord(level.getMinBuildHeight());
            int maxSectionY = SectionPos.blockToSectionCoord(level.getMaxBuildHeight() - 1);
            PendingWorld pending = pendingWorldLocked(level);
            for (int sectionY = minSectionY; sectionY <= maxSectionY; sectionY++) {
                addSectionLocked(pending, packSection(chunkX, sectionY, chunkZ));
            }
            updateMaxQueueLocked();
        }
    }

    /** Applies queued requests once, before the normal section upload/graph pass. */
    public static void drain(WorldRenderer renderer) {
        if (!Minecraft.getInstance().isSameThread()) {
            synchronized (LOCK) {
                nonRenderThreadDrainAttempts++;
            }
            return;
        }

        // Development-only coordination point for the deterministic Phase 7.5
        // world-transition probe. Normal production runs never set this flag.
        if (Boolean.getBoolean("vulkanmod.devPhase75Probe")
                && Boolean.getBoolean("vulkanmod.devExternalInvalidationHoldDrain")) {
            return;
        }

        PendingWorld activeWork = null;
        long[] sections = new long[0];
        boolean fullRebuild = false;

        synchronized (LOCK) {
            drainCount++;
            ClientLevel activeLevel = currentLevel;
            Iterator<PendingWorld> iterator = PENDING.values().iterator();
            while (iterator.hasNext()) {
                PendingWorld pending = iterator.next();
                if (pending.level != activeLevel || pending.epoch != currentEpoch) {
                    staleWorldRequestsDropped += pending.size();
                    iterator.remove();
                }
            }

            if (activeLevel != null) {
                activeWork = PENDING.remove(activeLevel);
                if (activeWork != null && activeWork.epoch == currentEpoch) {
                    fullRebuild = activeWork.fullRebuild;
                    sections = activeWork.sections.toLongArray();
                } else if (activeWork != null) {
                    staleWorldRequestsDropped += activeWork.size();
                    activeWork = null;
                }
            }
        }

        if (activeWork == null) {
            return;
        }

        if (fullRebuild) {
            renderer.allChanged();
            if (developmentDiagnosticsEnabled() && diagnosticDrainLogs++ < MAX_DIAGNOSTIC_LOGS) {
                Initializer.LOGGER.info("VULKANMOD_EXTERNAL_INVALIDATION_DRAIN fullRebuild=true sections=0");
            }
            return;
        }

        for (long packed : sections) {
            int sectionX = unpackX(packed);
            int sectionY = unpackY(packed);
            int sectionZ = unpackZ(packed);
            boolean applied = renderer.setSectionDirtyIfResident(sectionX, sectionY, sectionZ, false);
            if (applied) {
                synchronized (LOCK) {
                    residentSectionsDirtied++;
                }
            } else {
                synchronized (LOCK) {
                    notResidentSections++;
                }
            }
        }

        if (developmentDiagnosticsEnabled() && diagnosticDrainLogs++ < MAX_DIAGNOSTIC_LOGS) {
            Initializer.LOGGER.info("VULKANMOD_EXTERNAL_INVALIDATION_DRAIN sections={} resident={} notResident={} queueMax={}",
                    sections.length, residentSectionsDirtied, notResidentSections, maxQueueSize);
        }
    }

    public static void recordStaleBlockEntityRenderAttempt(ClientLevel level, BlockEntity blockEntity,
                                                            boolean currentIdentityMatch) {
        boolean requestInvalidation;
        synchronized (LOCK) {
            staleBeRenderAttempts++;
            staleBeRendersSuppressed++;
            requestInvalidation = STALE_INVALIDATION_REQUESTED.add(blockEntity);
        }
        if (developmentDiagnosticsEnabled() && diagnosticStaleLogs++ < MAX_DIAGNOSTIC_LOGS) {
            Initializer.LOGGER.info("VULKANMOD_STALE_BE_RENDER_ATTEMPT type={} identity={} position={} removed={} currentIdentityMatch={} requestInvalidation={} section={},{},{}",
                    blockEntity.getType(), System.identityHashCode(blockEntity), blockEntity.getBlockPos(), blockEntity.isRemoved(), currentIdentityMatch,
                    requestInvalidation,
                    SectionPos.blockToSectionCoord(blockEntity.getBlockPos().getX()),
                    SectionPos.blockToSectionCoord(blockEntity.getBlockPos().getY()),
                    SectionPos.blockToSectionCoord(blockEntity.getBlockPos().getZ()));
        }
        if (requestInvalidation) {
            invalidateBlockEntity(level, blockEntity.getBlockPos());
        }
    }

    public static void recordBlockEntityLifecycle(ClientLevel level, BlockPos pos,
                                                   BlockEntity oldBlockEntity, BlockEntity newBlockEntity) {
        if (oldBlockEntity == null && newBlockEntity == null) {
            return;
        }
        if (oldBlockEntity != null) {
            synchronized (LOCK) {
                STALE_INVALIDATION_REQUESTED.add(oldBlockEntity);
            }
        }
        synchronized (LOCK) {
            if (diagnosticCenter != null && diagnosticCenter.distSqr(pos) > 32L * 32L) {
                return;
            }
        }
        if (!developmentDiagnosticsEnabled() || diagnosticLifecycleLogs++ >= MAX_DIAGNOSTIC_LOGS) {
            return;
        }
        String oldBlock = oldBlockEntity == null ? "null" : BuiltInRegistries.BLOCK.getKey(
                oldBlockEntity.getBlockState().getBlock()).toString();
        String newBlock = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
        BlockEntity current = level.getBlockEntity(pos);
        Initializer.LOGGER.info("VULKANMOD_INVALIDATION_TRACE pos={} oldBlock={} newBlock={} oldBE={} oldRemoved={} levelBE={} requestedSection={},{},{}",
                pos, oldBlock, newBlock, describe(oldBlockEntity),
                oldBlockEntity != null && oldBlockEntity.isRemoved(), describe(current),
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getY()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    }

    public static Snapshot snapshot() {
        synchronized (LOCK) {
            return new Snapshot(requestsBlock, requestsSection, requestsArea, requestsBlockEntity, requestsChunk,
                    deduplicatedRequests, residentSectionsDirtied, notResidentSections, staleWorldRequestsDropped,
                    staleBeRenderAttempts, staleBeRendersSuppressed, fullRebuildFallbacks, drainCount, maxQueueSize,
                    nonRenderThreadDrainAttempts, virtualWorldIgnored);
        }
    }

    /** Development-only epoch readout for the queued-request transition probe. */
    public static long diagnosticEpoch() {
        synchronized (LOCK) {
            return currentEpoch;
        }
    }

    public record Snapshot(long requestsBlock, long requestsSection, long requestsArea, long requestsBlockEntity,
                           long requestsChunk, long deduplicatedRequests, long residentSectionsDirtied,
                           long notResidentSections, long staleWorldRequestsDropped, long staleBeRenderAttempts,
                           long staleBeRendersSuppressed, long fullRebuildFallbacks, long drainCount,
                           long maxQueueSize, long nonRenderThreadDrainAttempts, long virtualWorldIgnored) {
    }

    private static void enqueueBoundsLocked(ClientLevel level, SectionInvalidationRange.Bounds bounds) {
        PendingWorld pending = pendingWorldLocked(level);
        if (bounds.size() > MAX_SECTIONS_PER_REQUEST) {
            pending.fullRebuild = true;
            pending.sections.clear();
            fullRebuildFallbacks++;
            updateMaxQueueLocked();
            return;
        }

        for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    addSectionLocked(pending, packSection(x, y, z));
                }
            }
        }
        updateMaxQueueLocked();
    }

    private static void enqueueSectionLocked(ClientLevel level, int sectionX, int sectionY, int sectionZ) {
        PendingWorld pending = pendingWorldLocked(level);
        addSectionLocked(pending, packSection(sectionX, sectionY, sectionZ));
        updateMaxQueueLocked();
    }

    private static PendingWorld pendingWorldLocked(ClientLevel level) {
        PendingWorld pending = PENDING.get(level);
        if (pending == null || (level == currentLevel && pending.epoch != currentEpoch)) {
            pending = new PendingWorld(level, currentEpoch);
            PENDING.put(level, pending);
        }
        return pending;
    }

    private static void addSectionLocked(PendingWorld pending, long packed) {
        if (pending.fullRebuild) {
            return;
        }
        if (!pending.sections.add(packed)) {
            deduplicatedRequests++;
        }
    }

    private static void updateMaxQueueLocked() {
        long size = 0;
        for (PendingWorld pending : PENDING.values()) {
            size += pending.size();
        }
        maxQueueSize = Math.max(maxQueueSize, size);
    }

    private static long packSection(int x, int y, int z) {
        return ((long) x & 0x3ffffffL) << 38
                | ((long) y & 0xfffL) << 26
                | ((long) z & 0x3ffffffL);
    }

    private static int unpackX(long packed) {
        return (int) (packed >> 38);
    }

    private static int unpackY(long packed) {
        return (int) (packed << 26 >> 52);
    }

    private static int unpackZ(long packed) {
        return (int) (packed << 38 >> 38);
    }

    private static String describe(BlockEntity blockEntity) {
        return blockEntity == null ? "null" : blockEntity.getClass().getSimpleName()
                + "@" + Integer.toHexString(System.identityHashCode(blockEntity));
    }

    private static boolean developmentDiagnosticsEnabled() {
        return Boolean.getBoolean("vulkanmod.devExternalInvalidationProbe");
    }

    private static final class PendingWorld {
        private final ClientLevel level;
        private final long epoch;
        private final LongOpenHashSet sections = new LongOpenHashSet();
        private boolean fullRebuild;

        private PendingWorld(ClientLevel level, long epoch) {
            this.level = level;
            this.epoch = epoch;
        }

        private long size() {
            return fullRebuild ? 1L : sections.size();
        }
    }
}
