package net.vulkanmod.vulkan.shader.parser;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.List;
import java.util.Objects;

import static net.vulkanmod.vulkan.shader.parser.UniformParser.removeSemicolon;

public class InputOutputParser {
    private final AttributeSet vertInAttributes = new AttributeSet();
    private final AttributeSet vertOutAttributes = new AttributeSet();
    /**
     * Fragment outputs keep their declared names; arrays (fragData[2]) take consecutive locations. Location -1 is
     * assigned in createInOutCode, around the explicit ones. Qualifiers hold further layout qualifiers (", index = 1").
     */
    private final List<Attribute> fragOutputs = new ObjectArrayList<>();
    /**
     * Fragment inputs no vertex output feeds. GL links such a program when the input is not used, and its value is
     * undefined when it is; Vulkan has no location to bind it to. Declared as zero-initialised globals instead.
     */
    private final List<Attribute> unfedFragInputs = new ObjectArrayList<>();

    private GlslConverter.ShaderStage shaderStage;

    private String ioType;
    private String type;
    private String name;
    /** Interpolation qualifiers of the current declaration ("flat ", "" when none). */
    private String qualifiers = "";

    /** Vertex format attribute names in pipeline location order, or null to number inputs by declaration. */
    private final List<String> vertexAttributeNames;
    private int nextUnboundVertexLocation;

    public InputOutputParser(GlslConverter converterInstance) {
        this(converterInstance, null);
    }

    /**
     * GL binds a ShaderInstance's vertex inputs by name ({@code glBindAttribLocation} in vertex format order), so
     * the order a shader declares them in is irrelevant there. The Vulkan pipeline gives format element i location
     * i: each named input takes its element's location, otherwise a shader declaring {@code Color} before
     * {@code UV0} would read texture coordinates as colour. Inputs the format lacks follow its locations.
     */
    public InputOutputParser(GlslConverter converterInstance, List<String> vertexAttributeNames) {
        this.vertexAttributeNames = vertexAttributeNames == null ? null : List.copyOf(vertexAttributeNames);
        this.nextUnboundVertexLocation = this.vertexAttributeNames == null ? 0 : this.vertexAttributeNames.size();
    }

    private void addVertexInput(String type, String name) {
        if (this.vertexAttributeNames == null) {
            this.vertInAttributes.add(type, name);
            return;
        }
        int location = this.vertexAttributeNames.indexOf(name);
        if (location < 0) location = this.nextUnboundVertexLocation++;
        this.vertInAttributes.attributes.add(new Attribute(location, type, name));
    }

    /** Qualifiers (e.g. "flat ") preceding in/out on the line being parsed. */
    public void setQualifiers(String qualifiers) {
        this.qualifiers = qualifiers == null ? "" : qualifiers;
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
                    case "in" -> this.addVertexInput(this.type, this.name);
                    case "out" -> this.vertOutAttributes.add(this.type, this.name, 1, this.qualifiers);
                }
            } else {
                switch (this.ioType) {
                    case "in" -> {
                        if (this.vertOutAttributes.contains(this.type, this.name)) {
                            // Declared again from the vertex outputs in createInOutCode.
                        } else if (this.vertOutAttributes.containsName(this.name)) {
                            throw new RuntimeException("fragment input " + this.type + " " + this.name +
                                    " does not match the type of the vertex output with the same name");
                        } else if (this.unfedFragInputs.stream().noneMatch(a -> a.name.equals(this.name))) {
                            this.unfedFragInputs.add(new Attribute(-1, this.type, this.name));
                        }
                    }
                    case "out" -> this.addFragmentOutput(-1, "", this.type, this.name);
                }
            }

            this.resetState();
            return true;
        }

        return false;
    }

    void addFragmentOutput(int location, String layoutQualifiers, String type, String name) {
        this.fragOutputs.add(new Attribute(location, type, name, layoutQualifiers));
    }

    /** As the GL linker does: outputs without a location take the lowest ones no other output uses. */
    private List<Attribute> locatedFragmentOutputs() {
        java.util.BitSet used = new java.util.BitSet();
        for (Attribute output : this.fragOutputs) {
            if (output.location >= 0) used.set(output.location, output.location + arrayLength(output.name));
        }
        List<Attribute> located = new ObjectArrayList<>();
        for (Attribute output : this.fragOutputs) {
            int location = output.location;
            if (location < 0) {
                int length = arrayLength(output.name);
                location = used.nextClearBit(0);
                for (int next = used.nextSetBit(location); next >= 0 && next < location + length; next = used.nextSetBit(location)) {
                    location = used.nextClearBit(next);
                }
                used.set(location, location + length);
            }
            located.add(new Attribute(location, output.type, output.name, output.qualifiers));
        }
        return located;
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
                builder.append(String.format("layout(location = %d) %sout %s %s;\n", attribute.location, attribute.qualifiers, attribute.type, attribute.name));
            }
            builder.append("\n");
        } else {
            // Fragment inputs mirror the vertex outputs, qualifiers included (integer varyings must be flat).
            for (Attribute attribute : this.vertOutAttributes.attributes) {
                builder.append(String.format("layout(location = %d) %sin %s %s;\n", attribute.location, attribute.qualifiers, attribute.type, attribute.name));
            }
            for (Attribute attribute : this.unfedFragInputs) {
                // Arrays get no initializer (an array constructor needs the length); unused either way in GL.
                if (attribute.name.contains("[")) builder.append(String.format("%s %s;\n", attribute.type, attribute.name));
                else builder.append(String.format("%s %s = %s(0);\n", attribute.type, attribute.name, attribute.type));
            }
            builder.append("\n");
            if (this.fragOutputs.isEmpty()) {
                builder.append("layout(location = 0) out vec4 fragColor;\n");
            }
            for (Attribute attribute : this.locatedFragmentOutputs()) {
                builder.append(String.format("layout(location = %d%s) out %s %s;\n", attribute.location, attribute.qualifiers, attribute.type, attribute.name));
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

    public record Attribute(int location, String type, String name, String qualifiers) {
        public Attribute(int location, String type, String name) {
            this(location, type, name, "");
        }
    }

    static class AttributeSet {
        List<Attribute> attributes = new ObjectArrayList<>();
        int currentLocation = 0;

        void add(String type, String name) {
            this.add(type, name, 1);
        }

        void add(String type, String name, int locations) {
            this.add(type, name, locations, "");
        }

        void add(String type, String name, int locations, String qualifiers) {
            this.attributes.add(new Attribute(this.currentLocation, type, name, qualifiers));
            this.currentLocation += locations;
        }

        boolean containsName(String name) {
            return this.attributes.stream().anyMatch(attribute -> Objects.equals(attribute.name, name));
        }

        boolean contains(String type, String name) {
            return this.attributes.stream().anyMatch(attribute -> Objects.equals(attribute.name, name) && Objects.equals(attribute.type, type));
        }
    }
}
