package net.vulkanmod.internal.gpu;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.vulkanmod.Initializer;
import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.gpu.command.CommandEncoder;
import net.vulkanmod.api.gpu.device.VulkanGpu;
import net.vulkanmod.api.gpu.render.GpuRenderContext;
import net.vulkanmod.api.gpu.render.GpuRenderStage;
import net.vulkanmod.api.gpu.texture.GpuTextureView;
import net.vulkanmod.gpu.blaze3d.backend.MainTargets;
import net.vulkanmod.gpu.blaze3d.systems.GpuDevice;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Runs {@link net.vulkanmod.api.gpu.render.GpuRenderEvents} listeners from Forge's render events. */
public final class GpuRenderDispatcher {
    private static final Map<GpuRenderStage, List<Consumer<GpuRenderContext>>> LISTENERS = new EnumMap<>(GpuRenderStage.class);
    /** Listeners already reported as failing; later failures are not logged again. */
    private static final Set<Consumer<GpuRenderContext>> FAILED = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static boolean hooked;

    static {
        for (GpuRenderStage stage : GpuRenderStage.values()) {
            LISTENERS.put(stage, new CopyOnWriteArrayList<>());
        }
    }

    private GpuRenderDispatcher() {
    }

    public static EventSubscription register(GpuRenderStage stage, Consumer<GpuRenderContext> listener) {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(listener, "listener");
        hook();
        List<Consumer<GpuRenderContext>> listeners = LISTENERS.get(stage);
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    private static synchronized void hook() {
        if (!hooked) {
            hooked = true;
            MinecraftForge.EVENT_BUS.addListener(GpuRenderDispatcher::onLevelStage);
            MinecraftForge.EVENT_BUS.addListener(GpuRenderDispatcher::onGuiPost);
        }
    }

    private static void onLevelStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage forge = event.getStage();
        GpuRenderStage stage = forge == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES ? GpuRenderStage.AFTER_SOLID
                : forge == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS ? GpuRenderStage.AFTER_TRANSLUCENT
                : forge == RenderLevelStageEvent.Stage.AFTER_LEVEL ? GpuRenderStage.AFTER_WORLD
                : null;
        if (stage == null || LISTENERS.get(stage).isEmpty()) {
            return;
        }
        var camera = event.getCamera().getPosition();
        dispatch(stage, event.getProjectionMatrix(), event.getPoseStack().last().pose(),
                new Vector3d(camera.x, camera.y, camera.z), event.getPartialTick());
    }

    private static void onGuiPost(RenderGuiEvent.Post event) {
        if (LISTENERS.get(GpuRenderStage.HUD).isEmpty()) {
            return;
        }
        // Batched GUI draws go out first, so addon draws land on top of them.
        event.getGuiGraphics().flush();
        dispatch(GpuRenderStage.HUD, RenderSystem.getProjectionMatrix(), RenderSystem.getModelViewMatrix(),
                new Vector3d(), event.getPartialTick());
    }

    private static void dispatch(GpuRenderStage stage, Matrix4fc projection, Matrix4fc modelView, Vector3dc camera,
                                 float partialTick) {
        if (!VulkanGpu.isAvailable()) {
            return;
        }
        GpuDevice device = GpuDevice.get();
        MainTargets targets = device.mainTargets();
        if (targets == null) {
            return;
        }
        Matrix4f projectionCopy = new Matrix4f(projection);
        Matrix4f modelViewCopy = new Matrix4f(modelView);
        for (Consumer<GpuRenderContext> listener : LISTENERS.get(stage)) {
            var encoder = device.createCommandEncoder();
            try {
                listener.accept(new Context(stage, encoder, targets.color(), targets.depth(),
                        new Matrix4f(projectionCopy), new Matrix4f(modelViewCopy), new Vector3d(camera), partialTick));
            } catch (RuntimeException exception) {
                if (FAILED.add(listener)) {
                    Initializer.LOGGER.error("GPU render listener {} failed at {}; later failures are not logged",
                            listener, stage, exception);
                }
            } finally {
                encoder.closeOpenPass();
            }
        }
    }

    private record Context(GpuRenderStage stage, CommandEncoder encoder, GpuTextureView colorTarget,
                           @Nullable GpuTextureView depthTarget, Matrix4fc projection, Matrix4fc modelView,
                           Vector3dc cameraPosition, float partialTick) implements GpuRenderContext {
    }
}
