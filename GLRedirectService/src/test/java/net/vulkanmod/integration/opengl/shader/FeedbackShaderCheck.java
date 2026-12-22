package net.vulkanmod.integration.opengl.shader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Offline: transform feedback varyings and multisample samplers through the real store, compiler and shaderc. */
public final class FeedbackShaderCheck {
    private static final String VERTEX = """
            #version 330 core
            layout(location=0) in vec4 position;
            uniform float scale;
            out vec3 color; out float weights[3]; flat out ivec2 id; out mat3 basis;
            void main() {
                gl_Position = position * scale; color = position.zyx; id = ivec2(gl_VertexID, 7);
                for (int i = 0; i < 3; i++) weights[i] = float(i) + position.x;
                basis = mat3(1.0);
                if (position.x > 100.0) return;
                color += 1.0;
            }
            """;

    private static void check(boolean ok, Object message) { if (!ok) throw new AssertionError(message); }

    private static int shader(GlShaderProgramStore store, int type, String source) {
        int id = store.createShader(type);
        store.shaderSource(id, source);
        store.compileShader(id);
        check(store.getShaderi(id, 0x8B81) == 1, store.getShaderInfoLog(id, 4096));
        return id;
    }

    static GlShaderProgramStore.Executable link(GlShaderProgramStore store, List<String> names, int mode, boolean expected, String... stages) {
        int program = store.createProgram();
        store.attachShader(program, shader(store, 0x8B31, stages[0]));
        if (stages.length > 1) store.attachShader(program, shader(store, 0x8B30, stages[1]));
        store.transformFeedbackVaryings(program, names, mode);
        store.linkProgram(program);
        check((store.getProgrami(program, 0x8B82) == 1) == expected, names + ": " + store.getProgramInfoLog(program, 4096));
        if (!expected) return null;
        check(store.getProgrami(program, 0x8C83) == names.size() && store.getProgrami(program, 0x8C7F) == mode, "program queries");
        store.useProgram(program);
        return store.currentExecutable();
    }

    /** Offset by location*4+component, from the Location, Component and Offset decorations; also requires Xfb mode. */
    private static Map<Integer, Integer> captured(byte[] spirv) {
        var words = ByteBuffer.wrap(spirv).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        Map<Integer, int[]> decorations = new HashMap<>();
        boolean xfb = false;
        for (int i = 5; i < words.limit(); i += words.get(i) >>> 16) {
            int op = words.get(i) & 65535;
            if (op == 16 && words.get(i + 2) == 11) xfb = true;
            if (op != 71) continue;
            var d = decorations.computeIfAbsent(words.get(i + 1), k -> new int[]{-1, 0, -1});
            switch (words.get(i + 2)) {
                case 30 -> d[0] = words.get(i + 3);
                case 31 -> d[1] = words.get(i + 3);
                case 35 -> d[2] = words.get(i + 3);
            }
        }
        check(xfb, "Xfb execution mode missing");
        Map<Integer, Integer> result = new HashMap<>();
        for (var d : decorations.values()) if (d[0] >= 0 && d[2] >= 0) result.put(d[0] * 4 + d[1], d[2]);
        return result;
    }

    public static void verify() {
        try (var store = new GlShaderProgramStore()) {
            int interleaved = GlFeedbackLayout.INTERLEAVED_ATTRIBS, separate = GlFeedbackLayout.SEPARATE_ATTRIBS;
            var mixed = link(store, List.of("gl_Position", "id", "weights[1]", "weights", "basis"), interleaved, false, VERTEX);
            check(mixed == null, "overlapping array element must fail");
            mixed = link(store, List.of("gl_Position", "id", "weights[1]", "basis", "color"), interleaved, true, VERTEX);
            check(mixed.feedback().stride() == 4 * (4 + 2 + 1 + 9 + 3) && mixed.feedback().targets().size() == 1, mixed.feedback());
            check(captured(mixed.vertexSpirv()).size() == 7, captured(mixed.vertexSpirv()));
            var split = link(store, List.of("color", "weights"), separate, true, VERTEX, "#version 330 core\nin vec3 color;out vec4 o;void main(){o=vec4(color,1);}");
            check(split.feedback().targets().equals(List.of(new GlFeedbackLayout.Target(0, 12), new GlFeedbackLayout.Target(12, 12))), split.feedback());
            check(split.feedback().varyings().get(1).equals(new GlFeedbackLayout.Varying("weights", 3, 0x1406)), split.feedback());
            link(store, List.of("missing"), interleaved, false, VERTEX);
            link(store, List.of("weights[3]"), interleaved, false, VERTEX);
            var plain = link(store, List.of(), interleaved, true, VERTEX);
            check(plain.feedback().empty(), plain.feedback());
            for (String[] type : new String[][]{{"sampler2DMS", "ivec2", "vec4", "vec4"}, {"usampler2DMS", "ivec2", "uvec4", "uvec4"},
                    {"isampler2DMSArray", "ivec3", "ivec4", "ivec4"}, {"sampler2DMSArray", "ivec3", "vec4", "vec4"}}) {
                var fetch = link(store, List.of(), interleaved, true, "#version 330 core\nvoid main(){gl_Position=vec4(0);}",
                        "#version 330 core\nuniform " + type[0] + " tex;uniform int index;out " + type[3] + " o;void main(){o=texelFetch(tex," + type[1]
                                + "(1),index)+" + type[2] + "(textureSize(tex).x);}");
                var sampler = fetch.samplers().get(0).typeInfo();
                check(sampler.glsl().equals(type[0]) && sampler.multisampled() && !sampler.acceptsSamples(1) && sampler.acceptsSamples(4), sampler);
            }
        }
        System.out.println("Transform feedback linking and multisample samplers OK");
    }
}
