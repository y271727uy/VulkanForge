package net.vulkanmod.integration.opengl.shader;

import java.util.List;

/**
 * The layout qualifiers of a linked geometry shader. {@code input} is the GL draw mode of one input primitive (POINTS,
 * LINES, LINES_ADJACENCY, TRIANGLES or TRIANGLES_ADJACENCY), {@code output} POINTS, LINE_STRIP or TRIANGLE_STRIP.
 */
public record GlGeometryLayout(int input,int output,int maxVertices,int invocations) {
    private static final int POINTS=0,LINES=1,LINE_STRIP=3,TRIANGLES=4,TRIANGLE_STRIP=5,LINES_ADJACENCY=0xA,TRIANGLES_ADJACENCY=0xC;

    /** Whether a draw in {@code mode} assembles the primitives this shader reads. */
    public boolean accepts(int mode) {
        return switch(mode) {
            case 0->input==POINTS;
            case 1,2,3->input==LINES;
            case 4,5,6->input==TRIANGLES;
            case 0xA,0xB->input==LINES_ADJACENCY;
            case 0xC,0xD->input==TRIANGLES_ADJACENCY;
            default->false;
        };
    }
    /** Vertices of one emitted primitive once strips are split up, as transform feedback captures them. */
    public int outputPrimitiveVertices() { return output==POINTS?1:output==LINE_STRIP?2:3; }
    /** Most primitives one input primitive can turn into. */
    public long maxPrimitives() { return (long)Math.max(0,maxVertices-outputPrimitiveVertices()+1)*invocations; }

    /** {@code in}/{@code out}: the contents of the shader's {@code layout(...) in;} and {@code layout(...) out;} qualifiers. */
    static GlGeometryLayout parse(List<String> in,List<String> out) {
        int input=-1,output=-1,vertices=-1,invocations=1;
        for(String part:parts(in)) {
            if(part.startsWith("invocations=")) {invocations=number(part);continue;}
            int primitive=switch(part) {
                case "points"->POINTS;case "lines"->LINES;case "lines_adjacency"->LINES_ADJACENCY;
                case "triangles"->TRIANGLES;case "triangles_adjacency"->TRIANGLES_ADJACENCY;
                default->throw new GlProgramCompiler.Failure("unsupported geometry shader input layout: "+part);
            };
            if(input>=0&&input!=primitive)throw new GlProgramCompiler.Failure("conflicting geometry shader input primitives");
            input=primitive;
        }
        for(String part:parts(out)) {
            if(part.startsWith("max_vertices=")) {
                int value=number(part);
                if(vertices>=0&&vertices!=value)throw new GlProgramCompiler.Failure("conflicting geometry shader max_vertices");
                vertices=value;continue;
            }
            int primitive=switch(part) {
                case "points"->POINTS;case "line_strip"->LINE_STRIP;case "triangle_strip"->TRIANGLE_STRIP;
                default->throw new GlProgramCompiler.Failure("unsupported geometry shader output layout: "+part);
            };
            if(output>=0&&output!=primitive)throw new GlProgramCompiler.Failure("conflicting geometry shader output primitives");
            output=primitive;
        }
        if(input<0||output<0||vertices<0||invocations<1)
            throw new GlProgramCompiler.Failure("geometry shader must declare its input primitive, output primitive and max_vertices");
        return new GlGeometryLayout(input,output,vertices,invocations);
    }
    private static List<String> parts(List<String> layouts) {
        return layouts.stream().flatMap(layout->java.util.Arrays.stream(layout.split(","))).map(part->part.replaceAll("\\s+",""))
                .filter(part->!part.isEmpty()).toList();
    }
    private static int number(String part) {
        try {return Integer.parseInt(part.substring(part.indexOf('=')+1));}
        catch(NumberFormatException e) {throw new GlProgramCompiler.Failure("unsupported geometry shader layout value: "+part);}
    }
}
