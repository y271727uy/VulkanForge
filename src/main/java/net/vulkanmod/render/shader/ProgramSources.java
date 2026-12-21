package net.vulkanmod.render.shader;

import com.mojang.blaze3d.shaders.Program;
import net.vulkanmod.vulkan.shader.parser.GlslComments;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The GLSL vanilla's {@code Program.compileShaderInternal} hands to {@code glShaderSource}: the resource text after every
 * mod's source transformation and after vanilla's preprocessor expanded its imports. VulkanMod builds ShaderInstance
 * pipelines from resources itself, so a mod that rewrites a core shader at that point (Shimmer's colored lights, for
 * one) would otherwise be lost. Keyed by stage and the name the shader JSON gives.
 */
public final class ProgramSources {
    private static final Map<String, String> SOURCES = new ConcurrentHashMap<>();

    private ProgramSources() {
    }

    public static void record(Program.Type type, String name, List<String> lines) {
        SOURCES.put(key(type, name), String.join("", lines));
    }

    /** The last source compiled for this stage and name, or null. */
    public static String get(Program.Type type, String name) {
        return SOURCES.get(key(type, name));
    }

    /**
     * Whether {@code compiled} (vanilla-preprocessed) differs from {@code resource} (VulkanMod's own import expansion
     * of the same file) in anything but comments, blank lines, {@code #version} and {@code #line}: i.e. a mod
     * changed it.
     */
    public static boolean modified(String compiled, String resource) {
        return !normalize(compiled).equals(normalize(resource));
    }

    private static String normalize(String source) {
        StringBuilder out = new StringBuilder(source.length());
        for (String line : GlslComments.strip(source).split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#version") || trimmed.startsWith("#line")) continue;
            out.append(trimmed.replaceAll("\\s+", " ")).append('\n');
        }
        return out.toString();
    }

    private static String key(Program.Type type, String name) {
        return type.name() + ':' + name;
    }
}
