package net.vulkanmod.integration.opengl.shader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Offline: geometry shaders through the real store, compiler and shaderc. */
public final class GeometryShaderCheck {
    private static final int VERTEX = 0x8B31, GEOMETRY = 0x8DD9, FRAGMENT = 0x8B30;
    private static final String VERTEX_SOURCE = """
            #version 150
            in vec3 position; in vec3 normal;
            uniform mat4 view;
            out VS_OUT { vec3 normal; flat int id; vec2 uv[2]; } vs_out;
            out vec4 tint;
            void main() {
                gl_Position = view * vec4(position, 1.0); vs_out.normal = normal; vs_out.id = gl_VertexID;
                vs_out.uv[0] = position.xy; vs_out.uv[1] = position.yz; tint = vec4(normal, 1.0);
            }
            """;
    private static final String GEOMETRY_SOURCE = """
            #version 150
            layout(triangles) in;
            layout(triangle_strip, max_vertices = 6) out;
            uniform mat4 view; uniform float offset; uniform sampler2D heights;
            layout(std140) uniform Frame { vec4 shift[2]; };
            in VS_OUT { vec3 normal; flat int id; vec2 uv[2]; } gs_in[];
            in vec4 tint[];
            out GS_OUT { vec3 color; } gs_out;
            flat out int layerId;
            void emit(int i, float d) {
                gl_Position = gl_in[i].gl_Position + d * shift[1] + textureLod(heights, gs_in[i].uv[1], 0.0);
                gs_out.color = gs_in[i].normal * tint[i].rgb; layerId = gs_in[i].id + gl_PrimitiveIDIn;
                gl_Layer = d > 0.0 ? 1 : 0;
                EmitVertex();
            }
            void main() {
                for (int i = 0; i < gl_in.length(); i++) emit(i, 0.0);
                EndPrimitive();
                for (int i = 0; i < 3; i++) emit(i, offset * view[0][0]);
                EndPrimitive();
            }
            """;
    private static final String FRAGMENT_SOURCE = """
            #version 150
            in GS_OUT { vec3 color; } fs_in;
            flat in int layerId;
            uniform float offset;
            out vec4 result;
            void main() { result = vec4(fs_in.color * offset, float(layerId + gl_PrimitiveID)); }
            """;

    private static void check(boolean ok, Object message) { if (!ok) throw new AssertionError(message); }

    private static int program(GlShaderProgramStore store, List<String> feedback, String vertex, String geometry, String fragment) {
        int program = store.createProgram();
        String[] sources = {vertex, geometry, fragment};
        int[] types = {VERTEX, GEOMETRY, FRAGMENT};
        for (int i = 0; i < 3; i++) {
            if (sources[i] == null) continue;
            int id = store.createShader(types[i]);
            store.shaderSource(id, sources[i]);
            store.compileShader(id);
            if (store.getShaderi(id, 0x8B81) != 1) throw new AssertionError(store.getShaderInfoLog(id, 4096) + "\n" + sources[i]);
            store.attachShader(program, id);
        }
        store.transformFeedbackVaryings(program, feedback, GlFeedbackLayout.INTERLEAVED_ATTRIBS);
        store.linkProgram(program);
        return program;
    }

    private static GlShaderProgramStore.Executable link(GlShaderProgramStore store, List<String> feedback, String vertex, String geometry, String fragment) {
        int program = program(store, feedback, vertex, geometry, fragment);
        check(store.getProgrami(program, 0x8B82) == 1, store.getProgramInfoLog(program, 4096));
        store.useProgram(program);
        return store.currentExecutable();
    }

    private static void rejects(GlShaderProgramStore store, String reason, String vertex, String geometry, String fragment) {
        int program = program(store, List.of(), vertex, geometry, fragment);
        check(store.getProgrami(program, 0x8B82) == 0 && store.getProgramInfoLog(program, 4096).contains(reason),
                reason + " expected, got: " + store.getProgramInfoLog(program, 4096));
    }

    /** Execution modes and written specialization ids of a module. */
    private static Set<String> facts(byte[] spirv) {
        var words = ByteBuffer.wrap(spirv).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        Set<String> result = new HashSet<>();
        for (int i = 5; i < words.limit(); i += words.get(i) >>> 16) {
            int op = words.get(i) & 65535;
            if (op == 16) result.add("mode" + words.get(i + 2));
            if (op == 71 && words.get(i + 2) == 1) result.add("spec" + words.get(i + 3));
            if (op == 71 && words.get(i + 2) == 35) result.add("xfb" + words.get(i + 3));
        }
        return result;
    }

    public static void verify() {
        try (var store = new GlShaderProgramStore()) {
            var full = link(store, List.of(), VERTEX_SOURCE, GEOMETRY_SOURCE, FRAGMENT_SOURCE);
            int program = full.program();
            check(full.geometry().equals(new GlGeometryLayout(4, 5, 6, 1)) && full.geometrySpirv() != null, full.geometry());
            check(store.getProgrami(program, 0x8916) == 6 && store.getProgrami(program, 0x8917) == 4 && store.getProgrami(program, 0x8918) == 5, "queries");
            check(full.uniformBlockStages(0) == 8 && store.activeUniformBlockProperty(program, 0, 0x8A45)[0] == 1
                    && store.activeUniformBlockProperty(program, 0, 0x8A44)[0] == 0, "block stages");
            check(full.samplers().get(0).stages() == 8, full.samplers());
            check(full.packedUniformStages() == 25, full.packedUniformStages());
            for (var uniform : full.reflection().uniforms()) {
                int expected = switch (uniform.name()) { case "view" -> 9; case "offset" -> 24; default -> 8; };
                check(uniform.stages() == expected, uniform);
            }
            check(full.geometry().accepts(4) && full.geometry().accepts(5) && full.geometry().accepts(6) && !full.geometry().accepts(0)
                    && !full.geometry().accepts(0xC) && full.geometry().maxPrimitives() == 4, "layout");

            // Interface blocks also have to work without a geometry shader.
            String blockFragment = "#version 330 core\nin VS_OUT { vec3 normal; flat int id; vec2 uv[2]; } v;in vec4 tint;out vec4 o;void main(){o=vec4(v.normal,v.uv[1].x)+tint;}";
            check(link(store, List.of("VS_OUT.normal", "VS_OUT.uv[1]"), VERTEX_SOURCE, null, blockFragment).feedback().stride() == 20, "block feedback");
            try {
                store.getProgrami(store.currentProgram(), 0x8916);
                throw new AssertionError("geometry query without geometry shader");
            } catch (GlShaderProgramStore.ApiException expected) {
                check(expected.errorCode() == 0x502, expected);
            }

            // Points: built-in block redeclarations, both point size forms, clip distances and capture in the geometry stage.
            String vertex = "#version 410 core\nlayout(location=0) in vec4 p;out gl_PerVertex{vec4 gl_Position;float gl_ClipDistance[2];};\n"
                    + "void main(){gl_Position=p;gl_ClipDistance[0]=p.x;gl_ClipDistance[1]=p.y;}";
            String points = "#version 410 core\nlayout(points) in;layout(max_vertices=2) out;layout(points) out;\n"
                    + "in gl_PerVertex{vec4 gl_Position;float gl_ClipDistance[2];} gl_in[];out vec2 value;out vec3 unused;\n"
                    + "void main(){for(int i=0;i<2;i++){gl_Position=gl_in[0].gl_Position;gl_ClipDistance[0]=gl_in[0].gl_ClipDistance[1];value=vec2(i);%sEmitVertex ( );EndPrimitive();}}";
            var captured = link(store, List.of("gl_Position", "value", "gl_ClipDistance"), vertex, points.formatted(""), null);
            check(captured.feedback().stride() == 4 * (4 + 2 + 1), captured.feedback());
            check(facts(captured.geometrySpirv()).containsAll(Set.of("mode11", "xfb0", "xfb16", "xfb24", "spec" + GlShaderSpecialization.CLIP_MASK,
                    "spec" + GlShaderSpecialization.POINT_SIZE)), facts(captured.geometrySpirv()));
            check(!facts(captured.vertexSpirv()).contains("mode11") && !facts(captured.vertexSpirv()).contains("spec" + GlShaderSpecialization.CLIP_MASK),
                    facts(captured.vertexSpirv()));
            var sized = link(store, List.of(), vertex, points.formatted("gl_PointSize=5.0;"), null);
            check(facts(sized.geometrySpirv()).contains("spec" + GlShaderSpecialization.PROGRAM_POINT_SIZE), facts(sized.geometrySpirv()));
            GlShaderSpecialization.setGeometryPointSize(false);
            try {
                var plain = link(store, List.of(), vertex, points.formatted("gl_PointSize=5.0;"), null);
                check(!facts(plain.geometrySpirv()).contains("spec" + GlShaderSpecialization.POINT_SIZE), "point size without the feature");
            } finally {
                GlShaderSpecialization.setGeometryPointSize(true);
            }

            String adjacency = "#version 330 core\nlayout(triangles_adjacency) in;layout(line_strip,max_vertices=2) out;\n"
                    + "void main(){gl_Position=gl_in[1].gl_Position;EmitVertex();gl_Position=gl_in[5].gl_Position;EmitVertex();}";
            var lines = link(store, List.of(), "#version 330 core\nin vec4 p;void main(){gl_Position=p;}", adjacency, null);
            check(lines.geometry().accepts(0xD) && !lines.geometry().accepts(4) && lines.geometry().outputPrimitiveVertices() == 2, lines.geometry());

            String plainVertex = "#version 330 core\nin vec4 p;out vec3 c;void main(){gl_Position=p;c=p.xyz;}";
            String head = "#version 330 core\nlayout(triangles) in;layout(triangle_strip,max_vertices=3) out;\n";
            String body = "void main(){for(int i=0;i<3;i++){gl_Position=gl_in[i].gl_Position;%sEmitVertex();}}";
            link(store, List.of(), plainVertex, head + "in vec3 c[3];out vec3 d;" + body.formatted("d=c[i];"), "#version 330 core\nin vec3 d;out vec4 o;void main(){o=vec4(d,1);}");
            rejects(store, "vertex/geometry IO mismatch: c", plainVertex, head + "in vec2 c[];out vec2 d;" + body.formatted("d=c[i];"), null);
            rejects(store, "geometry/fragment IO mismatch: c", plainVertex, head + body.formatted(""), "#version 330 core\nin vec3 c;out vec4 o;void main(){o=vec4(c,1);}");
            rejects(store, "vertex/geometry interface block mismatch: VS_OUT", plainVertex, GEOMETRY_SOURCE.replace("in vec4 tint[];", "").replace("tint[i].rgb", "1.0"), FRAGMENT_SOURCE);
        }
        System.out.println("Geometry shader linking OK");
    }
}
