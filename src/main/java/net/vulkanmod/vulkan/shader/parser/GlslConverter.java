package net.vulkanmod.vulkan.shader.parser;

import net.vulkanmod.integration.opengl.shader.LegacyGlsl;
import net.vulkanmod.vulkan.shader.descriptor.ImageDescriptor;
import net.vulkanmod.vulkan.shader.descriptor.UBO;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringTokenizer;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GlslConverter {
    ShaderStage shaderStage;
    private State state;

    private UniformParser uniformParser;
    private InputOutputParser inOutParser;

    private java.util.List<String> vertexAttributeNames;

    private String vshConverted;
    private String fshConverted;
    private String fragCoordTransformName;
    private List<UniformBlock> uniformBlocks = List.of();

    /** A mod-declared named uniform block: its Vulkan descriptor binding, stage flags and std140 size. */
    public record UniformBlock(String name, int binding, int stages, int size, Integer glBinding) { }
    private static final Pattern FRAGMENT_COORDINATE = Pattern.compile(
            "(?m)^[\\t ]*#\\s*(?:if|ifdef|ifndef|elif)\\b(?:\\\\\\r?\\n|[^\\r\\n])*|\"(?:\\\\.|[^\"\\\\])*\"|\\bgl_FragCoord\\b");
    private static final Pattern FRAGMENT_COORDINATE_DECLARATION = Pattern.compile(
            "\\bin\\s+(?:(?:highp|mediump|lowp)\\s+)?vec4\\s+gl_FragCoord\\s*;");

    /** Numbers vertex inputs by these names (pipeline location order) instead of declaration order. */
    public GlslConverter withVertexAttributes(java.util.List<String> names) {
        this.vertexAttributeNames = names;
        return this;
    }

    /** Preserves the lower-left fragment-coordinate contract of legacy OpenGL ShaderInstance sources. */
    public void processLegacy(String vertShader, String fragShader) {
        this.process(vertShader, fragShader, null, true);
    }

    public String getFragCoordTransformName() {
        return this.fragCoordTransformName;
    }

    public void process(String vertShader, String fragShader) {
        this.process(vertShader, fragShader, null);
    }

    /** A custom pipeline supplies its own sampler slots and may omit the uniform block. */
    public void process(String vertShader, String fragShader, ToIntFunction<String> samplerSlots) {
        this.process(vertShader, fragShader, samplerSlots, false);
    }

    private void process(String vertShader, String fragShader, ToIntFunction<String> samplerSlots, boolean legacyCoordinates) {
        vertShader = LegacyGlsl.translate(GlslComments.strip(vertShader), true);
        fragShader = LegacyGlsl.translate(GlslComments.strip(fragShader), false);
        this.fragCoordTransformName = null;
        // Explicit builtin redeclarations own their origin/pixel-center convention.
        if (legacyCoordinates && !FRAGMENT_COORDINATE_DECLARATION.matcher(fragShader).find()) {
            Matcher coordinate = FRAGMENT_COORDINATE.matcher(fragShader);
            StringBuilder replaced = new StringBuilder();
            while (coordinate.find()) {
                if (!coordinate.group().equals("gl_FragCoord")) continue;
                if (this.fragCoordTransformName == null) {
                    String name = "vulkanmod_LegacyFragCoordTransform";
                    while (vertShader.contains(name) || fragShader.contains(name)) name += "_";
                    this.fragCoordTransformName = name;
                }
                String name = this.fragCoordTransformName;
                String expression = "(vec4(gl_FragCoord.x, " + name + ".x + " + name
                        + ".y * gl_FragCoord.y, gl_FragCoord.zw))";
                coordinate.appendReplacement(replaced, Matcher.quoteReplacement(expression));
            }
            if (this.fragCoordTransformName != null) {
                coordinate.appendTail(replaced);
                fragShader = "uniform vec2 " + this.fragCoordTransformName + ";\n" + replaced;
            }
        }
        Map<String, Integer> constants = new HashMap<>();
        collectIntegerConstants(vertShader, constants);
        collectIntegerConstants(fragShader, constants);
        UniformBlocks blocks = new UniformBlocks(constants, vertShader, fragShader);
        vertShader = blocks.extract(vertShader, org.lwjgl.vulkan.VK10.VK_SHADER_STAGE_VERTEX_BIT);
        fragShader = blocks.extract(fragShader, org.lwjgl.vulkan.VK10.VK_SHADER_STAGE_FRAGMENT_BIT);
        this.uniformParser = new UniformParser(samplerSlots, constants);
        this.inOutParser = new InputOutputParser(this, this.vertexAttributeNames);

        StringBuilder vshOut = new StringBuilder();
        StringBuilder fshOut = new StringBuilder();

        this.setShaderStage(ShaderStage.Vertex);
        var iterator = Arrays.stream(vertShader.split("\n")).iterator();
        while (iterator.hasNext()) {
            String parsedLine = this.parseLine(iterator.next());
            if (parsedLine != null) {
                vshOut.append(parsedLine).append("\n");
            }
        }

        vshOut.insert(0, this.inOutParser.createInOutCode());

        this.setShaderStage(ShaderStage.Fragment);
        iterator = Arrays.stream(fragShader.split("\n")).iterator();
        while (iterator.hasNext()) {
            String parsedLine = this.parseLine(iterator.next());
            if (parsedLine != null) {
                fshOut.append(parsedLine).append("\n");
            }
        }

        fshOut.insert(0, this.inOutParser.createInOutCode());

        String uniformBlock = this.uniformParser.createUniformsCode();
        vshOut.insert(0, uniformBlock);
        fshOut.insert(0, uniformBlock);

        vshOut.insert(0, this.uniformParser.createSamplersCode());
        fshOut.insert(0, this.uniformParser.createSamplersCode());

        // Named blocks take the bindings after UBO 0 and the samplers (1..n).
        List<UniformBlock> declared = new java.util.ArrayList<>();
        int binding = 1 + this.uniformParser.getSamplers().size();
        String vsh = vshOut.toString(), fsh = fshOut.toString();
        for (UniformBlocks.Block block : blocks.list()) {
            String marker = UniformBlocks.MARKER + block.name();
            String declaration = blocks.declaration(block, binding);
            vsh = vsh.replace(marker, declaration);
            fsh = fsh.replace(marker, declaration);
            declared.add(new UniformBlock(block.name(), binding, blocks.stages.get(block.name()), block.size(), block.glBinding()));
            binding++;
        }
        this.uniformBlocks = List.copyOf(declared);
        vshOut = new StringBuilder(vsh);
        fshOut = new StringBuilder(fsh);

        vshOut.insert(0, "#version 450\n\n");
        fshOut.insert(0, "#version 450\n\n");

        this.vshConverted = vshOut.toString();
        this.fshConverted = fshOut.toString();
    }

    private String parseLine(String line) {
        StringTokenizer tokenizer = new StringTokenizer(line);
        if (!tokenizer.hasMoreTokens()) {
            return "\n";
        }
        if (this.shaderStage == ShaderStage.Fragment && this.parseLocatedOutput(line)) {
            return null;
        }

        String token = tokenizer.nextToken();

        // Interpolation/auxiliary qualifiers before in/out (e.g. "flat out int additive;"). Without this the line
        // was passed through untouched and lacked the layout(location) SPIR-V requires.
        StringBuilder qualifiers = new StringBuilder();
        while (INTERPOLATION_QUALIFIERS.contains(token) && tokenizer.hasMoreTokens()) {
            qualifiers.append(token).append(' ');
            token = tokenizer.nextToken();
        }
        if (!qualifiers.isEmpty() && !token.equals("in") && !token.equals("out")) {
            return CodeParser.parseCodeLine(line);
        }
        this.inOutParser.setQualifiers(qualifiers.toString());

        switch (token) {
            case "uniform" -> this.state = State.MATCHING_UNIFORM;
            case "in", "out" -> this.state = State.MATCHING_IN_OUT;
            case "#version" -> {
                return null;
            }
            case "#moj_import" -> {
                if (tokenizer.countTokens() != 1) {
                    throw new IllegalArgumentException("Token count != 1");
                }
                String include = tokenizer.nextToken();
                include = include.replace("<", "").replace(">", "").replace("\"", "");
                return String.format("#include \"%s\"", include);
            }
            default -> {
                return CodeParser.parseCodeLine(line);
            }
        }

        if (tokenizer.countTokens() < 2) {
            throw new IllegalArgumentException("Less than 3 tokens present");
        }

        feedToken(token);
        while (tokenizer.hasMoreTokens()) {
            feedToken(tokenizer.nextToken());
        }
        if (this.state == State.MATCHING_UNIFORM) {
            this.uniformParser.endLine();
        }

        return null;
    }

    private static final Pattern LOCATED_OUTPUT = Pattern.compile("^\\s*layout\\s*\\(([^)]*)\\)\\s*out\\s+"
            + "(?:(?:highp|mediump|lowp)\\s+)?(\\w+)\\s+(\\w+)\\s*(\\[[^\\]]*])?\\s*;\\s*$");
    private static final Pattern LOCATION = Pattern.compile("^location\\s*=\\s*(\\d+)$");

    /** {@code layout(location = N) out ...}: keeps N, so the other outputs are numbered around it. */
    private boolean parseLocatedOutput(String line) {
        Matcher output = LOCATED_OUTPUT.matcher(line);
        if (!output.matches()) return false;
        int location = -1;
        StringBuilder others = new StringBuilder();
        for (String qualifier : output.group(1).split(",")) {
            Matcher matcher = LOCATION.matcher(qualifier.trim());
            if (matcher.matches()) location = Integer.parseInt(matcher.group(1));
            else others.append(", ").append(qualifier.trim()); // e.g. index = 1 (dual-source blending)
        }
        if (location < 0) return false;
        String array = output.group(4) == null ? "" : output.group(4);
        this.inOutParser.addFragmentOutput(location, others.toString(), output.group(2), output.group(3) + array);
        return true;
    }

    private static final java.util.Set<String> INTERPOLATION_QUALIFIERS =
            java.util.Set.of("flat", "smooth", "noperspective", "centroid", "sample");

    private static final Pattern CONST_INT =Pattern.compile("^\\s*const\\s+u?int\\s+(\\w+)\\s*=\\s*(\\d+)[uU]?\\s*;");
    private static final Pattern DEFINE_INT = Pattern.compile("^\\s*#\\s*define\\s+(\\w+)\\s+(\\d+)[uU]?\\s*(?://.*)?$");

    /** Global integer literals usable as uniform array sizes. Non-literal initialisers are left unresolved. */
    private static void collectIntegerConstants(String source, Map<String, Integer> constants) {
        for (String line : source.split("\n")) {
            Matcher matcher = CONST_INT.matcher(line);
            if (!matcher.find()) {
                matcher = DEFINE_INT.matcher(line);
                if (!matcher.find()) continue;
            }
            try {
                constants.putIfAbsent(matcher.group(1), Integer.parseInt(matcher.group(2)));
            } catch (NumberFormatException ignored) {
                // Out of int range: not a usable array size.
            }
        }
    }

    private void feedToken(String token) {
        switch (this.state) {
            case MATCHING_UNIFORM -> this.uniformParser.parseToken(token);
            case MATCHING_IN_OUT -> this.inOutParser.parseToken(token);
        }
    }

    private void setShaderStage(ShaderStage shaderStage) {
        this.shaderStage = shaderStage;
        this.uniformParser.setCurrentUniforms(shaderStage);
        this.inOutParser.setShaderStage(shaderStage);
    }

    public UBO getUBO() {
        return this.uniformParser.getUbo();
    }

    public List<UniformBlock> getUniformBlocks() {
        return this.uniformBlocks;
    }

    public List<ImageDescriptor> getSamplerList() {
        return this.uniformParser.getSamplers();
    }

    public String getVshConverted() {
        return this.vshConverted;
    }

    public String getFshConverted() {
        return this.fshConverted;
    }

    enum ShaderStage {
        Vertex,
        Fragment
    }

    enum State {
        MATCHING_UNIFORM,
        MATCHING_IN_OUT
    }
}
