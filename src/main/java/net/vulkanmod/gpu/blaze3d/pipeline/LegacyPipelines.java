package net.vulkanmod.gpu.blaze3d.pipeline;

import net.vulkanmod.api.gpu.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Cached {@link RenderPipeline.Legacy} pipelines for code that adapts legacy draws, keyed by shader instance
 * identity, vertex format and mode. A shader instance's entries go when it is closed, and all of them on resource
 * reload, so closed instances are not kept alive.
 */
public final class LegacyPipelines {
    private static final Map<ShaderInstance, Map<Key, RenderPipeline>> SHADER = new IdentityHashMap<>();
    private static final Map<Key, RenderPipeline> BOUND = new HashMap<>();

    private LegacyPipelines() {
    }

    public static synchronized RenderPipeline of(ShaderInstance shader, VertexFormat format, VertexFormat.Mode mode) {
        return SHADER.computeIfAbsent(shader, ignored -> new HashMap<>()).computeIfAbsent(new Key(format, mode),
                key -> RenderPipeline.legacyShader(location("legacy/" + shader.getName()), shader, format, mode));
    }

    public static synchronized RenderPipeline bound(VertexFormat format, VertexFormat.Mode mode) {
        return BOUND.computeIfAbsent(new Key(format, mode),
                key -> RenderPipeline.legacyBound(location("legacy/bound"), format, mode));
    }

    /** Drops pipelines of shader instances a resource reload replaced. */
    public static synchronized void clear() {
        SHADER.clear();
    }

    /** Drops the pipelines of a shader instance being closed. */
    public static synchronized void forget(ShaderInstance shader) {
        SHADER.remove(shader);
    }

    private static ResourceLocation location(String path) {
        return new ResourceLocation("vulkanmod", path.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_"));
    }

    private record Key(VertexFormat format, VertexFormat.Mode mode) {}
}
