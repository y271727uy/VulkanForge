package net.vulkanmod.mixin.render.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.SectionGrid;
import net.vulkanmod.render.chunk.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererM {
    @Shadow private int renderedEntities;
    @Shadow private int culledEntities;

    @Shadow
    private void renderEntity(Entity entity, double camX, double camY, double camZ, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource) {
    }

    @Redirect(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;renderEntity(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"
            )
    )
    private void vulkanmod$renderVisibleEntity(LevelRenderer instance, Entity entity, double camX, double camY, double camZ,
                                               float partialTick, PoseStack poseStack, MultiBufferSource bufferSource) {
        if (!net.vulkanmod.config.SharedRenderSettings.entityCulling() || this.vulkanmod$isEntityVisible(entity)) {
            this.renderEntity(entity, camX, camY, camZ, partialTick, poseStack, bufferSource);
            return;
        }

        --this.renderedEntities;
        ++this.culledEntities;
    }

    private boolean vulkanmod$isEntityVisible(Entity entity) {
        WorldRenderer worldRenderer = WorldRenderer.getInstance();
        if (worldRenderer == null) {
            return true;
        }

        SectionGrid sectionGrid = worldRenderer.getSectionGrid();
        if (sectionGrid == null) {
            return true;
        }

        AABB cullingBox = entity.getBoundingBoxForCulling();
        Vec3 pos = cullingBox.hasNaN() || cullingBox.getSize() == 0.0D ? entity.position() : cullingBox.getCenter();
        RenderSection section = sectionGrid.getSectionAtBlockPos((int) pos.x(), (int) pos.y(), (int) pos.z());

        return section == null || worldRenderer.getLastFrame() == section.getLastFrame();
    }
}
