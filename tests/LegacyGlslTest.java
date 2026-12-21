import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore;
import net.vulkanmod.integration.opengl.shader.LegacyGlsl;
import net.vulkanmod.vulkan.shader.parser.GlslConverter;
import static org.lwjgl.util.shaderc.Shaderc.*;

public final class LegacyGlslTest {
    private static int compile(GlShaderProgramStore store, int stage, String source) {
        int id = store.createShader(stage);
        store.shaderSource(id, source);
        store.compileShader(id);
        if (store.getShaderi(id, 0x8B81) == 0) throw new AssertionError(store.getShaderInfoLog(id, 4096));
        return id;
    }

    public static void main(String[] args) {
        var converter = new GlslConverter();
        converter.processLegacy("#version 120\nattribute vec2 pos;\nvarying vec2 uv;\nvoid main(){uv=pos;gl_Position=vec4(pos,0,1);}",
                "#version 120\nvarying vec2 uv;\nuniform sampler2D Sampler0;\nvoid main(){gl_FragColor=texture2D(Sampler0,uv);}");
        long compiler = shaderc_compiler_initialize();
        try {
            for (int stage : new int[]{shaderc_glsl_vertex_shader, shaderc_glsl_fragment_shader}) {
                String code = stage == shaderc_glsl_vertex_shader ? converter.getVshConverted() : converter.getFshConverted();
                long result = shaderc_compile_into_spv(compiler, code, stage, "legacy.glsl", "main", 0);
                try {
                    if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success)
                        throw new AssertionError(shaderc_result_get_error_message(result) + code);
                } finally { shaderc_result_release(result); }
            }
        } finally { shaderc_compiler_release(compiler); }
        System.out.println("PASS Minecraft GLSL conversion");
        String unchanged = "vec4 mytexture2D(vec2 uv); float texture2DScale;\n#include \"varying\"";
        assert LegacyGlsl.translate(unchanged, false).equals(unchanged);
        for (String version : new String[]{"110", "120", "150", "330"}) {
            try (var store = new GlShaderProgramStore()) {
                String header = "#version " + version + "\n#if __VERSION__ != " + version
                        + " && " + version + " < 150\n#error wrong version\n#endif\nvarying vec2 uv;\n";
                int vertex = compile(store, 0x8B31, header + "attribute vec2 pos; void main(){uv=pos;gl_Position=vec4(pos,0,1);}");
                int fragment = compile(store, 0x8B30, header + """
                    uniform sampler2D tex;
                    uniform samplerCube env;
                    #define SAMPLE texture2D
                    void main() {
                        vec4 vulkanmod_LegacyColor = SAMPLE (tex,uv);
                        gl_FragColor = vulkanmod_LegacyColor + textureCube(env,vec3(uv,1.0))
                            + texture2DProj(tex,vec3(uv,1.0)) + texture2DLod(tex,uv,0.0)
                            + texture2DGradARB(tex,uv,dFdx(uv),dFdy(uv));
                    }
                    """);
                int p = store.createProgram();
                store.attachShader(p, vertex);
                store.attachShader(p, fragment);
                store.linkProgram(p);
                if (store.getProgrami(p, 0x8B82) == 0) throw new AssertionError(store.getProgramInfoLog(p, 4096));
                store.useProgram(p);
                assert store.currentExecutable().samplers().size() == 2;
                assert store.currentExecutable().fragmentOutputs().size() == 1;
                System.out.println("PASS GLSL " + version);
            }
        }
    }
}
