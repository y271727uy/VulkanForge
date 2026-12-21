package net.vulkanmod.gl;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import net.vulkanmod.integration.opengl.GlProgramRuntime;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.Pipeline;
import org.lwjgl.opengl.GL20;

/**
 * Programs created through GlStateManager. Raw GL calls (redirected to {@link GlProgramRuntime}) keep their own
 * programs; both allocate names from {@link GlObjectNames}. A mod may create a program with GL20 and select it
 * through GlStateManager (Flywheel binds through ProgramManager), so operations on a name this class does not know
 * are forwarded to the raw GL store, and selecting one of ours releases a raw GL program that was current.
 */
public class VkGlProgram {
    private static final Int2ReferenceOpenHashMap<VkGlProgram> map = new Int2ReferenceOpenHashMap<>();
    private static int boundProgramId = 0;
    private static VkGlProgram boundProgram;

    public static VkGlProgram getBoundProgram() {
        return boundProgram;
    }

    public static VkGlProgram getProgram(int id) {
        return map.get(id);
    }

    /**
     * Named uniform blocks of a ShaderInstance program (mod-declared, see GlslConverter), answering
     * {@code glGetUniformBlockIndex}/{@code glUniformBlockBinding} on its id. Index = position in this array.
     */
    private String[] uniformBlockNames = new String[0];
    private int[] uniformBlockBindings = new int[0];

    public static boolean ownsUniformBlocks(int id) {
        return map.containsKey(id);
    }

    /** Replaces the program's blocks; GL binding points start at the shader's {@code binding=} or 0. */
    public static void setUniformBlocks(int id, String[] names, int[] initialBindings) {
        VkGlProgram program = map.get(id);
        if (program == null) return;
        program.uniformBlockNames = names.clone();
        if (names.length > 0) net.vulkanmod.Initializer.LOGGER.info("VULKANMOD_UBO_DEBUG blocks program={} names={}", id, java.util.Arrays.toString(names)); // TEMP
        program.uniformBlockBindings = initialBindings.clone();
    }

    /** GL_INVALID_INDEX (-1) for an unknown name. */
    public static int getUniformBlockIndex(int id, CharSequence name) {
        VkGlProgram program = map.get(id);
        if (program == null || name == null) return -1;
        String text = name.toString();
        for (int i = 0; i < program.uniformBlockNames.length; i++) {
            if (program.uniformBlockNames[i].equals(text)) return i;
        }
        return -1;
    }

    /** False (GL_INVALID_VALUE) for an index the program does not have. */
    public static boolean uniformBlockBinding(int id, int index, int binding) {
        VkGlProgram program = map.get(id);
        if (program == null || index < 0 || index >= program.uniformBlockBindings.length || binding < 0) return false;
        program.uniformBlockBindings[index] = binding;
        net.vulkanmod.Initializer.LOGGER.info("VULKANMOD_UBO_DEBUG bind program={} block={} glBinding={}", id, program.uniformBlockNames[index], binding); // TEMP
        return true;
    }

    /** The GL binding point a block of this program reads, or -1. */
    public static int uniformBlockBinding(int id, int index) {
        VkGlProgram program = map.get(id);
        if (program == null || index < 0 || index >= program.uniformBlockBindings.length) return -1;
        return program.uniformBlockBindings[index];
    }

    public static int genProgramId() {
        int id = GlObjectNames.allocate();
        map.put(id, new VkGlProgram(id));
        return id;
    }

    public static void glUseProgram(int id) {
        VkGlProgram program = id > 0 ? map.get(id) : null;
        if (id > 0 && program == null) {
            boundProgramId = 0;
            boundProgram = null;
            if (GlProgramRuntime.ownsProgram(id)) {
                GlProgramRuntime.glUseProgram(id);
            } else {
                VRenderSystem.getCompatState().errors().record(GL20.GL_INVALID_VALUE);
            }
            return;
        }

        // Leaving a raw GL program: let the raw store drop ownership of the draw state.
        if (GlProgramRuntime.customProgramActive()) {
            if (id <= 0) GlProgramRuntime.glUseProgram(0);
            else GlProgramRuntime.minecraftShaderSelected();
        }

        boundProgramId = Math.max(id, 0);
        boundProgram = program;
        VRenderSystem.getCompatState().useProgram(boundProgramId);
    }

    public static void glDeleteProgram(int id) {
        if (map.remove(id) == null && GlProgramRuntime.ownsProgram(id)) {
            GlProgramRuntime.glDeleteProgram(id);
            return;
        }
        if (boundProgramId == id) {
            boundProgramId = 0;
            boundProgram = null;
        }
    }

    public static void glAttachShader(int programId, int shaderId) {
        if (!map.containsKey(programId) && GlProgramRuntime.ownsProgram(programId)) {
            GlProgramRuntime.glAttachShader(programId, shaderId); // The raw store adopts a GlStateManager shader.
            return;
        }
        VkGlProgram program = map.get(programId);
        VkGlShader shader = VkGlShader.getShader(shaderId);

        if (program == null || shader == null) {
            return;
        }

        switch (shader.type) {
            case GL20.GL_VERTEX_SHADER -> program.vertexShaderId = shaderId;
            case GL20.GL_FRAGMENT_SHADER -> program.fragmentShaderId = shaderId;
            default -> {
            }
        }
    }

    public static void glLinkProgram(int id) {
        if (!map.containsKey(id) && GlProgramRuntime.ownsProgram(id)) GlProgramRuntime.glLinkProgram(id);
    }

    public static int glGetProgrami(int id, int pname) {
        if (!map.containsKey(id) && GlProgramRuntime.ownsProgram(id)) return GlProgramRuntime.glGetProgrami(id, pname);
        return switch (pname) {
            case GL20.GL_LINK_STATUS, GL20.GL_VALIDATE_STATUS, GL20.GL_DELETE_STATUS -> 1;
            case GL20.GL_INFO_LOG_LENGTH -> 0;
            case GL20.GL_ATTACHED_SHADERS -> {
                VkGlProgram program = map.get(id);
                int count = 0;
                if (program != null) {
                    if (program.vertexShaderId != 0) count++;
                    if (program.fragmentShaderId != 0) count++;
                }
                yield count;
            }
            default -> 0;
        };
    }

    public static String glGetProgramInfoLog(int id, int maxLength) {
        if (!map.containsKey(id) && GlProgramRuntime.ownsProgram(id)) return GlProgramRuntime.glGetProgramInfoLog(id, maxLength);
        return "";
    }

    int id;
    Pipeline pipeline;
    int vertexShaderId;
    int fragmentShaderId;

    VkGlProgram(int i) {
        this.id = i;
    }

    public void bindPipeline(Pipeline pipeline) {
        this.pipeline = pipeline;
    }

    public Pipeline getPipeline() {
        return this.pipeline;
    }
}
