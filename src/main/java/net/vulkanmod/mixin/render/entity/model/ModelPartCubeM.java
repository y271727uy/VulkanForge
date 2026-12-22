package net.vulkanmod.mixin.render.entity.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.vulkanmod.interfaces.ExtendedVertexBuilder;
import net.vulkanmod.render.vertex.format.I32_SNorm;
import net.vulkanmod.vulkan.util.ColorUtil;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Writes whole vertices instead of one element at a time. Reads the cube's real polygons, because mods replace them
 * after construction; cubes that override compile keep their own code.
 */
@Mixin(ModelPart.Cube.class)
public class ModelPartCubeM {
    @Shadow @Final private ModelPart.Polygon[] polygons;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void vulkanmod$compileFast(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                                       float red, float green, float blue, float alpha, CallbackInfo ci) {
        ExtendedVertexBuilder builder = ExtendedVertexBuilder.of(consumer);
        if (builder == null || !builder.canUseFastVertex()) return;

        Matrix4f position = pose.pose();
        Matrix3f normalMatrix = pose.normal();
        int color = ColorUtil.RGBA.pack(red, green, blue, alpha);
        Vector3f scratch = new Vector3f();

        for (ModelPart.Polygon polygon : this.polygons) {
            normalMatrix.transform(polygon.normal, scratch);
            int normal = I32_SNorm.packNormal(scratch.x, scratch.y, scratch.z);

            for (ModelPart.Vertex vertex : polygon.vertices) {
                Vector3f pos = vertex.pos;
                position.transformPosition(pos.x / 16.0F, pos.y / 16.0F, pos.z / 16.0F, scratch);
                builder.vertex(scratch.x, scratch.y, scratch.z, color, vertex.u, vertex.v, overlay, light, normal);
            }
        }
        ci.cancel();
    }
}
