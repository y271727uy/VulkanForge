package net.vulkanmod.gl;

import net.vulkanmod.integration.opengl.GlCompatErrors;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;

/** Core-profile VAO containers. Captures object identity, never a transient CPU address. */
public final class VkGlVertexArray {
    public static final int MAX_ATTRIBUTES = 16;
    private static final Map<Integer, VkGlVertexArray> arrays = new HashMap<>();
    private static int next = 1;
    private static VkGlVertexArray current;
    /** ELEMENT_ARRAY_BUFFER binding while VAO 0 is active; it is not a VAO object. */
    private static VkGlBuffer defaultElement;
    public static final class Attribute {
        public boolean enabled, normalized, integer;
        public int size = 4, type = 0x1406, stride, divisor;
        public long offset;
        public VkGlBuffer buffer;
        private void source(VkGlBuffer replacement) {
            if (buffer == replacement) return;
            if (replacement != null) replacement.retainVertexReference();
            if (buffer != null) buffer.releaseVertexReference();
            buffer = replacement;
        }
    }
    private final int id;
    private boolean created;
    private final Attribute[] attributes = new Attribute[MAX_ATTRIBUTES];
    private VkGlBuffer element;
    private VkGlVertexArray(int id) {
        this.id = id;
        for (int i = 0; i < attributes.length; i++) attributes[i] = new Attribute();
    }
    private static void error(int value) { VRenderSystem.getCompatState().errors().record(value); }
    public static int gen() {
        if (next <= 0) { error(0x505); return 0; }
        int name = next++;
        arrays.put(name, new VkGlVertexArray(name));
        return name;
    }
    public static void gen(IntBuffer out) {
        if (out == null || out.isReadOnly()) { error(0x501); return; }
        for (int i = out.position(); i < out.limit(); i++) out.put(i, gen());
    }
    public static void gen(int count, long out) {
        if (count < 0 || (count > 0 && out == 0)) { error(0x501); return; }
        for (int i = 0; i < count; i++) MemoryUtil.memPutInt(out + 4L * i, gen());
    }
    public static boolean is(int name) { var vao = arrays.get(name); return vao != null && vao.created; }
    public static void bind(int name) {
        VkGlVertexArray vao = arrays.get(name);
        if (name != 0 && vao == null) { error(0x502); return; }
        current = vao;
        if (vao != null) vao.created = true;
        VRenderSystem.getCompatState().bindVertexArray(name);
        VRenderSystem.getCompatState().bindElementArrayBuffer(elementBuffer() == null ? 0 : elementBuffer().id);
    }
    public static void delete(int name) {
        VkGlVertexArray vao = arrays.remove(name);
        if (vao == null) return;
        if (current == vao) bind(0);
        vao.setElement(null);
        for (var attribute : vao.attributes) attribute.source(null);
    }
    public static void delete(IntBuffer names) {
        if (names == null) { error(0x501); return; }
        for (int i = names.position(); i < names.limit(); i++) delete(names.get(i));
    }
    public static void delete(int count, long names) {
        if (count < 0 || (count > 0 && names == 0)) { error(0x501); return; }
        for (int i = 0; i < count; i++) delete(MemoryUtil.memGetInt(names + 4L * i));
    }
    public static VkGlVertexArray current() { return current; }
    public Attribute attribute(int index) { return attributes[index]; }
    public static VkGlBuffer elementBuffer() { return current == null ? defaultElement : current.element; }
    public static boolean bindElement(VkGlBuffer buffer) {
        if (current == null) {
            if (defaultElement != buffer) {
                if (buffer != null) buffer.retainVertexReference();
                if (defaultElement != null) defaultElement.releaseVertexReference();
                defaultElement = buffer;
            }
            VRenderSystem.getCompatState().bindElementArrayBuffer(buffer == null ? 0 : buffer.id);
            return true;
        }
        current.setElement(buffer);
        VRenderSystem.getCompatState().bindElementArrayBuffer(buffer == null ? 0 : buffer.id);
        return true;
    }
    private static void clearDefaultElement(VkGlBuffer buffer) {
        if (defaultElement != buffer) return;
        defaultElement.releaseVertexReference();
        defaultElement = null;
        if (current == null) VRenderSystem.getCompatState().bindElementArrayBuffer(0);
    }
    private void setElement(VkGlBuffer replacement) {
        if (element == replacement) return;
        if (replacement != null) replacement.retainVertexReference();
        if (element != null) element.releaseVertexReference();
        element = replacement;
    }
    /** GL deletion detaches from the currently bound container; other VAOs retain the object. */
    public static void bufferDeleted(VkGlBuffer buffer) {
        clearDefaultElement(buffer);
        if (current == null) return;
        if (current.element == buffer) bindElement(null);
        for (var attribute : current.attributes) if (attribute.buffer == buffer) attribute.source(null);
    }
    private static Attribute editable(int index) {
        if (index < 0 || index >= MAX_ATTRIBUTES) { error(0x501); return null; }
        if (current == null) { error(0x502); return null; }
        return current.attributes[index];
    }
    public static void enable(int index, boolean enabled) {
        Attribute attribute = editable(index);
        if (attribute != null) attribute.enabled = enabled;
    }
    public static void divisor(int index, int divisor) {
        Attribute attribute = editable(index);
        if (attribute != null) attribute.divisor = divisor; // GLuint; Java negatives are large divisors.
    }
    public static void pointer(int index, int size, int type, boolean normalized, boolean integer, int stride, long offset) {
        Attribute attribute = editable(index);
        if (attribute == null) return;
        if (size < 1 || size > 4 || stride < 0 || offset < 0) { error(0x501); return; }
        int bytes = componentBytes(type);
        if (bytes == 0 || (integer && (type == 0x1406 || type == 0x140A || type == 0x140B))) { error(0x500); return; }
        VkGlBuffer source = VkGlBuffer.getBuffer(VRenderSystem.getCompatState().arrayBuffer());
        if (source == null) { error(0x502); return; }
        attribute.source(source);
        attribute.size = size; attribute.type = type; attribute.normalized = normalized;
        attribute.integer = integer; attribute.stride = stride; attribute.offset = offset;
    }
    public static int componentBytes(int type) {
        return switch (type) {
            case 0x1400, 0x1401 -> 1; // byte, unsigned byte
            case 0x1402, 0x1403, 0x140B -> 2; // short, unsigned short, half float
            case 0x1404, 0x1405, 0x1406 -> 4;
            case 0x140A -> 8; // double converted to float by Pointer (not LPointer)
            default -> 0;
        };
    }
}
