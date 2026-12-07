package net.vulkanmod.dev;

import com.google.gson.GsonBuilder;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.vulkanmod.Initializer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Development-only measurement of the real Create fallback block-entity path. */
public final class CreateFallbackPerfProbe {
    private static final boolean ACTIVE = Boolean.getBoolean("vulkanmod.devMode")
            && Boolean.getBoolean("vulkanmod.devCreatePerfProbe");
    private static final int WARMUP = Integer.getInteger("vulkanmod.createPerf.warmup", 240);
    private static final int SAMPLES = Integer.getInteger("vulkanmod.createPerf.frames", 720);
    private static final String OUTPUT = System.getProperty(
            "vulkanmod.createPerf.output", "run/validation-artifacts/phase8-create");

    public enum Category {
        SHAFT, COGWHEEL, WATER_WHEEL_SMALL, WATER_WHEEL_LARGE,
        PRESS, MIXER, BELT, OTHER_KINETIC, OTHER_CREATE
    }

    private static final class Scope {
        private final Category category;
        private final String rendererClass;
        private final long start = System.nanoTime();
        private int vertices;
        private long bytes;

        private Scope(Category category, String rendererClass) {
            this.category = category;
            this.rendererClass = rendererClass;
        }
    }

    private static final class CategoryFrame {
        private long calls;
        private long cpuNs;
        private long vertices;
        private long bytes;
    }

    private static final class Frame {
        private final int index;
        private long renderNs;
        private long immediateDraws;
        private long immediateBytes;
        private long dynamicDraws;
        private long dynamicVertices;
        private long dynamicRawBytes;
        private long dynamicCpuNs;
        private long dynamicPreparationNs;
        private long dynamicPackingNs;
        private long dynamicPushNs;
        private long dynamicRawUploadNs;
        private long dynamicDrawNs;
        private long pushPayloadWrites;
        private long pushPayloadBufferAllocations;
        private long pushConstantCommands;
        private final Map<Integer, Long> dynamicGeometryIdentities = new LinkedHashMap<>();
        private final EnumMap<Category, CategoryFrame> categories = new EnumMap<>(Category.class);
        private final Map<String, Long> rendererCalls = new LinkedHashMap<>();

        private Frame(int index) {
            this.index = index;
        }
    }

    private static final ThreadLocal<ArrayDeque<Scope>> SCOPES =
            ThreadLocal.withInitial(ArrayDeque::new);
    private static Frame[] frames;
    private static Frame current;
    private static long frameStart;
    private static int frameIndex;
    private static boolean written;
    private static final ThreadLocal<Boolean> RAW_UPLOAD_ARMED =
            ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Long> RAW_UPLOAD_START = new ThreadLocal<>();

    private CreateFallbackPerfProbe() {
    }

    public static boolean active() {
        return ACTIVE;
    }

    public static void beginFrame() {
        if (!ACTIVE || written) return;
        if (frames == null) {
            frames = new Frame[WARMUP + SAMPLES];
            for (int i = 0; i < frames.length; i++) frames[i] = new Frame(i);
            Initializer.LOGGER.info("CREATE_FALLBACK_PERF_ARM warmup={} frames={} output={}",
                    WARMUP, SAMPLES, OUTPUT);
        }
        if (frameIndex >= frames.length) {
            current = null;
            return;
        }
        if (frameIndex == WARMUP) {
            CreateOptimizationPerfProbe.reset();
        }
        current = frames[frameIndex++];
        frameStart = System.nanoTime();
    }

    public static void endFrame() {
        if (!ACTIVE || current == null || written) return;
        current.renderNs = System.nanoTime() - frameStart;
        current = null;
        if (frameIndex == frames.length) writeResult();
    }

    public static void begin(BlockEntity blockEntity, BlockEntityRenderer<?> renderer) {
        if (!ACTIVE || current == null || blockEntity == null || renderer == null
                || blockEntity.getLevel() == null) return;
        String rendererClass = renderer.getClass().getName();
        String entityClass = blockEntity.getClass().getName();
        String blockId = String.valueOf(blockEntity.getBlockState().getBlock());
        if (!rendererClass.startsWith("com.simibubi.create.")
                && !entityClass.startsWith("com.simibubi.create.")
                && !blockId.contains("create")) return;
        SCOPES.get().push(new Scope(classify(rendererClass, entityClass, blockId), rendererClass));
    }

    public static void end() {
        if (!ACTIVE) return;
        ArrayDeque<Scope> scopes = SCOPES.get();
        if (scopes.isEmpty()) return;
        Scope scope = scopes.pop();
        CategoryFrame category = current == null ? null
                : current.categories.computeIfAbsent(scope.category, ignored -> new CategoryFrame());
        if (category == null) return;
        category.calls++;
        category.cpuNs += System.nanoTime() - scope.start;
        category.vertices += scope.vertices;
        category.bytes += scope.bytes;
        current.rendererCalls.merge(scope.rendererClass, 1L, Long::sum);
    }

    public static void vertex(int vertexBytes) {
        if (!ACTIVE || current == null || SCOPES.get().isEmpty()) return;
        Scope scope = SCOPES.get().peek();
        scope.vertices++;
        scope.bytes += Math.max(0, vertexBytes);
    }

    public static void immediateDraw(long bytes) {
        if (!ACTIVE || current == null) return;
        current.immediateDraws++;
        current.immediateBytes += Math.max(0L, bytes);
    }

    public static void dynamicDraw(int vertices, long rawBytes, long cpuNs, long preparationNs,
                                   long packingNs, long pushNs, long drawNs,
                                   int geometryIdentity) {
        if (!ACTIVE || current == null) return;
        current.dynamicDraws++;
        current.dynamicVertices += Math.max(0, vertices);
        current.dynamicRawBytes += Math.max(0L, rawBytes);
        current.dynamicCpuNs += Math.max(0L, cpuNs);
        current.dynamicPreparationNs += Math.max(0L, preparationNs);
        current.dynamicPackingNs += Math.max(0L, packingNs);
        current.dynamicPushNs += Math.max(0L, pushNs);
        current.dynamicDrawNs += Math.max(0L, drawNs);
        current.dynamicGeometryIdentities.merge(geometryIdentity, 1L, Long::sum);
    }

    public static void armDynamicRawUpload() {
        if (ACTIVE && current != null) RAW_UPLOAD_ARMED.set(true);
    }

    public static boolean beginDynamicRawUpload() {
        if (!ACTIVE || current == null || !RAW_UPLOAD_ARMED.get()) return false;
        RAW_UPLOAD_ARMED.set(false);
        RAW_UPLOAD_START.set(System.nanoTime());
        return true;
    }

    public static void endDynamicRawUpload() {
        Long start = RAW_UPLOAD_START.get();
        if (start != null) {
            RAW_UPLOAD_START.remove();
            dynamicRawUploadNanos(System.nanoTime() - start);
        }
    }

    private static void dynamicRawUploadNanos(long nanos) {
        if (!ACTIVE || current == null) return;
        current.dynamicRawUploadNs += Math.max(0L, nanos);
    }

    public static void pushPayloadBufferAllocation() {
        if (!ACTIVE || current == null) return;
        current.pushPayloadBufferAllocations++;
    }

    public static void pushPayloadWrite() {
        if (!ACTIVE || current == null) return;
        current.pushPayloadWrites++;
    }

    public static void pushConstantCommand() {
        if (!ACTIVE || current == null) return;
        current.pushConstantCommands++;
    }

    private static Category classify(String rendererClass, String entityClass, String blockId) {
        String text = (rendererClass + ' ' + entityClass + ' ' + blockId).toLowerCase(java.util.Locale.ROOT);
        if (text.contains("waterwheel") || text.contains("water_wheel"))
            return text.contains("large") ? Category.WATER_WHEEL_LARGE : Category.WATER_WHEEL_SMALL;
        if (text.contains("shaft")) return Category.SHAFT;
        if (text.contains("cogwheel")) return Category.COGWHEEL;
        if (text.contains("press")) return Category.PRESS;
        if (text.contains("mixer")) return Category.MIXER;
        if (text.contains("belt")) return Category.BELT;
        if (text.contains("kinetic")) return Category.OTHER_KINETIC;
        return Category.OTHER_CREATE;
    }

    private static void writeResult() {
        written = true;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("warmupFrames", WARMUP);
        result.put("sampleFrames", SAMPLES);
        result.put("categoryNames", Category.values());
        result.put("frames", Arrays.asList(frames));
        result.put("rendererClasses", rendererClassSummary());
        result.put("summary", summarize());
        result.put("optimization", CreateOptimizationPerfProbe.snapshot());
        result.put("createOptimizationDecision", net.vulkanmod.integration.create.CreateKineticOptimizationPolicy.currentDecision());
        result.put("selectedCreateImplementation", net.vulkanmod.integration.create.CreateGpuRenderer.selectedImplementation());
        if (net.vulkanmod.integration.create.CreateGpuRenderer.requested()) {
            result.put("gpuApiCensus", net.vulkanmod.integration.create.CreateGpuRenderer.census());
        }
        try {
            Path directory = Path.of(OUTPUT);
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("create_fallback_perf.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(result));
            Initializer.LOGGER.info("CREATE_FALLBACK_PERF_COMPLETE frames={} path={}",
                    SAMPLES, directory.resolve("create_fallback_perf.json"));
            if (Boolean.getBoolean("vulkanmod.createPerf.exit")) {
                net.minecraft.client.Minecraft.getInstance().stop();
                System.exit(0);
            }
        } catch (IOException exception) {
            Initializer.LOGGER.error("CREATE_FALLBACK_PERF_WRITE_FAIL path={}", OUTPUT, exception);
        }
    }

    private static Map<String, Object> summarize() {
        Map<String, Object> summary = new LinkedHashMap<>();
        for (Category category : Category.values()) {
            List<Long> cpu = new ArrayList<>();
            long calls = 0, vertices = 0, bytes = 0;
            for (int i = WARMUP; i < frames.length; i++) {
                CategoryFrame frame = frames[i].categories.get(category);
                if (frame == null) continue;
                cpu.add(frame.cpuNs);
                calls += frame.calls;
                vertices += frame.vertices;
                bytes += frame.bytes;
            }
            cpu.sort(Long::compareTo);
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("calls", calls);
            values.put("vertices", vertices);
            values.put("bytes", bytes);
            values.put("meanNsPerFrame", mean(cpu));
            values.put("p95NsPerFrame", percentile(cpu, 0.95));
            summary.put(category.name(), values);
        }
        long dynamicDraws = 0L;
        long dynamicVertices = 0L;
        long dynamicRawBytes = 0L;
        long dynamicCpuNs = 0L;
        long dynamicPreparationNs = 0L;
        long dynamicPackingNs = 0L;
        long dynamicPushNs = 0L;
        long dynamicRawUploadNs = 0L;
        long dynamicDrawNs = 0L;
        long pushPayloadWrites = 0L;
        long pushPayloadBufferAllocations = 0L;
        long pushConstantCommands = 0L;
        Map<Integer, Long> identities = new LinkedHashMap<>();
        for (int i = WARMUP; i < frames.length; i++) {
            Frame frame = frames[i];
            dynamicDraws += frame.dynamicDraws;
            dynamicVertices += frame.dynamicVertices;
            dynamicRawBytes += frame.dynamicRawBytes;
            dynamicCpuNs += frame.dynamicCpuNs;
            dynamicPreparationNs += frame.dynamicPreparationNs;
            dynamicPackingNs += frame.dynamicPackingNs;
            dynamicPushNs += frame.dynamicPushNs;
            dynamicRawUploadNs += frame.dynamicRawUploadNs;
            dynamicDrawNs += frame.dynamicDrawNs;
            pushPayloadWrites += frame.pushPayloadWrites;
            pushPayloadBufferAllocations += frame.pushPayloadBufferAllocations;
            pushConstantCommands += frame.pushConstantCommands;
            frame.dynamicGeometryIdentities.forEach((identity, count) -> identities.merge(identity, count, Long::sum));
        }
        Map<String, Object> dynamic = new LinkedHashMap<>();
        dynamic.put("draws", dynamicDraws);
        dynamic.put("vertices", dynamicVertices);
        dynamic.put("rawBytes", dynamicRawBytes);
        dynamic.put("cpuNs", dynamicCpuNs);
        dynamic.put("preparationNs", dynamicPreparationNs);
        dynamic.put("packingNs", dynamicPackingNs);
        dynamic.put("pushNs", dynamicPushNs);
        dynamic.put("rawUploadNs", dynamicRawUploadNs);
        dynamic.put("drawNs", dynamicDrawNs);
        dynamic.put("pushPayloadWrites", pushPayloadWrites);
        dynamic.put("pushPayloadBufferAllocations", pushPayloadBufferAllocations);
        dynamic.put("pushConstantCommands", pushConstantCommands);
        dynamic.put("geometryIdentityCount", identities.size());
        summary.put("GPU_CONTRACT", dynamic);
        return summary;
    }

    private static Map<String, Long> rendererClassSummary() {
        Map<String, Long> result = new LinkedHashMap<>();
        for (int i = WARMUP; i < frames.length; i++) {
            for (Map.Entry<String, Long> entry : frames[i].rendererCalls.entrySet()) {
                result.merge(entry.getKey(), entry.getValue(), Long::sum);
            }
        }
        return result;
    }

    private static long mean(List<Long> values) {
        if (values.isEmpty()) return 0L;
        long sum = 0L;
        for (long value : values) sum += value;
        return sum / values.size();
    }

    private static long percentile(List<Long> values, double percentile) {
        if (values.isEmpty()) return 0L;
        int index = Math.min(values.size() - 1, Math.max(0,
                (int) Math.ceil(values.size() * percentile) - 1));
        return values.get(index);
    }
}
