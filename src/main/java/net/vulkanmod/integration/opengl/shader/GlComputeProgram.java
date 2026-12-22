package net.vulkanmod.integration.opengl.shader;

import net.vulkanmod.vulkan.shader.SPIRVUtils;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.lwjgl.util.shaderc.Shaderc.*;

/**
 * A GL compute shader in Vulkan form. GL allows default-block uniforms and plain sampler uniforms; Vulkan GLSL does
 * not. They are packed the way linked graphics programs pack them: numeric uniforms into one std140 block at
 * {@link #UNIFORM_BINDING}, each sampler at its own binding from {@link #SAMPLER_BINDING}. Bindings below those stay
 * the shader's own SSBO and image bindings, matching the GL binding points. {@link #linked()} carries the uniform
 * store that GlShaderProgramStore exposes through glGetUniformLocation/glUniform*.
 * <p>
 * Descriptors are reflected from compiled SPIR-V, not GLSL text (which can contain macros and inactive branches).
 */
public record GlComputeProgram(String source, List<Resource> blocks, List<Resource> images, int x, int y, int z,
                               GlProgramCompiler.Linked linked) {
    public record Resource(String name, int binding, int format) {}

    /** Above every GL SSBO (16) and image (8) binding point this layer accepts. */
    public static final int UNIFORM_BINDING = 32;
    public static final int SAMPLER_BINDING = UNIFORM_BINDING + 1;
    private static final int COMPUTE_STAGE = 0x20; // VK_SHADER_STAGE_COMPUTE_BIT
    private static final Pattern UNIFORM = Pattern.compile(
            "(?s)(?:layout\\s*\\(([^)]*)\\)\\s*)?uniform\\s+(?:(?:highp|mediump|lowp)\\s+)?([A-Za-z_]\\w*)\\s*"
                    + "(?:\\[\\s*(\\d+)\\s*])?\\s*([A-Za-z_]\\w*)\\s*(?:\\[\\s*(\\d+)\\s*])?\\s*(=[^;]*)?;");
    private static final Pattern BINDING = Pattern.compile("^\\s*binding\\s*=\\s*(\\d+)\\s*$");
    private static final Pattern HEADER = Pattern.compile("(?m)^[ \\t]*#[ \\t]*(?:version|extension)\\b[^\\n]*\\n?");
    private static final Pattern IMAGE_TYPE = Pattern.compile("\\b[iu]?image\\w*\\b");

    public GlComputeProgram {
        blocks = List.copyOf(blocks);
        images = List.copyOf(images);
    }

    /** Active numeric uniforms and samplers, for GL resource queries. */
    public int uniformCount() {
        return linked.reflection().uniforms().size();
    }

    public int samplerCount() {
        return linked.samplers().size();
    }

    /** Bytes of the packed default-block uniforms; 0 when the shader has none. */
    public int uniformSize() {
        return linked.size();
    }

    public static GlComputeProgram compile(String source) {
        Rewritten rewritten = rewrite(preprocess(source));
        try (var code = SPIRVUtils.compileShader("gl_compute.csh", rewritten.source, SPIRVUtils.ShaderKind.COMPUTE_SHADER)) {
            return reflect(rewritten, code.bytecode().duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer());
        }
    }

    private record Rewritten(String source, LinkedHashMap<String, GlProgramCompiler.Uniform> uniforms, int size,
                             List<GlShaderProgramStore.Sampler> samplers) {}

    /** Expands macros so declarations are found as compiled (no inactive branches, no macro-built names). */
    private static String preprocess(String source) {
        long compiler = shaderc_compiler_initialize();
        if (compiler == 0) throw new IllegalArgumentException("shaderc compiler unavailable");
        long options = shaderc_compile_options_initialize();
        long result = 0;
        try {
            shaderc_compile_options_set_target_env(options, shaderc_target_env_opengl, shaderc_env_version_opengl_4_5);
            result = shaderc_compile_into_preprocessed_text(compiler, source, shaderc_glsl_compute_shader,
                    "gl_compute.csh", "main", options);
            if (result == 0) throw new IllegalArgumentException("compute preprocess: shaderc null result");
            if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success)
                throw new IllegalArgumentException("compute preprocess: " + shaderc_result_get_error_message(result));
            ByteBuffer bytes = shaderc_result_get_bytes(result);
            byte[] copy = new byte[bytes.remaining()];
            bytes.get(copy);
            return new String(copy, StandardCharsets.UTF_8).replaceAll("(?m)^[ \\t]*#[ \\t]*line\\b[^\\n]*", "");
        } finally {
            if (result != 0) shaderc_result_release(result);
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }

    private static Rewritten rewrite(String source) {
        LinkedHashMap<String, GlProgramCompiler.Uniform> uniforms = new LinkedHashMap<>();
        List<GlShaderProgramStore.Sampler> samplers = new ArrayList<>();
        StringBuilder block = new StringBuilder();
        StringBuilder samplerDeclarations = new StringBuilder();
        StringBuilder body = new StringBuilder();
        int cursor = 0, size = 0;
        for (var segment : GlUniformBlocks.segments(source)) {
            String text = segment.text();
            if (text.contains("{") || !GlUniformBlocks.word(text, "uniform")) continue;
            if (IMAGE_TYPE.matcher(text).find()) continue; // Storage image: a resource with its own GL binding.
            Matcher m = UNIFORM.matcher(text);
            if (!m.matches()) throw new IllegalArgumentException("unsupported compute uniform declaration: " + text);
            String type = m.group(2), name = m.group(4);
            if (name.startsWith("gl_")) continue;
            if (m.group(6) != null) throw new IllegalArgumentException("compute uniform initializers are unsupported: " + name);
            if (m.group(3) != null && m.group(5) != null) throw new IllegalArgumentException("array of arrays is unsupported: " + name);
            if (uniforms.containsKey(name)) throw new IllegalArgumentException("duplicate compute uniform: " + name);
            String bound = m.group(3) != null ? m.group(3) : m.group(5);
            boolean array = bound != null;
            int count;
            try {
                count = array ? Integer.parseInt(bound) : 1;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("uniform array bound out of range: " + name);
            }
            if (count < 1 || count > 256) throw new IllegalArgumentException("uniform array bound unsupported: " + name);
            body.append(source, cursor, segment.start());
            cursor = segment.end();

            GlSamplerType samplerType = GlSamplerType.fromGlsl(type);
            if (samplerType != null) {
                if (array) throw new IllegalArgumentException("sampler arrays are unsupported in compute: " + name);
                if (samplerType.buffer() || samplerType.rectangle())
                    throw new IllegalArgumentException("sampler type unsupported in compute: " + type);
                int unit = 0;
                if (m.group(1) != null) {
                    Matcher binding = BINDING.matcher(m.group(1));
                    if (!binding.matches()) throw new IllegalArgumentException("unsupported sampler layout: " + text);
                    unit = Integer.parseInt(binding.group(1));
                }
                int slot = samplers.size();
                samplers.add(new GlShaderProgramStore.Sampler(SAMPLER_BINDING + slot, slot, name, samplerType, null, COMPUTE_STAGE));
                uniforms.put(name, new GlProgramCompiler.Uniform(name, type, 1, 0, 4, 1, 0, true, true, new double[]{unit},
                        false, 0, 1, 0, false, GlProgramReflection.glType(type), COMPUTE_STAGE, new int[]{unit}));
                samplerDeclarations.append("layout(set=0,binding=").append(SAMPLER_BINDING + slot).append(") uniform ")
                        .append(samplerType.glsl()).append(' ').append(name).append(";\n");
                continue;
            }
            if (type.matches("[iu]?sampler.*")) throw new IllegalArgumentException("unsupported sampler type " + type);
            if (m.group(1) != null) throw new IllegalArgumentException("layout on a default-block uniform is unsupported: " + text);
            // Same std140 packing as linked graphics programs (GlProgramCompiler.link).
            int cols = GlProgramCompiler.columns(type), rows = GlProgramCompiler.rows(type);
            int components = GlProgramCompiler.components(type), alignment = GlProgramCompiler.alignment(type);
            int stride = cols > 0 ? cols * 16 : components * 4;
            if (array) {
                alignment = Math.max(16, alignment);
                stride = GlProgramCompiler.align(stride, 16);
            }
            int offset = GlProgramCompiler.align(size, alignment);
            int[] zero = new int[components * count];
            uniforms.put(name, new GlProgramCompiler.Uniform(name, type, count, offset, stride, components,
                    GlProgramCompiler.dimension(type), GlProgramCompiler.integer(type), false, new double[zero.length], array,
                    cols, rows, cols > 0 ? 16 : 0, false, GlProgramReflection.glType(type), COMPUTE_STAGE, zero));
            block.append("layout(offset=").append(offset).append(") ").append(type).append(' ').append(name);
            if (array) block.append('[').append(count).append(']');
            block.append(";\n");
            size = offset + stride * count;
        }
        body.append(source, cursor, source.length());
        size = GlProgramCompiler.align(size, 16);
        if (size > 65536) throw new IllegalArgumentException("compute uniforms exceed 64KiB");

        StringBuilder declarations = new StringBuilder();
        if (size > 0) {
            declarations.append("layout(std140,set=0,binding=").append(UNIFORM_BINDING)
                    .append(") uniform VulkanModComputeUniforms {\n").append(block).append("};\n");
        }
        declarations.append(samplerDeclarations);
        String text = body.toString();
        // Declarations go after #version/#extension, which must precede every other token.
        Matcher header = HEADER.matcher(text);
        int insert = 0;
        while (header.find()) insert = header.end();
        String rewritten = text.substring(0, insert) + (insert > 0 && text.charAt(insert - 1) != '\n' ? "\n" : "")
                + declarations + text.substring(insert);
        return new Rewritten(rewritten, uniforms, size, List.copyOf(samplers));
    }

    private static GlComputeProgram reflect(Rewritten rewritten, IntBuffer words) {
        Map<Integer,Integer> bindings = new HashMap<>(), pointers = new HashMap<>(), formats = new HashMap<>();
        Map<Integer,String> names = new HashMap<>();
        Set<Integer> buffers = new HashSet<>(), used = new HashSet<>();
        List<int[]> variables = new ArrayList<>();
        int x=0, y=0, z=0;
        words.position(5);
        while (words.hasRemaining()) {
            int header = words.get(), size = header >>> 16;
            if (size == 0 || size-1 > words.remaining()) throw new IllegalArgumentException("Malformed SPIR-V");
            int[] a = new int[size-1];
            words.get(a);
            switch (header & 65535) {
                case 5 -> {
                    ByteBuffer text = ByteBuffer.allocate(4*(a.length-1)).order(ByteOrder.LITTLE_ENDIAN);
                    for (int i=1;i<a.length;i++) text.putInt(a[i]);
                    int n=0;
                    while (n<text.capacity() && text.get(n)!=0) n++;
                    names.put(a[0],new String(text.array(),0,n,StandardCharsets.UTF_8));
                }
                case 16 -> { if (a[1]==17) { x=a[2]; y=a[3]; z=a[4]; } }
                case 25 -> { // OpTypeImage, non-array 2D storage images
                    if (a[2]==1 && a[4]==0 && a[5]==0 && a[6]==2) {
                        switch (a[7]) {
                            case 3 -> formats.put(a[0],0x822E); // R32f
                            case 4 -> formats.put(a[0],0x8058); // Rgba8
                            case 9 -> formats.put(a[0],0x822D); // R16f
                        }
                    }
                }
                case 32 -> pointers.put(a[0],a[2]);
                case 59 -> variables.add(a);
                case 71 -> {
                    if (a[1]==3) buffers.add(a[0]); // BufferBlock (SPIR-V 1.0)
                    if (a[1]==33) bindings.put(a[0],a[2]);
                    if (a[1]==34 && a[2]!=0) throw new IllegalArgumentException("Only descriptor set zero is supported");
                }
            }
        }
        if (x<=0 || y<=0 || z<=0) throw new IllegalArgumentException("Compute needs fixed local sizes");
        Set<Integer> packed = new HashSet<>();
        if (rewritten.size > 0) packed.add(UNIFORM_BINDING);
        for (var sampler : rewritten.samplers) packed.add(sampler.binding());
        List<Resource> blocks = new ArrayList<>(), images = new ArrayList<>();
        for (int[] v: variables) {
            int storage=v[2], type=pointers.getOrDefault(v[0],-1);
            if (storage==1 || storage==4 || storage==6 || storage==7) continue;
            Integer binding=bindings.get(v[1]);
            if (binding!=null && packed.contains(binding)) continue; // Packed uniforms and samplers, declared above.
            if (binding==null || binding<0 || binding>=UNIFORM_BINDING || !used.add(binding))
                throw new IllegalArgumentException("Compute requires distinct explicit descriptor bindings below "+UNIFORM_BINDING);
            if ((storage==12 || storage==2 && buffers.contains(type)) && binding<16)
                blocks.add(new Resource(names.getOrDefault(type,"block"+binding),binding,0));
            else if (storage==0 && formats.containsKey(type) && binding<8)
                images.add(new Resource(names.getOrDefault(v[1],"image"+binding),binding,formats.get(type)));
            else throw new IllegalArgumentException("Unsupported compute descriptor at binding "+binding);
        }
        return new GlComputeProgram(rewritten.source, blocks, images, x, y, z, linked(rewritten));
    }

    /** The uniform store and reflection, in the shape linked graphics programs use (no stages, inputs or outputs). */
    private static GlProgramCompiler.Linked linked(Rewritten rewritten) {
        List<GlProgramReflection.ActiveUniform> reflected = new ArrayList<>();
        for (var u : rewritten.uniforms.values()) {
            reflected.add(new GlProgramReflection.ActiveUniform(u.array() ? u.name() + "[0]" : u.name(), u.type(), u.glType(),
                    u.count(), u.array(), -1, -1, -1, -1, false, COMPUTE_STAGE));
        }
        return new GlProgramCompiler.Linked(null, null, rewritten.uniforms, rewritten.size, List.of(), rewritten.samplers,
                List.of(), List.of(), List.of(), "", new GlProgramReflection.Result(List.copyOf(reflected), List.of()),
                GlFeedbackLayout.NONE);
    }
}
