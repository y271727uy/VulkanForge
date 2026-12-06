package net.vulkanmod.integration.frapi.api.renderer.v1.mesh;

import net.vulkanmod.integration.frapi.api.util.TriState;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.vulkanmod.integration.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.jetbrains.annotations.Nullable;

public interface MutableQuadView extends QuadView {
    int BAKE_NORMALIZED = 1;
    int BAKE_LOCK_UV = 1 << 1;
    int BAKE_FLIP_U = 1 << 2;
    int BAKE_FLIP_V = 1 << 3;

    MutableQuadView pos(int vertexIndex, float x, float y, float z);
    MutableQuadView color(int vertexIndex, int color);
    MutableQuadView uv(int vertexIndex, float u, float v);
    MutableQuadView spriteBake(TextureAtlasSprite sprite, int bakeFlags);
    MutableQuadView lightmap(int vertexIndex, int lightmap);
    MutableQuadView normal(int vertexIndex, float x, float y, float z);
    MutableQuadView nominalFace(@Nullable Direction face);
    MutableQuadView cullFace(@Nullable Direction face);
    MutableQuadView renderLayer(@Nullable ChunkSectionLayer renderLayer);
    MutableQuadView emissive(boolean emissive);
    MutableQuadView diffuseShade(boolean shade);
    MutableQuadView ambientOcclusion(TriState ao);
    MutableQuadView glint(@Nullable ItemStackRenderState.FoilType glint);
    MutableQuadView shadeMode(ShadeMode mode);
    MutableQuadView tintIndex(int tintIndex);
    MutableQuadView tag(int tag);
    MutableQuadView copyFrom(QuadView quad);
    MutableQuadView fromVanilla(int[] quadData, int startIndex);
    MutableQuadView fromBakedQuad(BakedQuad quad);

    default MutableQuadView emit() {
        return this;
    }
}
