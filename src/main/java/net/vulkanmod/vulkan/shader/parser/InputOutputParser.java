package net.vulkanmod.vulkan.shader.parser;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.List;
import java.util.Objects;

import static net.vulkanmod.vulkan.shader.parser.UniformParser.removeSemicolon;

public class InputOutputParser {
    private final AttributeSet vertInAttributes = new AttributeSet();
    private final AttributeSet vertOutAttributes = new AttributeSet();
    /** Fragment outputs keep their declared names; arrays (fragData[2]) take consecutive locations. */
    private final AttributeSet fragOutAttributes = new AttributeSet();

    private GlslConverter.ShaderStage shaderStage;

    private String ioType;
    private String type;
    private String name;

    public InputOutputParser(GlslConverter converterInstance) {
    }

    public boolean parseToken(String token) {
        if (this.ioType == null) {
            this.ioType = token;
        } else if (this.type == null) {
            this.type = token;
        } else if (this.name == null) {
            this.name = removeSemicolon(token);

            if (this.shaderStage == GlslConverter.ShaderStage.Vertex) {
                switch (this.ioType) {
                    case "in" -> this.vertInAttributes.add(this.type, this.name);
                    case "out" -> this.vertOutAttributes.add(this.type, this.name);
                }
            } else {
                switch (this.ioType) {
                    case "in" -> {
                        if (!this.vertOutAttributes.contains(this.type, this.name)) {
                            throw new RuntimeException("fragment in attribute does not match vertex output");
                        }
                    }
                    case "out" -> this.fragOutAttributes.add(this.type, this.name, arrayLength(this.name));
                }
            }

            this.resetState();
            return true;
        }

        return false;
    }

    private void resetState() {
        this.ioType = null;
        this.type = null;
        this.name = null;
    }

    public String createInOutCode() {
        StringBuilder builder = new StringBuilder();

        if (this.shaderStage == GlslConverter.ShaderStage.Vertex) {
            for (Attribute attribute : this.vertInAttributes.attributes) {
                builder.append(String.format("layout(location = %d) in %s %s;\n", attribute.location, attribute.type, attribute.name));
            }
            builder.append("\n");

            for (Attribute attribute : this.vertOutAttributes.attributes) {
                builder.append(String.format("layout(location = %d) out %s %s;\n", attribute.location, attribute.type, attribute.name));
            }
            builder.append("\n");
        } else {
            for (Attribute attribute : this.vertOutAttributes.attributes) {
                builder.append(String.format("layout(location = %d) in %s %s;\n", attribute.location, attribute.type, attribute.name));
            }
            builder.append("\n");
            if (this.fragOutAttributes.attributes.isEmpty()) {
                builder.append("layout(location = 0) out vec4 fragColor;\n");
            }
            for (Attribute attribute : this.fragOutAttributes.attributes) {
                builder.append(String.format("layout(location = %d) out %s %s;\n", attribute.location, attribute.type, attribute.name));
            }
            builder.append("\n");
        }

        return builder.toString();
    }

    public void setShaderStage(GlslConverter.ShaderStage shaderStage) {
        this.shaderStage = shaderStage;
    }

    /** Locations used by a declarator such as {@code fragData[2]}; a non-literal size counts as one. */
    static int arrayLength(String name) {
        int open = name.indexOf('[');
        int close = name.indexOf(']', open + 1);
        if (open < 0 || close < 0) return 1;
        try {
            return Math.max(1, Integer.parseInt(name.substring(open + 1, close).trim()));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    public record Attribute(int location, String type, String name) {}

    static class AttributeSet {
        List<Attribute> attributes = new ObjectArrayList<>();
        int currentLocation = 0;

        void add(String type, String name) {
            this.add(type, name, 1);
        }

        void add(String type, String name, int locations) {
            this.attributes.add(new Attribute(this.currentLocation, type, name));
            this.currentLocation += locations;
        }

        boolean contains(String type, String name) {
            return this.attributes.stream().anyMatch(attribute -> Objects.equals(attribute.name, name) && Objects.equals(attribute.type, type));
        }
    }
}
