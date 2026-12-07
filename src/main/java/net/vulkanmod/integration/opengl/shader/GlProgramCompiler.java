package net.vulkanmod.integration.opengl.shader;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

/** Small audited GLSL declaration front end plus real shaderc compilation. No global compiler options. */
final class GlProgramCompiler implements AutoCloseable {
    static final class Failure extends GlUniformBlocks.Failure { Failure(String message) {super(message);} }
    record Uniform(String name,String type,int count,int offset,int stride,int components,int dimension,
                   boolean integer,boolean sampler,double[] defaults) { }
    record Linked(byte[] vertex,byte[] fragment,LinkedHashMap<String,Uniform> uniforms,int size,
                  List<GlShaderProgramStore.Input> inputs,List<GlShaderProgramStore.Sampler> samplers,
                  List<GlShaderProgramStore.UniformBlock> blocks,List<Integer> blockBindings,String log) { }
    private record Declaration(String qualifier,String storage,String type,String name,int count,boolean array,Integer location,String initial,int start,int end) { }
    private static final Pattern DECL=Pattern.compile("(?m)^[ \\t]*(?:layout\\s*\\(\\s*location\\s*=\\s*(\\d+)\\s*\\)\\s*)?(?:(flat|smooth|noperspective)\\s+)?(uniform|in|out)\\s+(\\w+)\\s+(\\w+)\\s*(?:\\[\\s*(\\d+)\\s*])?\\s*(?:=\\s*([^;]+))?;");
    private long compiler;
    private String lastLog="";
    record Validation(String source,String log,boolean versionRaised) { }
    GlProgramCompiler() { }
    private long compiler() {
        if(compiler==0) {compiler=shaderc_compiler_initialize();if(compiler==0)throw new Failure("shaderc compiler unavailable");}
        return compiler;
    }
    Validation validate(int type,String source) {
        try {return validateVersion(type,source,false,"");}
        catch(GlUniformBlocks.Failure original) {
            // OpenGL SPIR-V ingestion has a >=330 version floor. This is a recorded compatibility policy,
            // not a claim that all GLSL150 and GLSL330 semantics are interchangeable.
            if(!Pattern.compile("(?m)^\\s*#version\\s+150\\b").matcher(source).find()
                    || !(original.getMessage().contains("330") || original.getMessage().contains("version 150"))) throw original;
            String raised=source.replaceFirst("(?m)^\\s*#version\\s+150\\b[^\\n]*", "#version 330 core");
            return validateVersion(type,raised,true,"GLSL150 OpenGL-SPIR-V version-floor retry as GLSL330; original diagnostic: "+original.getMessage()+"\n");
        }
    }
    private Validation validateVersion(int type,String source,boolean raised,String policy) {
        long options=options(false);
        try {
            long result=shaderc_compile_into_preprocessed_text(compiler(),source,kind(type),"generic-stage.glsl","main",options);
            String preprocessed,preprocessLog;
            try {check(result,"OpenGL preprocess");preprocessLog=shaderc_result_get_error_message(result);ByteBuffer bytes=shaderc_result_get_bytes(result);byte[] copy=new byte[bytes.remaining()];bytes.get(copy);preprocessed=new String(copy,StandardCharsets.UTF_8);}
            finally {if(result!=0)shaderc_result_release(result);}
            if(type==0x8B31&&GlUniformBlocks.word(preprocessed,"gl_PointSize"))
                throw new Failure("user gl_PointSize is unsupported; fixed-size points only (1.0), GL_PROGRAM_POINT_SIZE is not supported");
            var audited=declarations(preprocessed); // Audit block layouts before native validation; no guessed layouts.
            for(var d:audited.ordinary())if(d.location!=null&&(type!=0x8B31||!d.storage.equals("in")))
                throw new Failure("explicit location is supported only for vertex inputs");
            compile(preprocessed,type,false);
            return new Validation(preprocessed,policy+preprocessLog+lastLog,raised);
        } finally {shaderc_compile_options_release(options);}
    }
    private static int kind(int type) {return type==0x8B31?shaderc_glsl_vertex_shader:shaderc_glsl_fragment_shader;}
    private long options(boolean vulkan) {
        long options=shaderc_compile_options_initialize();if(options==0)throw new Failure("shaderc options unavailable");
        shaderc_compile_options_set_target_env(options,vulkan?shaderc_target_env_vulkan:shaderc_target_env_opengl,
                vulkan?((1<<22)|(2<<12)):shaderc_env_version_opengl_4_5);
        shaderc_compile_options_set_auto_map_locations(options,true);
        shaderc_compile_options_set_auto_bind_uniforms(options,true);
        return options;
    }
    private byte[] compile(String source,int type,boolean vulkan) { return compile(source,type,vulkan,false); }
    private byte[] compile(String source,int type,boolean vulkan,boolean optimize) {
        long options=options(vulkan),result=0;
        if(optimize)shaderc_compile_options_set_optimization_level(options,shaderc_optimization_level_performance);
        try {
            result=shaderc_compile_into_spv(compiler(),source,kind(type),vulkan?"generic-linked.glsl":"generic-validation.glsl","main",options);
            check(result,vulkan?"Vulkan compile":"OpenGL compile");
            lastLog=shaderc_result_get_error_message(result);
            ByteBuffer bytes=shaderc_result_get_bytes(result);byte[] copy=new byte[bytes.remaining()];bytes.get(copy);return copy;
        } finally {if(result!=0)shaderc_result_release(result);shaderc_compile_options_release(options);}
    }
    private static void check(long result,String stage) {
        if(result==0)throw new Failure(stage+": shaderc null result");
        if(shaderc_result_get_compilation_status(result)!=shaderc_compilation_status_success)
            throw new Failure(stage+": "+shaderc_result_get_error_message(result));
    }
    /** Reflect optimized native SPIR-V: OpVariable Input plus OpDecorate Location. */
    private static Set<Integer> activeInputLocations(byte[] bytes) {
        IntBuffer words=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        Set<Integer> variables=new HashSet<>();Map<Integer,Integer> locations=new HashMap<>();
        for(int i=5;i<words.limit();) {
            int header=words.get(i),size=header>>>16,op=header&65535;
            if(size==0||i+size>words.limit())throw new Failure("malformed native SPIR-V");
            if(op==59&&size>=4&&words.get(i+3)==1)variables.add(words.get(i+2)); // Input storage class
            if(op==71&&size>=4&&words.get(i+2)==30)locations.put(words.get(i+1),words.get(i+3));
            i+=size;
        }
        Set<Integer> active=new HashSet<>();for(int id:variables)if(locations.containsKey(id))active.add(locations.get(id));
        return active;
    }
    private static List<GlShaderProgramStore.Input> allocateInputs(List<Declaration> declarations,
            List<GlShaderProgramStore.Input> provisional,Set<Integer> active,Map<String,Integer> bindings) {
        List<Declaration> inputs=declarations.stream().filter(d->d.storage.equals("in")).toList();
        Map<String,Integer> assigned=new HashMap<>();boolean[] used=new boolean[GlShaderProgramStore.MAX_VERTEX_ATTRIBS];
        for(int priority=0;priority<3;priority++)for(int i=0;i<inputs.size();i++) {
            var d=inputs.get(i);if(!active.contains(provisional.get(i).location()))continue;
            int mode=d.location!=null?0:bindings.containsKey(d.name)?1:2;if(mode!=priority)continue;
            int width=locationWidth(d),location=mode==0?d.location:mode==1?bindings.get(d.name):0;
            if(mode==2) {
                while(location+width<=used.length&&!free(used,location,width))location++;
            }
            if(location<0||width>used.length||location>used.length-width)
                throw new Failure("vertex input exceeds 16 attribute locations: "+d.name);
            if(!free(used,location,width))throw new Failure("vertex input location overlap: "+d.name);
            Arrays.fill(used,location,location+width,true);assigned.put(d.name,location);
        }
        List<GlShaderProgramStore.Input> result=new ArrayList<>();
        for(var d:inputs)if(assigned.containsKey(d.name))result.add(new GlShaderProgramStore.Input(assigned.get(d.name),d.name,d.type,d.count,d.array));
        return result;
    }
    private static boolean free(boolean[] used,int location,int width) {
        for(int i=location;i<location+width;i++)if(used[i])return false;return true;
    }
    Linked link(String vertex,String fragment,Map<String,Integer> attributeBindings) {
        var vertexDeclarations=declarations(vertex);var fragmentDeclarations=declarations(fragment);
        var vd=vertexDeclarations.ordinary();var fd=fragmentDeclarations.ordinary();
        LinkedHashMap<String,GlUniformBlocks.Block> mergedBlocks=new LinkedHashMap<>();
        for(var stage:List.of(vertexDeclarations,fragmentDeclarations))for(var b:stage.blocks()) {
            var prior=mergedBlocks.putIfAbsent(b.name(),b);
            if(prior!=null) {
                if(!prior.sameLayout(b)||(prior.instance()==null)!=(b.instance()==null))throw new Failure("uniform block stage layout mismatch: "+b.name());
                if(prior.initialBinding()!=null&&b.initialBinding()!=null&&!prior.initialBinding().equals(b.initialBinding()))
                    throw new Failure("uniform block stage binding mismatch: "+b.name());
                // A binding qualifier on either stage supplies the linked program's initial GL binding.
                if(prior.initialBinding()==null&&b.initialBinding()!=null)mergedBlocks.put(b.name(),b);
            }
        }
        if(mergedBlocks.size()>GlShaderProgramStore.MAX_UNIFORM_BLOCKS)throw new Failure("uniform block count exceeds audited 7-block bound");
        if(mergedBlocks.containsKey("GenericUniforms"))throw new Failure("uniform block name GenericUniforms is reserved by compatibility packing");
        LinkedHashMap<String,Declaration> merged=new LinkedHashMap<>();
        for(var list:List.of(vd,fd))for(var d:list)if(d.storage.equals("uniform")) {
            var prior=merged.putIfAbsent(d.name,d);
            if(prior!=null && (!prior.type.equals(d.type)||prior.count!=d.count))throw new Failure("uniform stage type mismatch: "+d.name);
            if(prior!=null && prior.initial!=null && d.initial!=null && !Arrays.equals(defaults(prior),defaults(d)))throw new Failure("uniform initializer mismatch: "+d.name);
            if(prior!=null&&prior.initial==null&&d.initial!=null)merged.put(d.name,d);
        }
        LinkedHashMap<String,Integer> varyingLocations=new LinkedHashMap<>();
        Map<String,Declaration> vertexOutputs=new LinkedHashMap<>();int varying=0;
        for(var d:vd)if(d.storage.equals("out")) {if(vertexOutputs.put(d.name,d)!=null)throw new Failure("duplicate output "+d.name);varyingLocations.put(d.name,varying);varying+=locationWidth(d);}
        for(var d:fd)if(d.storage.equals("in")) {
            var output=vertexOutputs.get(d.name);
            if(output==null||!output.type.equals(d.type)||output.count!=d.count||!Objects.equals(output.qualifier,d.qualifier))
                throw new Failure("vertex/fragment IO mismatch: "+d.name);
        }
        LinkedHashMap<String,Uniform> uniforms=new LinkedHashMap<>();
        List<GlShaderProgramStore.Sampler> samplers=new ArrayList<>();
        int size=0;
        StringBuilder block=new StringBuilder("layout(std140,set=0,binding=0) uniform GenericUniforms {\n");
        for(var d:merged.values()) {
            boolean sampler=d.type.equals("sampler2D");
            if(d.type.startsWith("sampler")&&!sampler)throw new Failure("unsupported sampler type "+d.type);
            int dim=dimension(d.type),components=components(d.type),alignment=alignment(d.type);
            int stride=dim>0?dim*16:components*4;
            if(d.count>1) {alignment=Math.max(16,alignment);stride=align(stride,16);}
            int offset=sampler?0:align(size,alignment);
            if(sampler&&d.count!=1)throw new Failure("sampler arrays not yet supported");
            var u=new Uniform(d.name,d.type,d.count,offset,stride,components,dim,integer(d.type),sampler,defaults(d));
            uniforms.put(d.name,u);
            if(sampler) {int slot=samplers.size();samplers.add(new GlShaderProgramStore.Sampler(slot+1,slot,d.name));}
            else {block.append("layout(offset=").append(offset).append(") ").append(d.type).append(' ').append(d.name);if(d.count>1)block.append('[').append(d.count).append(']');block.append(";\n");size=offset+stride*d.count;}
        }
        size=align(size,16);block.append("};\n");
        List<GlShaderProgramStore.Input> inputs=new ArrayList<>();int location=0;
        for(var d:vd)if(d.storage.equals("in")) {
            if(!d.type.matches("(?:float|int|uint|[iu]?vec[234]|mat[234](?:x[234])?)"))
                throw new Failure("unsupported vertex input type: "+d.type);
            inputs.add(new GlShaderProgramStore.Input(location,d.name,d.type,d.count,d.array));location+=locationWidth(d);
        }
        String prefix= size>0?block.toString():"";
        for(var sampler:samplers)prefix+="layout(set=0,binding="+sampler.binding()+") uniform sampler2D "+sampler.name()+";\n";
        List<GlShaderProgramStore.UniformBlock> blocks=new ArrayList<>();List<Integer> blockBindings=new ArrayList<>();
        Map<String,Integer> descriptors=new LinkedHashMap<>();
        for(var b:mergedBlocks.values()) {
            int index=blocks.size(),binding=samplers.size()+1+index;descriptors.put(b.name(),binding);
            List<GlShaderProgramStore.UniformBlockMember> members=b.members().stream().map(m->
                    new GlShaderProgramStore.UniformBlockMember(m.name(),m.type(),m.count(),m.array(),m.offset(),m.stride())).toList();
            blocks.add(new GlShaderProgramStore.UniformBlock(index,b.name(),b.size(),binding,members));
            blockBindings.add(b.initialBinding()==null?0:b.initialBinding());
        }
        String probe=translate(vertex,vertexDeclarations,prefix,varyingLocations,inputs,true,descriptors);
        Set<Integer> active=activeInputLocations(compile(probe,0x8B31,true,true));
        List<GlShaderProgramStore.Input> activeInputs=allocateInputs(vd,inputs,active,attributeBindings);
        List<GlShaderProgramStore.Input> translatedInputs=new ArrayList<>(activeInputs);
        int unusedLocation=GlShaderProgramStore.MAX_VERTEX_ATTRIBS;
        for(var input:inputs)if(!active.contains(input.location())) {
            translatedInputs.add(new GlShaderProgramStore.Input(unusedLocation,input.name(),input.type(),input.count(),input.array()));
            unusedLocation+=input.locationWidth();
        }
        String vs=translate(vertex,vertexDeclarations,prefix,varyingLocations,translatedInputs,true,descriptors);
        String fs=translate(fragment,fragmentDeclarations,prefix,varyingLocations,translatedInputs,false,descriptors);
        if(size>65536)throw new Failure("generic uniform block exceeds audited 64KiB bound");
        byte[] vertexBytes=compile(vs,0x8B31,true,true);String vertexLog=lastLog;
        byte[] fragmentBytes=compile(fs,0x8B30,true);String fragmentLog=lastLog;
        return new Linked(vertexBytes,fragmentBytes,uniforms,size,activeInputs,samplers,blocks,blockBindings,vertexLog+fragmentLog);
    }
    private record StageDeclarations(List<Declaration> ordinary,List<GlUniformBlocks.Block> blocks) { }
    private static StageDeclarations declarations(String source) {
        List<Declaration> result=new ArrayList<>();List<GlUniformBlocks.Block> blocks=new ArrayList<>();
        Set<String> names=new HashSet<>(),blockNames=new HashSet<>();
        for(var segment:GlUniformBlocks.segments(source)) {
            String text=segment.text();
            if(GlUniformBlocks.word(text,"buffer"))throw new Failure("SSBO buffer blocks are unsupported");
            if(GlUniformBlocks.word(text,"struct"))throw new Failure("struct declarations are unsupported by audited std140 layouts");
            if(GlUniformBlocks.word(text,"uniform")&&text.contains("{")) {
                var block=GlUniformBlocks.parse(segment);
                if(!blockNames.add(block.name()))throw new Failure("duplicate uniform block: "+block.name());
                blocks.add(block);continue;
            }
            Matcher matcher=DECL.matcher(text);
            if(matcher.matches()) {
                String name=matcher.group(5);if(!names.add(name))throw new Failure("duplicate global declaration: "+name);
                int count;Integer location=null;
                try {
                    count=matcher.group(6)==null?1:Integer.parseInt(matcher.group(6));
                    if(matcher.group(1)!=null)location=Integer.parseInt(matcher.group(1));
                } catch(NumberFormatException e){throw new Failure("array bound or input location out of range");}
                if(count<1||count>256)throw new Failure("uniform array bound unsupported");
                result.add(new Declaration(matcher.group(2),matcher.group(3),matcher.group(4),name,count,matcher.group(6)!=null,location,matcher.group(7),segment.start(),segment.end()));
            } else if(GlUniformBlocks.word(text,"uniform")||GlUniformBlocks.word(text,"in")||GlUniformBlocks.word(text,"out"))
                throw new Failure("unsupported global declaration layout/shape: "+text);
        }
        return new StageDeclarations(List.copyOf(result),List.copyOf(blocks));
    }
    private static String translate(String source,StageDeclarations stage,String prefix,Map<String,Integer> varyings,
                                    List<GlShaderProgramStore.Input> inputs,boolean vertex,Map<String,Integer> descriptors) {
        StringBuilder result=new StringBuilder();int cursor=0,output=0;
        for(var d:stage.ordinary()) {
            result.append(source,cursor,d.start);cursor=d.end;
            if(d.storage.equals("uniform"))continue;
            int location;
            if(vertex&&d.storage.equals("in"))location=inputs.stream().filter(x->x.name().equals(d.name)).findFirst().orElseThrow().location();
            else if((vertex&&d.storage.equals("out"))||(!vertex&&d.storage.equals("in")))location=varyings.get(d.name);
            else {location=output;output+=locationWidth(d);}
            result.append("layout(location=").append(location).append(") ");
            if(d.qualifier!=null)result.append(d.qualifier).append(' ');
            result.append(d.storage).append(' ').append(d.type).append(' ').append(d.name);
            if(d.array)result.append('[').append(d.count).append(']');result.append(';');
        }
        result.append(source,cursor,source.length());
        String translated=result.toString();
        // Ordinary declarations have already changed offsets; replace block source by exact segment text.
        for(var b:stage.blocks()) {
            String original=source.substring(b.start(),b.end());
            translated=translated.replace(original,b.vulkan(descriptors.get(b.name())));
        }
        String body=translated.replaceAll("(?m)^\\s*#version[^\\n]*","").replaceAll("(?m)^\\s*#line[^\\n]*","");
        body=body.replaceAll("\\bgl_VertexID\\b","gl_VertexIndex").replaceAll("\\bgl_InstanceID\\b","gl_InstanceIndex");
        if(vertex) {
            Matcher main=Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void\\s*)?\\)\\s*\\{").matcher(body);
            if(!main.find())throw new Failure("unsupported vertex main signature");
            body=body.substring(0,main.end())+"\ngl_PointSize=1.0;\n"+body.substring(main.end());
        }
        return "#version 450\n"+prefix+body;
    }
    private static int align(int value,int alignment) {return (value+alignment-1)/alignment*alignment;}
    private static int dimension(String type) {return type.matches("mat[234]")?type.charAt(3)-'0':0;}
    private static int components(String type) {
        int dimension=dimension(type);if(dimension>0)return dimension*dimension;
        if(type.matches("[biu]?vec[234]"))return type.charAt(type.length()-1)-'0';
        if(Set.of("float","int","uint","bool","sampler2D").contains(type))return 1;
        throw new Failure("unsupported uniform/interface type: "+type);
    }
    private static boolean integer(String type) {return type.equals("int")||type.equals("uint")||type.equals("bool")||type.startsWith("ivec")||type.startsWith("uvec")||type.startsWith("bvec");}
    private static int alignment(String type) {int dim=dimension(type),n=components(type);return dim>0||n>=3?16:n==2?8:4;}
    private static int locationWidth(Declaration d) {return (d.type.matches("mat[234](?:x[234])?")?d.type.charAt(3)-'0':1)*d.count;}
    private static double[] defaults(Declaration declaration) {
        int n=components(declaration.type)*declaration.count;
        if(declaration.initial==null)return new double[n];
        double[] parsed=new ConstantExpression(declaration.initial).parse();
        int dim=dimension(declaration.type);
        if(dim>0&&parsed.length==1) {double[] matrix=new double[n];for(int i=0;i<dim;i++)matrix[i*dim+i]=parsed[0];return matrix;}
        if(parsed.length==1&&n>1) {double[] value=new double[n];Arrays.fill(value,parsed[0]);return value;}
        if(parsed.length!=n)throw new Failure("initializer component mismatch: "+declaration.name);
        return parsed;
    }
    /** Constant constructor/arithmetic evaluator. Unsupported expressions fail linking instead of inventing defaults. */
    private static final class ConstantExpression {
        final String text;int index;
        ConstantExpression(String text) {this.text=text;}
        double[] parse() {double[] value=expression();space();if(index!=text.length())throw new Failure("unsupported initializer: "+text);return value;}
        void space(){while(index<text.length()&&Character.isWhitespace(text.charAt(index)))index++;}
        boolean take(char c){space();if(index<text.length()&&text.charAt(index)==c){index++;return true;}return false;}
        double[] expression(){double[] left=term();for(;;){if(take('+'))left=op(left,term(),'+');else if(take('-'))left=op(left,term(),'-');else return left;}}
        double[] term(){double[] left=factor();for(;;){if(take('*'))left=op(left,factor(),'*');else if(take('/'))left=op(left,factor(),'/');else return left;}}
        double[] factor(){space();if(take('-')){double[] v=factor();for(int i=0;i<v.length;i++)v[i]=-v[i];return v;}if(take('+'))return factor();
            if(take('(')){double[] v=expression();if(!take(')'))throw new Failure("initializer parenthesis");return v;}
            space();if(index<text.length()&&Character.isLetter(text.charAt(index))){int start=index;while(index<text.length()&&Character.isLetterOrDigit(text.charAt(index)))index++;String name=text.substring(start,index);
                if(name.equals("true"))return new double[]{1};if(name.equals("false"))return new double[]{0};
                if(!take('('))throw new Failure("unsupported initializer identifier "+name);
                List<Double> values=new ArrayList<>();do{for(double v:expression())values.add(v);}while(take(','));if(!take(')'))throw new Failure("initializer constructor");
                int components=components(name);if(values.size()==1&&components>1){double[] v=new double[components];if(dimension(name)>0){int dim=dimension(name);for(int i=0;i<dim;i++)v[i*dim+i]=values.get(0);}else Arrays.fill(v,values.get(0));return v;}
                return values.stream().mapToDouble(Double::doubleValue).toArray();}
            Matcher number=Pattern.compile("(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?[fFuU]?").matcher(text);number.region(index,text.length());if(!number.lookingAt())throw new Failure("unsupported initializer "+text);
            String raw=number.group();index=number.end();return new double[]{Double.parseDouble(raw.replaceAll("[fFuU]$",""))};}
        double[] op(double[] a,double[] b,char op){int n=Math.max(a.length,b.length);if(a.length!=b.length&&a.length!=1&&b.length!=1)throw new Failure("initializer arithmetic size mismatch");double[] r=new double[n];for(int i=0;i<n;i++){double x=a[a.length==1?0:i],y=b[b.length==1?0:i];r[i]=switch(op){case '+'->x+y;case '-'->x-y;case '*'->x*y;default->x/y;};}return r;}
    }
    @Override public void close(){if(compiler!=0){shaderc_compiler_release(compiler);compiler=0;}}
}
