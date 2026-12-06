package net.vulkanmod.render.shader;

import com.google.common.collect.Sets;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.vulkanmod.integration.blaze3d.shaders.ShaderType;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.SPIRVUtils;
import org.apache.commons.io.IOUtils;

import java.io.*;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashSet;
import java.util.Set;

public abstract class ShaderLoadUtil {

    public static final String RESOURCES_PATH = SPIRVUtils.class.getResource("/assets/vulkanmod").toExternalForm();
    public static final String SHADERS_PATH = "%s/shaders/".formatted(RESOURCES_PATH);

    public static final Set<String> REMAPPED_SHADERS = Sets.newHashSet("core/screenquad.vsh","core/rendertype_item_entity_translucent_cull.vsh");

    public static String resolveShaderPath(String path) {
        return resolveShaderPath(SHADERS_PATH, path);
    }

    public static String resolveShaderPath(String shaderPath, String path) {
        return "%s%s".formatted(shaderPath, path);
    }

    public static void loadShaders(Pipeline.Builder pipelineBuilder, JsonObject config, String configName, String path) {
        String vertexShader = config.has("vertex") ? config.get("vertex").getAsString() : configName;
        String fragmentShader = config.has("fragment") ? config.get("fragment").getAsString() : configName;

        if (vertexShader == null) {
            vertexShader = configName;
        }
        if (fragmentShader == null) {
            fragmentShader = configName;
        }

        vertexShader = removeNameSpace(vertexShader);
        fragmentShader = removeNameSpace(fragmentShader);

        vertexShader = getFileName(vertexShader);
        fragmentShader = getFileName(fragmentShader);

        loadShader(pipelineBuilder, configName, path, vertexShader, SPIRVUtils.ShaderKind.VERTEX_SHADER);
        loadShader(pipelineBuilder, configName, path, fragmentShader, SPIRVUtils.ShaderKind.FRAGMENT_SHADER);
    }

    public static void loadShader(Pipeline.Builder pipelineBuilder, String configName, String path, SPIRVUtils.ShaderKind type) {
        String[] splitPath = splitPath(path);
        String shaderName = splitPath[1];
        String subPath = splitPath[0];

        loadShader(pipelineBuilder, configName, subPath, shaderName, type);
    }

    public static void loadShader(Pipeline.Builder pipelineBuilder, String configName, String path, String shaderName, SPIRVUtils.ShaderKind type) {
        String source = getShaderSource(path, configName, shaderName, type);

        SPIRVUtils.SPIRV spirv = SPIRVUtils.compileShader(shaderName, source, type);

        switch (type) {
            case VERTEX_SHADER -> pipelineBuilder.setVertShaderSPIRV(spirv);
            case FRAGMENT_SHADER -> pipelineBuilder.setFragShaderSPIRV(spirv);
            default -> throw new UnsupportedOperationException("Unsupported shader type for graphics pipeline: " + type);
        }
    }

    public static String getConfigFilePath(String path, String rendertype) {
        String basePath = "%s/shaders/%s".formatted(RESOURCES_PATH, path);
        String configPath = "%s/%s/%s.json".formatted(basePath, rendertype, rendertype);

        Path filePath;
        try {
            filePath = FileSystems.getDefault().getPath(configPath);

            if (!Files.exists(filePath)) {
                configPath = "%s/%s.json".formatted(basePath, rendertype);
                filePath = FileSystems.getDefault().getPath(configPath);
            }

            if (!Files.exists(filePath)) {
                return null;
            }
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }

        return filePath.toString();
    }

    public static JsonObject getJsonConfig(String path, String rendertype) {
        // Check for external shader
        if (rendertype.contains(String.valueOf(ResourceLocation.NAMESPACE_SEPARATOR))) {
            return null;
        }

        try {
            for (String configPath : getConfigCandidates(path, rendertype)) {
                InputStream stream = getInputStream(configPath);
                if (stream == null) {
                    continue;
                }

                JsonElement jsonElement = JsonParser.parseReader(new BufferedReader(new InputStreamReader(stream)));
                stream.close();
                return (JsonObject) jsonElement;
            }
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }

        return null;
    }

    public static String getShaderSource(ResourceLocation resourceLocation, ShaderType type) {
        String shaderExtension = switch (type) {
            case VERTEX -> ".vsh";
            case FRAGMENT -> ".fsh";
            default -> throw new UnsupportedOperationException("Unsupported Mojang shader type: " + type);
        };

        String path = resourceLocation.getPath();
        String[] splitPath = splitPath(path);
        String shaderName = "%s%s".formatted(splitPath[1], shaderExtension);
        String shaderFile = "%s/shaders/%s/%s".formatted(RESOURCES_PATH, path, shaderName);

        InputStream stream;
        try {
            stream = getInputStream(shaderFile);

            if (stream == null) {
                return null;
            }

            String source = IOUtils.toString(new BufferedReader(new InputStreamReader(stream)));
            stream.close();

            return source;
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    public static String getShaderSource(String path, ShaderType type) {
        String shaderExtension = switch (type) {
            case VERTEX -> ".vsh";
            case FRAGMENT -> ".fsh";
            default -> throw new UnsupportedOperationException("Unsupported Mojang shader type: " + type);
        };

        String[] splitPath = splitPath(path);
        String shaderName = "%s%s".formatted(splitPath[1], shaderExtension);

        String shaderFile = "%s/shaders/%s/%s".formatted(RESOURCES_PATH, path, shaderName);

        InputStream stream;
        try {
            stream = getInputStream(shaderFile);
            String source = IOUtils.toString(new BufferedReader(new InputStreamReader(stream)));
            stream.close();

            return source;
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    public static String getShaderSource(String path, String configName, String shaderName, SPIRVUtils.ShaderKind type) {
        String shaderExtension = switch (type) {
            case VERTEX_SHADER -> ".vsh";
            case FRAGMENT_SHADER -> ".fsh";
            case COMPUTE_SHADER -> ".comp";
            default -> throw new UnsupportedOperationException("shader type %s unsupported");
        };

        try {
            for (String shaderFile : getShaderCandidates(path, configName, shaderName, shaderExtension)) {
                InputStream stream = getInputStream(shaderFile);
                if (stream == null) {
                    continue;
                }

                String source = IOUtils.toString(new BufferedReader(new InputStreamReader(stream)));
                stream.close();
                return source;
            }
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }

        return null;
    }

    public static String getFileName(String path) {
        int idx = path.lastIndexOf('/');
        return idx > -1 ? path.substring(idx + 1) : path;
    }

    public static String removeNameSpace(String path) {
        int idx = path.indexOf(':');
        return idx > -1 ? path.substring(idx + 1) : path;
    }

    public static String[] splitPath(String path) {
        int idx = path.lastIndexOf('/');

        return new String[] {path.substring(0, idx), path.substring(idx + 1)};
    }

    public static InputStream getInputStream(String path) {
        try {
            var path1 = Paths.get(new URI(path));

            if (!Files.exists(path1))
                return null;

            return Files.newInputStream(path1);
        } catch (URISyntaxException | IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static Set<String> getConfigCandidates(String basePath, String rendertype) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        for (String name : getNameVariants(rendertype)) {
            candidates.add("%s/%s/%s.json".formatted(basePath, name, name));
            candidates.add("%s/%s.json".formatted(basePath, name));
        }
        return candidates;
    }

    private static Set<String> getShaderCandidates(String basePath, String configName, String shaderName, String shaderExtension) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        for (String configVariant : getNameVariants(configName)) {
            candidates.add("%s/%s/%s%s".formatted(basePath, configVariant, configVariant, shaderExtension));
        }
        for (String shaderVariant : getNameVariants(shaderName)) {
            candidates.add("%s/%s%s".formatted(basePath, shaderVariant, shaderExtension));
        }
        for (String configVariant : getNameVariants(configName)) {
            for (String shaderVariant : getNameVariants(shaderName)) {
                candidates.add("%s/%s/%s%s".formatted(basePath, configVariant, shaderVariant, shaderExtension));
            }
        }
        for (String shaderVariant : getNameVariants(shaderName)) {
            candidates.add("%s/%s/%s%s".formatted(basePath, shaderVariant, shaderVariant, shaderExtension));
        }
        return candidates;
    }

    private static Set<String> getNameVariants(String name) {
        LinkedHashSet<String> variants = new LinkedHashSet<>();
        variants.add(name);
        String snakeCase = toSnakeCase(name);
        variants.add(snakeCase);
        return variants;
    }

    private static String toSnakeCase(String input) {
        StringBuilder builder = new StringBuilder(input.length() + 4);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0 && input.charAt(i - 1) != '_' && input.charAt(i - 1) != '/') {
                    builder.append('_');
                }
                builder.append(Character.toLowerCase(c));
            } else {
                builder.append(c);
            }
        }
        return builder.toString();
    }
}
