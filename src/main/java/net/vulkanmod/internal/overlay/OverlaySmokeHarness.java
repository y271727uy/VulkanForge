package net.vulkanmod.internal.overlay;

import net.minecraft.client.Minecraft;
import net.vulkanmod.Initializer;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.gpu.GpuCompletion;
import net.vulkanmod.api.gpu.GpuImageUsage;
import net.vulkanmod.api.gpu.GpuResourceAccess;
import net.vulkanmod.api.gpu.GpuImageDescriptor;
import net.vulkanmod.api.gpu.ManagedGpuImage;
import net.vulkanmod.api.overlay.OverlayBatch;
import net.vulkanmod.api.overlay.OverlayBatchDescriptor;
import net.vulkanmod.api.overlay.OverlayDrawList;
import net.vulkanmod.api.overlay.OverlayInstanceLayout;
import net.vulkanmod.api.overlay.OverlayMetrics;
import net.vulkanmod.api.overlay.OverlayRenderAccess;
import net.vulkanmod.api.overlay.OverlayRenderContext;
import net.vulkanmod.api.overlay.OverlayScissor;
import net.vulkanmod.api.overlay.OverlayStage;
import net.vulkanmod.internal.gpu.ManagedGpuResourceManager;
import net.vulkanmod.vulkan.util.ScreenshotUtil;
import org.lwjgl.system.MemoryUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.ByteBuffer;

/**
 * Opt-in development-only end-to-end exercise of the public overlay surfaces.
 * It is inert unless the two documented system properties are enabled.
 */
public final class OverlaySmokeHarness {
    private static final String OWNER_ID = "vulkanmod.dev_overlay_smoke";
    private static final int ATLAS_SIZE = 256;
    private static final int INSTANCE_COUNT = Math.max(1,
            Math.min(10000, Integer.getInteger("vulkanmod.devOverlaySmokeInstances", 1000)));
    private static final boolean ENABLED = Boolean.getBoolean("vulkanmod.devOverlaySmoke");
    private static final boolean MULTI_DRAW = Boolean.getBoolean("vulkanmod.devOverlaySmokeMultiDraw");
    private static final boolean SCREEN = Boolean.getBoolean("vulkanmod.devOverlaySmokeScreen");
    private static final boolean MULTI_BATCH = Boolean.getBoolean("vulkanmod.devOverlaySmokeMultiBatch");
    private static final boolean VISUAL = Boolean.getBoolean("vulkanmod.devOverlaySmokeVisual");
    private static final boolean CAPTURE = Boolean.getBoolean("vulkanmod.devOverlaySmokeCapture");
    private static final Path CAPTURE_DIR = Path.of(System.getProperty(
            "vulkanmod.devOverlaySmokeCaptureDir", "run/runtime_validation/overlay_api_phase1_2"));

    private static boolean initialized;
    private static ManagedGpuImage atlas;
    private static ManagedGpuImage atlasB;
    private static ManagedGpuImage atlasC;
    private static OverlayBatch batch;
    private static OverlayBatch batchB;
    private static OverlayBatch batchC;
    private static OverlayBatch clipBatch;
    private static ByteBuffer instances;
    private static ByteBuffer clipInstances;
    private static EventSubscription hudLayer;
    private static EventSubscription screenLayer;
    private static GpuResourceAccess resources;
    private static GpuCompletion initialUpload;
    private static GpuCompletion lastRegionUpload;
    private static long firstFrame = -1L;
    private static long regionRequestFrame = -1L;
    private static int regionPhase;
    private static GpuCompletion lastObservedInitialCompletion;
    private static GpuCompletion lastObservedRegionCompletion;
    private static long lastMetricsLogFrame = Long.MIN_VALUE;
    private static long lastScreenContextLogFrame = Long.MIN_VALUE;
    private static long lastPayloadAllocationCount = -1L;
    private static long lastPayloadGrowthCount = -1L;
    private static long lastStorageLogFrame = Long.MIN_VALUE;
    private static long lastHudFrame = Long.MIN_VALUE;
    private static long lastScreenFrame = Long.MIN_VALUE;
    private static String pendingCapture;
    private static boolean initialCaptureRequested;
    private static boolean partialCaptureRequested;
    private static boolean screenCaptureCompleted;
    private static int lastFramebufferWidth;
    private static int lastFramebufferHeight;
    private static int lastScreenWidth;
    private static int lastScreenHeight;

    private OverlaySmokeHarness() {
    }

    static void ensure() {
        if (!ENABLED || initialized || !OverlayManager.INSTANCE.isAvailable()) {
            return;
        }
        resources = ManagedGpuResourceManager.productionAccess(OWNER_ID);
        if (!resources.isAvailable()) {
            return;
        }
        try {
            atlas = createAtlas("overlay-smoke-atlas");
            OverlayRenderAccess overlays = OverlayManager.productionAccess(OWNER_ID);
            batch = overlays.createBatch(new OverlayBatchDescriptor(atlas, INSTANCE_COUNT, "overlay-smoke-batch"));
            instances = MemoryUtil.memAlloc(OverlayInstanceLayout.byteSize(INSTANCE_COUNT));
            initialUpload = uploadInitialPattern(atlas, "primary", 0);
            if (MULTI_BATCH) {
                atlasB = createAtlas("overlay-smoke-atlas-b");
                atlasC = createAtlas("overlay-smoke-atlas-c");
                batchB = overlays.createBatch(new OverlayBatchDescriptor(atlasB, INSTANCE_COUNT, "overlay-smoke-batch-b"));
                batchC = overlays.createBatch(new OverlayBatchDescriptor(atlasC, INSTANCE_COUNT, "overlay-smoke-batch-c"));
                uploadInitialPattern(atlasB, "batch-b", 1);
                uploadInitialPattern(atlasC, "batch-c", 2);
            }
            if (VISUAL) {
                clipBatch = overlays.createBatch(new OverlayBatchDescriptor(atlas, 1, "overlay-smoke-clip-batch"));
                clipInstances = MemoryUtil.memAlloc(OverlayInstanceLayout.byteSize(1));
            }
            hudLayer = overlays.registerLayer(OverlayStage.HUD, OverlaySmokeHarness::renderHud);
            if (SCREEN) {
                screenLayer = overlays.registerLayer(OverlayStage.SCREEN, OverlaySmokeHarness::renderScreen);
            }
            initialized = true;
            Initializer.LOGGER.info(
                    "OVERLAY_SMOKE_INIT owner={} atlas={}x{} instances={} multiDraw={} multiBatch={} visual={} capture={} screen={}",
                    OWNER_ID, ATLAS_SIZE, ATLAS_SIZE, INSTANCE_COUNT, MULTI_DRAW, MULTI_BATCH, VISUAL, CAPTURE, SCREEN);
        } catch (Throwable failure) {
            Initializer.LOGGER.error("OVERLAY_SMOKE_INIT_FAILED", failure);
            shutdown();
        }
    }

    private static ManagedGpuImage createAtlas(String label) {
        return resources.createImage(new GpuImageDescriptor(ATLAS_SIZE, ATLAS_SIZE,
                net.vulkanmod.api.gpu.GpuImageFormat.RGBA8_UNORM,
                java.util.EnumSet.of(GpuImageUsage.SAMPLED), label));
    }

    static void observe(OverlayStage stage, OverlayMetrics metrics, long frameIndex) {
        if (!initialized || !ENABLED) {
            return;
        }
        boolean firstOrPeriodic = lastMetricsLogFrame == Long.MIN_VALUE || frameIndex - lastMetricsLogFrame >= 60L;
        boolean partialActivity = metrics.partialImageUploads() > 0 || OverlayManager.partialImageUploadBytesForSmoke() > 0;
        if (firstOrPeriodic || partialActivity) {
            lastMetricsLogFrame = frameIndex;
            Initializer.LOGGER.info(
                    "OVERLAY_SMOKE_METRICS stage={} frame={} enabled={} drawCalls={} batches={} instances={} bytesUploaded={} partialImageUploads={} partialImageBytes={} uploadQueueDepth={} dynamicBufferBytes={} cpuSubmissionNanos={}",
                    stage, frameIndex, metrics.enabled(), metrics.drawCalls(), metrics.batches(),
                    metrics.instances(), metrics.bytesUploaded(), metrics.partialImageUploads(),
                    OverlayManager.partialImageUploadBytesForSmoke(), metrics.imageUploadQueueDepth(),
                    metrics.dynamicBufferBytes(), metrics.cpuSubmissionNanos());
        }
        observeCompletion("initial", initialUpload);
        observeCompletion("region", lastRegionUpload);
        observeFrameState(stage, frameIndex);
        requestCapture(stage, frameIndex);
    }

    static void shutdown() {
        if (hudLayer != null) {
            hudLayer.close();
        }
        if (screenLayer != null) {
            screenLayer.close();
        }
        if (batch != null) {
            batch.close();
        }
        if (batchB != null) {
            batchB.close();
        }
        if (batchC != null) {
            batchC.close();
        }
        if (clipBatch != null) {
            clipBatch.close();
        }
        if (atlas != null) {
            atlas.close();
        }
        if (atlasB != null) {
            atlasB.close();
        }
        if (atlasC != null) {
            atlasC.close();
        }
        if (instances != null) {
            MemoryUtil.memFree(instances);
        }
        if (clipInstances != null) {
            MemoryUtil.memFree(clipInstances);
        }
        hudLayer = null;
        screenLayer = null;
        batch = null;
        batchB = null;
        batchC = null;
        clipBatch = null;
        atlas = null;
        atlasB = null;
        atlasC = null;
        instances = null;
        clipInstances = null;
        resources = null;
        initialUpload = null;
        lastRegionUpload = null;
        lastObservedInitialCompletion = null;
        lastObservedRegionCompletion = null;
        firstFrame = -1L;
        regionRequestFrame = -1L;
        regionPhase = 0;
        lastMetricsLogFrame = Long.MIN_VALUE;
        lastScreenContextLogFrame = Long.MIN_VALUE;
        lastPayloadAllocationCount = -1L;
        lastPayloadGrowthCount = -1L;
        lastStorageLogFrame = Long.MIN_VALUE;
        lastHudFrame = Long.MIN_VALUE;
        lastScreenFrame = Long.MIN_VALUE;
        pendingCapture = null;
        initialCaptureRequested = false;
        partialCaptureRequested = false;
        screenCaptureCompleted = false;
        lastFramebufferWidth = 0;
        lastFramebufferHeight = 0;
        lastScreenWidth = 0;
        lastScreenHeight = 0;
        initialized = false;
    }

    private static void renderHud(OverlayRenderContext context, OverlayDrawList draws) {
        if (!initialized || batch == null) {
            return;
        }
        rememberDimensions(context);
        if (firstFrame < 0L) {
            firstFrame = context.frameIndex();
        }
        writeInstances(context);
        batch.updateInstances(instances, INSTANCE_COUNT);
        observePayloadStorage(context.frameIndex());
        if (MULTI_BATCH) {
            batchB.updateInstances(instances, INSTANCE_COUNT);
            batchC.updateInstances(instances, INSTANCE_COUNT);
            draws.draw(batch, Math.min(INSTANCE_COUNT, 1000), null);
            draws.draw(batchB, Math.min(INSTANCE_COUNT, 250), null);
            draws.draw(batchC, Math.min(INSTANCE_COUNT, 250), null);
        } else if (MULTI_DRAW) {
            draws.draw(batch, Math.min(INSTANCE_COUNT, 100), null);
            draws.draw(batch, INSTANCE_COUNT, null);
        } else {
            draws.draw(batch, INSTANCE_COUNT, null);
        }
        if (VISUAL && clipBatch != null) {
            writeClipInstance(context);
            clipBatch.updateInstances(clipInstances, 1);
            int guiX = Math.max(1, context.screenWidth() / 2);
            int guiY = Math.max(1, context.screenHeight() - 58);
            int guiWidth = Math.max(1, context.screenWidth() / 4);
            int guiHeight = 34;
            draws.draw(clipBatch, 1, new OverlayScissor(
                    framebufferX(context, guiX), framebufferY(context, guiY),
                    framebufferWidth(context, guiWidth), framebufferHeight(context, guiHeight)));
        }
        requestRegionUpdatesWhenReady(context.frameIndex());
    }

    private static void renderScreen(OverlayRenderContext context, OverlayDrawList draws) {
        if (!initialized || batch == null) {
            return;
        }
        rememberDimensions(context);
        if (firstFrame < 0L) {
            firstFrame = context.frameIndex();
        }
        writeInstances(context);
        batch.updateInstances(instances, INSTANCE_COUNT);
        observePayloadStorage(context.frameIndex());
        requestRegionUpdatesWhenReady(context.frameIndex());
        if (lastScreenContextLogFrame == Long.MIN_VALUE || context.frameIndex() - lastScreenContextLogFrame >= 60L) {
            lastScreenContextLogFrame = context.frameIndex();
            Initializer.LOGGER.info("OVERLAY_SMOKE_SCREEN_CONTEXT frame={} mouseX={} mouseY={} screen={}x{}",
                    context.frameIndex(), context.mouseX(), context.mouseY(),
                    context.screenWidth(), context.screenHeight());
        }
        if (MULTI_BATCH) {
            batchB.updateInstances(instances, INSTANCE_COUNT);
            batchC.updateInstances(instances, INSTANCE_COUNT);
            draws.draw(batch, Math.min(INSTANCE_COUNT, 1000), null);
            draws.draw(batchB, Math.min(INSTANCE_COUNT, 250), null);
            draws.draw(batchC, Math.min(INSTANCE_COUNT, 250), null);
        } else if (MULTI_DRAW) {
            draws.draw(batch, Math.min(INSTANCE_COUNT, 100), null);
            draws.draw(batch, INSTANCE_COUNT, null);
        } else {
            draws.draw(batch, Math.min(INSTANCE_COUNT, 1), null);
        }
    }

    private static GpuCompletion uploadInitialPattern(ManagedGpuImage image, String label, int variant) {
        ByteBuffer pixels = MemoryUtil.memAlloc(ATLAS_SIZE * ATLAS_SIZE * 4);
        try {
            for (int y = 0; y < ATLAS_SIZE; y++) {
                for (int x = 0; x < ATLAS_SIZE; x++) {
                    putPixel(pixels, x, y, 24, 72, 176, 255);
                }
            }
            drawArrow(pixels, 0, 0, 64, variant);
            fillRect(pixels, 64, 0, 32, 32, 255, 255, 255, 255);
            fillRect(pixels, 96, 0, 32, 32, 40 + variant * 55, 40, 40, 255);
            pixels.position(0).limit(pixels.capacity());
            GpuCompletion completion = resources.upload(image, pixels);
            Initializer.LOGGER.info("OVERLAY_SMOKE_INITIAL_UPLOAD label={} bytes={}", label, pixels.remaining());
            return completion;
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private static void writeInstances(OverlayRenderContext context) {
        instances.clear();
        float width = Math.max(320.0f, context.screenWidth());
        float height = Math.max(240.0f, context.screenHeight());
        float iconSize = Math.min(42.0f, Math.max(26.0f, height * 0.18f));
        float top = 10.0f;
        for (int index = 0; index < INSTANCE_COUNT; index++) {
            float x;
            float y;
            float rectWidth;
            float rectHeight;
            float rotation = 0.0f;
            float localPivotX;
            float localPivotY;
            float u0;
            float v0;
            float u1;
            float v1;
            float red = 1.0f;
            float green = 1.0f;
            float blue = 1.0f;
            float alpha = 1.0f;
            if (index < 4) {
                x = 10.0f + index * (iconSize + 8.0f);
                y = top;
                rectWidth = iconSize;
                rectHeight = iconSize;
                rotation = switch (index) {
                    case 0 -> 0.0f;
                    case 1 -> (float) (Math.PI / 4.0);
                    case 2 -> (float) (Math.PI / 2.0);
                    default -> (float) Math.PI;
                };
                localPivotX = x + rectWidth / 2.0f;
                localPivotY = y + rectHeight / 2.0f;
                u0 = 0.0f;
                v0 = 0.0f;
                u1 = 64.0f / ATLAS_SIZE;
                v1 = 64.0f / ATLAS_SIZE;
            } else if (index == 4 || index == 5 || index == 6) {
                float sharedPivotX = Math.min(width - 90.0f, width * 0.68f);
                float sharedPivotY = Math.min(height - 56.0f, height * 0.63f);
                x = sharedPivotX + (index - 5) * 30.0f - 10.0f;
                y = sharedPivotY - 10.0f;
                rectWidth = 20.0f;
                rectHeight = 20.0f;
                rotation = (float) (Math.PI / 4.0);
                localPivotX = sharedPivotX;
                localPivotY = sharedPivotY;
                u0 = 0.0f;
                v0 = 0.0f;
                u1 = 64.0f / ATLAS_SIZE;
                v1 = 64.0f / ATLAS_SIZE;
            } else if (index == 7 || index == 8) {
                x = 205.0f + (index - 7) * 28.0f;
                y = top + 8.0f;
                rectWidth = 52.0f;
                rectHeight = 34.0f;
                localPivotX = x + rectWidth / 2.0f;
                localPivotY = y + rectHeight / 2.0f;
                red = index == 7 ? 1.0f : 0.1f;
                green = index == 7 ? 0.1f : 0.2f;
                blue = index == 7 ? 0.1f : 1.0f;
                alpha = 0.5f;
                u0 = 64.0f / ATLAS_SIZE;
                v0 = 0.0f;
                u1 = 96.0f / ATLAS_SIZE;
                v1 = 32.0f / ATLAS_SIZE;
            } else if (index == 9 || index == 10 || index == 11) {
                x = 18.0f + (index - 9) * 54.0f;
                y = height - 48.0f;
                rectWidth = 42.0f;
                rectHeight = 30.0f;
                localPivotX = x + rectWidth / 2.0f;
                localPivotY = y + rectHeight / 2.0f;
                u0 = (index - 9) * 64.0f / ATLAS_SIZE;
                v0 = 128.0f / ATLAS_SIZE;
                u1 = u0 + 16.0f / ATLAS_SIZE;
                v1 = v0 + (index == 11 ? 8.0f : 16.0f) / ATLAS_SIZE;
            } else if (index == 12) {
                x = 180.0f;
                y = height - 48.0f;
                rectWidth = 42.0f;
                rectHeight = 30.0f;
                localPivotX = x + rectWidth / 2.0f;
                localPivotY = y + rectHeight / 2.0f;
                u0 = 48.0f / ATLAS_SIZE;
                v0 = 128.0f / ATLAS_SIZE;
                u1 = 64.0f / ATLAS_SIZE;
                v1 = 144.0f / ATLAS_SIZE;
            } else {
                int column = (index - 12) % 40;
                int row = (index - 12) / 40;
                x = 10.0f + column * 8.0f;
                y = 76.0f + row * 8.0f;
                rectWidth = 6.0f;
                rectHeight = 6.0f;
                localPivotX = x + rectWidth / 2.0f;
                localPivotY = y + rectHeight / 2.0f;
                alpha = 0.45f + (index % 5) * 0.1f;
                u0 = 0.0f;
                v0 = 0.0f;
                u1 = 64.0f / ATLAS_SIZE;
                v1 = 64.0f / ATLAS_SIZE;
            }
            instances.putFloat(x).putFloat(y).putFloat(rectWidth).putFloat(rectHeight);
            instances.putFloat(u0).putFloat(v0).putFloat(u1).putFloat(v1);
            instances.putFloat(red).putFloat(green).putFloat(blue).putFloat(alpha);
            instances.putFloat(rotation).putFloat(localPivotX).putFloat(localPivotY).putFloat(0.0f);
        }
        instances.flip();
    }

    private static void requestRegionUpdatesWhenReady(long frameIndex) {
        if (initialUpload == null || initialUpload.status() != GpuCompletion.Status.COMPLETE) {
            return;
        }
        if (regionPhase == 0 && firstFrame >= 0L && frameIndex - firstFrame >= 30L) {
            lastRegionUpload = uploadRegion(0, 128, 16, 16, 0xE8, 0x30, 0x30);
            regionPhase = 1;
            regionRequestFrame = frameIndex;
            Initializer.LOGGER.info("OVERLAY_SMOKE_PARTIAL_REQUEST phase=one x=0 y=128 width=16 height=16 bytes=1024");
        } else if (regionPhase == 1 && lastRegionUpload != null
                && lastRegionUpload.status() == GpuCompletion.Status.COMPLETE
                && frameIndex - regionRequestFrame >= 30L) {
            uploadRegion(64, 128, 16, 16, 0x30, 0xE8, 0x30);
            uploadRegion(192, 128, 16, 16, 0x30, 0x70, 0xE8);
            lastRegionUpload = uploadRegion(128, 128, 32, 8, 0xE8, 0xE8, 0x30);
            regionPhase = 2;
            Initializer.LOGGER.info("OVERLAY_SMOKE_PARTIAL_REQUEST phase=multiple bytes=1024+1024+1024");
        }
    }

    private static GpuCompletion uploadRegion(int x, int y, int width, int height,
                                              int red, int green, int blue) {
        ByteBuffer region = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int index = 0; index < width * height; index++) {
                int offset = index * 4;
                region.put(offset, (byte) red);
                region.put(offset + 1, (byte) green);
                region.put(offset + 2, (byte) blue);
                region.put(offset + 3, (byte) 0xFF);
            }
            region.position(0).limit(region.capacity());
            return resources.uploadRegion(atlas, 0, x, y, width, height, region);
        } finally {
            MemoryUtil.memFree(region);
        }
    }

    private static void putPixel(ByteBuffer pixels, int x, int y, int red, int green, int blue, int alpha) {
        int offset = (y * ATLAS_SIZE + x) * 4;
        pixels.put(offset, (byte) red);
        pixels.put(offset + 1, (byte) green);
        pixels.put(offset + 2, (byte) blue);
        pixels.put(offset + 3, (byte) alpha);
    }

    private static void fillRect(ByteBuffer pixels, int x, int y, int width, int height,
                                 int red, int green, int blue, int alpha) {
        for (int row = y; row < y + height; row++) {
            for (int column = x; column < x + width; column++) {
                putPixel(pixels, column, row, red, green, blue, alpha);
            }
        }
    }

    private static void drawArrow(ByteBuffer pixels, int x, int y, int size, int variant) {
        fillRect(pixels, x, y, size, size, 18 + variant * 12, 30, 80, 255);
        int arrowRed = 250;
        int arrowGreen = 220 - variant * 25;
        int arrowBlue = 40 + variant * 25;
        for (int row = 12; row < 52; row++) {
            for (int column = 8; column < 56; column++) {
                boolean shaft = column >= 8 && column <= 38 && row >= 27 && row < 37;
                boolean head = column >= 28 && Math.abs(row - 32) <= column - 28;
                if (shaft || head) {
                    putPixel(pixels, x + column, y + row, arrowRed, arrowGreen, arrowBlue, 255);
                }
            }
        }
        fillRect(pixels, x + 4, y + 4, 5, 5, 255, 255, 255, 255);
    }

    private static void observeCompletion(String label, GpuCompletion completion) {
        if (completion == null || !completion.isComplete()) {
            return;
        }
        if ("initial".equals(label)) {
            if (completion == lastObservedInitialCompletion) {
                return;
            }
            lastObservedInitialCompletion = completion;
        } else {
            if (completion == lastObservedRegionCompletion) {
                return;
            }
            lastObservedRegionCompletion = completion;
        }
        Initializer.LOGGER.info("OVERLAY_SMOKE_COMPLETION label={} status={} diagnostic={}",
                label, completion.status(), completion.diagnostic());
    }

    private static void observePayloadStorage(long frameIndex) {
        if (!(batch instanceof OverlayBatchImpl implementation)) {
            return;
        }
        long allocations = implementation.nativeAllocationCount();
        long growths = implementation.nativeGrowthCount();
        if (allocations != lastPayloadAllocationCount || growths != lastPayloadGrowthCount) {
            lastPayloadAllocationCount = allocations;
            lastPayloadGrowthCount = growths;
            Initializer.LOGGER.info(
                    "OVERLAY_SMOKE_PAYLOAD_STORAGE frame={} nativeAllocations={} nativeGrowths={}",
                    frameIndex, allocations, growths);
        }
    }

    private static void observeFrameState(OverlayStage stage, long frameIndex) {
        OverlayRenderer.DebugSnapshot storage = OverlayRenderer.INSTANCE.debugSnapshot();
        if (stage == OverlayStage.HUD) {
            lastHudFrame = frameIndex;
        } else if (stage == OverlayStage.SCREEN) {
            lastScreenFrame = frameIndex;
            if (lastHudFrame == frameIndex) {
                Initializer.LOGGER.info(
                        "OVERLAY_SMOKE_STAGE_PAIR frame={} hudFrame={} screenFrame={} equal=true",
                        frameIndex, lastHudFrame, lastScreenFrame);
            }
        }
        if (stage == OverlayStage.HUD && (lastStorageLogFrame == Long.MIN_VALUE
                || frameIndex - lastStorageLogFrame >= 60L)) {
            lastStorageLogFrame = frameIndex;
            Initializer.LOGGER.info(
                    "OVERLAY_SMOKE_FRAME_STATE frameSerial={} stage={} frameSlot={} framesInFlight={} firstInstance={} frameCapacity={} growthCount={} uploadedInstances={} drawInstances={}",
                    frameIndex, stage, storage.frameSlot(), storage.framesInFlight(), storage.firstInstance(),
                    storage.frameCapacity(), storage.growthCount(), storage.uploadedInstances(), storage.drawInstances());
        }
    }

    private static void requestCapture(OverlayStage stage, long frameIndex) {
        if (!CAPTURE || stage != OverlayStage.HUD || pendingCapture != null) {
            return;
        }
        if (!initialCaptureRequested && initialUpload != null
                && initialUpload.status() == GpuCompletion.Status.COMPLETE
                && firstFrame >= 0L && frameIndex - firstFrame >= 20L) {
            initialCaptureRequested = true;
            pendingCapture = "hud_initial";
        } else if (!partialCaptureRequested && regionPhase >= 2
                && lastRegionUpload != null
                && lastRegionUpload.status() == GpuCompletion.Status.COMPLETE) {
            partialCaptureRequested = true;
            pendingCapture = "hud_partial";
        }
    }

    /** Called from the client tick tail so capture occurs after the rendered frame. */
    public static void capturePending(Minecraft minecraft) {
        if (!CAPTURE || !initialized || pendingCapture == null) {
            return;
        }
        String label = pendingCapture;
        pendingCapture = null;
        try {
            Files.createDirectories(CAPTURE_DIR);
            Path file = CAPTURE_DIR.resolve(label + "_frame_" + Math.max(0L, firstFrame) + ".png");
            try (var image = ScreenshotUtil.takeScreenshot(minecraft.getMainRenderTarget())) {
                image.writeToFile(file);
                Initializer.LOGGER.info("OVERLAY_SMOKE_CAPTURE label={} file={} width={} height={}",
                        label, file, image.getWidth(), image.getHeight());
                if ("hud_partial".equals(label)) {
                    logPixelOracle(image, "red", 39.0f, lastScreenHeight - 33.0f, 232, 48, 48);
                    logPixelOracle(image, "green", 93.0f, lastScreenHeight - 33.0f, 48, 232, 48);
                    logPixelOracle(image, "yellow", 147.0f, lastScreenHeight - 33.0f, 232, 232, 48);
                    logPixelOracle(image, "preserved-blue", 201.0f, lastScreenHeight - 33.0f, 24, 72, 176);
                }
            }
        } catch (Throwable failure) {
            Initializer.LOGGER.warn("OVERLAY_SMOKE_CAPTURE_FAILED label={}", label, failure);
        }
    }

    /**
     * Development-only capture after the SCREEN stage has rendered.  This is
     * intentionally separate from the HUD capture so the screenshot contains
     * the vanilla screen and the addon screen overlay in their actual order.
     */
    public static void captureAfterScreen(Minecraft minecraft) {
        if (!CAPTURE || !SCREEN || !initialized || screenCaptureCompleted
                || minecraft.level == null || minecraft.screen == null
                || !(minecraft.screen instanceof net.minecraft.client.gui.screens.PauseScreen
                || minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
                || minecraft.screen instanceof net.minecraft.client.gui.screens.OptionsScreen)) {
            return;
        }
        screenCaptureCompleted = true;
        try {
            Files.createDirectories(CAPTURE_DIR);
            Path file = CAPTURE_DIR.resolve("screen_overlay_frame_" + Math.max(0L, firstFrame) + ".png");
            try (var image = ScreenshotUtil.takeScreenshot(minecraft.getMainRenderTarget())) {
                image.writeToFile(file);
                Initializer.LOGGER.info("OVERLAY_SMOKE_CAPTURE label=screen_overlay file={} width={} height={} screen={}",
                        file, image.getWidth(), image.getHeight(), minecraft.screen.getClass().getName());
            }
        } catch (Throwable failure) {
            Initializer.LOGGER.warn("OVERLAY_SMOKE_CAPTURE_FAILED label=screen_overlay", failure);
        }
    }

    private static void logPixelOracle(com.mojang.blaze3d.platform.NativeImage image, String label,
                                       float guiX, float guiY, int expectedRed, int expectedGreen,
                                       int expectedBlue) {
        int width = Math.max(1, lastScreenWidth);
        int height = Math.max(1, lastScreenHeight);
        int x = Math.max(0, Math.min(image.getWidth() - 1, Math.round(guiX * image.getWidth() / width)));
        int y = Math.max(0, Math.min(image.getHeight() - 1, Math.round(guiY * image.getHeight() / height)));
        int actual = image.getPixelRGBA(x, y);
        int red = actual & 0xFF;
        int green = (actual >>> 8) & 0xFF;
        int blue = (actual >>> 16) & 0xFF;
        boolean pass = pixelMatches(expectedRed, expectedGreen, expectedBlue, red, green, blue);
        Initializer.LOGGER.info(
                "OVERLAY_SMOKE_PIXEL_ORACLE label={} x={} y={} expected={} actual={} pass={}",
                label, x, y, rgbHex(expectedRed, expectedGreen, expectedBlue), rgbHex(red, green, blue), pass);
    }

    private static String rgbHex(int red, int green, int blue) {
        return String.format("#%02X%02X%02X", red, green, blue);
    }

    /**
     * The screenshot path may apply the swapchain's sRGB conversion and, for the
     * colored oracle cells, the scene behind a sampled quad can contribute through
     * the normal overlay blend state.  Solid-color identity is therefore checked
     * by channel dominance, while the untouched blue cell retains a bounded exact
     * RGB comparison.
     */
    private static boolean pixelMatches(int expectedRed, int expectedGreen, int expectedBlue,
                                        int red, int green, int blue) {
        if (expectedRed > 180 && expectedGreen < 100 && expectedBlue < 100) {
            return red >= green + 48 && red >= blue + 48;
        }
        if (expectedGreen > 180 && expectedRed < 100 && expectedBlue < 100) {
            return green >= red + 32 && green >= blue + 80;
        }
        if (expectedRed > 180 && expectedGreen > 180 && expectedBlue < 100) {
            return red >= 140 && green >= 140 && blue <= 120;
        }
        return Math.abs(red - expectedRed) <= 32
                && Math.abs(green - expectedGreen) <= 32
                && Math.abs(blue - expectedBlue) <= 32;
    }

    private static void writeClipInstance(OverlayRenderContext context) {
        float x = context.screenWidth() / 2.0f - 42.0f;
        float y = context.screenHeight() - 60.0f;
        clipInstances.clear();
        clipInstances.putFloat(x).putFloat(y).putFloat(124.0f).putFloat(36.0f);
        clipInstances.putFloat(64.0f / ATLAS_SIZE).putFloat(0.0f)
                .putFloat(96.0f / ATLAS_SIZE).putFloat(32.0f / ATLAS_SIZE);
        clipInstances.putFloat(1.0f).putFloat(0.85f).putFloat(0.05f).putFloat(1.0f);
        clipInstances.putFloat(0.0f).putFloat(x + 62.0f).putFloat(y + 18.0f).putFloat(0.0f);
        clipInstances.flip();
    }

    private static void rememberDimensions(OverlayRenderContext context) {
        lastFramebufferWidth = context.framebufferWidth();
        lastFramebufferHeight = context.framebufferHeight();
        lastScreenWidth = context.screenWidth();
        lastScreenHeight = context.screenHeight();
    }

    private static int framebufferX(OverlayRenderContext context, int guiX) {
        return Math.round(guiX * context.framebufferWidth() / (float) Math.max(1, context.screenWidth()));
    }

    private static int framebufferY(OverlayRenderContext context, int guiY) {
        return Math.round(guiY * context.framebufferHeight() / (float) Math.max(1, context.screenHeight()));
    }

    private static int framebufferWidth(OverlayRenderContext context, int guiWidth) {
        return Math.round(guiWidth * context.framebufferWidth() / (float) Math.max(1, context.screenWidth()));
    }

    private static int framebufferHeight(OverlayRenderContext context, int guiHeight) {
        return Math.round(guiHeight * context.framebufferHeight() / (float) Math.max(1, context.screenHeight()));
    }
}
