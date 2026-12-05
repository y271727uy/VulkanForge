package net.vulkanmod.gpu.backend;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.vulkanmod.Initializer;
import net.vulkanmod.gpu.RenderPipeline;
import net.vulkanmod.gpu.ShaderSources;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** The render thread owns the cache and its compiled objects. */
public final class ShaderPipelineCache<T> {
    private final Map<ResourceLocation, Entry<T>> entries = new HashMap<>();
    private final BiFunction<RenderPipeline, ShaderSources, T> compile;
    private final Consumer<T> retire;
    private final Consumer<T> close;

    public ShaderPipelineCache(BiFunction<RenderPipeline, ShaderSources, T> compile,
                               Consumer<T> retire, Consumer<T> close) {
        this.compile = compile;
        this.retire = retire;
        this.close = close;
    }

    public T get(RenderPipeline pipeline) {
        return this.entries.computeIfAbsent(pipeline.location(), ignored -> {
            ShaderSources sources = ShaderSources.load(pipeline);
            return new Entry<>(pipeline, sources, this.compile.apply(pipeline, sources));
        }).compiled();
    }

    public void reload(ResourceProvider resources) {
        for (var cached : this.entries.entrySet()) {
            Entry<T> previous = cached.getValue();
            ShaderSources sources;
            T replacement;
            try {
                sources = ShaderSources.load(previous.pipeline(), resources);
                if (sources.equals(previous.sources())) {
                    continue;
                }
                replacement = this.compile.apply(previous.pipeline(), sources);
            } catch (RuntimeException failure) {
                Initializer.LOGGER.warn("Keeping the previous custom shader for pipeline {} after resource reload",
                        cached.getKey(), failure);
                continue;
            }
            cached.setValue(new Entry<>(previous.pipeline(), sources, replacement));
            this.retire.accept(previous.compiled());
            Initializer.LOGGER.info("Reloaded custom shader for pipeline {}", cached.getKey());
        }
    }

    public void close() {
        this.entries.values().forEach(entry -> this.close.accept(entry.compiled()));
        this.entries.clear();
    }

    private record Entry<T>(RenderPipeline pipeline, ShaderSources sources, T compiled) {}
}
