package net.vulkanmod.gl;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import org.lwjgl.opengl.GL20;

@SuppressWarnings("all")
public class VkGlShader {
    private static int ID_COUNTER = 1;
    private static final Int2ReferenceOpenHashMap<VkGlShader> map = new Int2ReferenceOpenHashMap<>();
    private static int boundTextureId = 0;

    public static int glCreateShader(int type) {
        int id = GlObjectNames.allocate();
        VkGlShader shader = new VkGlShader(id, type);

        map.put(id, shader);
        return id;
    }

    public static void glDeleteShader(int i) {
        map.remove(i);
    }

    public static VkGlShader getShader(int id) {
        return map.get(id);
    }

    public static void glShaderSource(int i, String string) {
        VkGlShader shader = map.get(i);
        shader.source = string;
    }

    public static void glCompileShader(int i) {

    }

    public static int glGetShaderi(int i, int j) {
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
        return "";
    }

    final int id;
    final int type;

    String source;

    VkGlShader(int id, int type) {
        this.id = id;
        this.type = type;
    }

}
