package net.vulkanmod.integration.fabricrenderer;

import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.impl.client.indigo.renderer.IndigoRenderer;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.EncodingFormat;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.MutableQuadViewImpl;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.vulkanmod.integration.frapi.api.util.TriState;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** FRAPI 1.20.1 producer adapter. Indigo owns mesh/material encoding; VulkanMod owns drawing. */
final class FabricModelContext implements RenderContext {
    // Contexts are reused only after the complete call returns, including nested model renders.
    private static final ThreadLocal<ArrayDeque<FabricModelContext>> POOL = ThreadLocal.withInitial(ArrayDeque::new);
    private final List<QuadTransform> transforms = new ArrayList<>();
    private final MutableQuadViewImpl emitter = new Emitter();
    private final MutableQuadViewImpl vanillaEmitter = new Emitter();
    private final ConvertedQuad converted = new ConvertedQuad();
    private final BakedModelConsumer fallback = new BakedModelConsumer() {
        @Override public void accept(BakedModel model) { accept(model, blockState); }
        @Override public void accept(BakedModel model, BlockState state) { emitVanilla(model, state); }
    };
    private Consumer<net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl> output;
    private Predicate<Direction> cull;
    private BlockState blockState;
    private ItemStack itemStack;
    private ModelData modelData;
    private RenderType renderLayer;
    private RandomSource random;
    private long seed;
    private boolean item;
    private final Supplier<RandomSource> randomSupplier = () -> {
        random.setSeed(seed);
        return random;
    };

    static boolean handles(BakedModel model) {
        return model instanceof FabricBakedModel fabric && !fabric.isVanillaAdapter();
    }

    static void emitBlock(BakedModel model, BlockAndTintGetter world, BlockState state, BlockPos pos,
                          RandomSource random, long seed, ModelData modelData, Predicate<Direction> cull,
                          Consumer<net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl> output) {
        FabricModelContext context = acquire(random, seed, output);
        context.blockState = state;
        context.modelData = modelData;
        context.cull = cull;
        try {
            ((FabricBakedModel) model).emitBlockQuads(world, state, pos, context.randomSupplier, context);
        } finally {
            context.release();
        }
    }

    static void emitItem(BakedModel model, ItemStack stack, RandomSource random,
                         Consumer<net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl> output) {
        FabricModelContext context = acquire(random, 42L, output);
        context.item = true;
        context.itemStack = stack;
        context.modelData = ModelData.EMPTY;
        context.cull = face -> false;
        try {
            ((FabricBakedModel) model).emitItemQuads(stack, context.randomSupplier, context);
        } finally {
            context.release();
        }
    }

    private static FabricModelContext acquire(RandomSource random, long seed,
                          Consumer<net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl> output) {
        FabricModelContext context = POOL.get().pollFirst();
        if (context == null) context = new FabricModelContext();
        context.random = random;
        context.seed = seed;
        context.output = output;
        return context;
    }

    private void release() {
        transforms.clear();
        emitter.clear();
        vanillaEmitter.clear();
        converted.clear();
        output = null;
        cull = null;
        blockState = null;
        itemStack = null;
        modelData = null;
        renderLayer = null;
        random = null;
        item = false;
        POOL.get().addFirst(this);
    }

    @Override public QuadEmitter getEmitter() { emitter.clear(); return emitter; }
    @Override public boolean hasTransform() { return !transforms.isEmpty(); }
    @Override public void pushTransform(QuadTransform transform) { transforms.add(Objects.requireNonNull(transform)); }
    @Override public void popTransform() { transforms.remove(transforms.size() - 1); }
    @Override public ModelData getModelData() { return modelData; }
    @Override public RenderType getRenderLayer() { return renderLayer; }
    @Override public boolean isFaceCulled(Direction face) { return face != null && cull.test(face); }
    @Override public BakedModelConsumer bakedModelConsumer() { return fallback; }

    private final class Emitter extends MutableQuadViewImpl {
        Emitter() { data = new int[EncodingFormat.TOTAL_STRIDE]; clear(); }
        @Override public void emitDirectly() {
            for (int i = transforms.size() - 1; i >= 0; --i) {
                if (!transforms.get(i).transform(this)) return;
            }
            if (isFaceCulled(cullFace())) return;
            converted.copy(this, renderLayer);
            output.accept(converted);
        }
    }

    private void emitVanilla(BakedModel model, BlockState state) {
        // Encode only: calling emitBlockQuads here would recursively re-enter the wrapper.
        RenderType previousLayer = renderLayer;
        try {
            if (item) {
                emitVanillaFaces(model, state, null);
            } else {
                for (RenderType layer : model.getRenderTypes(state, randomSupplier.get(), modelData)) {
                    renderLayer = layer;
                    emitVanillaFaces(model, state, layer);
                }
            }
        } finally {
            renderLayer = previousLayer;
        }
    }

    private void emitVanillaFaces(BakedModel model, BlockState state, RenderType layer) {
        RenderMaterial material = IndigoRenderer.INSTANCE.materialFinder().find();
        for (int side = 0; side <= 6; ++side) {
            Direction face = side == 6 ? null : Direction.from3DDataValue(side);
            // Do not pre-cull: a transform is allowed to change the cull face.
            List<BakedQuad> quads = model.getQuads(state, face, randomSupplier.get(), modelData, layer);
            for (BakedQuad quad : quads) {
                vanillaEmitter.fromVanilla(quad, material, face).emit();
            }
        }
    }

    private static final class ConvertedQuad extends net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl {
        ConvertedQuad() { data = new int[net.vulkanmod.render.chunk.build.frapi.mesh.EncodingFormat.TOTAL_STRIDE]; clear(); }
        @Override protected void emitDirectly() { throw new UnsupportedOperationException("Converted quads are consumed directly"); }

        void copy(MutableQuadViewImpl source, RenderType fallbackLayer) {
            clear();
            RenderMaterial material = source.material();
            for (int vertex = 0; vertex < 4; vertex++) {
                pos(vertex, source.x(vertex), source.y(vertex), source.z(vertex));
                color(vertex, source.color(vertex));
                uv(vertex, source.u(vertex), source.v(vertex));
                lightmap(vertex, source.lightmap(vertex));
                if (source.hasNormal(vertex)) normal(vertex, source.normalX(vertex), source.normalY(vertex), source.normalZ(vertex));
            }
            cullFace(source.cullFace());
            nominalFace(source.nominalFace());
            tintIndex(material.disableColorIndex() ? -1 : source.colorIndex());
            tag(source.tag());
            emissive(material.emissive());
            glint(switch (material.glint()) {
                case TRUE -> net.vulkanmod.integration.minecraft.client.renderer.item.ItemStackRenderState.FoilType.STANDARD;
                case FALSE -> net.vulkanmod.integration.minecraft.client.renderer.item.ItemStackRenderState.FoilType.NONE;
                default -> null;
            });
            diffuseShade(!material.disableDiffuse());
            ambientOcclusion(switch (material.ambientOcclusion()) {
                case TRUE -> TriState.TRUE;
                case FALSE -> TriState.FALSE;
                default -> TriState.DEFAULT;
            });
            BlendMode mode = material.blendMode();
            renderLayer(switch (mode) {
                case SOLID -> ChunkSectionLayer.SOLID;
                case CUTOUT_MIPPED -> ChunkSectionLayer.CUTOUT_MIPPED;
                case CUTOUT -> ChunkSectionLayer.CUTOUT;
                case TRANSLUCENT -> ChunkSectionLayer.TRANSLUCENT;
                default -> fallbackLayer == null ? null : ChunkSectionLayer.fromRenderType(fallbackLayer);
            });
        }
    }
}
