package net.vulkanmod.integration.opengl;
/** Native-heavy service boundary only; real dispatcher is compiled and executed by the suite. */
public final class GlProgramRuntime {
    public static String lastFunction;
    public static Object[] lastArgs;
    public static RuntimeException failure;
    public static LinkageError linkageFailure;
    public static int intResult = 73;
    public static long longResult = 0x123456789abcdefL;
    public static String stringResult = "real-service-log";
    private static void call(String function, Object... args) {
        lastFunction = function; lastArgs = args;
        if (failure != null) throw failure;
        if (linkageFailure != null) throw linkageFailure;
    }
    public static int glCreateShader(int type) { call("glCreateShader", type); return intResult; }
    public static void nglShaderSource(int shader, int count, long strings, long lengths) { call("nglShaderSource", shader, count, strings, lengths); }
    public static void glCompileShader(int shader) { call("glCompileShader", shader); }
    public static int glGetShaderi(int shader, int pname) { call("glGetShaderi", shader, pname); return intResult; }
    public static String glGetShaderInfoLog(int shader, int maxLength) { call("glGetShaderInfoLog", shader, maxLength); return stringResult; }
    public static void glDeleteShader(int shader) { call("glDeleteShader", shader); }
    public static void glAttachShader(int program, int shader) { call("glAttachShader", program, shader); }
    public static int glCreateProgram() { call("glCreateProgram"); return intResult; }
    public static void glLinkProgram(int program) { call("glLinkProgram", program); }
    public static int glGetProgrami(int program, int pname) { call("glGetProgrami", program, pname); return intResult; }
    public static String glGetProgramInfoLog(int program, int maxLength) { call("glGetProgramInfoLog", program, maxLength); return stringResult; }
    public static void glUseProgram(int program) { call("glUseProgram", program); }
    public static void glDeleteProgram(int program) { call("glDeleteProgram", program); }
    public static int glGetUniformLocation(int program, CharSequence name) { call("glGetUniformLocation", program, name); return intResult; }
    public static void glUniform1f(int location, float v0) { call("glUniform1f", location, v0); }
    public static void glUniform2f(int location, float v0, float v1) { call("glUniform2f", location, v0, v1); }
    public static void glUniform3f(int location, float v0, float v1, float v2) { call("glUniform3f", location, v0, v1, v2); }
    public static void glUniform4f(int location, float v0, float v1, float v2, float v3) { call("glUniform4f", location, v0, v1, v2, v3); }
    public static void glUniform1i(int location, int v0) { call("glUniform1i", location, v0); }
    public static void glUniform2i(int location, int v0, int v1) { call("glUniform2i", location, v0, v1); }
    public static void glUniform3i(int location, int v0, int v1, int v2) { call("glUniform3i", location, v0, v1, v2); }
    public static void glUniform4i(int location, int v0, int v1, int v2, int v3) { call("glUniform4i", location, v0, v1, v2, v3); }
    public static void glUniformMatrix2fv(int location, boolean transpose, java.nio.FloatBuffer values) { call("glUniformMatrix2fv", location, transpose, values); }
    public static void glUniformMatrix4fv(int location, boolean transpose, java.nio.FloatBuffer values) { call("glUniformMatrix4fv", location, transpose, values); }
    public static void glGetIntegerv(int pname, java.nio.IntBuffer values) { call("glGetIntegerv", pname, values); }
}
