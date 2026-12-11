package net.vulkanmod.render.chunk.build.frapi.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.vulkanmod.integration.frapi.api.renderer.v1.mesh.QuadEmitter;
import net.vulkanmod.interfaces.ExtendedVertexBuilder;
import net.vulkanmod.render.chunk.build.frapi.helper.ColorHelper;
import net.vulkanmod.render.chunk.build.frapi.mesh.EncodingFormat;
import net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public abstract class AbstractRenderContext {
    private final MutableQuadViewImpl editorQuad = new MutableQuadViewImpl() {
        {
            data = new int[EncodingFormat.TOTAL_STRIDE];
            clear();
        }

        @Override
        protected void emitDirectly() {
            bufferQuad(this);
        }
    };

    private final Vector4f posVec = new Vector4f();
    private final Vector3f normalVec = new Vector3f();

    protected PoseStack.Pose matrices;
    protected int overlay;

    protected QuadEmitter getEmitter() {
        editorQuad.clear();
        return editorQuad;
    }

    protected abstract void bufferQuad(MutableQuadViewImpl quadView);

    /** final output step, common to all renders. */
    protected void bufferQuad(MutableQuadViewImpl quad, VertexConsumer vertexConsumer) {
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
            posVec.set(quad.x(i), quad.y(i), quad.z(i), 1.0f);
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
                        ColorHelper.toVanillaColor(quad.color(i)),
                        quad.u(i),
                        quad.v(i),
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
                        .color((quad.color(i) >> 16) & 0xFF, (quad.color(i) >> 8) & 0xFF, quad.color(i) & 0xFF, (quad.color(i) >>> 24) & 0xFF)
                        .uv(quad.u(i), quad.v(i))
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
    private void bufferQuadBulk(MutableQuadViewImpl quad, VertexConsumer vertexConsumer) {
        int[] vertices = new int[EncodingFormat.QUAD_STRIDE];
        quad.toVanilla(vertices, 0);
        net.minecraft.client.renderer.block.model.BakedQuad baked = new net.minecraft.client.renderer.block.model.BakedQuad(
                vertices, quad.tintIndex(), quad.lightFace(), null, quad.diffuseShade());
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
