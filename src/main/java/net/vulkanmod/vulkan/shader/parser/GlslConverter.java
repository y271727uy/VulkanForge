package net.vulkanmod.vulkan.shader.parser;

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

    private String vshConverted;
    private String fshConverted;

    public void process(String vertShader, String fragShader) {
        this.process(vertShader, fragShader, null);
    }

    /** A custom pipeline supplies its own sampler slots and may omit the uniform block. */
    public void process(String vertShader, String fragShader, ToIntFunction<String> samplerSlots) {
        Map<String, Integer> constants = new HashMap<>();
        collectIntegerConstants(vertShader, constants);
        collectIntegerConstants(fragShader, constants);
        this.uniformParser = new UniformParser(samplerSlots, constants);
        this.inOutParser = new InputOutputParser(this);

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

        String token = tokenizer.nextToken();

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

    private static final Pattern CONST_INT = Pattern.compile("^\\s*const\\s+u?int\\s+(\\w+)\\s*=\\s*(\\d+)[uU]?\\s*;");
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
