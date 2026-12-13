package net.vulkanmod.gpu.blaze3d.backend;

import net.vulkanmod.gpu.blaze3d.pipeline.RenderPipeline;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Storage blocks in custom shader sources. Shaders declare them as {@code layout(std430) [readonly] buffer Name}
 * without a binding; a backend that needs explicit bindings inserts them here. The blocks are read-only to shaders.
 */
public final class StorageBlocks {
    private static final Pattern BLOCK = Pattern.compile("\\bbuffer\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*\\{");

    private StorageBlocks() {
    }

    /** Checks that every block in the source is declared by the pipeline. */
    public static Set<String> check(RenderPipeline pipeline, String source) {
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = BLOCK.matcher(source);
        while (matcher.find()) {
            String name = matcher.group(1);
            if (!pipeline.storageBuffers().contains(name)) {
                throw new IllegalArgumentException("Undeclared storage buffer '" + name + "'");
            }
            names.add(name);
        }
        return names;
    }

    /**
     * Rewrites {@code layout(std430) ... buffer Name} to carry {@code binding = bindingOf(index of Name)} and to be
     * {@code readonly} (Vulkan vertex shaders may not write storage buffers without an extra device feature).
     */
    public static String assignBindings(RenderPipeline pipeline, String source, IntUnaryOperator bindingOf) {
        check(pipeline, source);
        List<String> declared = pipeline.storageBuffers();
        for (int index = 0; index < declared.size(); index++) {
            String name = declared.get(index);
            Pattern layout = Pattern.compile("layout\\s*\\(\\s*std430\\s*\\)((?:\\s*(?:readonly|writeonly|restrict|coherent|volatile))*)\\s*buffer\\s+"
                    + Pattern.quote(name) + "\\b");
            Matcher matcher = layout.matcher(source);
            if (matcher.find()) {
                String qualifiers = matcher.group(1);
                if (!qualifiers.contains("readonly")) {
                    qualifiers = " readonly" + qualifiers;
                }
                String replacement = "layout(std430, binding = " + bindingOf.applyAsInt(index) + ")"
                        + qualifiers + " buffer " + name;
                source = source.substring(0, matcher.start()) + replacement + source.substring(matcher.end());
            } else if (Pattern.compile("\\bbuffer\\s+" + Pattern.quote(name) + "\\s*\\{").matcher(source).find()) {
                throw new IllegalArgumentException("Storage buffer '" + name
                        + "' must be declared as 'layout(std430) [readonly] buffer " + name + " { ... };' without a binding");
            }
        }
        return source;
    }
}
