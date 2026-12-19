package net.vulkanmod.mixin.render.frapi;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.vulkanmod.integration.frapi.api.renderer.v1.render.FabricBlockModelRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.vulkanmod.integration.minecraft.client.renderer.block.model.BlockStateModel;
import net.vulkanmod.interfaces.ExtendedVertexBuilder;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.Vec3i;
import net.vulkanmod.render.chunk.build.frapi.helper.ColorHelper;
import net.vulkanmod.render.vertex.BakedQuadUtil;
import net.vulkanmod.vulkan.util.ColorUtil;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;

import javax.annotation.Nullable;
import java.util.List;

@Mixin(ModelBlockRenderer.class)
@SuppressWarnings("deprecation")
abstract class BlockModelRendererM {

    /**
     * Route block-state models through FRAPI while preserving vanilla fallback for plain baked models.
     */
    @WrapMethod(method = "renderModel(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/resources/model/BakedModel;FFFII)V")
    private void vulkanmod$renderModel(PoseStack.Pose pose, VertexConsumer vertexConsumer, @Nullable net.minecraft.world.level.block.state.BlockState state,
                                       BakedModel model, float red, float green, float blue, int light, int overlay,
                                       Operation<Void> original) {
        if (net.vulkanmod.integration.fabricrenderer.FabricRendererCompat.handles(model)
                && net.vulkanmod.integration.fabricrenderer.FabricRendererCompat.renderSimple(model, pose,
                layer -> vertexConsumer, DummyBlockAndTintGetter.INSTANCE,
                state != null ? state : Blocks.AIR.defaultBlockState(), BlockPos.ZERO,
                net.minecraftforge.client.model.data.ModelData.EMPTY, null, red, green, blue, light, overlay)) {
            return;
        }
        if (model instanceof BlockStateModel blockStateModel) {
            FabricBlockModelRenderer.render(
                    pose,
                    layer -> vertexConsumer,
                    blockStateModel,
                    red,
                    green,
                    blue,
                    light,
                    overlay,
                    DummyBlockAndTintGetter.INSTANCE,
                    BlockPos.ZERO,
                    state != null ? state : Blocks.AIR.defaultBlockState()
            );
            return;
        }

        RandomSource random = RandomSource.create();
        for (Direction direction : Direction.values()) {
            random.setSeed(42L);
            renderQuadList(pose, vertexConsumer, red, green, blue, model.getQuads(state, direction, random), light, overlay);
        }

        random.setSeed(42L);
        renderQuadList(pose, vertexConsumer, red, green, blue, model.getQuads(state, null, random), light, overlay);
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "renderModel(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/resources/model/BakedModel;FFFIILnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
            at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true, remap = false)
    private void vulkanmod$renderFabricModel(PoseStack.Pose pose, VertexConsumer consumer,
                                               @Nullable net.minecraft.world.level.block.state.BlockState state,
                                               BakedModel model, float red, float green, float blue, int light, int overlay,
                                               net.minecraftforge.client.model.data.ModelData modelData,
                                               net.minecraft.client.renderer.RenderType renderType,
                                               org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (net.vulkanmod.integration.fabricrenderer.FabricRendererCompat.handles(model)
                && net.vulkanmod.integration.fabricrenderer.FabricRendererCompat.renderSimple(model, pose,
                layer -> consumer, DummyBlockAndTintGetter.INSTANCE,
                state != null ? state : Blocks.AIR.defaultBlockState(), BlockPos.ZERO, modelData, renderType,
                red, green, blue, light, overlay)) {
            ci.cancel();
        }
    }

    private static void renderQuadList(PoseStack.Pose pose, VertexConsumer vertexConsumer, float red, float green, float blue,
                                       List<BakedQuad> quads, int light, int overlay) {
        for (BakedQuad quad : quads) {
            float quadRed = quad.isTinted() ? Mth.clamp(red, 0.0F, 1.0F) : 1.0F;
            float quadGreen = quad.isTinted() ? Mth.clamp(green, 0.0F, 1.0F) : 1.0F;
            float quadBlue = quad.isTinted() ? Mth.clamp(blue, 0.0F, 1.0F) : 1.0F;
            vulkanmod$emitQuad(pose, vertexConsumer, quad, quadRed, quadGreen, quadBlue, light, overlay);
        }
    }

    private static void vulkanmod$emitQuad(PoseStack.Pose poseEntry, VertexConsumer vertexConsumer, BakedQuad quad,
                                           float red, float green, float blue, int light, int overlay) {
        ExtendedVertexBuilder extendedVertexBuilder = ExtendedVertexBuilder.of(vertexConsumer);
        if (extendedVertexBuilder == null) {
            vertexConsumer.putBulkData(poseEntry, quad, red, green, blue, light, overlay);
            return;
        }

        int[] vertices = quad.getVertices();
        Vec3i normalSource = quad.getDirection().getNormal();
        Vector3f defaultNormal = new Vector3f(normalSource.getX(), normalSource.getY(), normalSource.getZ());
        Matrix4f pose = poseEntry.pose();
        Matrix3f normalPose = poseEntry.normal();
        defaultNormal.mul(normalPose);

        int vertexCount = vertices.length / 8;
        for (int vertex = 0; vertex < vertexCount; ++vertex) {
            int base = vertex * 8;
            float x = Float.intBitsToFloat(vertices[base]);
            float y = Float.intBitsToFloat(vertices[base + 1]);
            float z = Float.intBitsToFloat(vertices[base + 2]);

            int quadColor = ColorHelper.fromVanillaColor(vertices[base + 3]);
            float r = ColorUtil.ARGB.unpackR(quadColor) * red;
            float g = ColorUtil.ARGB.unpackG(quadColor) * green;
            float b = ColorUtil.ARGB.unpackB(quadColor) * blue;
            float a = ColorUtil.ARGB.unpackA(quadColor);
            int packedColor = ColorHelper.toVanillaColor(ColorUtil.ARGB.pack(r, g, b, a));

            float u = Float.intBitsToFloat(vertices[base + 4]);
            float v = Float.intBitsToFloat(vertices[base + 5]);
            int bakedLight = BakedQuadUtil.applyBakedLighting(light, vertices[base + 6]);
            Vector3f normal = BakedQuadUtil.applyBakedNormal(defaultNormal, vertices[base + 7], normalPose);

            Vector4f transformed = new Vector4f(x, y, z, 1.0f);
            transformed.mul(pose);

            int packedNormal = net.vulkanmod.render.vertex.format.I32_SNorm.packNormal(normal.x(), normal.y(), normal.z());
            extendedVertexBuilder.vertex(transformed.x(), transformed.y(), transformed.z(), packedColor, u, v, overlay, bakedLight, packedNormal);
        }
    }
}
