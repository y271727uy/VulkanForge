package net.vulkanmod.mixin.chunk;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.vulkan.VRenderSystem;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.SortedSet;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Unique private WorldRenderer worldRenderer;
    @Shadow private Long2ObjectMap<SortedSet<BlockDestructionProgress>> destructionProgress;
    @Shadow private int ticks;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void init(Minecraft minecraft, EntityRenderDispatcher entityRenderDispatcher,
                      BlockEntityRenderDispatcher blockEntityRenderDispatcher, RenderBuffers renderBuffers,
                      CallbackInfo ci) {
        this.worldRenderer = WorldRenderer.init(entityRenderDispatcher, blockEntityRenderDispatcher, renderBuffers);
    }

    @Inject(method = "setLevel", at = @At("RETURN"))
    private void setLevel(ClientLevel clientLevel, CallbackInfo ci) {
        this.worldRenderer.setLevel(clientLevel);
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void vulkanmod$capturePartialTick(PoseStack poseStack, float partialTick, long finishNanoTime, boolean renderBlockOutline,
                                              Camera camera, net.minecraft.client.renderer.GameRenderer gameRenderer,
                                              net.minecraft.client.renderer.LightTexture lightTexture, Matrix4f projectionMatrix,
                                              CallbackInfo ci) {
        VRenderSystem.setGuiRenderPass(false);
        this.worldRenderer.setPartialTick(partialTick);
    }

    @Inject(method = "allChanged", at = @At("RETURN"))
    private void onAllChanged(CallbackInfo ci) {
        this.worldRenderer.allChanged();
    }

    // Keep the vanilla profiler labels intact; the stock renderer does not expose
    // pack-specific numeric stage state.
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V"), index = 0)
    private String vulkanmod$captureRenderStage(String section) {
        return section;
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void vulkanmod$endUniformRenderStage(CallbackInfo ci) {
    }

    @Inject(method = "renderWorldBorder", at = @At("HEAD"))
    private void vulkanmod$beginBorderStage(CallbackInfo ci) {
    }

    @Inject(method = "renderWorldBorder", at = @At("RETURN"))
    private void vulkanmod$endBorderStage(CallbackInfo ci) {
    }

    /**
     * Replace vanilla terrain culling/setup with VulkanMod's section graph.
     */
    @WrapMethod(method = "setupRender")
    private void vulkanmod$setupRender(Camera camera, Frustum frustum, boolean isCapturedFrustum, boolean spectator,
                                       Operation<Void> original) {
        this.worldRenderer.setupRenderer(camera, frustum, isCapturedFrustum, spectator);
    }

    @WrapOperation(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;compileChunks(Lnet/minecraft/client/Camera;)V"))
    private void uploadSections(LevelRenderer instance, Camera camera, Operation<Void> original) {
        // Chunk uploads are processed before setupRender() in Renderer.preInitFrame().
        // Running them here can publish new draw parameters after the visible section
        // queues were already rebuilt, producing a one-frame stale terrain queue.
    }

    /**
     * Replace the vanilla layer body inside the method rather than at its call sites, so that other mods' HEAD
     * injections (e.g. Distant Horizons' LOD passes) still run before the layer is drawn.
     */
    @Inject(method = "renderChunkLayer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;setupRenderState()V", ordinal = 0),
            cancellable = true)
    private void vulkanmod$renderSectionLayer(RenderType renderType, PoseStack poseStack, double camX,
                                              double camY, double camZ, Matrix4f projection, CallbackInfo ci) {
        TerrainRenderType terrainRenderType = TerrainRenderType.get(renderType);
        if (terrainRenderType != null) {
            this.worldRenderer.renderSectionLayer(terrainRenderType, camX, camY, camZ, poseStack.last().pose(), projection);
        }
        ci.cancel();
    }

    @WrapOperation(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"))
    private void vulkanmod$skipVanillaBlockEntityLoops(BlockEntityRenderDispatcher dispatcher, BlockEntity blockEntity,
                                                       float partialTick, PoseStack poseStack, MultiBufferSource bufferSource,
                                                       Operation<Void> original) {
        // Vanilla's visible block-entity lists are no longer authoritative once setupRender()
        // is replaced with VulkanMod's section graph, so submit block entities through the
        // same renderer that owns terrain visibility.
    }

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;checkPoseStack(Lcom/mojang/blaze3d/vertex/PoseStack;)V",
                    ordinal = 1))
    private void vulkanmod$renderVisibleBlockEntities(PoseStack poseStack, float partialTick, long finishNanoTime, boolean renderBlockOutline,
                                                      Camera camera, net.minecraft.client.renderer.GameRenderer gameRenderer,
                                                      net.minecraft.client.renderer.LightTexture lightTexture, Matrix4f projectionMatrix,
                                                      CallbackInfo ci) {
        this.worldRenderer.renderBlockEntities(poseStack, camera.getPosition(), this.destructionProgress);
    }

    /**
     * Route section dirtiness through VulkanMod's section grid.
     */
    @WrapMethod(method = "setSectionDirty(IIIZ)V")
    private void vulkanmod$setSectionDirty(int x, int y, int z, boolean flag, Operation<Void> original) {
        this.worldRenderer.setSectionDirty(x, y, z, flag);
    }

    /**
     * Route 1.20.1's public dirty-section helper through VulkanMod's section grid.
     */
    @WrapMethod(method = "setSectionDirty(III)V")
    private void vulkanmod$setSectionDirty(int x, int y, int z, Operation<Void> original) {
        this.worldRenderer.setSectionDirty(x, y, z, false);
    }

    /**
     * Keep neighbor dirtiness updates on VulkanMod's section grid for border light/model changes.
     */
    @WrapMethod(method = "setSectionDirtyWithNeighbors")
    private void vulkanmod$setSectionDirtyWithNeighbors(int x, int y, int z, Operation<Void> original) {
        for (int dx = x - 1; dx <= x + 1; ++dx) {
            for (int dy = y - 1; dy <= y + 1; ++dy) {
                for (int dz = z - 1; dz <= z + 1; ++dz) {
                    this.worldRenderer.setSectionDirty(dx, dy, dz, false);
                }
            }
        }
    }

    /**
     * Keep block outline/entity checks in sync with VulkanMod's compiled section state.
     */
    @WrapMethod(method = "isChunkCompiled")
    private boolean vulkanmod$isChunkCompiled(BlockPos blockPos, Operation<Boolean> original) {
        return this.worldRenderer.isSectionCompiled(blockPos);
    }

    /**
     * Report VulkanMod section visibility/build state to 1.20.1's debug HUD.
     */
    @WrapMethod(method = "getChunkStatistics")
    private String vulkanmod$getChunkStatistics(Operation<String> original) {
        return this.worldRenderer.getChunkStatistics();
    }

    /**
     * Report VulkanMod section visibility to 1.20.1's debug HUD.
     */
    @WrapMethod(method = "countRenderedChunks")
    private int vulkanmod$countRenderedChunks(Operation<Integer> original) {
        return this.worldRenderer.getVisibleSectionsCount();
    }

    /**
     * Treat rendering as complete only when VulkanMod's graph and build queue are idle.
     */
    @WrapMethod(method = "hasRenderedAllChunks")
    private boolean vulkanmod$hasRenderedAllChunks(Operation<Boolean> original) {
        return !this.worldRenderer.graphNeedsUpdate() && this.worldRenderer.getTaskDispatcher().isIdle();
    }
}
