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
    /** Renderer-side resources derived from this VAO (GPU copies for GlStateManager._drawElements). */
    public interface Attachment { void free(); }
    Attachment drawCache;
    private VkGlVertexArray(int id) {
        this.id = id;
        for (int i = 0; i < attributes.length; i++) attributes[i] = new Attribute();
    }
    private static void error(int value) { VRenderSystem.getCompatState().errors().record(value); }
    public static int gen() {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        if (next <= 0) { error(0x505); return 0; }
        int name = next++;
        arrays.put(name, new VkGlVertexArray(name));
        return name;
    }
    public static void gen(IntBuffer out) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        if (out == null || out.isReadOnly()) { error(0x501); return; }
        for (int i = out.position(); i < out.limit(); i++) out.put(i, gen());
    }
    public static void gen(int count, long out) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        if (count < 0 || (count > 0 && out == 0)) { error(0x501); return; }
        for (int i = 0; i < count; i++) MemoryUtil.memPutInt(out + 4L * i, gen());
    }
    public static boolean is(int name) { var vao = arrays.get(name); return vao != null && vao.created; }
    public static void bind(int name) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        VkGlVertexArray vao = arrays.get(name);
        if (name != 0 && vao == null) { error(0x502); return; }
        current = vao;
        if (vao != null) vao.created = true;
        VRenderSystem.getCompatState().bindVertexArray(name);
        VRenderSystem.getCompatState().bindElementArrayBuffer(elementBuffer() == null ? 0 : elementBuffer().id);
    }
    public static void delete(int name) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        VkGlVertexArray vao = arrays.remove(name);
        if (vao == null) return;
        if (current == vao) bind(0);
        vao.setElement(null);
        for (var attribute : vao.attributes) attribute.source(null);
        if (vao.drawCache != null) { vao.drawCache.free(); vao.drawCache = null; }
    }
    public static void delete(IntBuffer names) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        if (names == null) { error(0x501); return; }
        for (int i = names.position(); i < names.limit(); i++) delete(names.get(i));
    }
    public static void delete(int count, long names) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        if (count < 0 || (count > 0 && names == 0)) { error(0x501); return; }
        for (int i = 0; i < count; i++) delete(MemoryUtil.memGetInt(names + 4L * i));
    }
    public static VkGlVertexArray current() { return current; }
    public Attribute attribute(int index) { return attributes[index]; }
    public static VkGlBuffer elementBuffer() { return current == null ? defaultElement : current.element; }
    public static boolean bindElement(VkGlBuffer buffer) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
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
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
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
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        Attribute attribute = editable(index);
        if (attribute != null) attribute.enabled = enabled;
    }
    public static void divisor(int index, int divisor) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
        Attribute attribute = editable(index);
        if (attribute != null) attribute.divisor = divisor; // GLuint; Java negatives are large divisors.
    }
    public static void pointer(int index, int size, int type, boolean normalized, boolean integer, int stride, long offset) {
        net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();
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
    public static final int CURRENT_VERTEX_ATTRIB=0x8626, ARRAY_POINTER=0x8645;
    private static boolean queryIndex(int index) {
        if(index<0||index>=MAX_ATTRIBUTES){error(0x501);return false;}return true;
    }
    public static int queryComponents(int pname) { return pname==CURRENT_VERTEX_ATTRIB?4:1; }
    private static boolean knownQuery(int pname) {
        return switch(pname){case CURRENT_VERTEX_ATTRIB,0x8622,0x8623,0x8624,0x8625,0x886A,0x88FD,0x88FE,0x889F -> true;default->false;};
    }
    private static long formatValue(Attribute a,int pname) {
        return switch(pname){case 0x8622->a.enabled?1:0;case 0x8623->a.size;case 0x8624->a.stride;
            case 0x8625->a.type;case 0x886A->a.normalized?1:0;case 0x88FD->a.integer?1:0;
            case 0x88FE->Integer.toUnsignedLong(a.divisor);case 0x889F->a.buffer==null?0:Integer.toUnsignedLong(a.buffer.id);
            default->throw new IllegalArgumentException("vertex attribute pname");};
    }
    /** outputKind uses GlVertexAttributeConstants.QUERY_*; no conversion lives in adapters. */
    public static boolean query(int index,int pname,int outputKind,long output) {
        if(!queryIndex(index))return false;
        if(!knownQuery(pname)||outputKind<0||outputKind>4){error(0x500);return false;}
        if(pname==CURRENT_VERTEX_ATTRIB)return VRenderSystem.getCompatState().vertexAttributes().queryCurrent(index,outputKind,output);
        if(current==null){error(0x502);return false;}
        if(output==0){error(0x501);return false;}
        net.vulkanmod.integration.opengl.GlVertexAttributeConstants.write(output,0,outputKind,formatValue(current.attribute(index),pname),1);
        return true;
    }
    public static boolean query(int index,int pname,int outputKind,java.nio.Buffer output) {
        int n=queryComponents(pname);
        boolean valid=output!=null&&output.remaining()>=n&&switch(outputKind){
            case 0->output instanceof java.nio.FloatBuffer b&&!b.isReadOnly();
            case 1->output instanceof java.nio.DoubleBuffer b&&!b.isReadOnly();
            case 2,3,4->output instanceof java.nio.IntBuffer b&&!b.isReadOnly();default->false;};
        if(!valid){error(0x501);return false;}
        try(var stack=org.lwjgl.system.MemoryStack.stackPush()) {
            var memory=stack.malloc(n*8);long address=MemoryUtil.memAddress(memory);
            if(!query(index,pname,outputKind,address))return false;
            for(int i=0;i<n;i++){int p=output.position()+i;
                if(outputKind==0)((java.nio.FloatBuffer)output).put(p,MemoryUtil.memGetFloat(address+4L*i));
                else if(outputKind==1)((java.nio.DoubleBuffer)output).put(p,MemoryUtil.memGetDouble(address+8L*i));
                else ((java.nio.IntBuffer)output).put(p,MemoryUtil.memGetInt(address+4L*i));
            }return true;
        }
    }
    public static boolean query(int index,int pname,int outputKind,Object output) {
        java.nio.Buffer b=output instanceof float[] a?java.nio.FloatBuffer.wrap(a):output instanceof double[] a?java.nio.DoubleBuffer.wrap(a):output instanceof int[] a?java.nio.IntBuffer.wrap(a):null;
        return query(index,pname,outputKind,b);
    }
    public static long pointer(int index,int pname) {
        if(!queryIndex(index))return 0;
        if(pname!=ARRAY_POINTER){error(0x500);return 0;}
        if(current==null){error(0x502);return 0;}return current.attribute(index).offset;
    }
    public static boolean queryPointer(int index,int pname,long output) {
        if(!queryIndex(index))return false;
        if(pname!=ARRAY_POINTER){error(0x500);return false;}
        if(current==null){error(0x502);return false;}
        if(output==0){error(0x501);return false;}
        MemoryUtil.memPutAddress(output,current.attribute(index).offset);return true;
    }
    public static boolean queryPointer(int index,int pname,org.lwjgl.PointerBuffer output) {
        if(output==null||!output.hasRemaining()){error(0x501);return false;}
        if(!queryIndex(index))return false;
        if(pname!=ARRAY_POINTER){error(0x500);return false;}
        if(current==null){error(0x502);return false;}
        output.put(output.position(),current.attribute(index).offset);return true;
    }
    public static boolean queryPointer(int index,int pname,long[] output) {
        if(output==null||output.length<1){error(0x501);return false;}
        if(!queryIndex(index))return false;
        if(pname!=ARRAY_POINTER){error(0x500);return false;}
        if(current==null){error(0x502);return false;}
        output[0]=current.attribute(index).offset;return true;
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
