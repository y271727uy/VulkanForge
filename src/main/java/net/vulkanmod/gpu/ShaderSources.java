package net.vulkanmod.gpu;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Loads custom GLSL from game resources. Shader inputs, outputs and uniforms use standalone declarations
 * of the form {@code in vec3 Position;} so VulkanMod can assign their locations. Includes are once per stage.
 */
public record ShaderSources(String vertex, String fragment) {
    private static final Pattern COMMENTS = Pattern.compile("/\\*[\\s\\S]*?\\*/|//[^\\r\\n]*");
    private static final Pattern IMPORT = Pattern.compile("#\\s*moj_import\\s+<([^>]+)>\\s*");
    private static final Pattern DECLARATION = Pattern.compile("(in|out|uniform)\\s+(\\w+)\\s+(\\w+)\\s*;");
    private static final Pattern INTERFACE = Pattern.compile(
            "(?:(?:layout\\s*\\([^)]*\\)|flat|smooth|noperspective|centroid|invariant)\\s*)*(?:in|out|uniform)\\b.*");

    public static ShaderSources load(RenderPipeline pipeline) {
        return load(pipeline, Minecraft.getInstance().getResourceManager());
    }

    public static ShaderSources load(RenderPipeline pipeline, ResourceProvider resources) {
        return new ShaderSources(loadStage(resources, pipeline, true), loadStage(resources, pipeline, false));
    }

    private static String loadStage(ResourceProvider resources, RenderPipeline pipeline, boolean vertex) {
        ResourceLocation shader = vertex ? pipeline.vertexShader() : pipeline.fragmentShader();
        ResourceLocation path = new ResourceLocation(shader.getNamespace(), "shaders/" + shader.getPath() + (vertex ? ".vsh" : ".fsh"));
        String source;
        try {
            source = expand(resources, path, new HashSet<>());
        } catch (IOException exception) {
            throw new IllegalArgumentException("Cannot load shader " + path + " for pipeline " + pipeline.location(), exception);
        }

        List<String> attributes = pipeline.vertexFormat().getElementAttributeNames();
        int input = 0;
        boolean fragmentOutput = false;
        StringBuilder normalized = new StringBuilder();
        for (String line : source.split("\\R")) {
            String declaration = line.strip();
            var match = DECLARATION.matcher(declaration);
            if (!match.matches()) {
                if (INTERFACE.matcher(declaration).matches()) {
                    throw invalid(path, "Unsupported GLSL declaration: " + declaration);
                }
                normalized.append(line).append('\n');
                continue;
            }
            String qualifier = match.group(1);
            String type = match.group(2);
            String name = match.group(3);
            if (vertex && qualifier.equals("in")) {
                if (input >= attributes.size() || !name.equals(attributes.get(input))) {
                    throw invalid(path, "Vertex input " + input + " is " + name + ", expected "
                            + (input < attributes.size() ? attributes.get(input) : "no further inputs"));
                }
                input++;
            }
            if (!vertex && qualifier.equals("out")) {
                if (fragmentOutput || !name.equals("fragColor") || !type.equals("vec4")) {
                    throw invalid(path, "Fragment output must be a single 'out vec4 fragColor;'");
                }
                fragmentOutput = true;
            }
            normalized.append(qualifier).append(' ').append(type).append(' ').append(name).append(";\n");
        }
        if (!vertex && !fragmentOutput) {
            throw invalid(path, "Missing fragment output 'out vec4 fragColor;'");
        }
        return normalized.toString();
    }

    private static String expand(ResourceProvider resources, ResourceLocation file, Set<ResourceLocation> included) throws IOException {
        if (!included.add(file)) {
            return "";
        }
        String source;
        try (BufferedReader reader = resources.openAsReader(file)) {
            source = String.join("\n", reader.lines().toList());
        } catch (IOException | java.io.UncheckedIOException exception) {
            throw new IOException("Cannot read " + file, exception);
        }
        source = COMMENTS.matcher(source).replaceAll(match -> match.group().replaceAll("[^\\r\\n]+", " "));
        StringBuilder output = new StringBuilder();
        for (String line : source.split("\\R")) {
            var directive = IMPORT.matcher(line.strip());
            if (directive.matches()) {
                ResourceLocation include = new ResourceLocation(directive.group(1));
                output.append(expand(resources,
                        new ResourceLocation(include.getNamespace(), "shaders/include/" + include.getPath()), included));
            } else {
                output.append(line).append('\n');
            }
        }
        return output.toString();
    }

    private static IllegalArgumentException invalid(ResourceLocation shader, String reason) {
        return new IllegalArgumentException("Invalid custom shader " + shader + ": " + reason);
    }
}
