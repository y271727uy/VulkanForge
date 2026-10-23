package net.vulkanmod.mixin.chunk;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.vulkanmod.render.invalidation.ExternalVisualInvalidationService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Generic client block-entity lifecycle bridge; Create-specific classes are not referenced. */
@Mixin(LevelChunk.class)
public abstract class LevelChunkM {
    @org.spongepowered.asm.mixin.Unique
    private BlockEntity vulkanmod$pendingReplacement;

    @org.spongepowered.asm.mixin.Unique
    private BlockEntity vulkanmod$pendingRemovalEntity;

    @Shadow public abstract Level getLevel();

    @Shadow public abstract BlockEntity getBlockEntity(BlockPos pos);

    @Shadow public abstract java.util.Map<BlockPos, BlockEntity> getBlockEntities();

    @Inject(method = "setBlockEntity", at = @At("HEAD"))
    private void vulkanmod$traceBlockEntityReplacement(BlockEntity blockEntity, CallbackInfo ci) {
        vulkanmod$pendingReplacement = this.getBlockEntity(blockEntity.getBlockPos());
    }

    @Inject(method = "setBlockEntity", at = @At("RETURN"))
    private void vulkanmod$invalidateInsertedBlockEntity(BlockEntity blockEntity, CallbackInfo ci) {
        Level level = this.getLevel();
        if (level instanceof ClientLevel clientLevel) {
            ExternalVisualInvalidationService.recordBlockEntityLifecycle(
                    clientLevel, blockEntity.getBlockPos(), vulkanmod$pendingReplacement, blockEntity);
        }
        vulkanmod$pendingReplacement = null;
        ExternalVisualInvalidationService.invalidateBlockEntity(this.getLevel(), blockEntity.getBlockPos());
    }

    @Inject(method = "removeBlockEntity", at = @At("HEAD"))
    private void vulkanmod$traceBlockEntityRemoval(BlockPos pos, CallbackInfo ci) {
        // setBlockState changes the block state before calling removeBlockEntity; the
        // normal CHECK lookup can therefore already hide the old instance. Read the
        // raw chunk map for the lifecycle identity that is about to be removed.
        vulkanmod$pendingRemovalEntity = this.getBlockEntities().get(pos);
    }

    @Inject(method = "removeBlockEntity", at = @At("RETURN"))
    private void vulkanmod$invalidateRemovedBlockEntity(BlockPos pos, CallbackInfo ci) {
        Level level = this.getLevel();
        if (level instanceof ClientLevel clientLevel) {
            ExternalVisualInvalidationService.recordBlockEntityLifecycle(
                    clientLevel, pos, vulkanmod$pendingRemovalEntity, null);
        }
        vulkanmod$pendingRemovalEntity = null;
        ExternalVisualInvalidationService.invalidateBlockEntity(this.getLevel(), pos);
    }
}
