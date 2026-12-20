package net.vulkanmod.gl;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import net.vulkanmod.integration.opengl.GlProgramRuntime;
import org.lwjgl.opengl.GL20;

/**
 * Shader objects created through GlStateManager. Raw GL calls (redirected to {@link GlProgramRuntime}) keep their
 * own objects; both allocate names from {@link GlObjectNames}, so a name identifies exactly one object. A mod may
 * mix the two APIs on one shader (create with GL20, set the source through GlStateManager, ...). Operations on a
 * name this class does not know are forwarded to the raw GL store, and the raw store adopts names created here.
 */
@SuppressWarnings("all")
public class VkGlShader {
    private static final Int2ReferenceOpenHashMap<VkGlShader> map = new Int2ReferenceOpenHashMap<>();

    public static int glCreateShader(int type) {
        int id = GlObjectNames.allocate();
        VkGlShader shader = new VkGlShader(id, type);

        map.put(id, shader);
        return id;
    }

    public static void glDeleteShader(int i) {
        if (map.remove(i) == null && GlProgramRuntime.ownsShader(i)) GlProgramRuntime.glDeleteShader(i);
    }

    /** This class's own object, without consulting the raw GL store. */
    public static VkGlShader peek(int id) {
        return map.get(id);
    }

    /** The object behind a name from either API. A raw GL shader is returned as a detached view. */
    public static VkGlShader getShader(int id) {
        VkGlShader shader = map.get(id);
        if (shader != null || !GlProgramRuntime.ownsShader(id)) return shader;
        var view = new VkGlShader(id, GlProgramRuntime.shaderType(id));
        view.source = GlProgramRuntime.shaderSourceOf(id);
        return view;
    }

    public static void glShaderSource(int i, String string) {
        VkGlShader shader = map.get(i);
        if (shader != null) {
            shader.source = string;
        } else if (GlProgramRuntime.ownsShader(i)) {
            GlProgramRuntime.glShaderSource(i, string);
        } else {
            net.vulkanmod.vulkan.VRenderSystem.getCompatState().errors().record(GL20.GL_INVALID_VALUE);
        }
    }

    public static void glCompileShader(int i) {
        if (!map.containsKey(i) && GlProgramRuntime.ownsShader(i)) GlProgramRuntime.glCompileShader(i);
    }

    public static int glGetShaderi(int i, int j) {
        if (!map.containsKey(i) && GlProgramRuntime.ownsShader(i)) return GlProgramRuntime.glGetShaderi(i, j);
        return switch (j) {
            case GL20.GL_COMPILE_STATUS, GL20.GL_DELETE_STATUS -> 1;
            case GL20.GL_INFO_LOG_LENGTH -> 0;
            case GL20.GL_SHADER_SOURCE_LENGTH -> {
                VkGlShader shader = map.get(i);
                yield shader == null || shader.source == null ? 0 : shader.source.length();
            }
            default -> 0;
        };
    }

    public static String glGetShaderInfoLog(int i, int maxLength) {
        if (!map.containsKey(i) && GlProgramRuntime.ownsShader(i)) return GlProgramRuntime.glGetShaderInfoLog(i, maxLength);
        return "";
    }

    final int id;
    final int type;

    String source;

    VkGlShader(int id, int type) {
        this.id = id;
        this.type = type;
    }

    public int type() {
        return type;
    }

    public String source() {
        return source;
    }
}
