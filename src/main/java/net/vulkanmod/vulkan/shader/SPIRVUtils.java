package net.vulkanmod.vulkan.shader;

import org.lwjgl.system.NativeResource;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK12;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.lwjgl.system.MemoryUtil.NULL;
import static org.lwjgl.util.shaderc.Shaderc.*;

public class SPIRVUtils {
    private static final boolean DEBUG = Boolean.getBoolean("vulkanmod.devShaderDumps");
    private static final boolean OPTIMIZATIONS = false;
    private static final String INCLUDE_ROOT = "/assets/vulkanmod/shaders/include/";
    private static final Pattern INCLUDE_PATTERN = Pattern.compile("(?m)^\\s*#include\\s+(?:\"([^\"]+)\"|([^\\s]+))\\s*$");
    private static final Map<String, byte[]> SPIRV_CACHE = new ConcurrentHashMap<>();
    private static final AtomicInteger UNIQUE_SHADER_MODULES_COMPILED = new AtomicInteger();
    private static final AtomicInteger SHADER_MODULE_CACHE_HITS = new AtomicInteger();

    private static long compiler;
    private static long options;

    static {
        initCompiler();
    }

    private static void initCompiler() {
        compiler = shaderc_compiler_initialize();

        if (compiler == NULL) {
            throw new RuntimeException("Failed to create shader compiler");
        }

        options = shaderc_compile_options_initialize();

        if (options == NULL) {
            throw new RuntimeException("Failed to create compiler options");
        }

        if (OPTIMIZATIONS)
            shaderc_compile_options_set_optimization_level(options, shaderc_optimization_level_performance);

        if (DEBUG)
            shaderc_compile_options_set_generate_debug_info(options);

        shaderc_compile_options_set_target_env(options, shaderc_env_version_vulkan_1_2, VK12.VK_API_VERSION_1_2);
    }

    public static SPIRV compileShader(String filename, String source, ShaderKind shaderKind) {
        if (source == null) {
            throw new NullPointerException("source for %s.%s is null".formatted(filename, shaderKind));
        }

        String resolvedSource = resolveIncludes(filename, source, new HashSet<>());
        String cacheKey = shaderCacheKey(shaderKind, resolvedSource);
        dumpCompilerInput(filename, resolvedSource, cacheKey);
        byte[] cached = SPIRV_CACHE.get(cacheKey);
        if (cached != null) {
            SHADER_MODULE_CACHE_HITS.incrementAndGet();
            return new SPIRV(copyToNativeBuffer(cached));
        }
        long compileOptions = shaderc_compile_options_clone(options);
        long result = NULL;
        ByteBuffer sourceUtf8 = null;
        ByteBuffer fileNameUtf8 = null;
        ByteBuffer entryPointUtf8 = null;

        try {
            if (compileOptions == NULL) {
                throw new RuntimeException("Failed to clone Shaderc compile options for " + filename);
            }

            sourceUtf8 = MemoryUtil.memUTF8(resolvedSource, false);
            fileNameUtf8 = MemoryUtil.memUTF8(filename, true);
            entryPointUtf8 = MemoryUtil.memUTF8("main", true);

            result = nshaderc_compile_into_spv(compiler, MemoryUtil.memAddress(sourceUtf8), sourceUtf8.remaining(),
                    shaderKind.kind, MemoryUtil.memAddress(fileNameUtf8), MemoryUtil.memAddress(entryPointUtf8),
                    compileOptions);

            if (result == NULL) {
                String dumpPath = dumpFailedSource(filename, resolvedSource);
                throw new ShaderCompilationException(filename, shaderKind, shaderc_compilation_status_internal_error,
                        "Shaderc returned a null result", dumpPath);
            }

            int status = shaderc_result_get_compilation_status(result);
            if (status != shaderc_compilation_status_success) {
                String errorMessage = shaderc_result_get_error_message(result);
                String dumpPath = dumpFailedSource(filename, resolvedSource);
                throw new ShaderCompilationException(filename, shaderKind, status, errorMessage, dumpPath);
            }

            ByteBuffer bytecodeView = shaderc_result_get_bytes(result);
            ByteBuffer bytecodeCopy = MemoryUtil.memAlloc(bytecodeView.remaining());
            bytecodeCopy.put(bytecodeView);
            bytecodeCopy.flip();
            byte[] cacheCopy = new byte[bytecodeCopy.remaining()];
            bytecodeCopy.asReadOnlyBuffer().get(cacheCopy);
            SPIRV_CACHE.put(cacheKey, cacheCopy);
            UNIQUE_SHADER_MODULES_COMPILED.incrementAndGet();
            return new SPIRV(bytecodeCopy);
        } finally {
            if (result != NULL) {
                shaderc_result_release(result);
            }
            if (compileOptions != NULL) {
                shaderc_compile_options_release(compileOptions);
            }
            if (sourceUtf8 != null) {
                MemoryUtil.memFree(sourceUtf8);
            }
            if (fileNameUtf8 != null) {
                MemoryUtil.memFree(fileNameUtf8);
            }
            if (entryPointUtf8 != null) {
                MemoryUtil.memFree(entryPointUtf8);
            }
        }
    }

    public static int uniqueShaderModulesCompiled() {
        return UNIQUE_SHADER_MODULES_COMPILED.get();
    }

    public static int shaderModuleCacheHits() {
        return SHADER_MODULE_CACHE_HITS.get();
    }

    private static ByteBuffer copyToNativeBuffer(byte[] bytes) {
        ByteBuffer bytecodeCopy = MemoryUtil.memAlloc(bytes.length);
        bytecodeCopy.put(bytes);
        bytecodeCopy.flip();
        return bytecodeCopy;
    }

    private static String shaderCacheKey(ShaderKind shaderKind, String resolvedSource) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(shaderKind.name().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update("vulkan-1.2".getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(resolvedSource.getBytes(StandardCharsets.UTF_8));
            byte[] hash = digest.digest();
            StringBuilder builder = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                builder.append(String.format("%02x", value & 0xff));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException e) {
            return shaderKind.name() + ":" + resolvedSource.hashCode() + ":" + resolvedSource.length();
        }
    }

    public enum ShaderKind {
        VERTEX_SHADER(shaderc_glsl_vertex_shader),
        GEOMETRY_SHADER(shaderc_glsl_geometry_shader),
        TESS_CONTROL_SHADER(shaderc_glsl_tess_control_shader),
        TESS_EVALUATION_SHADER(shaderc_glsl_tess_evaluation_shader),
        FRAGMENT_SHADER(shaderc_glsl_fragment_shader),
        COMPUTE_SHADER(shaderc_glsl_compute_shader);

        private final int kind;

        ShaderKind(int kind) {
            this.kind = kind;
        }
    }

    private static String resolveIncludes(String shaderName, String source, Set<String> includeStack) {
        Matcher matcher = INCLUDE_PATTERN.matcher(source);
        StringBuffer resolved = new StringBuffer();

        while (matcher.find()) {
            String includeName = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            String includeSource = loadIncludeSource(includeName);

            if (!includeStack.add(includeName)) {
                throw new RuntimeException("Cyclic shader include detected while compiling %s: %s".formatted(shaderName, includeName));
            }

            String expandedInclude = resolveIncludes(includeName, includeSource, includeStack);
            includeStack.remove(includeName);

            matcher.appendReplacement(resolved, Matcher.quoteReplacement(expandedInclude));
        }

        matcher.appendTail(resolved);
        return resolved.toString();
    }

    private static String loadIncludeSource(String includeName) {
        includeName = includeName.replace("<", "").replace(">", "").replace("\"", "");
        try (InputStream stream = SPIRVUtils.class.getResourceAsStream(INCLUDE_ROOT + includeName)) {
            if (stream == null) {
                throw new RuntimeException("Unable to find %s in shader include resources".formatted(includeName));
            }

            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException("Failed to read shader include %s".formatted(includeName), e);
        }
    }

    private static void dumpCompilerInput(String filename, String source, String cacheKey) {
        String directory = System.getProperty("vulkanmod.devCompilerInputDumpDir", "");
        if (directory.isBlank()) return;
        try {
            Path root = Path.of(directory);
            Files.createDirectories(root);
            Path path = root.resolve(compilerInputDumpName(filename, cacheKey));
            try {
                Files.writeString(path, source, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE_NEW);
            } catch (java.nio.file.FileAlreadyExistsException e) {
                if (!Files.readString(path, StandardCharsets.UTF_8).equals(source)) throw e;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot preserve shaderc input for " + filename, e);
        }
    }

    private static String compilerInputDumpName(String filename, String cacheKey) {
        String safeName = filename.replace('\\', '_').replace('/', '_').replace(':', '_')
                .replace('<', '_').replace('>', '_').replace('"', '_')
                .replace('|', '_').replace('?', '_').replace('*', '_');
        safeName = safeName.replaceAll("[\\x00-\\x1f]", "_").replaceAll("[ .]+$", "");

        // Shader filenames may contain renderer-generated vertex-format metadata. Keep
        // the dump deterministic while ensuring the configured Windows dump directory
        // remains usable even when the surrounding validation path is already long.
        String compactName = "shader_" + cacheKey.substring(0, Math.min(48, cacheKey.length())) + ".glsl";
        return safeName.length() <= 48 ? safeName + "." + cacheKey + ".glsl" : compactName;
    }

    private static String dumpFailedSource(String filename, String source) {
        if (!DEBUG) {
            return null;
        }

        try {
            Path dumpDir = Path.of("run", "vulkanmod", "shader-dumps");
            Files.createDirectories(dumpDir);
            Path dumpPath = dumpDir.resolve(compilerInputDumpName(filename, shaderCacheKey(ShaderKind.FRAGMENT_SHADER, source)));
            Files.writeString(dumpPath, source, StandardCharsets.UTF_8);
            return dumpPath.toAbsolutePath().toString();
        } catch (IOException e) {
            return "failed to dump transformed source: " + e.getMessage();
        }
    }

    public static final class ShaderCompilationException extends RuntimeException {
        private final String filename;
        private final ShaderKind shaderKind;
        private final int status;
        private final String diagnostics;
        private final String sourceDumpPath;

        private ShaderCompilationException(String filename, ShaderKind shaderKind, int status, String diagnostics, String sourceDumpPath) {
            super(createMessage(filename, shaderKind, status, diagnostics, sourceDumpPath));
            this.filename = filename;
            this.shaderKind = shaderKind;
            this.status = status;
            this.diagnostics = diagnostics;
            this.sourceDumpPath = sourceDumpPath;
        }

        private static String createMessage(String filename, ShaderKind shaderKind, int status, String diagnostics, String sourceDumpPath) {
            StringBuilder builder = new StringBuilder("Failed to compile shader ")
                    .append(filename)
                    .append(" stage=")
                    .append(shaderKind)
                    .append(" shadercStatus=")
                    .append(status)
                    .append(" diagnostics:\n\t")
                    .append(diagnostics == null || diagnostics.isBlank() ? "<none>" : diagnostics);
            if (sourceDumpPath != null) {
                builder.append("\n\ttransformedSource=").append(sourceDumpPath);
            }
            return builder.toString();
        }

        public String filename() {
            return filename;
        }

        public ShaderKind shaderKind() {
            return shaderKind;
        }

        public int status() {
            return status;
        }

        public String diagnostics() {
            return diagnostics;
        }

        public String sourceDumpPath() {
            return sourceDumpPath;
        }
    }

    public static final class SPIRV implements NativeResource {
        private ByteBuffer bytecode;

        public SPIRV(ByteBuffer bytecode) {
            this.bytecode = bytecode;
        }

        public ByteBuffer bytecode() {
            return bytecode;
        }

        @Override
        public void free() {
            if (bytecode != null) {
                MemoryUtil.memFree(bytecode);
                bytecode = null;
            }
        }
    }

}
