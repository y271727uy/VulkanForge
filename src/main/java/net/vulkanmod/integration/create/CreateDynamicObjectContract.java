package net.vulkanmod.integration.create;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.vulkanmod.Initializer;
import net.vulkanmod.integration.CompatEnvironment;
import net.vulkanmod.integration.CompatModDetection;
import net.vulkanmod.dev.CreateFallbackPerfProbe;
import net.vulkanmod.dev.CreateOptimizationPerfProbe;
import net.vulkanmod.render.PipelineManager;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.mesh.PersistentExternalMesh;
import net.vulkanmod.vulkan.memory.mesh.PersistentExternalMeshCache;
import net.vulkanmod.vulkan.memory.buffer.IndexBuffer;
import net.vulkanmod.vulkan.memory.buffer.index.AutoIndexBuffer;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Create 6.0.8-specific dynamic object contract. The original 88-byte push
 * path remains the fallback; persistent geometry and the narrow batch adapter
 * are admitted only after the same live-BE and stock-pipeline guards pass.
 */
public final class CreateDynamicObjectContract {
    public static final String PROPERTY = "vulkanmod.devCreateDynamicDraw";
    public static final String PERSISTENT_PROPERTY = "vulkanmod.devCreatePersistentMesh";
    public static final String OPTIMIZATION_PROPERTY = "vulkanmod.createKineticOptimization";
    public static final String TARGET_CREATE = CompatEnvironment.VALIDATED_CREATE_VERSION;
    public static final String TARGET_FLYWHEEL = CompatEnvironment.VALIDATED_FLYWHEEL_VERSION;

    public enum OptimizationMode {
        AUTO, ON, OFF
    }

    private static final boolean EXACT_TARGET;
    private static final Class<?> WATER_WHEEL_CLASS;
    private static final Method STANDARD_ROTATION;
    private static final CreateRawGeometryAccess RAW_GEOMETRY;
    private static final PersistentExternalMeshCache<Object> PERSISTENT_MESHES =
            new PersistentExternalMeshCache<>();
    private static boolean failureReported;
    private static boolean sampleReported;
    private static boolean layoutReported;
    private static long acceptedDraws;
    private static long staleRejectedDraws;
    private static long geometryPackCount;
    private static long geometryPackBytes;
    private static long geometryPackNanos;
    private static long meshUploadFallbackFrames;
    private static boolean uploadFallbackReported;
    private static int lastActiveWorldIdentity;
    private static int activeWorldCount;
    private static long resourceGeneration;
    private static long deviceGeneration = 1L;

    static {
        Class<?> waterWheel = null;
        Method standardRotation = null;
        CreateRawGeometryAccess rawGeometry = null;
        boolean exact = false;
        try {
            CompatEnvironment environment = CompatModDetection.snapshot();
            exact = environment.createVersionSupported()
                    && environment.flywheelVersionSupported()
                    && !environment.detectionFailed();
            if (exact) {
                ClassLoader loader = CreateDynamicObjectContract.class.getClassLoader();
                Class<?> renderer = Class.forName(
                        "com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer", false, loader);
                Class<?> sbb = Class.forName("net.createmod.catnip.render.SuperByteBuffer", false, loader);
                Class<?> kinetic = Class.forName(
                        "com.simibubi.create.content.kinetics.base.KineticBlockEntity", false, loader);
                waterWheel = Class.forName(
                        "com.simibubi.create.content.kinetics.waterwheel.WaterWheelBlockEntity", false, loader);
                standardRotation = renderer.getMethod("standardKineticRotationTransform", sbb, kinetic, int.class);
                rawGeometry = CreateRawGeometryAccess.create();
            }
        } catch (Throwable failure) {
            exact = false;
            reportFailureOnce("Create dynamic object contract is unavailable; using the original fallback", failure);
        }
        EXACT_TARGET = exact;
        WATER_WHEEL_CLASS = waterWheel;
        STANDARD_ROTATION = standardRotation;
        RAW_GEOMETRY = rawGeometry;
    }

    private CreateDynamicObjectContract() {
    }

    public static boolean exactTarget() {
        return EXACT_TARGET;
    }

    public static boolean developmentEnabled() {
        return Boolean.getBoolean(PROPERTY) && EXACT_TARGET;
    }

    public static OptimizationMode parseOptimizationMode(String value) {
        return switch (CreateKineticOptimizationPolicy.parseMode(value)) {
            case AUTO -> OptimizationMode.AUTO;
            case ON -> OptimizationMode.ON;
            case OFF -> OptimizationMode.OFF;
        };
    }

    public static OptimizationMode optimizationMode() {
        return parseOptimizationMode(System.getProperty(OPTIMIZATION_PROPERTY));
    }

    public static boolean productionOptimizationEnabled() {
        return CreateKineticOptimizationPolicy.effectiveEnabled();
    }

    public static boolean pathEnabled() {
        boolean productionEnabled = productionOptimizationEnabled();
        return EXACT_TARGET && (developmentEnabled()
                || Boolean.getBoolean(PERSISTENT_PROPERTY)
                || productionEnabled);
    }

    public static boolean persistentMeshEnabled() {
        boolean productionEnabled = productionOptimizationEnabled();
        if (!EXACT_TARGET) {
            return false;
        }
        return Boolean.getBoolean(PERSISTENT_PROPERTY) || productionEnabled;
    }

    public static boolean shouldCreatePipeline() {
        return pathEnabled() && !CreateGpuRenderer.requested();
    }

    /**
     * Admission policy kept separate so the stock-renderer guard can
     * be tested without constructing a client renderer.
     */
    public static int contractSize() {
        return DynamicObjectDrawData.CONTRACT_SIZE;
    }

    /**
     * Attempts one water-wheel draw. Returning false is the admission token
     * for the mixin to leave Create's original renderer active.
     */
    public static boolean tryDraw(Object blockEntity, Object superBuffer, PoseStack pose, int light) {
        if (!pathEnabled()
                || WATER_WHEEL_CLASS == null
                || !WATER_WHEEL_CLASS.isInstance(blockEntity)
                || RAW_GEOMETRY == null
                || STANDARD_ROTATION == null
                || pose == null
                || !RenderSystem.isOnRenderThread()
                ) {
            return false;
        }

        // Keep Phase 7 stale-BE and virtual-world safety ahead of admission.
        // The proof path is deliberately limited to a live BE in a real
        // ClientLevel; Ponder/schematic render worlds remain on Create's path.
        if (!(blockEntity instanceof BlockEntity entity)
                || entity.isRemoved()
                || !(entity.getLevel() instanceof ClientLevel level)
                || level.getBlockEntity(entity.getBlockPos()) != entity) {
            staleRejectedDraws++;
            return false;
        }

        // The API implementation has its own admission/resources and must never depend on an old
        // push-constant pipeline being present. Its queue is active only inside the world BER stage.
        if (CreateGpuRenderer.requested()) {
            return tryDrawGpu(blockEntity, superBuffer, pose, light, level);
        }

        GraphicsPipeline pipeline = PipelineManager.getCreateKineticDynamicPipeline();
        Renderer renderer = Renderer.getInstance();
        if (pipeline == null || renderer == null || DeviceManager.deviceProperties == null
                || pipeline.getPushConstants() == null
                || pipeline.getPushConstants().getSize() != DynamicObjectDrawData.CONTRACT_SIZE
                || pipeline.getPushConstants().getSize() > DeviceManager.deviceProperties.limits().maxPushConstantsSize()) {
            return false;
        }

        if (!layoutReported) {
            layoutReported = true;
            Initializer.LOGGER.info("CREATE_DYNAMIC_CONTRACT_LAYOUT contractBytes={} maxPushConstantsSize={} "
                            + "objectTransformOffset={} instanceColorOffset={} instanceLightOffset={}",
                    DynamicObjectDrawData.CONTRACT_SIZE,
                    DeviceManager.deviceProperties.limits().maxPushConstantsSize(),
                    DynamicObjectDrawData.OBJECT_TRANSFORM_OFFSET,
                    DynamicObjectDrawData.INSTANCE_COLOR_OFFSET,
                    DynamicObjectDrawData.INSTANCE_LIGHT_OFFSET);
        }

        long start = System.nanoTime();
        boolean productionPath = productionOptimizationEnabled();
        CreateDrawState previousState = null;
        try {
            // This is the exact Create transform entry point. Calling it first
            // preserves rotation center, facing, kinetic angle, light, color,
            // and debugger/overstress state before we snapshot the result.
            STANDARD_ROTATION.invoke(null, superBuffer, blockEntity, light);
            CreateRawGeometryAccess.GeometryReference geometryReference = RAW_GEOMETRY.geometryReference(superBuffer);
            CreateRawGeometryAccess.DynamicState dynamic = RAW_GEOMETRY.snapshotDynamicState(superBuffer, pose);
            if (geometryReference == null || dynamic == null || geometryReference.vertexCount() <= 0) return false;

            if (persistentMeshEnabled()) {
                long lookupStart = System.nanoTime();
                PersistentExternalMesh mesh = PERSISTENT_MESHES.getOrCreate(
                        geometryReference.geometryIdentity(), resourceGeneration, deviceGeneration,
                        () -> {
                            try {
                                CreateRawGeometryAccess.GeometrySnapshot packed = RAW_GEOMETRY.snapshotGeometry(superBuffer);
                                if (packed == null) return null;
                                geometryPackCount++;
                                geometryPackBytes += packed.byteCount();
                                geometryPackNanos += packed.packingNanos();
                                CreateOptimizationPerfProbe.geometryPack(packed.packingNanos());
                                return new PersistentExternalMeshCache.UploadData(packed.bytes(), packed.vertexCount());
                            } catch (ReflectiveOperationException failure) {
                                reportFailureOnce("Create persistent geometry packing failed; original fallback remains active", failure);
                                if (productionPath) {
                                    CreateKineticOptimizationPolicy.tripCircuitBreaker(
                                            "persistent mesh geometry packing failure", failure);
                                }
                                return null;
                            }
                        });
                CreateOptimizationPerfProbe.persistentMeshLookup(System.nanoTime() - lookupStart);
                if (mesh == null || !mesh.ready()) {
                    // The original Create renderer remains responsible for this
                    // wheel until the transfer completion callback marks READY.
                    if (mesh != null) {
                        meshUploadFallbackFrames++;
                        if (!uploadFallbackReported) {
                            uploadFallbackReported = true;
                            Initializer.LOGGER.info("CREATE_PERSISTENT_MESH_FALLBACK_UPLOAD identity={} state=UPLOADING", geometryReference.geometryIdentity());
                        }
                    }
                    return false;
                }
                DynamicObjectDrawData drawData = new DynamicObjectDrawData(
                        dynamic.objectTransform(), dynamic.colorR(), dynamic.colorG(), dynamic.colorB(),
                        dynamic.colorA(), dynamic.packedLight());
                if (CreateKineticBatchRenderer.enqueue(mesh, CreateInstanceData.from(drawData))) {
                    acceptedDraws++;
                    return true;
                }
                previousState = CreateDrawState.capture(renderer, pipeline);
                VRenderSystem.setGuiRenderPass(false);
                RenderType solid = RenderType.solid();
                solid.setupRenderState();
                VRenderSystem.applyModelViewMatrix(RenderSystem.getModelViewMatrix());
                VRenderSystem.applyProjectionMatrix(RenderSystem.getProjectionMatrix());
                VRenderSystem.calculateMVP();
                VRenderSystem.setPrimitiveTopologyGL(GL11.GL_TRIANGLES);
                renderer.bindGraphicsPipeline(pipeline);
                VTextureSelector.bindCurrentWorldLightTexture();
                VTextureSelector.bindShaderTextures(pipeline);
                renderer.uploadAndBindUBOs(pipeline);
                ByteBuffer pushData = drawData.writeToThreadLocal();
                renderer.pushConstantsExplicit(pipeline, pushData);
                AutoIndexBuffer quads = renderer.getDrawer().getQuadsIndexBuffer();
                quads.checkCapacity(mesh.vertexCount());
                IndexBuffer indexBuffer = quads.getIndexBuffer();
                renderer.getDrawer().drawIndexed(mesh.vertexBuffer(), indexBuffer,
                        quads.getIndexCount(mesh.vertexCount()));
                mesh.markUsed(renderer.getFrameSerial());
                acceptedDraws++;
                return true;
            }

            CreateRawGeometryAccess.GeometrySnapshot geometry = RAW_GEOMETRY.snapshotGeometry(superBuffer);
            if (geometry == null || geometry.vertexCount() <= 0) return false;

            CreateRawGeometryAccess.Snapshot snapshot = new CreateRawGeometryAccess.Snapshot(
                    geometry.bytes(), geometry.vertexCount(), geometry.geometryIdentity(),
                    dynamic.objectTransform(), dynamic.colorR(), dynamic.colorG(), dynamic.colorB(),
                    dynamic.colorA(), dynamic.packedLight(), dynamic.diffuseEnabled(), geometry.packingNanos());
            if (snapshot.vertexCount() <= 0) return false;
            long preparationNs = System.nanoTime() - start;

            if (!sampleReported) {
                sampleReported = true;
                ByteBuffer sample = snapshot.bytes().duplicate().order(ByteOrder.nativeOrder());
                Initializer.LOGGER.info(
                        "CREATE_DYNAMIC_CONTRACT_SAMPLE vertices={} rawBytes={} geometryIdentity={} "
                                + "position=({}, {}, {}) uv2=({}, {}) normal=0x{} matrix={} "
                                + "color=({}, {}, {}, {}) packedLight={} blockLight={} skyLight={} diffuse={}",
                        snapshot.vertexCount(), snapshot.byteCount(), System.identityHashCode(snapshot.geometryIdentity()),
                        sample.getFloat(0), sample.getFloat(4), sample.getFloat(8),
                        sample.getShort(24), sample.getShort(26), Integer.toHexString(sample.getInt(28)), snapshot.objectTransform(),
                        snapshot.colorR(), snapshot.colorG(), snapshot.colorB(), snapshot.colorA(),
                        snapshot.packedLight(), DynamicObjectDrawData.blockLight(snapshot.packedLight()),
                        DynamicObjectDrawData.skyLight(snapshot.packedLight()), snapshot.diffuseEnabled());
            }

            DynamicObjectDrawData drawData = new DynamicObjectDrawData(
                    snapshot.objectTransform(),
                    snapshot.colorR(), snapshot.colorG(), snapshot.colorB(), snapshot.colorA(),
                    snapshot.packedLight());

            RenderSystem.assertOnRenderThread();
            previousState = CreateDrawState.capture(renderer, pipeline);
            VRenderSystem.setGuiRenderPass(false);
            RenderType solid = RenderType.solid();
            solid.setupRenderState();

            VRenderSystem.applyModelViewMatrix(RenderSystem.getModelViewMatrix());
            VRenderSystem.applyProjectionMatrix(RenderSystem.getProjectionMatrix());
            VRenderSystem.calculateMVP();
            // Drawer converts QUADS to its shared triangle index buffer. The
            // Vulkan pipeline therefore consumes triangle-list topology.
            VRenderSystem.setPrimitiveTopologyGL(GL11.GL_TRIANGLES);

            renderer.bindGraphicsPipeline(pipeline);
            VTextureSelector.bindCurrentWorldLightTexture();
            VTextureSelector.bindShaderTextures(pipeline);
            renderer.uploadAndBindUBOs(pipeline);
            ByteBuffer pushData = drawData.writeToThreadLocal();
            long pushStart = System.nanoTime();
            renderer.pushConstantsExplicit(pipeline, pushData);
            long pushNs = System.nanoTime() - pushStart;
            CreateFallbackPerfProbe.pushConstantCommand();

            CreateFallbackPerfProbe.armDynamicRawUpload();
            long drawStart = System.nanoTime();
            renderer.getDrawer().draw(snapshot.bytes(), VertexFormat.Mode.QUADS,
                    com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK, snapshot.vertexCount());
            long drawNs = System.nanoTime() - drawStart;
            CreateFallbackPerfProbe.dynamicDraw(snapshot.vertexCount(), snapshot.byteCount(),
                    System.nanoTime() - start, preparationNs, snapshot.packingNanos(), pushNs,
                    drawNs,
                    System.identityHashCode(snapshot.geometryIdentity()));
            acceptedDraws++;
            int worldIdentity = System.identityHashCode(level);
            if (worldIdentity != lastActiveWorldIdentity) {
                lastActiveWorldIdentity = worldIdentity;
                activeWorldCount++;
                Initializer.LOGGER.info("CREATE_DYNAMIC_CONTRACT_WORLD_ACTIVE worldIdentity={} dimension={} "
                                + "activeWorldCount={} acceptedDraws={}",
                        worldIdentity, level.dimension().location(), activeWorldCount, acceptedDraws);
            }
            return true;
        } catch (Throwable failure) {
            reportFailureOnce("Create dynamic object draw rejected; original fallback remains active", failure);
            if (productionPath) {
                CreateKineticOptimizationPolicy.tripCircuitBreaker("optimized water-wheel draw failure", failure);
            }
            return false;
        } finally {
            try {
                if (RAW_GEOMETRY != null) {
                    RAW_GEOMETRY.reset(superBuffer);
                }
            } catch (Throwable failure) {
                reportFailureOnce("Create dynamic object reset failed", failure);
                if (productionPath) {
                    CreateKineticOptimizationPolicy.tripCircuitBreaker("optimized water-wheel reset failure", failure);
                }
            }
            if (previousState != null) {
                try {
                    RenderType.solid().clearRenderState();
                } catch (Throwable failure) {
                    reportFailureOnce("Create dynamic object render-state cleanup failed", failure);
                    if (productionPath) {
                        CreateKineticOptimizationPolicy.tripCircuitBreaker(
                                "optimized water-wheel render-state cleanup failure", failure);
                    }
                } finally {
                    try {
                        previousState.restore();
                    } catch (Throwable failure) {
                        reportFailureOnce("Create dynamic object state restoration failed", failure);
                        if (productionPath) {
                            CreateKineticOptimizationPolicy.tripCircuitBreaker(
                                    "optimized water-wheel state restoration failure", failure);
                        }
                    }
                }
            }
        }
    }

    private static boolean tryDrawGpu(Object blockEntity, Object superBuffer, PoseStack pose,
                                      int light, ClientLevel level) {
        int worldIdentity = System.identityHashCode(level);
        if (!CreateGpuRenderer.accepting(worldIdentity)) return false;
        boolean productionPath = productionOptimizationEnabled();
        try {
            STANDARD_ROTATION.invoke(null, superBuffer, blockEntity, light);
            var reference = RAW_GEOMETRY.geometryReference(superBuffer);
            var dynamic = RAW_GEOMETRY.snapshotDynamicState(superBuffer, pose);
            if (reference == null || dynamic == null || reference.vertexCount() <= 0) return false;
            var data = new DynamicObjectDrawData(dynamic.objectTransform(), dynamic.colorR(), dynamic.colorG(),
                    dynamic.colorB(), dynamic.colorA(), dynamic.packedLight());
            boolean persistent = persistentMeshEnabled();
            boolean batched = persistent && (productionPath || Boolean.getBoolean("vulkanmod.devCreateBatching"));
            boolean accepted = CreateGpuRenderer.enqueue(worldIdentity, reference.geometryIdentity(),
                    CreateInstanceData.from(data), () -> {
                        try {
                            var packed = RAW_GEOMETRY.snapshotGeometry(superBuffer);
                            if (packed == null) return null;
                            geometryPackCount++;
                            geometryPackBytes += packed.byteCount();
                            geometryPackNanos += packed.packingNanos();
                            CreateOptimizationPerfProbe.geometryPack(packed.packingNanos());
                            return new CreateGpuMeshCache.UploadData(packed.bytes(), packed.vertexCount());
                        } catch (ReflectiveOperationException failure) {
                            throw new IllegalStateException("Create GPU geometry packing failed", failure);
                        }
                    }, persistent, batched);
            if (accepted) {
                acceptedDraws++;
                if (worldIdentity != lastActiveWorldIdentity) {
                    lastActiveWorldIdentity = worldIdentity;
                    activeWorldCount++;
                }
            }
            return accepted;
        } catch (Throwable failure) {
            reportFailureOnce("Create GPU admission rejected; original Create path remains active", failure);
            if (productionPath) CreateKineticOptimizationPolicy.tripCircuitBreaker("GPU water-wheel admission failure", failure);
            return false;
        } finally {
            try {
                RAW_GEOMETRY.reset(superBuffer);
            } catch (Throwable failure) {
                reportFailureOnce("Create GPU buffer reset failed", failure);
                if (productionPath) CreateKineticOptimizationPolicy.tripCircuitBreaker("GPU water-wheel reset failure", failure);
            }
        }
    }

    public static long acceptedDraws() {
        return acceptedDraws;
    }

    public static long staleRejectedDraws() {
        return staleRejectedDraws;
    }

    public static int activeWorldCount() {
        return activeWorldCount;
    }

    public static void logLifecycleCensus() {
                Initializer.LOGGER.info("CREATE_DYNAMIC_CONTRACT_CENSUS acceptedDraws={} staleRejectedDraws={} activeWorldCount={} "
                        + "meshLookups={} meshHits={} meshMisses={} meshUploadsStarted={} meshUploadsCompleted={} "
                        + "meshEntries={} meshGpuBytes={} meshEvictions={} meshBudgetBytes={} "
                        + "meshUploadFallbackFrames={} "
                        + "geometryPackCount={} geometryPackBytes={} geometryPackNanos={} "
                        + "instancesQueued={} instancesFlushed={} batchGroups={} instancedDraws={} "
                        + "singleFallbackDraws={} instanceBufferBytes={} instanceBufferPeakInstances={} instanceBufferOverflows={}",
                acceptedDraws, staleRejectedDraws, activeWorldCount,
                PERSISTENT_MESHES.lookups(), PERSISTENT_MESHES.hits(), PERSISTENT_MESHES.misses(),
                PERSISTENT_MESHES.uploadsStarted(), PERSISTENT_MESHES.uploadsCompleted(),
                PERSISTENT_MESHES.entryCount(), PERSISTENT_MESHES.gpuBytes(), PERSISTENT_MESHES.evictions(),
                PERSISTENT_MESHES.budgetBytes(), meshUploadFallbackFrames, geometryPackCount, geometryPackBytes, geometryPackNanos,
                CreateKineticBatchRenderer.instancesQueued(), CreateKineticBatchRenderer.instancesFlushed(),
                CreateKineticBatchRenderer.batchGroups(), CreateKineticBatchRenderer.instancedDraws(),
                CreateKineticBatchRenderer.singleFallbackDraws(), CreateKineticBatchRenderer.instanceBufferBytes(),
                CreateKineticBatchRenderer.instanceBufferPeakInstances(), CreateKineticBatchRenderer.instanceBufferOverflows());
        Initializer.LOGGER.info("CREATE_OPTIMIZATION_PERF {}", CreateOptimizationPerfProbe.census());
        if (CreateGpuRenderer.requested()) Initializer.LOGGER.info("CREATE_GPU_API_CENSUS {}", CreateGpuRenderer.census());
    }

    public static void onResourceReload(long generation) {
        resourceGeneration = generation;
        CreateGpuRenderer.onResourceReload(generation);
        PERSISTENT_MESHES.clearForResourceGeneration(generation);
        CreateKineticBatchRenderer.onResourceReload();
    }

    public static void onDeviceResourcesRecreated() {
        deviceGeneration++;
        CreateGpuRenderer.onDeviceResourcesRecreated();
        PERSISTENT_MESHES.clearForDeviceGeneration(deviceGeneration);
        CreateKineticBatchRenderer.onDeviceResourcesRecreated();
    }

    public static void shutdownPersistentResources() {
        CreateGpuRenderer.shutdown();
        PERSISTENT_MESHES.clear();
        CreateKineticBatchRenderer.shutdown();
    }

    private static void reportFailureOnce(String message, Throwable failure) {
        if (!failureReported) {
            failureReported = true;
            Initializer.LOGGER.warn(message, failure);
        }
    }
}
