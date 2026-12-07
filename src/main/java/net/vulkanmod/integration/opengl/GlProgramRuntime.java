package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Shared Java semantics for audited GL program calls; never calls LWJGL OpenGL native methods. */
public final class GlProgramRuntime {
    private static GlShaderProgramStore store;
    private static GlProgramPipelines pipelines;
    private static boolean customOwner;
    private static long draws;
    private static final int MAX_SOURCE_BYTES = 16 * 1024 * 1024;
    private GlProgramRuntime() { }
    private static GlShaderProgramStore store() {
        if (store == null) store = new GlShaderProgramStore();
        return store;
    }
    public static int glCreateShader(int type) { return store().createShader(type); }
    public static void glCompileShader(int shader) { store().compileShader(shader); }
    public static int glGetShaderi(int shader, int pname) { return store().getShaderi(shader, pname); }
    public static String glGetShaderInfoLog(int shader, int length) { return store().getShaderInfoLog(shader, length); }
    public static void glDeleteShader(int shader) { store().deleteShader(shader); }
    public static int glCreateProgram() { return store().createProgram(); }
    public static void glAttachShader(int program, int shader) { store().attachShader(program, shader); }
    public static void glLinkProgram(int program) { store().linkProgram(program); }
    public static int glGetProgrami(int program, int pname) { return store().getProgrami(program, pname); }
    public static String glGetProgramInfoLog(int program, int length) { return store().getProgramInfoLog(program, length); }
    public static void glDeleteProgram(int program) {
        // A selected program remains executable until a later useProgram/MC ownership switch.
        store().deleteProgram(program);
    }
    public static void glUseProgram(int program) {
        store().useProgram(program);
        VRenderSystem.getCompatState().useProgram(program);
        customOwner = program != 0;
        Renderer.getInstance().restoreGraphicsPipeline(null);
    }
    public static int glGetAttribLocation(int program, CharSequence name) {
        try { return store().getAttribLocation(program, name); }
        catch (GlShaderProgramStore.ApiException failure) { VRenderSystem.getCompatState().errors().record(failure.errorCode()); return -1; }
    }
    public static void glBindAttribLocation(int program, int index, CharSequence name) {
        try { store().bindAttribLocation(program, index, name); }
        catch (GlShaderProgramStore.ApiException failure) { VRenderSystem.getCompatState().errors().record(failure.errorCode()); }
    }

    /** Native GL entry: validation failure consumes this draw, with no MC fallback. */
    public static void drawNative(int mode, int first, int count, boolean indexed, int type, long offset,
                                  int instanceCount, int baseVertex) {
        RenderSystem.assertOnRenderThread();
        var executable=store().currentExecutable();
        boolean valid=customOwner && executable!=null && store().currentProgram()!=0
                && store().getProgrami(store().currentProgram(),0x8B82)!=0;
        java.util.List<GlVertexDraw.Input> inputs=new java.util.ArrayList<>();
        if(valid) for(var input:executable.inputs()) {
            String component=input.columns()>1 ? "vec"+input.componentsPerColumn() : input.type();
            for(int column=0;column<input.locationWidth();column++) inputs.add(new GlVertexDraw.Input(input.location()+column,component));
        }
        if(mode!=0 && mode!=1 && mode!=3 && mode!=4 && mode!=5 && mode!=6 && rejectedModes.add(mode))
            net.vulkanmod.Initializer.LOGGER.warn("GL native draw rejects unsupported primitive mode {}",mode);
        int previousTopology=VRenderSystem.topology;
        try(var packet=GlVertexDraw.prepare(inputs,valid,mode,first,count,indexed,type,offset,instanceCount,baseVertex)) {
            if(packet==null || packet.empty())return;
            Renderer renderer=Renderer.getInstance();
            if(renderer==null || !Renderer.isRecording() || renderer.getBoundRenderPass()==null || !renderer.getBoundRenderPass().isActive()) {
                VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION); return;
            }
            if(pipelines==null)pipelines=new GlProgramPipelines();
            VRenderSystem.restorePrimitiveTopology(packet.topology);
            if(pipelines.prepareNative(store(),executable,packet.layout)==null)return;
            Renderer.getDrawer().drawExplicit(packet.vertices,packet.instances,packet.indices,
                    packet.vertexCount,packet.firstVertex,packet.indexCount,packet.indexType,packet.instanceCount,
                    packet.layout.bindings().stream().anyMatch(b->b.binding()==0),
                    packet.layout.bindings().stream().anyMatch(b->b.binding()==1));
            draws++;
        } catch(OutOfMemoryError failure) {
            VRenderSystem.getCompatState().errors().record(0x505);
        } catch(RuntimeException failure) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            if(!nativeFailureLogged) {
                nativeFailureLogged=true;
                net.vulkanmod.Initializer.LOGGER.warn("GL native draw rejected after preparation",failure);
            }
        } finally {
            VRenderSystem.restorePrimitiveTopology(previousTopology);
        }
    }
    private static final java.util.Set<Integer> rejectedModes=new java.util.HashSet<>();
    private static boolean nativeFailureLogged;

    public static int glGetUniformLocation(int program, CharSequence name) { return store().getUniformLocation(program, name); }
    public static int glGetUniformBlockIndex(int program, CharSequence name) { return store().getUniformBlockIndex(program, name); }
    public static void glUniformBlockBinding(int program, int blockIndex, int binding) { store().uniformBlockBinding(program, blockIndex, binding); }
    public static void glUniform1f(int location, float a) { store().uniformFloats(location, a); }
    public static void glUniform2f(int location, float a, float b) { store().uniformFloats(location, a, b); }
    public static void glUniform3f(int location, float a, float b, float c) { store().uniformFloats(location, a, b, c); }
    public static void glUniform4f(int location, float a, float b, float c, float d) { store().uniformFloats(location, a, b, c, d); }
    public static void glUniform1i(int location, int a) { store().uniformInts(location, a); }
    public static void glUniform2i(int location, int a, int b) { store().uniformInts(location, a, b); }
    public static void glUniform3i(int location, int a, int b, int c) { store().uniformInts(location, a, b, c); }
    public static void glUniform4i(int location, int a, int b, int c, int d) { store().uniformInts(location, a, b, c, d); }
    public static void glUniformMatrix2fv(int location, boolean transpose, FloatBuffer data) { store().uniformMatrix(location, 2, transpose, data); }
    public static void glUniformMatrix4fv(int location, boolean transpose, FloatBuffer data) { store().uniformMatrix(location, 4, transpose, data); }

    public static void nglShaderSource(int shader, int count, long strings, long lengths) {
        if (count < 0 || count > 4096 || (count != 0 && strings == 0))
            throw new IllegalArgumentException("Invalid shader source pointer array");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i < count; i++) {
            long address = MemoryUtil.memGetAddress(strings + (long) i * org.lwjgl.system.Pointer.POINTER_SIZE);
            if (address == 0) throw new IllegalArgumentException("Null shader string pointer");
            int length = lengths == 0 ? -1 : MemoryUtil.memGetInt(lengths + (long) i * Integer.BYTES);
            if (length < 0) {
                length = 0;
                while (length < MAX_SOURCE_BYTES - bytes.size() && MemoryUtil.memGetByte(address + length) != 0) length++;
                if (length == MAX_SOURCE_BYTES - bytes.size()) throw new IllegalArgumentException("Unterminated/oversize shader source");
            }
            if (length > MAX_SOURCE_BYTES - bytes.size()) throw new IllegalArgumentException("Oversize shader source");
            byte[] part = new byte[length];
            MemoryUtil.memByteBuffer(address, length).get(part);
            bytes.writeBytes(part);
        }
        store().shaderSource(shader, bytes.toString(StandardCharsets.UTF_8));
    }

    public static void glGetIntegerv(int pname, IntBuffer target) {
        int count = GlCompatQueries.integerComponentCount(pname);
        if (target == null || target.isReadOnly() || count == 0 || target.remaining() < count)
            throw new IllegalArgumentException("Unsupported integer query or insufficient destination: " + pname);
        int position = target.position();
        var state = VRenderSystem.getCompatState();
        if (pname == org.lwjgl.opengl.GL11.GL_VIEWPORT) {
            target.put(position, state.viewportX()); target.put(position + 1, state.viewportY());
            target.put(position + 2, state.viewportWidth()); target.put(position + 3, state.viewportHeight());
        } else if (pname == org.lwjgl.opengl.GL11.GL_SCISSOR_BOX) {
            target.put(position, state.scissorX()); target.put(position + 1, state.scissorY());
            target.put(position + 2, state.scissorWidth()); target.put(position + 3, state.scissorHeight());
        } else target.put(position, GlCompatQueries.scalar(pname));
    }

    /** ShaderInstance.apply takes ownership without changing non-custom legacy paths. */
    public static void minecraftShaderSelected() {
        if (!customOwner) return;
        customOwner = false;
        if (store != null) store.useProgram(0);
        VRenderSystem.getCompatState().useProgram(0);
        Renderer.getInstance().restoreGraphicsPipeline(null);
    }
    private static void clearOwner() {
        customOwner = false;
        VRenderSystem.getCompatState().useProgram(0);
        if (Renderer.getInstance() != null) Renderer.getInstance().restoreGraphicsPipeline(null);
    }

    /** Does not release renderedBuffer: the caller's original finally owns that exactly once. */
    public static boolean drawIfSelected(BufferBuilder.RenderedBuffer renderedBuffer) {
        if (!customOwner) return false;
        RenderSystem.assertOnRenderThread();
        var state = renderedBuffer.drawState();
        if (state.vertexCount() <= 0) return true;
        var executable = store().currentExecutable();
        if (executable == null) {
            Renderer.getInstance().restoreGraphicsPipeline(null);
            throw new IllegalStateException("No executable for selected custom GL program");
        }
        if (pipelines == null) pipelines = new GlProgramPipelines();
        VRenderSystem.setPrimitiveTopologyGL(state.mode().asGLMode);
        try {
            if (pipelines.prepare(store(), executable, state.format()) == null) {
                Renderer.getInstance().restoreGraphicsPipeline(null);
                return true;
            }
            ByteBuffer indices = state.sequentialIndex() || state.indexOnly() ? null : renderedBuffer.indexBuffer();
            Renderer.getDrawer().draw(renderedBuffer.vertexBuffer(), indices,
                    state.mode(), state.format(), state.vertexCount(), state.indexCount(), state.indexType());
            draws++;
            return true;
        } catch (RuntimeException | Error failure) {
            Renderer.getInstance().restoreGraphicsPipeline(null);
            throw failure;
        }
    }
    public static Map<String, Long> statistics() {
        Map<String, Long> values = new LinkedHashMap<>();
        if (store != null) values.putAll(store.statistics());
        values.put("vkDraws", draws);
        values.put("vkPipelines", pipelines == null ? 0 : pipelines.created());
        return Map.copyOf(values);
    }
    public static void shutdown() {
        clearOwner();
        if (pipelines != null) { pipelines.close(); pipelines = null; }
        if (store != null) { store.close(); store = null; }
    }
}
