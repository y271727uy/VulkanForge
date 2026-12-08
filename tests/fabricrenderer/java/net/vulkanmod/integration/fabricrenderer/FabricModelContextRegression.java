package net.vulkanmod.integration.fabricrenderer;

import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.MeshBuilder;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.impl.client.indigo.renderer.IndigoRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Run run() from a Forge client after mod construction/model loading. Uses real FRAPI/Indigo.
 * Compile this test in the same package as production; no production hooks or Gradle changes needed.
 * A standalone JVM without Minecraft mixins cannot validate forwardingToMixedVanilla().
 */
public final class FabricModelContextRegression {
    private static final long SEED = 912367L;
    private static int passed;

    public static void run() throws Exception {
        passed = 0;
        transformsLifoAndReject();
        meshOutput();
        materials();
        vanillaDelegate();
        exceptionCleanup();
        threadIsolation();
        forwardingToMixedVanilla();
        System.out.println("FABRIC_RENDERER_FRAPI_REGRESSION PASS cases=" + passed);
    }

    private static void transformsLifoAndReject() {
        List<String> order = new ArrayList<>();
        List<Float> positions = new ArrayList<>();
        emit((context, random) -> {
            context.pushTransform(q -> { order.add("outer"); q.pos(0, q.x(0) + 1, 0, 0); return true; });
            context.pushTransform(q -> { order.add("inner"); q.pos(0, q.x(0) * 2, 0, 0); return true; });
            quad(context.getEmitter(), 3).emit();
            context.popTransform();
            context.pushTransform(q -> { order.add("reject"); return false; });
            quad(context.getEmitter(), 7).emit();
            context.popTransform();
            context.popTransform();
        }, q -> positions.add(q.x(0)));
        check(order.equals(List.of("inner", "outer", "reject")), "transforms must run LIFO and stop at rejection: " + order);
        check(positions.equals(List.of(7F)), "rejected quad reached sink or transformation order changed: " + positions);
        passed++;
    }

    private static void meshOutput() {
        MeshBuilder builder = IndigoRenderer.INSTANCE.meshBuilder();
        quad(builder.getEmitter(), 4).emit();
        quad(builder.getEmitter(), 9).emit();
        var mesh = builder.build();
        List<Float> output = new ArrayList<>();
        emit((context, random) -> {
            context.pushTransform(q -> { q.pos(0, q.x(0) + 2, 0, 0); return true; });
            context.meshConsumer().accept(mesh);
            context.popTransform();
        }, q -> output.add(q.x(0)));
        check(output.equals(List.of(6F, 11F)), "real Indigo mesh must emit every quad through transforms: " + output);
        passed++;
    }

    private static void materials() {
        for (BlendMode blend : BlendMode.values()) {
            RenderMaterial material = IndigoRenderer.INSTANCE.materialFinder()
                    .blendMode(blend).disableColorIndex(true).emissive(true).disableDiffuse(true)
                    .ambientOcclusion(net.fabricmc.fabric.api.util.TriState.FALSE).find();
            AtomicInteger count = new AtomicInteger();
            emit((context, random) -> {
                QuadEmitter emitter = quad(context.getEmitter(), 0);
                emitter.colorIndex(3).material(material).emit();
            }, q -> {
                count.incrementAndGet();
                check(q.tintIndex() == -1, "disableColorIndex ignored");
                check(q.emissive(), "emissive ignored");
                check(!q.diffuseShade(), "disableDiffuse ignored");
                check(q.ambientOcclusion() == net.vulkanmod.integration.frapi.api.util.TriState.FALSE, "AO FALSE ignored");
                ChunkSectionLayer expected = switch (blend) {
                    case SOLID -> ChunkSectionLayer.SOLID;
                    case CUTOUT_MIPPED -> ChunkSectionLayer.CUTOUT_MIPPED;
                    case CUTOUT -> ChunkSectionLayer.CUTOUT;
                    case TRANSLUCENT -> ChunkSectionLayer.TRANSLUCENT;
                    default -> null;
                };
                check(q.renderLayer() == expected, "blend mapping changed for " + blend);
            });
            check(count.get() == 1, "material test emitted no quad for " + blend);
        }
        passed++;
    }

    private static void vanillaDelegate() {
        ModelProperty<String> property = new ModelProperty<>();
        ModelData data = ModelData.builder().with(property, "sentinel").build();
        List<Direction> faces = new ArrayList<>();
        List<Integer> randomValues = new ArrayList<>();
        List<Boolean> shade = new ArrayList<>();
        BakedQuad quad = new BakedQuad(new int[32], -1, Direction.UP, null, false);
        BakedModel vanilla = (BakedModel) Proxy.newProxyInstance(BakedModel.class.getClassLoader(),
                new Class<?>[]{BakedModel.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getRenderTypes")) {
                        check(args[2] == data, "render-types lost original ModelData");
                        return net.minecraftforge.client.ChunkRenderTypeSet.of(RenderType.cutout());
                    }
                    if (method.getName().equals("getQuads") && args.length == 5) {
                        check(args[3] == data, "vanilla getQuads lost original ModelData");
                        check(args[4] == RenderType.cutout(), "vanilla getQuads lost Forge layer");
                        faces.add((Direction) args[1]);
                        randomValues.add(((RandomSource) args[2]).nextInt());
                        return args[1] == null ? List.of(quad) : List.of();
                    }
                    if (method.getName().equals("useAmbientOcclusion")) return false;
                    return objectOrDefault(proxy, method.getName(), method.getReturnType());
                });
        FabricModelContext.emitBlock(producer((context, random) -> context.bakedModelConsumer().accept(vanilla)),
                null, null, BlockPos.ZERO, RandomSource.create(), SEED, data, face -> false,
                q -> { shade.add(q.diffuseShade()); check(q.ambientOcclusion() == net.vulkanmod.integration.frapi.api.util.TriState.FALSE,
                        "vanilla model AO=false lost in material conversion"); });
        check(faces.size() == 7 && faces.contains(null), "fallback must query six directions plus null face");
        int expectedRandom = RandomSource.create(SEED).nextInt();
        check(randomValues.stream().allMatch(n -> n == expectedRandom), "fallback must reset seed for each face");
        check(shade.equals(List.of(false)), "BakedQuad shade=false lost: " + shade);
        passed++;
    }

    private static void exceptionCleanup() {
        RuntimeException marker = new RuntimeException("expected regression marker");
        try {
            emit((context, random) -> {
                context.pushTransform(q -> false);
                throw marker;
            }, q -> { throw new AssertionError("throwing producer emitted"); });
            throw new AssertionError("producer exception was swallowed");
        } catch (RuntimeException expected) {
            check(expected == marker, "exception identity changed");
        }
        AtomicInteger count = new AtomicInteger();
        emit((context, random) -> {
            check(!context.hasTransform(), "pooled context retained transforms after exception");
            check(context.getRenderLayer() == null, "pooled context retained Forge layer");
            quad(context.getEmitter(), 1).emit();
        }, q -> count.incrementAndGet());
        check(count.get() == 1, "context was not reusable after exception");
        passed++;
    }

    private static void threadIsolation() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        CyclicBarrier barrier = new CyclicBarrier(2);
        try {
            List<java.util.concurrent.Future<?>> tasks = new ArrayList<>();
            for (int i = 0; i < 2; ++i) {
                final int id = i;
                tasks.add(executor.submit(() -> {
                    AtomicInteger count = new AtomicInteger();
                    emit((context, random) -> {
                        context.pushTransform(q -> { q.tag(id + 10); return true; });
                        try { barrier.await(10, TimeUnit.SECONDS); }
                        catch (Exception e) { throw new AssertionError(e); }
                        quad(context.getEmitter(), id).emit();
                        context.popTransform();
                    }, q -> {
                        check(q.tag() == id + 10 && q.x(0) == id, "contexts shared state between worker threads");
                        count.incrementAndGet();
                    });
                    check(count.get() == 1, "thread emitted unexpected quad count");
                }));
            }
            for (var task : tasks) task.get(15, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
        passed++;
    }

    private static void forwardingToMixedVanilla() {
        var world = Minecraft.getInstance().level;
        check(world != null, "run forwarding regression after joining a world");
        var state = Blocks.STONE.defaultBlockState();
        BakedModel vanilla = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        check(vanilla instanceof FabricBakedModel, "BakedModel mixin missing; standalone JVM is insufficient");
        // Use the model from the manager even if another mod has already wrapped it.
        ForwardingBakedModel wrapper = new ForwardingBakedModel() {
            { wrapped = vanilla; }
            @Override public boolean isVanillaAdapter() { return false; }
        };
        AtomicInteger count = new AtomicInteger();
        FabricModelContext.emitBlock(wrapper, world, state, BlockPos.ZERO, RandomSource.create(), SEED,
                ModelData.EMPTY, face -> false, q -> count.incrementAndGet());
        check(count.get() > 0, "ForwardingBakedModel -> mixed vanilla delegate emitted no quads");
        passed++;
    }

    private static void emit(Producer producer,
            Consumer<net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl> sink) {
        FabricModelContext.emitBlock(producer(producer), null, null, BlockPos.ZERO,
                RandomSource.create(), SEED, ModelData.EMPTY, face -> false, sink);
    }

    private static BakedModel producer(Producer producer) {
        return (BakedModel) Proxy.newProxyInstance(BakedModel.class.getClassLoader(),
                new Class<?>[]{BakedModel.class, FabricBakedModel.class}, (proxy, method, args) -> {
                    if (method.getName().equals("isVanillaAdapter")) return false;
                    if (method.getName().equals("emitBlockQuads")) {
                        @SuppressWarnings("unchecked") Supplier<RandomSource> random = (Supplier<RandomSource>) args[3];
                        producer.emit((RenderContext) args[4], random);
                        return null;
                    }
                    return objectOrDefault(proxy, method.getName(), method.getReturnType());
                });
    }

    private static Object objectOrDefault(Object proxy, String name, Class<?> type) {
        if (name.equals("hashCode")) return System.identityHashCode(proxy);
        if (name.equals("toString")) return "FabricRendererRegressionModel";
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        return null;
    }

    private static QuadEmitter quad(QuadEmitter emitter, float x) {
        emitter.pos(0, x, 0, 0).pos(1, x + 1, 0, 0).pos(2, x + 1, 1, 0).pos(3, x, 1, 0);
        for (int i = 0; i < 4; i++) emitter.color(i, -1).uv(i, 0, 0);
        return emitter;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    @FunctionalInterface private interface Producer {
        void emit(RenderContext context, Supplier<RandomSource> random);
    }
}
