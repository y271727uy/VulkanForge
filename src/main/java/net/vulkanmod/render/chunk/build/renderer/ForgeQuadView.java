package net.vulkanmod.render.chunk.build.renderer;

import net.fabricmc.fabric.impl.client.indigo.renderer.helper.ColorHelper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.vulkanmod.render.model.quad.QuadGeometry;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.model.quad.ModelQuadFlags;
import net.vulkanmod.render.model.quad.ModelQuadView;
import org.joml.Vector3f;

import static net.vulkanmod.render.model.quad.ModelQuad.vertexOffset;

/** Worker-local read-only cursor. A model may share or dynamically replace its vertex array. */
final class ForgeQuadView implements ModelQuadView {
    private final Vector3f normal = new Vector3f();
    private int[] vertices;
    private Direction face;
    private int tint;
    private int flags;
    private int packedNormal;

    void bind(BakedQuad quad) {
        vertices = quad.getVertices();
        tint = quad.getTintIndex();
        // Constructor-time BakedQuad metadata can be stale after model transforms.
        packedNormal = QuadGeometry.packedNormal(this, quad.getDirection(), normal);
        face = QuadGeometry.lightFace(normal);
        flags = ModelQuadFlags.getQuadFlags(this, face);
    }

    void release() { vertices = null; }

    @Override public int getFlags() { return flags; }
    @Override public Direction lightFace() { return face; }
    @Override public Direction getFacingDirection() { return face; }
    @Override public QuadFacing getQuadFacing() { return QuadFacing.fromNormal(normal); }
    @Override public int getNormal() { return packedNormal; }
    @Override public int getColorIndex() { return tint; }
    @Override public float getX(int i) { return Float.intBitsToFloat(vertices[vertexOffset(i)]); }
    @Override public float getY(int i) { return Float.intBitsToFloat(vertices[vertexOffset(i) + 1]); }
    @Override public float getZ(int i) { return Float.intBitsToFloat(vertices[vertexOffset(i) + 2]); }
    @Override public int getColor(int i) { return ColorHelper.fromVanillaColor(vertices[vertexOffset(i) + 3]); }
    @Override public float getU(int i) { return Float.intBitsToFloat(vertices[vertexOffset(i) + 4]); }
    @Override public float getV(int i) { return Float.intBitsToFloat(vertices[vertexOffset(i) + 5]); }
    int lightmap(int i) { return vertices[vertexOffset(i) + 6]; }
}
