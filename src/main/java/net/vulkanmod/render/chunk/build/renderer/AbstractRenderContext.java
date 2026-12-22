package net.vulkanmod.render.chunk.build.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.vulkanmod.interfaces.ExtendedVertexBuilder;
import net.fabricmc.fabric.impl.client.indigo.renderer.helper.ColorHelper;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadView;
import net.vulkanmod.render.model.quad.MutableModelQuad;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public abstract class AbstractRenderContext {
    private final Vector4f posVec = new Vector4f();
    private final Vector3f normalVec = new Vector3f();

    protected PoseStack.Pose matrices;
    protected int overlay;

    protected abstract void bufferQuad(MutableModelQuad quadView);

    /** final output step, common to all renders. */
    protected void bufferQuad(MutableModelQuad quad, VertexConsumer vertexConsumer) {
        final Vector4f posVec = this.posVec;
        final Vector3f normalVec = this.normalVec;
        final PoseStack.Pose matrices = this.matrices;
        final Matrix4f posMatrix = matrices.pose();
        final Matrix3f normalMatrix = matrices.normal();
        final boolean useNormals = quad.hasVertexNormals();

        if (useNormals) {
            quad.populateMissingNormals();
        } else {
            normalMatrix.transform(quad.faceNormal(), normalVec);
        }

        final ExtendedVertexBuilder ext = ExtendedVertexBuilder.of(vertexConsumer);
        final boolean fastPath = ext != null && ext.canUseFastVertex();

        if (!fastPath && BULK_ONLY_CONSUMERS.contains(vertexConsumer.getClass())) {
            bufferQuadBulk(quad, vertexConsumer);
            return;
        }

        for (int i = 0; i < 4; i++) {
            posVec.set(quad.getX(i), quad.getY(i), quad.getZ(i), 1.0f);
            posVec.mul(posMatrix);

            if (useNormals) {
                quad.copyNormal(i, normalVec);
                normalMatrix.transform(normalVec);
            }

            if (fastPath) {
                ext.vertex(
                        posVec.x(),
                        posVec.y(),
                        posVec.z(),
                        ColorHelper.toVanillaColor(quad.getColor(i)),
                        quad.getU(i),
                        quad.getV(i),
                        overlay,
                        quad.lightmap(i),
                        packNormal(normalVec.x(), normalVec.y(), normalVec.z())
                );
            } else {
                VertexConsumer started;
                if (i == 0) {
                    try {
                        started = vertexConsumer.vertex(posVec.x(), posVec.y(), posVec.z());
                    } catch (UnsupportedOperationException e) {
                        // A consumer that accepts only whole quads (e.g. Create/catnip's UniversalMeshEmitter, used
                        // when baking models through ModelBlockRenderer). Nothing was written yet: hand it the quad.
                        BULK_ONLY_CONSUMERS.add(vertexConsumer.getClass());
                        bufferQuadBulk(quad, vertexConsumer);
                        return;
                    }
                } else {
                    started = vertexConsumer.vertex(posVec.x(), posVec.y(), posVec.z());
                }
                started
                        .color((quad.getColor(i) >> 16) & 0xFF, (quad.getColor(i) >> 8) & 0xFF, quad.getColor(i) & 0xFF, (quad.getColor(i) >>> 24) & 0xFF)
                        .uv(quad.getU(i), quad.getV(i))
                        .overlayCoords(overlay)
                        .uv2(quad.lightmap(i))
                        .normal(normalVec.x(), normalVec.y(), normalVec.z())
                        .endVertex();
            }
        }
    }

    /** VertexConsumer classes that reject per-vertex input and take only putBulkData. */
    private static final java.util.Set<Class<?>> BULK_ONLY_CONSUMERS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final float[] UNIT_BRIGHTNESS = {1.0f, 1.0f, 1.0f, 1.0f};

    /**
     * Emits the quad as a vanilla-layout BakedQuad through putBulkData. Colour (already shaded) and lightmap are in the
     * vertex data, so brightness and tint are neutral and the existing colour is read back; the pose is applied by the
     * consumer, as for any BakedQuad.
     */
    private void bufferQuadBulk(MutableModelQuad quad, VertexConsumer vertexConsumer) {
        int[] vertices = new int[QuadView.VANILLA_QUAD_STRIDE];
        quad.toVanilla(vertices, 0);
        net.minecraft.client.renderer.block.model.BakedQuad baked = new net.minecraft.client.renderer.block.model.BakedQuad(
                vertices, quad.getColorIndex(), quad.lightFace(), null, quad.diffuseShade());
        int[] lights = {quad.lightmap(0), quad.lightmap(1), quad.lightmap(2), quad.lightmap(3)};
        vertexConsumer.putBulkData(this.matrices, baked, UNIT_BRIGHTNESS, 1.0f, 1.0f, 1.0f, 1.0f, lights, overlay, true);
    }

    private static int packNormal(float x, float y, float z) {
        int ix = ((int) (x * 127.0f)) & 0xFF;
        int iy = ((int) (y * 127.0f)) & 0xFF;
        int iz = ((int) (z * 127.0f)) & 0xFF;
        return ix | (iy << 8) | (iz << 16);
    }
}
