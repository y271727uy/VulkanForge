package net.vulkanmod.integration.opengl.shader;

import java.util.Arrays;
import java.util.List;

/** Offline: the spellings of GLSL 1.10-3.30 that programs may use all link, and reflect under their GL names. */
public final class GlslFormsCheck {
    private static final String VERTEX = "#version 330 core\nin vec4 p;out vec4 c;void main(){gl_Position=p;c=p;}";

    private static void check(boolean ok, Object message) { if (!ok) throw new AssertionError(message); }

    /** Vertex, fragment and geometry source; several shader objects of one stage are separated by @@. */
    private static int link(GlShaderProgramStore store, String... stages) {
        int program = store.createProgram();
        int[] types = {0x8B31, 0x8B30, 0x8DD9};
        for (int i = 0; i < stages.length; i++) {
            if (stages[i] == null) continue;
            for (String source : stages[i].split("@@")) {
                int id = store.createShader(types[i]);
                store.shaderSource(id, source);
                store.compileShader(id);
                check(store.getShaderi(id, 0x8B81) == 1, store.getShaderInfoLog(id, 2000) + source);
                store.attachShader(program, id);
            }
        }
        store.linkProgram(program);
        check(store.getProgrami(program, 0x8B82) == 1, store.getProgramInfoLog(program, 2000) + Arrays.toString(stages));
        store.useProgram(program);
        return program;
    }

    private static void links(String name, String... stages) {
        try (var store = new GlShaderProgramStore()) {
            link(store, stages);
        } catch (AssertionError | RuntimeException failure) {
            throw new AssertionError(name, failure);
        }
    }

    private static String f(String declarations, String value) {
        return "#version 330 core\nin vec4 c;out vec4 o;" + declarations + "\nvoid main(){o=" + value + ";}";
    }

    private static List<String> uniforms(GlShaderProgramStore store, int program) {
        return java.util.stream.IntStream.range(0, store.getProgrami(program, 0x8B86)).mapToObj(i -> {
            var u = store.activeUniform(program, i);
            return u.name() + ":" + u.size() + ":" + u.offset() + (u.rowMajor() ? "r" : "") + (u.matrixStride() > 0 ? u.matrixStride() : "");
        }).sorted().toList();
    }

    private static void reflection() {
        try (var store = new GlShaderProgramStore()) {
            int program = link(store, VERTEX, f("struct M{vec4 q[2];};struct L{sampler2D map;vec3 pos;float k;M m[2];};uniform L l[2],one;uniform sampler2D t[4];uniform int i;",
                    "texture(l[1].map,c.xy)+texture(one.map,c.xy)*l[i].k+l[1].m[1].q[1]+texture(t[2],c.xy)+vec4(one.pos,1)"));
            var names = uniforms(store, program);
            check(names.contains("l[1].map:1:-1") && names.contains("one.map:1:-1") && names.contains("t[0]:3:-1") && names.contains("l[1].m[1].q[0]:2:-1")
                    && names.contains("one.pos:1:-1") && names.stream().noneMatch(n -> n.startsWith("l[0].map") || n.contains("vulkanmod")), names);
            var executable = store.currentExecutable();
            int k = store.getUniformLocation(program, "l[1].k"), q = store.getUniformLocation(program, "l[1].m[1].q[1]"), t = store.getUniformLocation(program, "t");
            check(k >= 0 && q == store.getUniformLocation(program, "l[1].m[1].q") + 1 && store.getUniformLocation(program, "t[2]") == t + 2
                    && store.getUniformLocation(program, "l[2].k") == -1 && store.getUniformLocation(program, "l[1]") == -1, "locations");
            // std140: L is {vec3 pos;float k;M m[2]} without its sampler: 16 + 2 * 32 bytes.
            store.uniformFloats(k, 7);
            store.uniformFloats(q, 1, 2, 3, 4);
            check(executable.uniformData().getFloat(80 + 12) == 7 && executable.uniformData().getFloat(80 + 16 + 32 + 16 + 4) == 2, "struct offsets");
            store.uniformIntVector(t, 1, 3, new int[]{5, 6, 7});
            store.uniformInts(store.getUniformLocation(program, "l[1].map"), 9);
            for (var sampler : executable.samplers()) {
                int expected = switch (sampler.name()) { case "t[2]" -> 7; case "l[1].map" -> 9; default -> 0; };
                check(executable.samplerUnit(sampler.name()) == expected, sampler);
            }

            program = link(store, VERTEX, f("struct S{vec3 p;float k;};layout(std140,row_major) uniform;uniform A{mat2x3 m;S s[2];} a;uniform B{layout(column_major) mat3 n;float sample;};uniform C{vec4 x;} b[2];",
                    "vec4(a.m*c.xy,a.s[1].k)+vec4(n[0],sample)+b[1].x+b[0].x"));
            names = uniforms(store, program);
            check(names.equals(List.of("A.m:1:0r16", "A.s[0].k:1:60", "A.s[0].p:1:48", "A.s[1].k:1:76", "A.s[1].p:1:64", "C.x:1:0", "C.x:1:0", "n:1:0" + "16", "sample:1:48")), names);
            check(store.getUniformBlockIndex(program, "C[1]") >= 0 && store.getUniformBlockIndex(program, "B") >= 0 && store.getUniformBlockIndex(program, "C") == -1, "block names");

            program = link(store, "#version 330 core\nin vec4 sample;out vec4 c;void main(){gl_Position=sample;c=sample;}",
                    f("uniform sampler2D sampler;", "texture(sampler,gl_FragCoord.xy)+dFdy(c)+vec4(gl_PointCoord,gl_DepthRange.diff,1)"));
            check(store.getAttribLocation(program, "sample") == 0 && store.getUniformLocation(program, "sampler") >= 0
                    && uniforms(store, program).equals(List.of("sampler:1:-1")) && store.getUniformLocation(program, GlslNormalizer.FRAME) == -1
                    && store.currentExecutable().frameUniformOffset() == 0, uniforms(store, program));
        }
    }

    /** Newer layout qualifiers that mods for GL 3.3 enable through extensions. */
    private static void explicitLayouts() {
        try (var store = new GlShaderProgramStore()) {
            int program = link(store, "#version 420 core\nin vec4 p;layout(location=2) out vec4 a;layout(location=0) out mat2 m;out vec2 plain;void main(){gl_Position=p;a=p;m=mat2(1);plain=p.xy;}",
                    "#version 420 core\nlayout(location=2) in vec4 renamed;in vec2 plain;out vec4 o;layout(binding=5) uniform sampler2D one;layout(binding=7) uniform sampler2D many[2];void main(){o=renamed+texture(one,plain)+texture(many[1],plain);}");
            for (var sampler : store.currentExecutable().samplers())
                check(store.currentExecutable().samplerUnit(sampler.name()) == (sampler.name().equals("one") ? 5 : 8), sampler);
            check(store.getUniformInts(program, store.getUniformLocation(program, "many[1]"))[0] == 8, "binding is the initial value");

            program = link(store, "#version 430 core\nin vec4 p;out vec4 c;struct S{float a;vec4 b[2];};layout(location=3) uniform S s;void main(){gl_Position=p*s.a;c=s.b[1];}",
                    "#version 430 core\nin vec4 c;out vec4 o;layout(location=0) uniform float k;layout(location=9) uniform float unused;layout(location=6) uniform sampler2D t[2];uniform float plain;void main(){o=c*k*plain+texture(t[1],c.xy);}");
            check(store.getUniformLocation(program, "k") == 0 && store.getUniformLocation(program, "s.a") == 3 && store.getUniformLocation(program, "s.b[1]") == 5
                    && store.getUniformLocation(program, "t[1]") == 7 && store.getUniformLocation(program, "plain") >= GlShaderProgramStore.MAX_UNIFORM_LOCATIONS, "explicit uniform locations");
            store.uniformFloats(0, 2);
            store.uniformFloats(9, 5);
            store.uniformInts(7, 11);
            check(store.getUniformFloats(program, 0)[0] == 2 && store.currentExecutable().samplerUnit("t[1]") == 11, "explicit uniform values");
            int other = link(store, VERTEX, "#version 330 core\n#extension GL_ARB_explicit_uniform_location : require\nin vec4 c;out vec4 o;layout(location=0) uniform float z;void main(){o=c*z;}");
            check(store.getUniformFloats(other, 0)[0] == 0 && store.getUniformFloats(program, 0)[0] == 2, "locations belong to one program");
        }
    }

    public static void verify() {
        reflection();
        explicitLayouts();
        links("multi declarator uniform", VERTEX, f("uniform float a,b;","vec4(a+b)"));
        links("multi declarator varying","#version 330 core\nin vec4 p;out vec2 x,y;void main(){gl_Position=p;x=y=p.xy;}","#version 330 core\nin vec2 x,y;out vec4 o;void main(){o=vec4(x,y);}");
        links("multi declarator array", VERTEX, f("uniform vec4 a[2],b;","a[1]+b"));
        links("array on type", VERTEX, f("uniform vec4[2] a;","a[1]"));
        links("precision uniform", VERTEX, f("uniform highp vec4 a;","a"));
        links("precision varying","#version 330 core\nin highp vec4 p;out mediump vec4 c;void main(){gl_Position=p;c=p;}","#version 330 core\nin mediump vec4 c;out lowp vec4 o;void main(){o=c;}");
        links("precision statement", VERTEX, "#version 330 core\nprecision highp float;in vec4 c;out vec4 o;void main(){o=c;}");
        links("centroid","#version 330 core\nin vec4 p;centroid out vec4 c;void main(){gl_Position=p;c=p;}","#version 330 core\ncentroid in vec4 c;out vec4 o;void main(){o=c;}");
        links("smooth vs none","#version 330 core\nin vec4 p;smooth out vec4 c;void main(){gl_Position=p;c=p;}",f("","c"));
        links("flat centroid order","#version 330 core\nin vec4 p;flat centroid out vec4 c;void main(){gl_Position=p;c=p;}","#version 330 core\nflat centroid in vec4 c;out vec4 o;void main(){o=c;}");
        links("invariant qualifier","#version 330 core\nin vec4 p;invariant out vec4 c;invariant gl_Position;void main(){gl_Position=p;c=p;}",f("","c"));
        links("invariant centroid out","#version 330 core\nin vec4 p;invariant centroid out vec4 c;void main(){gl_Position=p;c=p;}","#version 330 core\ncentroid in vec4 c;out vec4 o;void main(){o=c;}");
        links("struct uniform", VERTEX, f("struct L{vec3 pos;float k;};uniform L l;","vec4(l.pos,l.k)"));
        links("struct uniform inline", VERTEX, f("uniform struct L{vec3 pos;float k;} l;","vec4(l.pos,l.k)"));
        links("struct uniform array", VERTEX, f("struct L{vec3 pos;float k;};uniform L l[4];uniform int i;","vec4(l[i].pos,l[2].k)"));
        links("nested struct uniform", VERTEX, f("struct M{vec4 q;};struct L{M m[2];float k;};uniform L l;","l.m[1].q*l.k"));
        links("struct with sampler", VERTEX, f("struct L{sampler2D t;float k;};uniform L l;","texture(l.t,c.xy)*l.k"));
        links("struct varying","#version 330 core\nstruct S{vec4 a;vec2 b;};in vec4 p;out S s;void main(){gl_Position=p;s.a=p;s.b=p.xy;}","#version 330 core\nstruct S{vec4 a;vec2 b;};in S s;out vec4 o;void main(){o=s.a+s.b.xyxy;}");
        links("struct decl with variable", VERTEX, f("struct L{vec3 pos;} g;","vec4(g.pos,1)+c"));
        links("sampler array", VERTEX, f("uniform sampler2D t[4];","texture(t[0],c.xy)+texture(t[3],c.xy)"));
        links("const array size", VERTEX, f("const int N=3;uniform vec4 a[N];","a[2]"));
        links("const expr array size", VERTEX, f("\n#define N 3\nuniform vec4 a[N+1];","a[2]"));
        links("unsized uniform array", VERTEX, f("uniform vec4 a[];","a[0]+a[2]"));
        links("uniform array >256", VERTEX, f("uniform vec4 a[300];uniform int i;","a[i]"));
        links("ubo no layout", VERTEX, f("uniform B{vec4 x;mat4 m;};","m*x"));
        links("ubo shared", VERTEX, f("layout(shared) uniform B{vec4 x;} b;","b.x"));
        links("ubo packed", VERTEX, f("layout(packed) uniform B{vec4 x;} b;","b.x"));
        links("ubo row_major", VERTEX, f("layout(std140,row_major) uniform B{mat4 m;};","m*c"));
        links("ubo member row_major", VERTEX, f("layout(std140) uniform B{layout(row_major) mat4 m;layout(column_major) mat3 n;};","m*c+vec4(n[0],1)"));
        links("ubo default layout", VERTEX, f("layout(std140) uniform;uniform B{vec4 x;} b;","b.x"));
        links("ubo default row_major", VERTEX, f("layout(std140,row_major) uniform;uniform B{mat4 x;} b;","b.x*c"));
        links("ubo instance array", VERTEX, f("layout(std140) uniform B{vec4 x;} b[2];","b[0].x+b[1].x"));
        links("ubo struct array", VERTEX, f("struct L{vec3 p;float k;};layout(std140) uniform B{L l[4];int n;};uniform int i;","vec4(l[i].p,l[1].k)*float(n)"));
        links("ubo nested struct arrays", VERTEX, f("struct M{vec4 q;};struct L{M m[2];};layout(std140) uniform B{L l[4];};","l[1].m[1].q"));
        links("ubo multi declarator", VERTEX, f("layout(std140) uniform B{vec4 x,y;float k[2],j;};","x+y*k[1]*j"));
        links("ubo precision", VERTEX, f("layout(std140) uniform B{highp vec4 x;};","x"));
        links("ubo const array", VERTEX, f("const int N=4;layout(std140) uniform B{vec4 x[N];};","x[1]"));
        links("ubo matrix array", VERTEX, f("layout(std140) uniform B{mat4 x[4];mat3 y[2];mat2x3 z;};","x[1]*c+vec4(y[1][2],z[1].x)"));
        links("ubo bool", VERTEX, f("layout(std140) uniform B{bool x;bvec3 y;};","x&&y.z?c:vec4(1)"));
        links("two vertex shaders","#version 330 core\nin vec4 p;out vec4 c;vec4 g(vec4 x);void main(){gl_Position=g(p);c=p;}@@#version 330 core\nuniform float k;vec4 g(vec4 x){return x*k;}",f("","c"));
        links("two fragment shaders", VERTEX, "#version 330 core\nin vec4 c;out vec4 o;vec4 g(vec4 x);void main(){o=g(c);}@@#version 330 core\nvec4 g(vec4 x){return x*2.0;}");
        links("vertex in array","#version 330 core\nin vec4 p[2];out vec4 c;void main(){gl_Position=p[0];c=p[1];}",f("","c"));
        links("vertex in multi","#version 330 core\nlayout(location=0) in vec4 p;in vec3 n,m;out vec4 c;void main(){gl_Position=p;c=vec4(n+m,1);}",f("","c"));
        links("frag coord layout", VERTEX, f("layout(origin_upper_left) in vec4 gl_FragCoord;","gl_FragCoord"));
        links("frag coord pixel", VERTEX, f("layout(pixel_center_integer) in vec4 gl_FragCoord;","gl_FragCoord"));
        links("frag depth", VERTEX, "#version 330 core\nout vec4 o;void main(){o=vec4(1);gl_FragDepth=0.5;}");
        links("frag clip distance","#version 330 core\nin vec4 p;out vec4 c;out float gl_ClipDistance[1];void main(){gl_Position=p;c=p;gl_ClipDistance[0]=p.x;}",f("in float gl_ClipDistance[1];","c*gl_ClipDistance[0]"));
        links("point coord/front", VERTEX, f("","gl_FrontFacing?vec4(gl_PointCoord,0,1):c"));
        links("gl_DepthRange", VERTEX, f("","vec4(gl_DepthRange.near,gl_DepthRange.far,gl_DepthRange.diff,1)"));
        links("builtin constants", VERTEX, f("","vec4(gl_MaxDrawBuffers,gl_MaxTextureImageUnits,gl_MaxVaryingComponents,gl_MaxClipDistances)"));
        links("bool uniform", VERTEX, f("uniform bool b;uniform bvec2 d;","b&&d.y?c:vec4(0)"));
        links("uniform init", VERTEX, f("uniform vec4 b=vec4(1,2,3,4);uniform mat2 m=mat2(1.0);","b+m[0].xyxy"));
        links("uniform array init", VERTEX, f("uniform float b[3]=float[3](1.,2.,3.);","vec4(b[1])"));
        links("unused uniform names", VERTEX, f("uniform float unused;","c"));
        links("discard+derivs", VERTEX, "#version 330 core\nin vec4 c;out vec4 o;void main(){if(c.x<0.)discard;o=dFdx(c)+fwidth(c);}");
        links("switch/bit ops", VERTEX, f("uniform int i;","vec4(float((i<<2)^3),uintBitsToFloat(uint(i)),0,intBitsToFloat(i))"));
        links("uniform name keyword", VERTEX, f("uniform vec4 sample,buffer1,texture2D1;","sample+buffer1"));
        links("name 'buffer'", VERTEX, f("uniform vec4 buffer;","buffer"));
        links("name 'shared'", VERTEX, f("uniform vec4 shared,coherent;","shared"));
        links("name set/binding/resource", VERTEX, f("uniform vec4 texture1;uniform sampler2D subpass;","texture(subpass,texture1.xy)"));
        links("global const/var in names", VERTEX, f("const vec4 k=vec4(1);vec4 g=vec4(2);","k+g"));
        links("global init from uniform", VERTEX, f("uniform vec4 u;vec4 g=u*2.0;","g"));
        links("global init from input", VERTEX, f("vec4 g=c*2.0;","g"));
        links("comma main(void)","#version 330 core\nin vec4 p;out vec4 c;void main(void){gl_Position=p;c=p;}","#version 330 core\nin vec4 c;out vec4 o;void main( void ) {o=c;}");
        links("fragdata 120","#version 120\nattribute vec4 p;void main(){gl_Position=p;}","#version 120\nvoid main(){gl_FragData[0]=vec4(1);gl_FragData[1]=vec4(0);}");
        links("no version","attribute vec4 p;varying vec4 c;void main(){gl_Position=p;c=p;}","varying vec4 c;void main(){gl_FragColor=c;}");
        links("120 int->float","#version 120\nattribute vec4 p;void main(){float f=1;gl_Position=p*f;}","#version 120\nuniform float k;void main(){float x=2*k;gl_FragColor=vec4(x,1,0,1);}");
        links("130","#version 130\nin vec4 p;out vec4 c;void main(){gl_Position=p;c=p;}","#version 130\nin vec4 c;out vec4 o;void main(){o=c;}");
        links("130 varying/fragcolor","#version 130\nattribute vec4 p;varying vec4 c;void main(){gl_Position=p;c=p;}","#version 130\nvarying vec4 c;uniform sampler2D t;void main(){gl_FragColor=texture2D(t,c.xy);}");
        links("140","#version 140\nin vec4 p;out vec4 c;layout(std140) uniform B{vec4 x;};void main(){gl_Position=p+x;c=p;}","#version 140\nin vec4 c;out vec4 o;void main(){o=c;}");
        links("150 compat","#version 150 compatibility\nin vec4 p;out vec4 c;void main(){gl_Position=p;c=p;}","#version 150 compatibility\nin vec4 c;out vec4 o;void main(){o=c;}");
        links("330 compat","#version 330 compatibility\nin vec4 p;out vec4 c;void main(){gl_Position=p;c=p;}","#version 330 compatibility\nin vec4 c;out vec4 o;void main(){o=c;}");
        links("400","#version 400 core\nin vec4 p;out vec4 c;void main(){gl_Position=p;c=fma(p,p,p);}","#version 400 core\nin vec4 c;out vec4 o;void main(){o=c;}");
        links("explicit attrib ext","#version 150\n#extension GL_ARB_explicit_attrib_location : require\nlayout(location=0) in vec4 p;out vec4 c;void main(){gl_Position=p;c=p;}","#version 150\n#extension GL_ARB_explicit_attrib_location : enable\nin vec4 c;layout(location=0) out vec4 o;void main(){o=c;}");
        links("texture_rectangle ext", VERTEX, f("uniform sampler2DRect r;uniform samplerBuffer b;","texture(r,c.xy)+texelFetch(b,1)"));
        links("textureLod ext 120","#version 120\nattribute vec4 p;varying vec2 u;void main(){gl_Position=p;u=p.xy;}","#version 120\n#extension GL_ARB_shader_texture_lod : enable\nvarying vec2 u;uniform sampler2D t;void main(){gl_FragColor=texture2DLod(t,u,0.0);}");
        links("shadow2D 120","#version 120\nattribute vec4 p;varying vec4 u;void main(){gl_Position=p;u=p;}","#version 120\nvarying vec4 u;uniform sampler2DShadow t;void main(){gl_FragColor=shadow2D(t,u.xyz)+shadow2DProj(t,u);}");
        links("local named like varying","#version 330 core\nin vec4 p;out vec4 c;void main(){gl_Position=p;c=p;}","#version 330 core\nin vec4 c;out vec4 o;vec4 f(in vec4 c,out float k){k=1.;return c;}void main(){float k;o=f(c,k);}");
        links("frag out array", VERTEX, "#version 330 core\nin vec4 c;out vec4 o[2];void main(){o[0]=c;o[1]=c;}");
        links("fs input unwritten", VERTEX, "#version 330 core\nin vec4 c;in vec4 missing;out vec4 o;void main(){o=c;}");
        System.out.println("GLSL 1.10-3.30 forms OK");
    }
}
