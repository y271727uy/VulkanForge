package net.vulkanmod.integration.create;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.renderer.RenderType;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.PipelineManager;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.nio.file.Files;
import java.nio.file.Path;

/** Opt-in acceptance fixture. Only a Task10 world copy with a launcher snapshot may be mutated. */
public final class CreateStateValidation {
    private static final boolean ACTIVE = Boolean.getBoolean("vulkanmod.devMode")
            && Boolean.getBoolean("vulkanmod.devCreateStateValidation");
    private static int frame;
    private static boolean initialized;
    private static boolean scopesTested;
    private static long captureRequest;
    private static int captureWait;
    private static boolean savedImported;
    private static int savedQueue;
    private static int originalFrames;

    private CreateStateValidation() { }

    public static void tick(Minecraft minecraft) {
        if (!ACTIVE || minecraft.level == null || minecraft.player == null || minecraft.getOverlay() != null) return;
        if (!initialized) {
            String world = System.getProperty("vulkanmod.devAutoLoadWorld", "");
            Path snapshot = Path.of(System.getProperty("vulkanmod.devWorldSnapshot", "missing"));
            if (!world.startsWith("Task10Create") || !Files.isRegularFile(snapshot.resolve("level.dat"))) {
                throw new IllegalStateException("Task10 validation requires a dedicated world copy and snapshot");
            }
            testPolicyAndCapacity();
            placeFixture(minecraft);
            initialized = true;
            return;
        }
        if (captureRequest != 0) {
            var status = Renderer.getInstance().devCameraCaptureStatus(captureRequest);
            if (status == net.vulkanmod.dev.DevCameraCaptureHandoff.Status.PENDING) {
                check(++captureWait < 180, "capture timeout");
                return;
            }
            check(status == net.vulkanmod.dev.DevCameraCaptureHandoff.Status.COMPLETED, "safe capture completion");
            captureRequest = 0;
        }
        frame++;
        // Force visible particles independently of campfire random timing.
        if (minecraft.screen == null && frame % 3 == 0) {
            minecraft.level.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME,
                    -3.5, 102.2, 1.5, 0, 0.02, 0);
        }
        if (CreateKineticBatchRenderer.instanceBuffer() != null) {
            if (frame == 180) {
                originalFrames = Renderer.getFramesNum();
                savedImported = Initializer.CONFIG.embeddiumSettingsImported;
                savedQueue = Initializer.CONFIG.frameQueueSize;
                // Temporary in-memory override only, in the isolated runtime. No settings file is written.
                Initializer.CONFIG.embeddiumSettingsImported = false;
                Initializer.CONFIG.frameQueueSize = originalFrames == 2 ? 3 : 2;
                Renderer.scheduleSwapChainUpdate();
            }
            if (frame == 240) {
                check(Renderer.getFramesNum() != originalFrames, "frame queue recreation occurred");
                checkRecreatedCapacity();
                Initializer.CONFIG.frameQueueSize = savedQueue;
                Initializer.CONFIG.embeddiumSettingsImported = savedImported;
                Renderer.scheduleSwapChainUpdate();
            }
            if (frame == 280) {
                check(Renderer.getFramesNum() == originalFrames, "frame queue restored");
                checkRecreatedCapacity();
            }
        }
        if (frame == 300 || frame == 330) capture(minecraft, "world_" + frame);
        if (frame == 360) minecraft.setScreen(new InventoryScreen(minecraft.player));
        if (frame == 410) capture(minecraft, "inventory");
        if (frame == 440) minecraft.setScreen(null);
        if (frame == 480) {
            minecraft.player.setYRot(minecraft.player.getYRot() + 8);
            minecraft.player.yRotO = minecraft.player.getYRot();
        }
        if (frame == 540) capture(minecraft, "world_after_gui");
        if (frame == 580) {
            CreateDynamicObjectContract.logLifecycleCensus();
            if (CreateDrawState.leaks() != 0 || CreateKineticOptimizationPolicy.sessionCircuitBroken()) {
                throw new IllegalStateException("Task10 state validation detected a leak or circuit breaker");
            }
            if (CreateKineticOptimizationPolicy.effectiveEnabled()
                    && (CreateKineticBatchRenderer.instancedDraws() == 0 || CreateDrawState.checks() == 0 || !scopesTested)) {
                throw new IllegalStateException("Task10 ON run never exercised the batch path");
            }
            Initializer.LOGGER.info("CREATE_TASK10_VALIDATION_PASS decision={} stateChecks={} leaks={} scopesTested={}",
                    CreateKineticOptimizationPolicy.currentDecision(), CreateDrawState.checks(), CreateDrawState.leaks(), scopesTested);
            minecraft.stop();
        }
    }

    /** Called only while a world render pass is actively recording, never from runTick TAIL. */
    public static void drawProbe() {
        if (!ACTIVE || !initialized || scopesTested || frame < 60 || !Renderer.isRecording()) return;
        Renderer renderer = Renderer.getInstance();
        if (renderer.getBoundRenderPass() == null || !renderer.getBoundRenderPass().isActive()
                || PipelineManager.getCreateKineticDynamicPipeline() == null) return;
        testScopes();
        scopesTested = true;
    }

    private static void checkRecreatedCapacity() {
        long expected = (long) Renderer.getFramesNum() * CreateKineticBatchRenderer.configuredInitialCapacity()
                * CreateKineticBatchRenderer.INSTANCE_STRIDE;
        check(CreateKineticBatchRenderer.instanceBuffer().getBufferSize() == expected, "recreated capacity");
        Initializer.LOGGER.info("CREATE_TASK10_RECREATE_CAPACITY_PASS frames={} capacity={} bytes={}",
                Renderer.getFramesNum(), CreateKineticBatchRenderer.configuredInitialCapacity(), expected);
    }

    private static void testPolicyAndCapacity() {
        var env = CreateKineticOptimizationPolicy.Environment.supported();
        check(CreateKineticOptimizationPolicy.parseMode(null) == CreateKineticOptimizationPolicy.Mode.OFF, "default mode");
        check(CreateKineticOptimizationPolicy.evaluateConfigured(null, env, false).reason()
                == CreateKineticOptimizationPolicy.Reason.DISABLED_BY_DEFAULT, "default reason");
        check(CreateKineticOptimizationPolicy.evaluateConfigured("off", env, false).reason()
                == CreateKineticOptimizationPolicy.Reason.DISABLED_BY_USER, "explicit off");
        for (String value : new String[]{"on", "auto", " ON "}) {
            check(CreateKineticOptimizationPolicy.evaluateConfigured(value, env, false).enabled(), "explicit opt-in " + value);
            check(!CreateKineticOptimizationPolicy.evaluateConfigured(value, env, true).enabled(), "breaker " + value);
            var rejected = new CreateKineticOptimizationPolicy.Environment[]{env.withCreateLoaded(false),
                    env.withCreateVersionSupported(false), env.withFlywheelLoaded(false),
                    env.withFlywheelVersionSupported(false), env.withDetectionHealthy(false),
                    env.withNativeOpenGlAvailable(true), env.withFlywheelBackendAllowed(false), env.withRendererActive(false)};
            for (var unsupported : rejected) {
                check(!CreateKineticOptimizationPolicy.evaluateConfigured(value, unsupported, false).enabled(), "hard gate " + value);
            }
        }
        for (String value : new String[]{"", " ", "true", "invalid"}) {
            check(!CreateKineticOptimizationPolicy.evaluateConfigured(value, env, false).enabled(), "invalid fails closed");
        }
        String property = "vulkanmod.devCreateBatchInitialCapacity";
        String saved = System.getProperty(property);
        try {
            String[] values = {null, "7", "0", "-3", "invalid"};
            int[] expected = {1024, 7, 1, 1, 1024};
            for (int i = 0; i < values.length; i++) {
                if (values[i] == null) System.clearProperty(property); else System.setProperty(property, values[i]);
                check(CreateKineticBatchRenderer.configuredInitialCapacity() == expected[i], "capacity " + values[i]);
            }
        } finally {
            if (saved == null) System.clearProperty(property); else System.setProperty(property, saved);
        }
        Initializer.LOGGER.info("CREATE_TASK10_POLICY_CAPACITY_PASS");
    }

    private static void testScopes() {
        Renderer renderer = Renderer.getInstance();
        var pipeline = PipelineManager.getCreateKineticDynamicPipeline();
        CreateDrawState caller = CreateDrawState.capture(renderer, pipeline);
        try {
            for (boolean entryGui : new boolean[]{false, true}) {
                for (boolean nullBinding : new boolean[]{false, true}) {
                    VRenderSystem.setGuiRenderPass(entryGui);
                    if (nullBinding) renderer.restoreGraphicsPipeline(null);
                    else renderer.bindGraphicsPipeline(pipeline);
                    for (int scenario = 0; scenario < 3; scenario++) {
                        CreateDrawState saved = CreateDrawState.capture(renderer, pipeline);
                        try {
                            try {
                                RenderType.solid().setupRenderState();
                                com.mojang.blaze3d.systems.RenderSystem.setTextureMatrix(new Matrix4f().translation(4, 5, 6));
                                VRenderSystem.applyMVP(new Matrix4f().translation(1, 2, 3), new Matrix4f().scaling(2));
                                VRenderSystem.getMVP().buffer.putFloat(0, 123.0f);
                                VRenderSystem.setPrimitiveTopologyGL(GL11.GL_LINES);
                                VRenderSystem.setGuiRenderPass(false);
                                renderer.bindGraphicsPipeline(pipeline);
                                if (scenario == 1) throw new TestFailure();
                            } finally {
                                try {
                                    RenderType.solid().clearRenderState();
                                    if (scenario == 2) throw new TestFailure();
                                } finally {
                                    saved.restore();
                                }
                            }
                        } catch (TestFailure expected) {
                            // Both body and cleanup exceptions must still restore the complete caller state.
                        }
                        saved.assertRestored();
                    }
                }
            }
        } finally {
            caller.restore();
        }
        Initializer.LOGGER.info("CREATE_TASK10_SCOPE_PASS cases=12 normal=true bodyException=true cleanupException=true nullBinding=true nonNullBinding=true guiTrue=true guiFalse=true");
    }

    private static void placeFixture(Minecraft minecraft) {
        var server = minecraft.getSingleplayerServer();
        check(server != null, "integrated server");
        var playerId = minecraft.player.getUUID();
        server.submit(() -> {
            var level = server.overworld();
            var player = server.getPlayerList().getPlayer(playerId);
            level.setDayTime(6000);
            level.setWeatherParameters(0, 0, false, false);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, server);
            for (int x = -10; x <= 10; x++) for (int z = -4; z <= 13; z++) for (int y = 100; y <= 109; y++) {
                level.setBlock(new BlockPos(x, y, z), y == 100 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
            }
            var wheel = BuiltInRegistries.BLOCK.get(new ResourceLocation("create", "water_wheel"));
            check(wheel != Blocks.AIR, "Create water wheel loaded");
            for (int x : new int[]{-5, 0, 5}) {
                BlockPos pos = new BlockPos(x, 102, 6);
                level.setBlock(pos, wheel.defaultBlockState(), 3);
                var entity = level.getBlockEntity(pos);
                try {
                    entity.getClass().getMethod("setSpeed", float.class).invoke(entity, 8.0f);
                    entity.setChanged();
                    level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Task10 fixture cannot set kinetic speed", failure);
                }
            }
            level.setBlock(new BlockPos(-1, 101, 1), Blocks.CHEST.defaultBlockState(), 3);
            level.setBlock(new BlockPos(1, 101, 1), Blocks.OAK_SIGN.defaultBlockState(), 3);
            level.setBlock(new BlockPos(-4, 103, 10), Blocks.STONE.defaultBlockState(), 3);
            ItemFrame itemFrame = new ItemFrame(level, new BlockPos(-4, 103, 9), Direction.NORTH);
            itemFrame.setItem(new ItemStack(Items.DIAMOND));
            level.addFreshEntity(itemFrame);
            level.setBlock(new BlockPos(-4, 101, 1), Blocks.CAMPFIRE.defaultBlockState(), 3);
            for (int x = 3; x <= 5; x++) for (int y = 101; y <= 103; y++) {
                level.setBlock(new BlockPos(x, y, 2), Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState(), 3);
            }
            for (int x = 4; x <= 8; x++) for (int z = -3; z <= 0; z++) {
                boolean rim = x == 4 || x == 8 || z == -3 || z == 0;
                level.setBlock(new BlockPos(x, 101, z), (rim ? Blocks.STONE : Blocks.WATER).defaultBlockState(), 3);
            }
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            player.teleportTo(level, 12.5, 105, -13.5, 32, 16);
            player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
            Initializer.LOGGER.info("CREATE_TASK10_FIXTURE_READY wheels=3 chest=true sign=true itemFrame=true glass=true water=true particles=true");
        }).join();
        minecraft.options.pauseOnLostFocus = false;
        minecraft.options.hideGui = false;
    }

    private static void capture(Minecraft minecraft, String name) {
        Path output = Path.of(System.getProperty("vulkanmod.devCreateStateOutput", "validation-artifacts/task10-create"));
        captureWait = 0;
        captureRequest = Renderer.getInstance().requestDevCameraCapture(output, name);
        Initializer.LOGGER.info("CREATE_TASK10_CAPTURE_REQUEST file={} frame={}", output.resolve(name + ".png"), frame);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException("Task10 check failed: " + message);
    }

    private static final class TestFailure extends RuntimeException { }
}
