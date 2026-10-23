package net.vulkanmod.gl;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.Pipeline;
import org.lwjgl.opengl.GL20;

public class VkGlProgram {
    private static int ID_COUNTER = 1;
    private static final Int2ReferenceOpenHashMap<VkGlProgram> map = new Int2ReferenceOpenHashMap<>();
    private static int boundProgramId = 0;
    private static VkGlProgram boundProgram;

    public static VkGlProgram getBoundProgram() {
        return boundProgram;
    }

    public static VkGlProgram getProgram(int id) {
        return map.get(id);
    }

    public static int genProgramId() {
        int id = ID_COUNTER;
        map.put(id, new VkGlProgram(id));
        ID_COUNTER++;
        return id;
    }

    public static void glUseProgram(int id) {
        boundProgramId = id;
        boundProgram = map.get(id);

        if (id <= 0) {
            VRenderSystem.getCompatState().useProgram(0);
            return;
        }

        if (boundProgram == null) {
            throw new NullPointerException("bound texture is null");
        }

        VRenderSystem.getCompatState().useProgram(id);

    }

    public static void glDeleteProgram(int id) {
        map.remove(id);
        if (boundProgramId == id) {
            boundProgramId = 0;
            boundProgram = null;
        }
    }

    public static void glAttachShader(int programId, int shaderId) {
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
    }

    public static int glGetProgrami(int id, int pname) {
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
