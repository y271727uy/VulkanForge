package net.vulkanmod.vulkan.shader.parser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Named uniform blocks a legacy ShaderInstance source declares ({@code layout(std140) uniform Lights { ... };}), as
 * mods add them to core shaders. Each is lifted out of the stage source and re-emitted with a Vulkan binding after
 * the samplers; its std140 size (arrays of structs included) sizes the descriptor. The data comes from the GL buffer
 * bound to the block's GL binding point (see {@code ShaderInstanceM}).
 */
final class UniformBlocks {
    record Block(String name, String instance, String body, int size, Integer glBinding) { }

    private static final Pattern STRUCT = Pattern.compile("\\bstruct\\s+([A-Za-z_]\\w*)\\s*\\{([^{}]*)}\\s*;");
    private static final Pattern BLOCK = Pattern.compile(
            "(?:\\blayout\\s*\\(([^()]*)\\)\\s*)?\\buniform\\s+([A-Za-z_]\\w*)\\s*\\{([^{}]*)}\\s*([A-Za-z_]\\w*)?\\s*;");
    private static final Pattern MEMBER = Pattern.compile(
            "(?:(?:highp|mediump|lowp|row_major|column_major)\\s+)*([A-Za-z_]\\w*)\\s+([A-Za-z_]\\w*)\\s*(?:\\[\\s*(\\w+)\\s*])?");
    private static final Pattern GL_BINDING = Pattern.compile("\\bbinding\\s*=\\s*(\\d+)");
    static final String MARKER = "//VULKANMOD_UNIFORM_BLOCK ";

    private final Map<String, String> structs = new HashMap<>();
    private final Map<String, Integer> constants;
    /** By block name, in first-declaration order; a block declared by both stages is one descriptor. */
    final Map<String, Block> blocks = new LinkedHashMap<>();
    final Map<String, Integer> stages = new HashMap<>();

    UniformBlocks(Map<String, Integer> constants, String... sources) {
        this.constants = constants;
        for (String source : sources) {
            Matcher matcher = STRUCT.matcher(source);
            while (matcher.find()) this.structs.putIfAbsent(matcher.group(1), matcher.group(2));
        }
    }

    /** Replaces each block in {@code source} by a marker line; {@code stageBit} is the Vulkan stage flag. */
    String extract(String source, int stageBit) {
        Matcher matcher = BLOCK.matcher(source);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(2);
            Integer glBinding = null;
            if (matcher.group(1) != null) {
                Matcher binding = GL_BINDING.matcher(matcher.group(1));
                if (binding.find()) glBinding = Integer.parseInt(binding.group(1));
            }
            Block block = new Block(name, matcher.group(4), matcher.group(3), align(layout(matcher.group(3))[0], 16), glBinding);
            Block previous = this.blocks.putIfAbsent(name, block);
            if (previous != null && previous.size() != block.size()) {
                throw new IllegalArgumentException("Uniform block " + name + " differs between stages");
            }
            this.stages.merge(name, stageBit, (a, b) -> a | b);
            // Keep the line count so the remaining source keeps its line numbers in compiler errors.
            String text = matcher.group();
            int newlines = (int) text.chars().filter(c -> c == '\n').count();
            matcher.appendReplacement(out, Matcher.quoteReplacement(MARKER + name + "\n".repeat(newlines)));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    String declaration(Block block, int binding) {
        return "layout(std140, binding = " + binding + ") uniform " + block.name() + " {" + block.body() + "}"
                + (block.instance() != null ? " " + block.instance() : "") + ";";
    }

    /** std140 {size, base alignment} of a member list. */
    private int[] layout(String body) {
        int offset = 0, maxAlign = 4;
        for (String declaration : body.split(";")) {
            String text = declaration.strip();
            if (text.isEmpty()) continue;
            Matcher member = MEMBER.matcher(text);
            if (!member.matches()) throw new IllegalArgumentException("Unsupported uniform block member: " + text);
            String type = member.group(1);
            int[] element = element(type);
            int alignment = element[1], size = element[0];
            if (member.group(3) != null) {
                int count = arrayLength(member.group(3), text);
                alignment = align(alignment, 16);
                size = align(size, alignment) * count;
            }
            offset = align(offset, alignment) + size;
            maxAlign = Math.max(maxAlign, alignment);
        }
        return new int[]{offset, maxAlign};
    }

    /** std140 {size, base alignment} of one value of {@code type}. */
    private int[] element(String type) {
        String struct = this.structs.get(type);
        if (struct != null) {
            int[] inner = layout(struct);
            int alignment = align(inner[1], 16);
            return new int[]{align(inner[0], alignment), alignment};
        }
        if (type.matches("mat[234](x[234])?")) {
            int columns = type.charAt(3) - '0';
            return new int[]{columns * 16, 16};
        }
        if (type.matches("[biu]?vec[234]")) {
            int n = type.charAt(type.length() - 1) - '0';
            return n == 2 ? new int[]{8, 8} : new int[]{n * 4, 16};
        }
        if (type.equals("float") || type.equals("int") || type.equals("uint") || type.equals("bool")) {
            return new int[]{4, 4};
        }
        throw new IllegalArgumentException("Unsupported uniform block member type: " + type);
    }

    private int arrayLength(String bound, String member) {
        Integer value = bound.matches("\\d+") ? Integer.valueOf(bound) : this.constants.get(bound);
        if (value == null || value < 1) throw new IllegalArgumentException("Unresolved array size in uniform block: " + member);
        return value;
    }

    private static int align(int value, int alignment) {
        return (value + alignment - 1) / alignment * alignment;
    }

    List<Block> list() {
        return new ArrayList<>(this.blocks.values());
    }
}
