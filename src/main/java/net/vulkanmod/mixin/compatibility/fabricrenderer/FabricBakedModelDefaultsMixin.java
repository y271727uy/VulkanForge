package net.vulkanmod.mixin.compatibility.fabricrenderer;

import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.impl.renderer.VanillaModelEncoder;
import net.vulkanmod.integration.fabricrenderer.FabricModelContext;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.util.function.Supplier;

/** Route vanilla delegates through the active context, including Forge ModelData and render layers. */
@Mixin(value = FabricBakedModel.class, remap = false)
public interface FabricBakedModelDefaultsMixin {
    /** @author VulkanMod @reason Preserve Forge model delegation in the Vulkan FRAPI context. */
    @Overwrite(remap = false)
    default void emitBlockQuads(BlockAndTintGetter world, BlockState state, BlockPos pos,
                                Supplier<RandomSource> random, RenderContext context) {
        if (context instanceof FabricModelContext vulkan) {
            vulkan.emitVanilla((BakedModel) this, state);
        } else {
            VanillaModelEncoder.emitBlockQuads((BakedModel) this, state, random, context, context.getEmitter());
        }
    }

    /** @author VulkanMod @reason Preserve item delegation in the Vulkan FRAPI context. */
    @Overwrite(remap = false)
    default void emitItemQuads(ItemStack stack, Supplier<RandomSource> random, RenderContext context) {
        if (context instanceof FabricModelContext vulkan) {
            vulkan.emitVanilla((BakedModel) this, null);
        } else {
            VanillaModelEncoder.emitItemQuads((BakedModel) this, null, random, context);
        }
    }
}
