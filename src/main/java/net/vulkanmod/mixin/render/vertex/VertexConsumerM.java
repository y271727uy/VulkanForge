package net.vulkanmod.mixin.render.vertex;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Vec3i;
import net.vulkanmod.render.vertex.BakedQuadUtil;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(VertexConsumer.class)
public interface VertexConsumerM {

    @Shadow
    void vertex(float x, float y, float z, float red, float green, float blue, float alpha, float u, float v, int overlay, int light, float normalX, float normalY, float normalZ);

    /**
     * @author
     * @reason Restore the reference branch bulk-quad path so baked quads keep the expected packed color/light handling.
     */
    @Overwrite
    default void putBulkData(PoseStack.Pose matrixEntry, BakedQuad quad, float[] brightness, float red, float green, float blue, int[] lights, int overlay, boolean useQuadColorData) {
        this.putBulkData(matrixEntry, quad, brightness, red, green, blue, 1.0f, lights, overlay, useQuadColorData);
    }

    /**
     * @author
     * @reason Match the reference branch alpha-aware bulk-quad path used by item/entity/textured world rendering.
     */
    @Overwrite(remap = false)
    default void putBulkData(PoseStack.Pose matrixEntry, BakedQuad quad, float[] brightness, float red, float green, float blue, float alpha, int[] lights, int overlay, boolean useQuadColorData) {
        int[] vertices = quad.getVertices();
        Vec3i faceNormal = quad.getDirection().getNormal();
        Vector3f defaultNormal = new Vector3f(faceNormal.getX(), faceNormal.getY(), faceNormal.getZ());
        Matrix4f pose = matrixEntry.pose();
        Matrix3f normalPose = matrixEntry.normal();
        defaultNormal.mul(normalPose);

        int vertexCount = vertices.length / 8;
        for (int vertex = 0; vertex < vertexCount; ++vertex) {
            float r;
            float g;
            float b;
            float a;

            int base = vertex * 8;
            float x = Float.intBitsToFloat(vertices[base]);
            float y = Float.intBitsToFloat(vertices[base + 1]);
            float z = Float.intBitsToFloat(vertices[base + 2]);

            if (useQuadColorData) {
                int quadColor = vertices[base + 3];
                float quadR = (quadColor & 0xFF) / 255.0F;
                float quadG = ((quadColor >>> 8) & 0xFF) / 255.0F;
                float quadB = ((quadColor >>> 16) & 0xFF) / 255.0F;
                float quadA = ((quadColor >>> 24) & 0xFF) / 255.0F;
                r = quadR * brightness[vertex] * red;
                g = quadG * brightness[vertex] * green;
                b = quadB * brightness[vertex] * blue;
                a = quadA * alpha;
            } else {
                r = brightness[vertex] * red;
                g = brightness[vertex] * green;
                b = brightness[vertex] * blue;
                a = alpha;
            }

            float u = Float.intBitsToFloat(vertices[base + 4]);
            float v = Float.intBitsToFloat(vertices[base + 5]);
            int bakedLight = BakedQuadUtil.applyBakedLighting(lights[vertex], vertices[base + 6]);
            Vector3f normal = BakedQuadUtil.applyBakedNormal(defaultNormal, vertices[base + 7], normalPose);

            Vector4f transformed = new Vector4f(x, y, z, 1.0f);
            transformed.mul(pose);

            this.vertex(transformed.x(), transformed.y(), transformed.z(), r, g, b, a, u, v, overlay, bakedLight, normal.x(), normal.y(), normal.z());
        }
    }
}
