package net.vulkanmod.render.model.quad;

import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.core.Direction;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.vulkanmod.integration.minecraft.client.renderer.item.ItemStackRenderState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Borrowed by the Vulkan sinks for synchronous shading and output. Never retain after emission. */
public interface MutableModelQuad extends ModelQuadView {
    MutableModelQuad color(int vertex, int color);
    int lightmap(int vertex);
    MutableModelQuad lightmap(int vertex, int light);

    @Nullable Direction cullFace();
    @Nullable ChunkSectionLayer renderLayer();
    @Nullable ItemStackRenderState.FoilType glint();
    TriState ambientOcclusion();
    boolean emissive();
    boolean diffuseShade();

    boolean hasVertexNormals();
    void populateMissingNormals();
    Vector3f faceNormal();
    Vector3f copyNormal(int vertex, Vector3f target);
    void toVanilla(int[] target, int offset);
}
