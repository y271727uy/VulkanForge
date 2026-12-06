package net.vulkanmod.integration.frapi.api.renderer.v1.mesh;

import net.vulkanmod.integration.frapi.api.util.TriState;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.vulkanmod.integration.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;

public interface QuadView {
    int VANILLA_VERTEX_STRIDE = 8;
    int VANILLA_QUAD_STRIDE = 32;

    float x(int vertexIndex);
    float y(int vertexIndex);
    float z(int vertexIndex);
    float posByIndex(int vertexIndex, int coordinateIndex);
    Vector3f copyPos(int vertexIndex, @Nullable Vector3f target);
    int color(int vertexIndex);
    float u(int vertexIndex);
    float v(int vertexIndex);
    Vector2f copyUv(int vertexIndex, @Nullable Vector2f target);
    int lightmap(int vertexIndex);
    boolean hasNormal(int vertexIndex);
    float normalX(int vertexIndex);
    float normalY(int vertexIndex);
    float normalZ(int vertexIndex);
    Vector3f copyNormal(int vertexIndex, @Nullable Vector3f target);
    Direction lightFace();
    Direction nominalFace();
    Vector3f faceNormal();
    Direction cullFace();
    ChunkSectionLayer renderLayer();
    boolean emissive();
    boolean diffuseShade();
    TriState ambientOcclusion();
    ItemStackRenderState.FoilType glint();
    ShadeMode shadeMode();
    int tintIndex();
    int tag();
    void toVanilla(int[] target, int targetIndex);
}
