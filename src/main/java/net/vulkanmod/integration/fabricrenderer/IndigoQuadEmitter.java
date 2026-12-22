package net.vulkanmod.integration.fabricrenderer;

import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.EncodingFormat;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.MutableQuadViewImpl;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.core.Direction;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.vulkanmod.integration.minecraft.client.renderer.item.ItemStackRenderState;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.model.quad.ModelQuadFlags;
import net.vulkanmod.render.model.quad.MutableModelQuad;

/** The Vulkan view borrows the emitter's vertices only for the duration of emitDirectly. */
abstract class IndigoQuadEmitter extends MutableQuadViewImpl implements MutableModelQuad {
    IndigoQuadEmitter() {
        data = new int[EncodingFormat.TOTAL_STRIDE];
        clear();
    }

    @Override public final float getX(int i) { return x(i); }
    @Override public final float getY(int i) { return y(i); }
    @Override public final float getZ(int i) { return z(i); }
    @Override public final int getColor(int i) { return color(i); }
    @Override public final float getU(int i) { return u(i); }
    @Override public final float getV(int i) { return v(i); }
    @Override public final Direction getFacingDirection() { return lightFace(); }
    @Override public final int getNormal() { return packedFaceNormal(); }
    @Override public final TriState ambientOcclusion() { return material().ambientOcclusion(); }
    @Override public final boolean diffuseShade() { return !material().disableDiffuse(); }
    @Override public final boolean emissive() { return material().emissive(); }

    @Override
    public final IndigoQuadEmitter color(int vertex, int color) {
        super.color(vertex, color);
        return this;
    }

    @Override
    public final IndigoQuadEmitter lightmap(int vertex, int light) {
        super.lightmap(vertex, light);
        return this;
    }

    @Override
    public final ItemStackRenderState.FoilType glint() {
        return switch (material().glint()) {
            case TRUE -> ItemStackRenderState.FoilType.STANDARD;
            case FALSE -> ItemStackRenderState.FoilType.NONE;
            case DEFAULT -> null;
        };
    }

    protected abstract ChunkSectionLayer fallbackLayer();

    @Override
    public final ChunkSectionLayer renderLayer() {
        return switch (material().blendMode()) {
            case SOLID -> ChunkSectionLayer.SOLID;
            case CUTOUT_MIPPED -> ChunkSectionLayer.CUTOUT_MIPPED;
            case CUTOUT -> ChunkSectionLayer.CUTOUT;
            case TRANSLUCENT -> ChunkSectionLayer.TRANSLUCENT;
            case DEFAULT -> fallbackLayer();
        };
    }

    @Override
    public final int getColorIndex() {
        return material().disableColorIndex() ? -1 : colorIndex();
    }

    @Override
    public final int getFlags() {
        // Indigo's CUBIC flag occupies the bit Vulkan uses for IS_PARTIAL.
        return ModelQuadFlags.getQuadFlags(this, lightFace());
    }

    @Override
    public final QuadFacing getQuadFacing() {
        // Use the unquantized normal so nearly axial faces aren't culled as axial.
        return QuadFacing.fromNormal(faceNormal());
    }
}
