package net.vulkanmod.vulkan.shader.descriptor;

import java.util.List;

/** Descriptor shape only; the update implementation is the real GlBufferUniformBlock. */
public class UBO {
    public final String name;
    private final int size;
    public UBO(String name, int binding, int stages, int size, List<?> fields) {
        this.name = name;
        this.size = size;
    }
    public int getSize() { return size; }
    public void update(long ptr) { throw new AssertionError("Production UBO subclass must supply upload semantics"); }
}
