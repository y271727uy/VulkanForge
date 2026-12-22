package net.vulkanmod.integration.fabricrenderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.fml.ModList;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.render.model.quad.MutableModelQuad;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Generic Fabric renderer API (FRAPI) bridge. Our renderers replace the vanilla paths Indigo hooks,
 * so any FabricBakedModel that is not a plain vanilla adapter is emitted here instead (Constancy,
 * Connector/FFAPI ports, ...). Optional boundary: no Fabric classes appear in descriptors loaded
 * by the core renderer. Enabled under the same condition as MixinPlugin.fabricRendererBridge().
 */
public final class FabricRendererCompat {
    private FabricRendererCompat() {}

    private static final class Availability {
        static final boolean ENABLED = !BackendSelection.isOpenGl()
                && ModList.get() != null
                && ModList.get().isLoaded("fabric_renderer_api_v1")
                && ModList.get().isLoaded("fabric_renderer_indigo");
    }

    public static boolean handles(BakedModel model) {
        return Availability.ENABLED && FabricModelContext.handles(model);
    }

    public static boolean emitBlock(BakedModel model, BlockAndTintGetter world, BlockState state, BlockPos pos,
                                    RandomSource random, long seed, ModelData modelData,
                                    Predicate<Direction> isFaceCulled, Consumer<MutableModelQuad> output) {
        if (!handles(model)) return false;
        FabricModelContext.emitBlock(model, world, state, pos, random, seed, modelData, null, isFaceCulled, output);
        return true;
    }

    public static boolean renderSimple(BakedModel model, PoseStack.Pose pose,
                                       Function<RenderType, VertexConsumer> buffers, BlockAndTintGetter world,
                                       BlockState state, BlockPos pos, ModelData modelData, RenderType renderType,
                                       float red, float green, float blue, int light, int overlay) {
        if (!handles(model)) return false;
        FabricBlockRenderContext.acquire().renderSimple(model, pose, buffers,
                world == null ? DummyBlockAndTintGetter.INSTANCE : world, state, pos, modelData,
                renderType, red, green, blue, light, overlay);
        return true;
    }

    public static boolean renderBlock(BakedModel model, BlockAndTintGetter world, BlockState state, BlockPos pos,
                                      PoseStack poses, Function<RenderType, VertexConsumer> buffers, boolean cull,
                                      RandomSource random, long seed, int overlay, ModelData modelData, RenderType renderType) {
        if (!handles(model)) return false;
        FabricBlockRenderContext.acquire().renderBlock(model, world, state, pos, poses, buffers, cull,
                random, seed, overlay, modelData, renderType);
        return true;
    }

    public static boolean emitItem(BakedModel model, ItemStack stack, RandomSource random,
                                   Consumer<MutableModelQuad> output) {
        if (!handles(model)) return false;
        FabricModelContext.emitItem(model, stack, random, output);
        return true;
    }
}
