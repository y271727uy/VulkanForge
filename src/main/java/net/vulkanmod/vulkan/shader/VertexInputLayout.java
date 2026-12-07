package net.vulkanmod.vulkan.shader;

import org.lwjgl.vulkan.VkVertexInputAttributeDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDescription;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable, device-independent description of native Vulkan vertex inputs. */
public record VertexInputLayout(List<Binding> bindings, List<Attribute> attributes) {
    public record Binding(int binding, int stride, int inputRate) {
        public Binding {
            if (binding < 0 || stride < 0 || (inputRate != 0 && inputRate != 1)) {
                throw new IllegalArgumentException("Invalid vertex input binding");
            }
        }
    }

    public record Attribute(int location, int binding, int format, int offset) {
        public Attribute {
            if (location < 0 || binding < 0 || format <= 0 || offset < 0) {
                throw new IllegalArgumentException("Invalid vertex input attribute");
            }
        }
    }

    public VertexInputLayout {
        bindings = List.copyOf(bindings);
        attributes = List.copyOf(attributes);
        Set<Integer> bindingNumbers = new HashSet<>();
        for (Binding binding : bindings) {
            if (!bindingNumbers.add(binding.binding())) {
                throw new IllegalArgumentException("Duplicate vertex binding " + binding.binding());
            }
        }
        Set<Integer> locations = new HashSet<>();
        for (Attribute attribute : attributes) {
            if (!locations.add(attribute.location())) {
                throw new IllegalArgumentException("Duplicate vertex location " + attribute.location());
            }
            if (!bindingNumbers.contains(attribute.binding())) {
                throw new IllegalArgumentException("Missing vertex binding " + attribute.binding());
            }
        }
    }

    /** Fills caller-owned native structs without touching a device or GraphicsPipeline. */
    public void fillBindings(VkVertexInputBindingDescription.Buffer target) {
        Objects.requireNonNull(target, "target");
        if (target.remaining() != bindings.size()) {
            throw new IllegalArgumentException("Vertex binding description count mismatch");
        }
        for (int i = 0; i < bindings.size(); i++) {
            Binding binding = bindings.get(i);
            target.get(target.position() + i).binding(binding.binding())
                    .stride(binding.stride()).inputRate(binding.inputRate());
        }
    }

    /** Fills caller-owned native structs, preserving the target position and limit. */
    public void fillAttributes(VkVertexInputAttributeDescription.Buffer target) {
        Objects.requireNonNull(target, "target");
        if (target.remaining() != attributes.size()) {
            throw new IllegalArgumentException("Vertex attribute description count mismatch");
        }
        for (int i = 0; i < attributes.size(); i++) {
            Attribute attribute = attributes.get(i);
            target.get(target.position() + i).location(attribute.location())
                    .binding(attribute.binding()).format(attribute.format()).offset(attribute.offset());
        }
    }
}
