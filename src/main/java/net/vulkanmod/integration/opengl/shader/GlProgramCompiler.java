package net.vulkanmod.integration.opengl.shader;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

/** Audited GLSL front end plus real shaderc compilation. New reflection path is not runtime validated yet. */
final class GlProgramCompiler implements AutoCloseable {
    static final class Failure extends GlUniformBlocks.Failure { Failure(String message) {super(message);} }
    record Uniform(String name,String type,int count,int offset,int stride,int components,int dimension,
                   boolean integer,boolean sampler,double[] defaults,boolean array,int columns,int rows,int matrixStride,
                   boolean rowMajor,int glType,int stages,int[] defaultBits) {
        Uniform { defaults=defaults.clone();defaultBits=defaultBits.clone(); }
        @Override public double[] defaults(){return defaults.clone();}
        @Override public int[] defaultBits(){return defaultBits.clone();}
        public long[] initialBits(){long[] bits=new long[defaultBits.length];for(int i=0;i<bits.length;i++)bits[i]=Integer.toUnsignedLong(defaultBits[i]);return bits;}
        public int arrayStride(){return array?stride:0;}
    }
    static final int VERTEX=0x8B31,GEOMETRY=0x8DD9,FRAGMENT=0x8B30;
    /** {@code geometry} and {@code geometryLayout} are null without a geometry shader. */
    record Linked(byte[] vertex,byte[] geometry,byte[] fragment,LinkedHashMap<String,Uniform> uniforms,int size,
                  List<GlShaderProgramStore.Input> inputs,List<GlShaderProgramStore.Sampler> samplers,
                  List<GlShaderProgramStore.UniformBlock> blocks,List<Integer> blockBindings,
                  List<GlShaderProgramStore.FragmentOutput> fragmentOutputs,String log,GlProgramReflection.Result reflection,
                  GlFeedbackLayout feedback,GlGeometryLayout geometryLayout,Map<Integer,UniformSlot> explicitUniforms) {
        Linked(byte[] vertex,byte[] fragment,LinkedHashMap<String,Uniform> uniforms,int size,
                  List<GlShaderProgramStore.Input> inputs,List<GlShaderProgramStore.Sampler> samplers,
                  List<GlShaderProgramStore.UniformBlock> blocks,List<Integer> blockBindings,
                  List<GlShaderProgramStore.FragmentOutput> fragmentOutputs,String log,GlProgramReflection.Result reflection,
                  GlFeedbackLayout feedback) {
            this(vertex,null,fragment,uniforms,size,inputs,samplers,blocks,blockBindings,fragmentOutputs,log,reflection,feedback,null,Map.of());
        }
    }
    /** What an explicit uniform location stands for; the uniform may turn out to be inactive. */
    record UniformSlot(String name,int element) { }
    /** {@code perVertex}: a geometry input's vertex dimension as written ("" when unsized), which count/array leave out; else null. */
    private record Declaration(String qualifier,String storage,String type,String name,int count,boolean array,Integer location,Integer index,String initial,int start,int end,String perVertex,int width,int components,Integer binding) {
        /** What decides interpolation; centroid and invariance may differ between stages. */
        String interpolation(){return qualifier==null?"":GlProgramCompiler.interpolation(qualifier);}
    }
    /** An in/out interface block. {@code width}: locations it occupies; {@code body}: its text without the layout qualifier. */
    private record InterfaceBlock(String storage,String name,List<InterfaceMember> members,String instance,int width,int components,String body,int start,int end) {
        /** Key in the location maps; no plain variable can be called this. */
        String key(){return name+"{}";}
    }
    private record InterfaceMember(String qualifier,String type,String name,int count,boolean array) { }
    /** One layout qualifier of a global: location, a fragment output's dual-source index, or a sampler's texture unit. */
    private static final Pattern LAYOUT_PART=Pattern.compile("(location|index|binding)\\s*=\\s*(\\d+)");
    private static final Pattern PROTOTYPE=Pattern.compile("(?:(?:highp|mediump|lowp|precise)\\s+)*[A-Za-z_]\\w*\\s+[A-Za-z_]\\w*\\s*\\([^;{}]*\\)\\s*;",Pattern.DOTALL);
    private static final Pattern DECL=Pattern.compile("(?m)^[ \\t]*(?:layout\\s*\\(\\s*([^)]*?)\\s*\\)\\s*)?((?:(?:invariant|centroid|flat|noperspective)\\s+)*)(uniform|in|out)\\s+(\\w+)\\s+(\\w+)\\s*(?:\\[\\s*(\\d*)\\s*])?\\s*(?:=\\s*([^;]+))?;");
    private static final Pattern FRAG_COORD_INPUT = Pattern.compile("in\\s+vec4\\s+gl_FragCoord\\s*;");
    private static final Pattern GEOMETRY_LAYOUT=Pattern.compile("layout\\s*\\(([^()]*)\\)\\s*(in|out)\\s*;");
    private static final Pattern INTERFACE_BLOCK=Pattern.compile("(layout\\s*\\([^()]*\\)\\s*)?((?:(?:flat|smooth|noperspective|centroid)\\s+)*)(in|out)\\s+(\\w+)\\s*\\{(.*)}\\s*(?:(\\w+)\\s*(\\[\\s*\\d*\\s*])?)?\\s*;",Pattern.DOTALL);
    private static final Pattern INTERFACE_MEMBER=Pattern.compile("((?:(?:flat|smooth|noperspective|centroid|highp|mediump|lowp|in|out)\\s+)*)(\\w+)\\s*(?:\\[\\s*(\\d+)\\s*]\\s*|\\s)(.+)",Pattern.DOTALL);
    private static final Pattern DECLARATOR=Pattern.compile("\\s*([A-Za-z_]\\w*)\\s*(?:\\[\\s*(\\d+)\\s*])?\\s*");
    private static final Pattern PER_VERTEX=Pattern.compile("(in|out)\\s+gl_PerVertex\\s*\\{(.*)}\\s*(?:\\w+\\s*(?:\\[\\s*\\d*\\s*])?)?\\s*;",Pattern.DOTALL);
    private static final Pattern LEGACY_VERSION = Pattern.compile("(?m)^\\h*#\\h*version\\h+[123]\\d\\d\\b");
    private static final Pattern DERIVATIVE_REQUIRED = Pattern.compile(
            "(?m)^\\h*#\\h*extension\\h+GL_ARB_derivative_control\\h*:\\h*require\\b");
    private static final Pattern DERIVATIVE_TEST = Pattern.compile(
            "(?m)^\\h*#\\h*(?:if|ifdef|ifndef|elif)\\b(?:[^\\r\\n]*\\\\\\R)*[^\\r\\n]*");
    private static final Pattern DERIVATIVE_MACRO = Pattern.compile("\\bGL_ARB_derivative_control\\b");
    private long compiler;
    private String lastLog="";
    record Validation(String source,String log,int upgradedFrom) { }
    GlProgramCompiler() { }
    private long compiler() {
        if(compiler==0) {compiler=shaderc_compiler_initialize();if(compiler==0)throw new Failure("shaderc compiler unavailable");}
        return compiler;
    }
    private static final Pattern LEGACY_DESKTOP = Pattern.compile("(?m)^\\h*#\\h*version\\h+(1[1-4]0)\\b(?:\\h+core\\b)?");
    private static final Pattern ANY_VERSION = Pattern.compile("(?m)^\\h*#\\h*version\\b");
    /** Compatibility-profile shaders that stay within the core language work as core ones. */
    private static final Pattern COMPATIBILITY = Pattern.compile("(?m)^(\\h*#\\h*version\\h+\\d+\\h+)compatibility\\b");
    Validation validate(int type,String source) {
        source = COMPATIBILITY.matcher(source).replaceFirst("$1core");
        if (!ANY_VERSION.matcher(source).find()) source = "#version 110\n" + source; // GL's default
        // shaderc enforces the SPIR-V version floor even during preprocessing.
        if (LEGACY_DESKTOP.matcher(source).find()) {
            String stripped;
            try { stripped = net.vulkanmod.vulkan.shader.parser.GlslComments.strip(source); }
            catch (IllegalArgumentException e) { throw new Failure(e.getMessage()); }
            Matcher legacy = LEGACY_DESKTOP.matcher(stripped);
            if (legacy.find()) {
                String upgraded = stripped.substring(0, legacy.start(1)) + "330 core"
                        + stripped.substring(legacy.end()).replaceAll("\\b__VERSION__\\b", legacy.group(1));
                return validateVersion(type, upgraded, Integer.parseInt(legacy.group(1)), "Legacy GLSL translated to GLSL330 for OpenGL SPIR-V\n");
            }
        }
        try {return validateVersion(type,source,0,"");}
        catch(GlUniformBlocks.Failure original) {
            // OpenGL SPIR-V ingestion has a >=330 version floor. This is a recorded compatibility policy,
            // not a claim that all GLSL150 and GLSL330 semantics are interchangeable.
            if(!Pattern.compile("(?m)^\\s*#version\\s+150\\b").matcher(source).find()
                    || !(original.getMessage().contains("330") || original.getMessage().contains("version 150"))) throw original;
            String raised=source.replaceFirst("(?m)^\\s*#version\\s+150\\b[^\\n]*", "#version 330 core");
            return validateVersion(type,raised,150,"GLSL150 OpenGL-SPIR-V version-floor retry as GLSL330; original diagnostic: "+original.getMessage()+"\n");
        }
    }
    private static final Pattern EXPLICIT_LOCATION=Pattern.compile("(?m)^\\s*#\\s*extension\\s+GL_ARB_explicit_attrib_location\\s*:\\s*(?:require|enable|warn)");
    private static final Pattern UNIFORM_LOCATION=Pattern.compile("(?m)^\\s*#\\s*extension\\s+GL_ARB_explicit_uniform_location\\s*:\\s*(?:require|enable|warn)");
    /** A diagnostic about a line of the source, as opposed to one about the finished module. */
    private static final Pattern ERROR_LINE=Pattern.compile("\\.glsl:\\d+: error");
    private Validation validateVersion(int type,String source,int upgradedFrom,String policy) {
        // shaderc defines the extension macro even where its GLSL 3.x front end rejects
        // the fine/coarse overloads. Let optional guards select the author's fallback.
        if (type == 0x8B30 && source.contains("GL_ARB_derivative_control")) {
            if (LEGACY_VERSION.matcher(source).find() && !DERIVATIVE_REQUIRED.matcher(source).find()) {
                source = DERIVATIVE_TEST.matcher(source).replaceAll(line -> Matcher.quoteReplacement(
                        DERIVATIVE_MACRO.matcher(line.group()).replaceAll("VULKANMOD_UNAVAILABLE_DERIVATIVE_CONTROL")));
            }
        }
        long options=options(false);
        try {
            long result=run(compiler(),source,kind(type),"generic-stage.glsl",options,true);
            String preprocessed,preprocessLog;
            try {check(result,"OpenGL preprocess");preprocessLog=shaderc_result_get_error_message(result);ByteBuffer bytes=shaderc_result_get_bytes(result);byte[] copy=new byte[bytes.remaining()];bytes.get(copy);preprocessed=new String(copy,StandardCharsets.UTF_8);}
            finally {if(result!=0)shaderc_result_release(result);}
            preprocessed = LegacyGlsl.translate(preprocessed, type == 0x8B31);
            preprocessed=GlslNormalizer.prepare(preprocessed,type);
            String normalized=GlslNormalizer.normalize(preprocessed,type);
            var audited=declarations(normalized,type);
            for(var d:audited.ordinary())if(d.location!=null) {
                boolean fragmentOutput=type==0x8B30&&d.storage.equals("out");
                if(d.storage.equals("uniform")) {
                    Matcher version=Pattern.compile("(?m)^\\s*#version\\s+(\\d+)").matcher(preprocessed);
                    if((!version.find()||Integer.parseInt(version.group(1))<430)&&!UNIFORM_LOCATION.matcher(preprocessed).find())
                        throw new Failure("explicit uniform locations require GLSL 430 or GL_ARB_explicit_uniform_location: "+glName(d.name));
                }
                if(d.index!=null&&(!fragmentOutput||d.index>1))throw new Failure("layout index is 0 or 1 and only on fragment outputs: "+d.name);
                if(fragmentOutput) {
                    Matcher version=Pattern.compile("(?m)^\\s*#version\\s+(\\d+)").matcher(preprocessed);
                    if(!EXPLICIT_LOCATION.matcher(preprocessed).find()&&(upgradedFrom!=0||!version.find()||Integer.parseInt(version.group(1))<330))
                        throw new Failure("fragment output explicit location requires GLSL 330 or later");
                }
            }
            String log;
            try {compile(preprocessed,type,false);log=lastLog;}
            catch(Failure failure) {
                // Another shader object of the same stage may define what this one only declares: linking decides.
                if(ERROR_LINE.matcher(failure.getMessage()).find()
                        ||!failure.getMessage().contains("No function definition")&&!failure.getMessage().contains("Missing entry point"))throw failure;
                log="";
            }
            return new Validation(normalized,policy+preprocessLog+log,upgradedFrom);
        } finally {shaderc_compile_options_release(options);}
    }
    private static int kind(int type) {return type==VERTEX?shaderc_glsl_vertex_shader:type==GEOMETRY?shaderc_glsl_geometry_shader:shaderc_glsl_fragment_shader;}
    private long options(boolean vulkan) {
        long options=shaderc_compile_options_initialize();if(options==0)throw new Failure("shaderc options unavailable");
        shaderc_compile_options_set_target_env(options,vulkan?shaderc_target_env_vulkan:shaderc_target_env_opengl,
                vulkan?((1<<22)|(2<<12)):shaderc_env_version_opengl_4_5);
        shaderc_compile_options_set_auto_map_locations(options,true);
        shaderc_compile_options_set_auto_bind_uniforms(options,true);
        return options;
    }
    /** LWJGL's String overloads copy the source to the 64 KiB thread stack, which large shaders exceed. */
    static long run(long compiler,String source,int kind,String file,long options,boolean preprocess) {
        ByteBuffer text=org.lwjgl.system.MemoryUtil.memUTF8(source,false);
        try(var stack=org.lwjgl.system.MemoryStack.stackPush()) {
            ByteBuffer name=stack.UTF8(file),main=stack.UTF8("main");
            return preprocess?shaderc_compile_into_preprocessed_text(compiler,text,kind,name,main,options)
                    :shaderc_compile_into_spv(compiler,text,kind,name,main,options);
        } finally {org.lwjgl.system.MemoryUtil.memFree(text);}
    }
    private byte[] compile(String source,int type,boolean vulkan) { return compile(source,type,vulkan,false); }
    private byte[] compile(String source,int type,boolean vulkan,boolean optimize) {
        long options=options(vulkan),result=0;
        if(optimize)shaderc_compile_options_set_optimization_level(options,shaderc_optimization_level_performance);
        try {
            result=run(compiler(),source,kind(type),vulkan?"generic-linked.glsl":"generic-validation.glsl",options,false);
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
    private static String glName(String name){return GlslNormalizer.glName(name);}
    private static List<GlShaderProgramStore.Input> allocateInputs(List<Declaration> declarations,
            List<GlShaderProgramStore.Input> provisional,Set<Integer> active,Map<String,Integer> bindings) {
        List<Declaration> inputs=declarations.stream().filter(d->d.storage.equals("in")).toList();
        Map<String,Integer> assigned=new HashMap<>();boolean[] used=new boolean[GlShaderProgramStore.MAX_VERTEX_ATTRIBS];
        for(int priority=0;priority<3;priority++)for(int i=0;i<inputs.size();i++) {
            var d=inputs.get(i);if(!active.contains(provisional.get(i).location()))continue;
            int mode=d.location!=null?0:bindings.containsKey(glName(d.name))?1:2;if(mode!=priority)continue;
            int width=locationWidth(d),location=mode==0?d.location:mode==1?bindings.get(glName(d.name)):0;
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
    /** One stage of the program being linked; {@code bit} is its VkShaderStageFlagBits value. */
    private static final class Stage {
        final int type,bit;final String source;final StageDeclarations declared;final Map<String,GlProgramReflection.Initial> initial;
        byte[] layout,code;String structs="";
        Map<Integer,GlProgramReflection.NativeBlock> blocks;Map<Integer,Integer> activeCounts;
        Stage(int type,String source,byte[] openGl) {
            this.type=type;this.source=source;bit=type==VERTEX?1:type==GEOMETRY?8:16;
            declared=declarations(source,type);initial=GlProgramReflection.initializers(openGl);
        }
        List<Declaration> ordinary(){return declared.ordinary();}
        /** Whether a global appears anywhere besides its declaration. */
        boolean uses(String name) {
            Matcher use=Pattern.compile("\\b"+name+"\\b").matcher(source);return use.find()&&use.find();
        }
        String label(){return type==VERTEX?"vertex":type==GEOMETRY?"geometry":"fragment";}
    }
    private Stage stage(int type,String source) {
        source=plainBuiltins(source);
        // Real unoptimized OpenGL artifacts retain GLSL initializer constant bits. Never evaluate GLSL arithmetic in Java.
        return new Stage(type,source,compile(source,type,false));
    }
    /** Drops gl_PerVertex redeclarations: they may leave out members the translation writes. A clip distance size is kept. */
    private static String plainBuiltins(String source) {
        if(!GlUniformBlocks.word(source,"gl_PerVertex"))return source;
        StringBuilder result=new StringBuilder();int cursor=0;
        for(var segment:GlUniformBlocks.segments(source)) {
            Matcher block=PER_VERTEX.matcher(segment.text());
            if(!block.matches())continue;
            result.append(source,cursor,segment.start());cursor=segment.end();
            Matcher clip=CLIP_SIZE.matcher(block.group(2));
            if(block.group(1).equals("out")&&clip.find())result.append("out float gl_ClipDistance[").append(clip.group(1)).append("];");
        }
        return result.append(source,cursor,source.length()).toString();
    }
    Linked link(String vertex,String fragment,Map<String,Integer> attributeBindings,Map<String,Integer> fragmentBindings) {
        return link(vertex,null,fragment,attributeBindings,fragmentBindings,Map.of(),List.of(),GlFeedbackLayout.INTERLEAVED_ATTRIBS);
    }
    /**
     * {@code geometry}: null without a geometry shader. {@code fragmentIndices}: dual-source index per
     * BindFragDataLocationIndexed name (absent = 0). {@code feedbackNames}: transform feedback varyings in capture order.
     */
    Linked link(String vertex,String geometry,String fragment,Map<String,Integer> attributeBindings,Map<String,Integer> fragmentBindings,
                Map<String,Integer> fragmentIndices,List<String> feedbackNames,int feedbackMode) {
        Stage vs=stage(VERTEX,vertex),gs=geometry==null?null:stage(GEOMETRY,geometry),fs=stage(FRAGMENT,fragment);
        List<Stage> stages=gs==null?List.of(vs,fs):List.of(vs,gs,fs);
        Stage last=gs==null?vs:gs; // Its outputs are rasterized and captured.
        var vd=vs.ordinary();var fd=fs.ordinary();
        LinkedHashMap<String,GlUniformBlocks.Block> mergedBlocks=new LinkedHashMap<>();
        int stageLimit=net.vulkanmod.gl.GlBufferLimits.MAX_STAGE_UNIFORM_BLOCKS,blockUses=0;
        for(var stage:stages) {
            if(stage.declared.blocks().size()>stageLimit)throw new Failure("uniform blocks exceed per-stage bound "+stageLimit);
            blockUses+=stage.declared.blocks().size();
            for(var b:stage.declared.blocks()) {
                var prior=mergedBlocks.putIfAbsent(b.name(),b);
                if(prior!=null) {
                    if(!prior.sameLayout(b)||(prior.instance()==null)!=(b.instance()==null))throw new Failure("uniform block stage layout mismatch: "+b.name());
                    if(prior.initialBinding()!=null&&b.initialBinding()!=null&&!prior.initialBinding().equals(b.initialBinding()))
                        throw new Failure("uniform block stage binding mismatch: "+b.name());
                    // A binding qualifier on any stage supplies the linked program's initial GL binding.
                    if(prior.initialBinding()==null&&b.initialBinding()!=null)mergedBlocks.put(b.name(),b);
                }
            }
        }
        int combinedLimit=net.vulkanmod.gl.GlBufferLimits.MAX_COMBINED_UNIFORM_BLOCKS;
        if(mergedBlocks.size()>combinedLimit)throw new Failure("uniform blocks exceed aggregate bound "+combinedLimit);
        if(blockUses>combinedLimit)throw new Failure("combined shader-stage uniform block uses exceed bound "+combinedLimit);
        if(mergedBlocks.containsKey("GenericUniforms"))throw new Failure("uniform block name GenericUniforms is reserved by compatibility packing");
        LinkedHashMap<String,Declaration> merged=new LinkedHashMap<>();Map<String,int[]> initialized=new HashMap<>();
        Map<String,Integer> requested=new HashMap<>();Map<Integer,UniformSlot> explicitUniforms=new HashMap<>();
        for(var stage:stages)for(var d:stage.ordinary())if(d.storage.equals("uniform")) {
            var prior=merged.putIfAbsent(d.name,d);
            if(prior!=null && (!canonicalType(prior.type).equals(canonicalType(d.type))||prior.count!=d.count||prior.array!=d.array))throw new Failure("uniform stage type mismatch: "+d.name);
            if(d.initial!=null) {
                var value=stage.initial.get(d.name);
                if(value==null||!value.initialized())throw new Failure("native initializer was not emitted for "+d.name);
                int[] other=initialized.putIfAbsent(d.name,value.bits());
                if(other!=null&&!Arrays.equals(other,value.bits()))throw new Failure("native uniform initializer mismatch: "+d.name);
            }
            if(prior!=null&&prior.initial==null&&d.initial!=null)merged.put(d.name,d);
            if(d.location!=null) {
                Integer other=requested.putIfAbsent(d.name,d.location);
                if(other!=null&&!other.equals(d.location))throw new Failure("uniform stage location mismatch: "+glName(d.name));
            }
        }
        Map<String,Integer> vertexOutputs=outputLocations(vs),lastOutputs=gs==null?vertexOutputs:outputLocations(gs);
        if(gs!=null)checkInterface(vs,gs);
        checkInterface(last,fs);
        var fragmentInputs=inputLocations(fs,last,lastOutputs);
        // Everything a program is asked about carries its GL name; generated source uses the declared identifier.
        LinkedHashMap<String,Uniform> uniforms=new LinkedHashMap<>();
        List<GlShaderProgramStore.Sampler> samplers=new ArrayList<>();
        var structs=uniformStructs(stages,merged.values());
        int size=0;StringBuilder samplerDeclarations=new StringBuilder();
        StringBuilder block=new StringBuilder("layout(std140,set=0,binding=0) uniform GenericUniforms {\n");
        for(var d:merged.values()) {
            GlSamplerType samplerType=GlSamplerType.fromGlsl(d.type);
            boolean sampler=samplerType!=null;String name=glName(d.name);
            if(d.type.matches("[iu]?sampler.*")&&!sampler)throw new Failure("unsupported sampler type "+d.type);
            if(sampler) {
                if(d.array)throw new Failure("sampler array was not split up: "+name);
                int slot=samplers.size();samplers.add(new GlShaderProgramStore.Sampler(slot+1,slot,name,samplerType,null,0));
                samplerDeclarations.append("layout(set=0,binding=").append(slot+1).append(") uniform ").append(samplerType.nativeType().glsl()).append(' ').append(d.name).append(";\n");
                // Elements of an array make up one uniform.
                String base=GlShaderProgramStore.Sampler.arrayName(name);int element=GlShaderProgramStore.Sampler.arrayElement(name);
                boolean array=element>=0;var prior=uniforms.get(base);
                int count=Math.max(element+1,prior==null?1:prior.count());
                int[] units=prior==null?new int[count]:Arrays.copyOf(prior.defaultBits(),count);
                if(requested.containsKey(d.name))reserve(explicitUniforms,requested.get(d.name),base,Math.max(0,element),1);
                // The binding of a sampler array is that of its first element.
                if(d.binding!=null)units[Math.max(0,element)]=d.binding+Math.max(0,element);
                uniforms.put(base,new Uniform(base,d.type,count,0,4,1,0,true,true,new double[count],array,0,1,0,false,GlProgramReflection.glType(d.type),0,units));
                continue;
            }
            List<GlUniformBlocks.Member> leaves=new ArrayList<>(),placed=new ArrayList<>();
            int end;
            if(structs.containsKey(d.type)) {
                if(d.initial!=null)throw new Failure("initializers of struct uniforms are unsupported: "+name);
                end=GlUniformBlocks.place(d.type,d.name,d.count,d.array,size,structs,leaves,placed);
            } else {
                int cols=columns(d.type),components=components(d.type),alignment=alignment(d.type),stride=cols>0?cols*16:components*4;
                if(d.array) {alignment=Math.max(16,alignment);stride=align(stride,16);}
                int offset=align(size,alignment);
                leaves.add(new GlUniformBlocks.Member(d.type,d.name,d.count,d.array,offset,stride,false));placed=leaves;end=offset+stride*d.count;
            }
            Integer location=requested.get(d.name);
            for(var leaf:leaves) {
                if(location!=null){reserve(explicitUniforms,location,glName(leaf.name()),0,leaf.count());location+=leaf.count();}
                int cols=columns(leaf.type()),rows=rows(leaf.type());String leafName=glName(leaf.name());
                int[] initial=structs.containsKey(d.type)?new int[components(leaf.type())*leaf.count()]:nativeDefaults(d,stages);
                uniforms.put(leafName,new Uniform(leafName,leaf.type(),leaf.count(),leaf.offset(),leaf.stride(),components(leaf.type()),dimension(leaf.type()),
                        integer(leaf.type()),false,decodeDefaults(leaf.type(),initial),leaf.array(),cols,rows,cols>0?16:0,false,GlProgramReflection.glType(leaf.type()),0,initial));
            }
            block.append("layout(offset=").append(placed.get(0).offset()).append(") ").append(d.type).append(' ').append(d.name);
            if(d.array)block.append('[').append(d.count).append(']');
            block.append(";\n");size=end;
            if(size>65536)throw new Failure("generic uniform block exceeds audited 64KiB bound");
        }
        size=align(size,16);block.append("};\n");
        List<GlShaderProgramStore.Input> inputs=new ArrayList<>();int location=0;
        for(var d:vd)if(d.storage.equals("in")) {
            if(!d.type.matches("(?:float|int|uint|[iu]?vec[234]|mat[234](?:x[234])?)"))
                throw new Failure("unsupported vertex input type: "+d.type);
            inputs.add(new GlShaderProgramStore.Input(location,d.name,d.type,d.count,d.array));location+=locationWidth(d);
        }
        String prefix=(size>0?block.toString():"")+samplerDeclarations;
        List<GlShaderProgramStore.UniformBlock> blocks=new ArrayList<>();List<Integer> blockBindings=new ArrayList<>();
        Map<String,Integer> descriptors=new LinkedHashMap<>();
        for(var b:mergedBlocks.values()) {
            int index=blocks.size(),binding=samplers.size()+1+index;descriptors.put(b.name(),binding);
            List<GlShaderProgramStore.UniformBlockMember> members=b.members().stream().map(m->
                    new GlShaderProgramStore.UniformBlockMember(glName(m.name()),m.type(),m.count(),m.array(),m.offset(),m.stride())).toList();
            blocks.add(new GlShaderProgramStore.UniformBlock(index,glName(b.name()),b.size(),binding,members));
            blockBindings.add(b.initialBinding()==null?0:b.initialBinding());
        }
        String probe=translate(vs,prefix,inputLocations(inputs),vertexOutputs,null,descriptors,gs==null,null,0);
        Set<Integer> active=activeInputLocations(compile(probe,VERTEX,true,true));
        List<GlShaderProgramStore.Input> activeInputs=allocateInputs(vd,inputs,active,attributeBindings);
        List<GlShaderProgramStore.Input> translatedInputs=new ArrayList<>(activeInputs);
        int unusedLocation=GlShaderProgramStore.MAX_VERTEX_ATTRIBS;
        for(var input:inputs)if(!active.contains(input.location())) {
            translatedInputs.add(new GlShaderProgramStore.Input(unusedLocation,input.name(),input.type(),input.count(),input.array()));
            unusedLocation+=input.locationWidth();
        }
        Feedback feedback=feedbackNames.isEmpty()?null:feedback(last,feedbackNames,feedbackMode,outputWidth(last));
        int clipDistances=gs==null||!CLIP_OUTPUT.matcher(vs.source).find()?0:clipCount(vs.source,VERTEX);
        String vertexSource=translate(vs,prefix,inputLocations(translatedInputs),vertexOutputs,null,descriptors,gs==null,gs==null?feedback:null,0);
        String geometrySource=null;GlGeometryLayout geometryLayout=null;
        if(gs!=null) {
            geometryLayout=gs.declared.geometry();
            geometryLimits(gs,geometryLayout,feedback);
            geometrySource=translate(gs,prefix,inputLocations(gs,vs,vertexOutputs),lastOutputs,null,descriptors,true,feedback,clipDistances);
        }
        Map<String,Integer> probeOutputLocations=new LinkedHashMap<>();int probeLocation=0;
        for(var declaration:fd)if(declaration.storage.equals("out")) {
            if(!declaration.type.matches("(?:float|int|uint|[iu]?vec[234])"))
                throw new Failure("unsupported fragment output type: "+declaration.type);
            probeOutputLocations.put(declaration.name,probeLocation);probeLocation+=declaration.count;
        }
        String outputProbe=translate(fs,prefix,fragmentInputs,probeOutputLocations,null,descriptors,false,null,0);
        Map<Integer,GlFragmentOutputReflection.Output> nativeOutputs=reflectOutputs(compile(outputProbe,0x8B30,true,true));
        List<GlShaderProgramStore.FragmentOutput> fragmentOutputs=allocateOutputs(fd,probeOutputLocations,nativeOutputs,fragmentBindings,fragmentIndices);
        Map<String,Integer> outputLocations=new LinkedHashMap<>(),outputIndices=new LinkedHashMap<>();
        for(var output:fragmentOutputs){outputLocations.put(output.name(),output.location());outputIndices.put(output.name(),output.index());}
        for(var declaration:fd)if(declaration.storage.equals("out")&&!outputLocations.containsKey(declaration.name)) {
            outputLocations.put(declaration.name,-1); // Preserve references as a private temporary, not an output.
        }
        String fragmentSource=translate(fs,prefix,fragmentInputs,outputLocations,outputIndices,descriptors,false,null,0);
        if(size>65536)throw new Failure("generic uniform block exceeds audited 64KiB bound");
        StringBuilder log=new StringBuilder();
        for(var stage:stages) {
            String translated=stage==vs?vertexSource:stage==gs?geometrySource:fragmentSource;
            stage.layout=compile(translated,stage.type,true,false);
            stage.code=compile(translated,stage.type,true,true);log.append(lastLog);
        }
        samplers=activeSamplers(samplers,uniforms,stages);
        fragmentOutputs=verifyFinalOutputs(fragmentOutputs,reflectOutputs(fs.code));
        var reflected=reflectLinked(uniforms,samplers,blocks,blockBindings,mergedBlocks,stages);
        activeInputs=activeInputs.stream().map(i->new GlShaderProgramStore.Input(i.location(),glName(i.name()),i.type(),i.count(),i.array())).toList();
        fragmentOutputs=fragmentOutputs.stream().map(o->new GlShaderProgramStore.FragmentOutput(o.location(),o.index(),glName(o.name()),o.type(),
                o.count(),o.array(),o.numericType(),o.components())).toList();
        return new Linked(vs.code,gs==null?null:gs.code,fs.code,uniforms,size,activeInputs,samplers,reflected.blocks,reflected.bindings,
                fragmentOutputs,log.toString(),reflected.reflection,feedback==null?GlFeedbackLayout.NONE:feedback.layout,geometryLayout,Map.copyOf(explicitUniforms));
    }
    private static void reserve(Map<Integer,UniformSlot> slots,int location,String name,int element,int count) {
        if(location<0||(long)location+count>GlShaderProgramStore.MAX_UNIFORM_LOCATIONS)throw new Failure("uniform location exceeds "+GlShaderProgramStore.MAX_UNIFORM_LOCATIONS+": "+name);
        for(int i=0;i<count;i++)
            if(slots.putIfAbsent(location+i,new UniformSlot(name,element+i))!=null)throw new Failure("uniform location "+(location+i)+" is used twice: "+name);
    }
    /**
     * Struct definitions reachable from the uniforms. Every stage gets the whole generic uniform block, so a stage that
     * lacks one of these definitions is given it, and one that has it must agree.
     */
    private static Map<String,GlUniformBlocks.StructType> uniformStructs(List<Stage> stages,Collection<Declaration> uniforms) {
        Map<String,GlUniformBlocks.StructType> all=new LinkedHashMap<>(),used=new LinkedHashMap<>();
        for(var stage:stages)for(var struct:stage.declared.structs().values())all.putIfAbsent(struct.name(),struct);
        Deque<String> pending=new ArrayDeque<>();for(var d:uniforms)if(all.containsKey(d.type))pending.add(d.type);
        Set<String> reached=new HashSet<>();
        while(!pending.isEmpty()) {
            String name=pending.pop();if(!reached.add(name))continue;
            for(var other:all.values())if(GlUniformBlocks.word(all.get(name).body(),other.name()))pending.add(other.name());
        }
        for(var struct:all.values())if(reached.contains(struct.name()))used.put(struct.name(),struct);
        for(var stage:stages) {
            StringBuilder text=new StringBuilder();
            // Definitions only refer to earlier ones, and those a stage lacks come from one stage in its order.
            for(var struct:used.values()) {
                var own=stage.declared.structs().get(struct.name());
                if(own!=null&&!own.sameAs(struct))throw new Failure("uniform stage struct mismatch: "+struct.name());
                text.append(struct.text());
            }
            for(var struct:stage.declared.structs().values())if(!used.containsKey(struct.name()))text.append(struct.text());
            stage.structs=text.toString();
        }
        return used;
    }
    private static Map<String,Integer> inputLocations(List<GlShaderProgramStore.Input> inputs) {
        Map<String,Integer> result=new HashMap<>();for(var input:inputs)result.put(input.name(),input.location());return result;
    }
    /** Locations of the varyings a stage writes: those it asks for, then the others after them. */
    private static Map<String,Integer> outputLocations(Stage stage) {
        Map<String,Integer> result=new LinkedHashMap<>();int location=explicitEnd(stage);
        for(var d:stage.ordinary())if(d.storage.equals("out")) {
            if(d.location!=null){result.put(d.name,d.location);continue;}
            result.put(d.name,location);location+=locationWidth(d);
        }
        for(var b:stage.declared.interfaces())if(b.storage.equals("out")){result.put(b.key(),location);location+=b.width;}
        return result;
    }
    private static int explicitEnd(Stage stage) {
        return stage.ordinary().stream().filter(d->d.storage.equals("out")&&d.location!=null).mapToInt(d->d.location+locationWidth(d)).max().orElse(0);
    }
    /** The varying an input reads: the one at its location if it names one, else the one of its name. */
    private static Declaration source(Stage producer,Declaration input) {
        return producer.ordinary().stream().filter(o->o.storage.equals("out")
                &&(input.location!=null?input.location.equals(o.location):o.name.equals(input.name))).findFirst().orElse(null);
    }
    private static Map<String,Integer> inputLocations(Stage consumer,Stage producer,Map<String,Integer> outputs) {
        Map<String,Integer> result=new HashMap<>(outputs);
        for(var d:consumer.ordinary())if(d.storage.equals("in")) {
            var output=source(producer,d);
            if(output==null)result.remove(d.name);else result.put(d.name,outputs.get(output.name));
        }
        return result;
    }
    private static int outputWidth(Stage stage) {
        return explicitEnd(stage)+stage.ordinary().stream().filter(d->d.storage.equals("out")&&d.location==null).mapToInt(GlProgramCompiler::locationWidth).sum()
                +stage.declared.interfaces().stream().filter(b->b.storage.equals("out")).mapToInt(InterfaceBlock::width).sum();
    }
    private static void checkInterface(Stage producer,Stage consumer) {
        // Interpolation qualifiers only mean something to the fragment stage.
        boolean interpolated=consumer.type==FRAGMENT;String stages=producer.label()+"/"+consumer.label();
        for(var d:consumer.ordinary())if(d.storage.equals("in")) {
            var output=source(producer,d);
            // An input nothing reads may stay without a counterpart.
            if(output==null&&!consumer.uses(d.name))continue;
            var struct=consumer.declared.structs().get(d.type);var other=producer.declared.structs().get(d.type);
            if(output==null||!output.type.equals(d.type)||output.count!=d.count||interpolated&&!output.interpolation().equals(d.interpolation())
                    ||(struct==null?other!=null:other==null||!struct.sameAs(other)))
                throw new Failure(stages+" IO mismatch: "+glName(d.name));
        }
        for(var b:consumer.declared.interfaces())if(b.storage.equals("in")) {
            var output=producer.declared.interfaces().stream().filter(o->o.storage.equals("out")&&o.name.equals(b.name)).findFirst().orElse(null);
            boolean matches=output!=null&&output.members.size()==b.members.size();
            for(int i=0;matches&&i<b.members.size();i++) {
                var in=b.members.get(i);var out=output.members.get(i);
                matches=in.type.equals(out.type)&&in.name.equals(out.name)&&in.count==out.count&&in.array==out.array
                        &&(!interpolated||in.qualifier.equals(out.qualifier));
            }
            if(!matches)throw new Failure(stages+" interface block mismatch: "+b.name);
        }
    }
    /** GL link limits on what a geometry shader emits, as the device has them. */
    private static void geometryLimits(Stage stage,GlGeometryLayout layout,Feedback feedback) {
        var properties=net.vulkanmod.vulkan.device.DeviceManager.deviceProperties;
        if(properties==null)return;
        var limits=properties.limits();
        long components=4+(feedback==null?0:feedback.layout.stride()/4);
        for(var d:stage.ordinary())if(d.storage.equals("out"))components+=d.components;
        for(var b:stage.declared.interfaces())if(b.storage.equals("out"))components+=b.components;
        if(CLIP_OUTPUT.matcher(stage.source).find())components+=clipCount(stage.source,GEOMETRY);
        for(var builtin:List.of(POINT_SIZE_OUTPUT,LAYER_OUTPUT))if(builtin.matcher(stage.source).find())components++;
        if(layout.maxVertices()>Integer.toUnsignedLong(limits.maxGeometryOutputVertices()))
            throw new Failure("geometry shader max_vertices exceeds "+Integer.toUnsignedString(limits.maxGeometryOutputVertices()));
        if(components>Integer.toUnsignedLong(limits.maxGeometryOutputComponents())
                ||components*layout.maxVertices()>Integer.toUnsignedLong(limits.maxGeometryTotalOutputComponents()))
            throw new Failure("geometry shader outputs "+components+" components for "+layout.maxVertices()+" vertices, beyond the device limits");
    }
    private static Map<Integer,GlFragmentOutputReflection.Output> reflectOutputs(byte[] bytes) {
        try {return GlFragmentOutputReflection.reflect(bytes);}
        catch(IllegalArgumentException failure){throw new Failure(failure.getMessage());}
    }
    private static List<GlShaderProgramStore.FragmentOutput> allocateOutputs(List<Declaration> declarations,
            Map<String,Integer> provisional,Map<Integer,GlFragmentOutputReflection.Output> active,Map<String,Integer> bindings,
            Map<String,Integer> indices) {
        Map<String,Integer> assigned=new LinkedHashMap<>(),assignedIndex=new LinkedHashMap<>();
        boolean[][] usedByIndex={new boolean[GlShaderProgramStore.MAX_DRAW_BUFFERS],new boolean[GlShaderProgramStore.MAX_DRAW_BUFFERS]};
        for(int priority=0;priority<3;priority++)for(var d:declarations)if(d.storage.equals("out")) {
            var nativeOutput=active.get(provisional.get(d.name));if(nativeOutput==null)continue;
            if(!nativeOutput.type().equals(d.type)||nativeOutput.count()!=d.count||nativeOutput.array()!=d.array)
                throw new Failure("native fragment output type mismatch: "+d.name);
            int mode=d.location!=null?0:bindings.containsKey(glName(d.name))?1:2;if(mode!=priority)continue;
            int count=nativeOutput.count(),location=mode==0?d.location:mode==1?bindings.get(glName(d.name)):0;
            // A layout location without index means index 0; the API index applies only to API-bound locations.
            int index=mode==0?(d.index==null?0:d.index):mode==1?indices.getOrDefault(glName(d.name),0):0;
            boolean[] used=usedByIndex[index];
            if(mode==2)while(location+count<=used.length&&!free(used,location,count))location++;
            if(location<0||count>used.length||location>used.length-count)throw new Failure("fragment outputs exceed 8 draw-buffer locations: "+d.name);
            // Index 1 is the second source of a dual-source blend; GL 3.3 guarantees one such draw buffer.
            if(index==1&&location+count>GlShaderProgramStore.MAX_DUAL_SOURCE_DRAW_BUFFERS)
                throw new Failure("dual-source fragment output exceeds MAX_DUAL_SOURCE_DRAW_BUFFERS: "+d.name);
            if(!free(used,location,count))throw new Failure("fragment output location overlap: "+d.name);
            Arrays.fill(used,location,location+count,true);assigned.put(d.name,location);assignedIndex.put(d.name,index);
        }
        List<GlShaderProgramStore.FragmentOutput> result=new ArrayList<>();
        for(var d:declarations)if(assigned.containsKey(d.name)) {
            var actual=active.get(provisional.get(d.name));
            result.add(new GlShaderProgramStore.FragmentOutput(assigned.get(d.name),assignedIndex.get(d.name),d.name,
                    actual.type(),actual.count(),actual.array(),actual.numericType(),actual.components()));
        }
        return result;
    }
    private static List<GlShaderProgramStore.FragmentOutput> verifyFinalOutputs(List<GlShaderProgramStore.FragmentOutput> planned,
            Map<Integer,GlFragmentOutputReflection.Output> actual) {
        if(planned.size()!=actual.size())throw new Failure("fragment output activity changed after assignment");
        List<GlShaderProgramStore.FragmentOutput> result=new ArrayList<>();
        for(var expected:planned) {
            var output=actual.get(GlFragmentOutputReflection.key(expected.location(),expected.index()));
            if(output==null||output.index()!=expected.index()||!output.type().equals(expected.type())||
                    output.count()!=expected.count()||output.array()!=expected.array())throw new Failure("final native fragment output mismatch: "+expected.name());
            result.add(new GlShaderProgramStore.FragmentOutput(output.location(),output.index(),expected.name(),
                    output.type(),output.count(),output.array(),output.numericType(),output.components()));
        }
        return List.copyOf(result);
    }
    private static List<GlShaderProgramStore.Sampler> activeSamplers(List<GlShaderProgramStore.Sampler> declared,
            LinkedHashMap<String,Uniform> uniforms,List<Stage> stages) {
        List<Map<Integer,GlSamplerReflection.Image>> images=new ArrayList<>();
        try {for(var stage:stages)images.add(GlSamplerReflection.reflect(stage.code));}
        catch(IllegalArgumentException invalid) {throw new Failure(invalid.getMessage());}
        List<GlShaderProgramStore.Sampler> active=new ArrayList<>();
        Set<Integer> expected=new HashSet<>();
        for(var sampler:declared) {
            expected.add(sampler.binding());
            GlSamplerReflection.Image image=null;int bits=0;
            for(int i=0;i<stages.size();i++) {
                var used=images.get(i).get(sampler.binding());if(used==null)continue;
                if(image!=null&&!image.equals(used))throw new Failure("native sampler stage type mismatch: "+sampler.name());
                image=used;bits|=stages.get(i).bit;
            }
            if(image==null)continue;
            GlSamplerType type=GlSamplerType.fromImage(image);
            if(type==null||type!=sampler.typeInfo().nativeType())throw new Failure("native sampler image type mismatch: "+sampler.name()+" "+image);
            active.add(new GlShaderProgramStore.Sampler(sampler.binding(),sampler.slot(),sampler.name(),sampler.typeInfo(),image,bits));
        }
        Set<String> names=new HashSet<>();for(var sampler:active)names.add(GlShaderProgramStore.Sampler.arrayName(sampler.name()));
        uniforms.values().removeIf(uniform->uniform.sampler()&&!names.contains(uniform.name()));
        for(var used:images)if(!expected.containsAll(used.keySet()))throw new Failure("unmapped native sampler binding");
        return active;
    }
    private record StageDeclarations(List<Declaration> ordinary,List<GlUniformBlocks.Block> blocks,List<InterfaceBlock> interfaces,GlGeometryLayout geometry,
                                     Map<String,GlUniformBlocks.StructType> structs) { }
    private static InterfaceBlock interfaceBlock(GlUniformBlocks.Segment segment,Matcher block,int type,Map<String,GlUniformBlocks.StructType> structs) {
        String storage=block.group(3),name=block.group(4),instance=block.group(6),text=segment.text();
        if(type==VERTEX&&storage.equals("in")||type==FRAGMENT&&storage.equals("out"))throw new Failure("interface block is not allowed here: "+name);
        if(block.group(1)!=null)throw new Failure("layout qualifiers on in/out blocks are unsupported: "+name);
        boolean perVertex=type==GEOMETRY&&storage.equals("in");
        if(perVertex!=(block.group(7)!=null))throw new Failure(perVertex?"geometry shader input block must be an array: "+name:"arrays of in/out blocks are unsupported: "+name);
        List<InterfaceMember> members=new ArrayList<>();int width=0,components=0;
        for(String field:block.group(5).split(";",-1)) {
            if(field.isBlank())continue;
            Matcher member=INTERFACE_MEMBER.matcher(field.trim());
            if(!member.matches())throw new Failure("unsupported member in block "+name+": "+field.trim());
            String qualifier=interpolation(member.group(1)),memberType=canonicalType(member.group(2));
            if(qualifier.isEmpty())qualifier=interpolation(block.group(2));
            for(String declarator:member.group(4).split(",",-1)) {
                Matcher variable=DECLARATOR.matcher(declarator);
                String bound=member.group(3);
                if(!variable.matches()||bound!=null&&variable.group(2)!=null)throw new Failure("unsupported member in block "+name+": "+field.trim());
                if(bound==null)bound=variable.group(2);
                int count=bound==null?1:arrayBound(bound);
                members.add(new InterfaceMember(qualifier,memberType,variable.group(1),count,bound!=null));
                width+=count*typeSize(memberType,structs,false);components+=count*typeSize(memberType,structs,true);
            }
        }
        if(members.isEmpty())throw new Failure("empty in/out block: "+name);
        return new InterfaceBlock(storage,name,List.copyOf(members),instance,width,components,text,segment.start(),segment.end());
    }
    private static int arrayBound(String text) {
        try {int count=Integer.parseInt(text);if(count>=1&&count<=256)return count;}catch(NumberFormatException ignored) { }
        throw new Failure("array bound unsupported: "+text);
    }
    /** The qualifier that decides interpolation; smooth is the default and centroid only moves the sample point. */
    private static String interpolation(String qualifiers) {
        return GlUniformBlocks.word(qualifiers,"flat")?"flat":GlUniformBlocks.word(qualifiers,"noperspective")?"noperspective":"";
    }
    /** Interface locations (or scalar components) of a type, following struct members. */
    private static int typeSize(String type,Map<String,GlUniformBlocks.StructType> structs,boolean components) {
        var struct=structs.get(type);
        if(struct==null) {
            if(!type.matches("(?:float|int|uint|[iu]?vec[234]|mat[234](?:x[234])?)"))throw new Failure("unsupported in/out type: "+type);
            return components?components(type):Math.max(1,columns(type));
        }
        int size=0;
        for(String field:struct.body().split(";",-1)) {
            if(field.isBlank())continue;
            Matcher member=INTERFACE_MEMBER.matcher(field.trim());
            if(!member.matches())throw new Failure("unsupported member in struct "+type+": "+field.trim());
            for(String declarator:member.group(4).split(",",-1)) {
                Matcher variable=DECLARATOR.matcher(declarator);
                if(!variable.matches())throw new Failure("unsupported member in struct "+type+": "+field.trim());
                size+=typeSize(member.group(2),structs,components)*(member.group(3)==null?1:arrayBound(member.group(3)))
                        *(variable.group(2)==null?1:arrayBound(variable.group(2)));
            }
        }
        return size;
    }
    private static StageDeclarations declarations(String source,int type) {
        List<Declaration> result=new ArrayList<>();List<GlUniformBlocks.Block> blocks=new ArrayList<>();
        List<InterfaceBlock> interfaces=new ArrayList<>();List<String> geometryIn=new ArrayList<>(),geometryOut=new ArrayList<>();
        Set<String> names=new HashSet<>(),blockNames=new HashSet<>();
        Map<String,GlUniformBlocks.StructType> structs=new LinkedHashMap<>();
        for(var segment:GlUniformBlocks.segments(source)) {
            String text=segment.text();
            if(GlUniformBlocks.word(text,"buffer"))throw new Failure("SSBO buffer blocks are unsupported");
            if(text.startsWith("struct")&&GlUniformBlocks.word(text,"struct")) {
                var struct=GlUniformBlocks.parseStruct(segment);
                if(structs.put(struct.name(),struct)!=null)throw new Failure("duplicate struct definition: "+struct.name());
                continue;
            }
            if(GlUniformBlocks.word(text,"struct"))throw new Failure("unsupported struct declaration shape: "+text);
            if(GlUniformBlocks.word(text,"uniform")&&text.contains("{")) {
                var block=GlUniformBlocks.parse(segment,structs);
                if(!blockNames.add(block.name()))throw new Failure("duplicate uniform block: "+block.name());
                blocks.add(block);continue;
            }
            Matcher interfaceBlock=INTERFACE_BLOCK.matcher(text);
            if(interfaceBlock.matches()) {
                if(interfaceBlock.group(4).equals("gl_PerVertex"))continue; // Built-in redeclaration; shaderc owns it.
                var block=interfaceBlock(segment,interfaceBlock,type,structs);
                if(interfaces.stream().anyMatch(b->b.storage.equals(block.storage)&&b.name.equals(block.name)))throw new Failure("duplicate in/out block: "+block.name);
                interfaces.add(block);continue;
            }
            Matcher geometryLayout=GEOMETRY_LAYOUT.matcher(text);
            if(type==GEOMETRY&&geometryLayout.matches()) {
                (geometryLayout.group(2).equals("in")?geometryIn:geometryOut).add(geometryLayout.group(1));continue;
            }
            // Function prototypes (`bool f(vec3 a, out S s);`) declare no interface; their in/out are parameter qualifiers.
            if(PROTOTYPE.matcher(text).matches())continue;
            // Leave the plain built-in redeclaration to shaderc. It has no vertex output
            // or user location. Coordinate-changing layout qualifiers still go through the audit.
            if(FRAG_COORD_INPUT.matcher(text).matches())continue;
            Matcher matcher=DECL.matcher(text);
            // Built-in redeclarations (e.g. `out float gl_ClipDistance[4];`) size built-ins; shaderc owns them.
            if(matcher.matches()&&matcher.group(5).startsWith("gl_"))continue;
            if(matcher.matches()) {
                String name=matcher.group(5);if(!names.add(name))throw new Failure("duplicate global declaration: "+name);
                // The array dimension of a geometry input selects the vertex; it is not part of the varying.
                boolean perVertex=type==GEOMETRY&&matcher.group(3).equals("in"),array=matcher.group(6)!=null&&!perVertex;
                if(perVertex&&matcher.group(6)==null)throw new Failure("geometry shader input must be an array: "+name);
                if(array&&matcher.group(6).isEmpty())throw new Failure("unsupported global declaration layout/shape: "+text);
                int count;Integer location=null,index=null,binding=null;
                try {
                    count=array?Integer.parseInt(matcher.group(6)):1;
                    if(matcher.group(1)!=null) {
                        for(String part:matcher.group(1).split(",")) {
                            Matcher qualifier=LAYOUT_PART.matcher(part.trim());
                            if(!qualifier.matches())throw new Failure("unsupported global declaration layout/shape: "+text);
                            int value=Integer.parseInt(qualifier.group(2));
                            if(qualifier.group(1).equals("location")) {if(location!=null)throw new Failure("duplicate layout location: "+name);location=value;}
                            else if(qualifier.group(1).equals("binding")) {
                                if(GlSamplerType.fromGlsl(matcher.group(4))==null)throw new Failure("layout binding is supported only on samplers and uniform blocks: "+name);
                                if(value>=GlShaderProgramStore.MAX_SAMPLER_UNITS)throw new Failure("sampler binding exceeds the texture units: "+name);
                                binding=value;
                            }
                            else {if(index!=null)throw new Failure("duplicate layout index: "+name);index=value;}
                        }
                        if(location==null&&index!=null)throw new Failure("layout index requires an explicit location: "+name);
                    }
                } catch(NumberFormatException e){throw new Failure("array bound or input location out of range");}
                if(count<1||count>4096)throw new Failure("uniform array bound unsupported");
                boolean uniform=matcher.group(3).equals("uniform");
                int width=uniform?0:count*typeSize(matcher.group(4),structs,false),components=uniform?0:count*typeSize(matcher.group(4),structs,true);
                result.add(new Declaration(matcher.group(2).isBlank()?null:matcher.group(2).trim(),matcher.group(3),matcher.group(4),name,count,array,location,index,matcher.group(7),segment.start(),segment.end(),perVertex?matcher.group(6):null,width,components,binding));
            } else if(GlUniformBlocks.word(text,"uniform")||GlUniformBlocks.word(text,"in")||GlUniformBlocks.word(text,"out"))
                throw new Failure("unsupported global declaration layout/shape: "+text);
        }
        return new StageDeclarations(List.copyOf(result),List.copyOf(blocks),List.copyOf(interfaces),
                type==GEOMETRY?GlGeometryLayout.parse(geometryIn,geometryOut):null,structs);
    }
    private record Splice(int start,int end,String text) { }
    /**
     * {@code last}: this stage feeds the rasterizer, so GL's point size and clip plane state applies to its outputs.
     * {@code outputIndices}: set for the final fragment translation only. {@code inputClipDistances}: size of the
     * gl_ClipDistance array the vertex shader hands to a geometry shader, 0 if it writes none.
     */
    private static String translate(Stage stage,String prefix,Map<String,Integer> inputs,Map<String,Integer> outputs,
                                    Map<String,Integer> outputIndices,Map<String,Integer> descriptors,boolean last,
                                    Feedback feedback,int inputClipDistances) {
        String source=stage.source;boolean vertex=stage.type==VERTEX,geometry=stage.type==GEOMETRY,fragment=stage.type==FRAGMENT;
        List<Splice> splices=new ArrayList<>();
        for(var d:stage.ordinary()) {
            if(d.storage.equals("uniform")||d.storage.equals("in")&&!inputs.containsKey(d.name)){splices.add(new Splice(d.start,d.end,""));continue;}
            StringBuilder text=new StringBuilder();
            int location=(d.storage.equals("in")?inputs:outputs).get(d.name);
            if(location>=0) { // Negative: an inactive fragment output, kept as a private variable.
                Integer index=outputIndices==null||!d.storage.equals("out")?null:outputIndices.get(d.name);
                text.append("layout(location=").append(location);
                if(index!=null&&index!=0)text.append(",index=").append(index);
                text.append(") ");
                if(d.qualifier!=null)text.append(d.qualifier).append(' ');
                text.append(d.storage).append(' ');
            }
            text.append(d.type).append(' ').append(d.name);
            if(d.perVertex!=null)text.append('[').append(d.perVertex).append(']');
            if(d.array)text.append('[').append(d.count).append(']');
            splices.add(new Splice(d.start,d.end,text.append(';').toString()));
        }
        for(var b:stage.declared.interfaces())
            splices.add(new Splice(b.start,b.end,"layout(location="+(b.storage.equals("in")?inputs:outputs).get(b.key())+") "+b.body));
        for(var struct:stage.declared.structs().values())splices.add(new Splice(struct.start(),struct.end(),""));
        for(var b:stage.declared.blocks())splices.add(new Splice(b.start(),b.end(),b.vulkan(descriptors.get(b.name()))));
        splices.sort(Comparator.comparingInt(Splice::start));
        StringBuilder result=new StringBuilder();int cursor=0;
        for(var splice:splices) {result.append(source,cursor,splice.start).append(splice.text);cursor=splice.end;}
        String body=result.append(source,cursor,source.length()).toString()
                .replaceAll("(?m)^\\s*#version[^\\n]*","").replaceAll("(?m)^\\s*#line[^\\n]*","");
        body=body.replaceAll("\\bgl_VertexID\\b","gl_VertexIndex").replaceAll("\\bgl_InstanceID\\b","gl_InstanceIndex");
        StringBuilder state=new StringBuilder(),epilogue=new StringBuilder(),preamble=new StringBuilder();
        if(vertex) {
            pointSize(body,last,state,epilogue);
            Matcher main=Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void\\s*)?\\)\\s*\\{").matcher(body);
            if(!main.find())throw new Failure("unsupported vertex main signature");
            body=body.substring(0,main.end())+"\ngl_PointSize=vulkanmod_PointSize;\n"+body.substring(main.end());
        }
        if(geometry) {
            if(GlUniformBlocks.word(body,"EmitStreamVertex"))throw new Failure("geometry shader vertex streams are unsupported");
            if(inputClipDistances>0&&GlUniformBlocks.word(body,"gl_ClipDistance"))
                state.append("in gl_PerVertex{vec4 gl_Position;float gl_PointSize;float gl_ClipDistance[").append(inputClipDistances).append("];} gl_in[];\n");
            body=geometryPointSize(body,stage.declared.geometry(),state,epilogue);
        }
        body=rectangleSamplers(body,stage.declared,state);
        if(!fragment&&CLIP_OUTPUT.matcher(body).find())clipDistances(body,stage.type,last,state,preamble,epilogue);
        // Final translation only (outputIndices given): the active-output probe must see the author's own uses.
        if(outputIndices!=null)srgbOutputs(stage.declared,outputs,outputIndices,state,epilogue);
        if(feedback!=null) {
            state.append(feedback.declarations);
            epilogue.insert(0,feedback.copies); // GL captures what the shader wrote, before the point-size/clip fix-ups.
        }
        if(geometry) {
            // Outputs are consumed per emitted vertex, so what other stages do after main happens before every emit.
            if(epilogue.length()>0) {
                body=EMIT_VERTEX.matcher(body).replaceAll("vulkanmod_EmitVertex()")
                        +"\nvoid vulkanmod_EmitVertex(){\n"+epilogue+"EmitVertex();\n}\n";
                state.append("void vulkanmod_EmitVertex();\n");
            }
        } else if(preamble.length()+epilogue.length()>0) {
            Matcher main=USER_MAIN.matcher(body);
            if(!main.find())throw new Failure("unsupported main signature");
            body=body.substring(0,main.start())+"void vulkanmod_user_main()"+body.substring(main.end())
                    +"\nvoid main(){\n"+preamble+"vulkanmod_user_main();\n"+epilogue+"}\n";
        }
        return "#version 450\n"+stage.structs+prefix+state+body;
    }
    /** Extra outputs of the last stage that carry the captured values, and the statements that fill them from the author's. */
    private record Feedback(GlFeedbackLayout layout,String declarations,String copies) { }
    private static final Pattern FEEDBACK_NAME=Pattern.compile("([A-Za-z_]\\w*(?:\\.[A-Za-z_]\\w*)?)(?:\\[(0|[1-9]\\d{0,5})])?");
    /**
     * Captured values get outputs of their own (scalars/vectors only, matrices and arrays split), so a varying may be an
     * array element or a built-in and its regular output keeps its location for the fragment stage.
     */
    private static Feedback feedback(Stage stage,List<String> names,int mode,int firstLocation) {
        String source=stage.source;
        boolean separate=mode==GlFeedbackLayout.SEPARATE_ATTRIBS;
        if(separate&&names.size()>GlFeedbackLayout.MAX_SEPARATE_ATTRIBS)throw new Failure("too many separate transform feedback varyings");
        List<GlFeedbackLayout.Varying> varyings=new ArrayList<>();List<GlFeedbackLayout.Target> targets=new ArrayList<>();
        Set<String> captured=new HashSet<>();
        record Piece(String reference,char base,int components,int offset) { }
        List<Piece> pieces=new ArrayList<>();int offset=0;
        for(String name:names) {
            Matcher matcher=FEEDBACK_NAME.matcher(name);
            if(!matcher.matches())throw new Failure("invalid transform feedback varying: "+name);
            String base=matcher.group(1),type,variable=base;int count=1;boolean array=false;
            switch(base) {
                case "gl_Position"->type="vec4";
                case "gl_PointSize"->type="float";
                case "gl_ClipDistance"->{
                    if(!CLIP_OUTPUT.matcher(source).find())throw new Failure("transform feedback varying is not written: "+name);
                    type="float";array=true;count=clipCount(source,stage.type);
                }
                default->{
                    var output=feedbackOutput(stage,base);
                    if(output==null)throw new Failure("transform feedback varying is not a "+stage.label()+" output: "+name);
                    type=output.type;count=output.count;array=output.array;variable=output.name;
                }
            }
            int first=0,size=count;
            if(matcher.group(2)!=null) {
                first=Integer.parseInt(matcher.group(2));size=1;
                if(!array||first>=count)throw new Failure("transform feedback varying index out of range: "+name);
            }
            int start=offset,columns=columns(type),rows=rows(type);
            char numeric=type.startsWith("i")?'i':type.startsWith("u")?'u':'f';
            for(int element=first;element<first+size;element++) {
                String reference=array?variable+"["+element+"]":variable;
                if(!captured.add(reference))throw new Failure("transform feedback varying captured twice: "+name);
                for(int column=0;column<Math.max(1,columns);column++) {
                    pieces.add(new Piece(columns>0?reference+"["+column+"]":reference,numeric,rows,offset));
                    offset+=rows*4;
                }
            }
            int limit=separate?GlFeedbackLayout.MAX_SEPARATE_COMPONENTS:GlFeedbackLayout.MAX_INTERLEAVED_COMPONENTS;
            if((offset-(separate?start:0))/4>limit)throw new Failure("transform feedback varyings exceed "+limit+" components");
            varyings.add(new GlFeedbackLayout.Varying(name,size,GlProgramReflection.glType(type)));
            if(separate)targets.add(new GlFeedbackLayout.Target(start,offset-start));
        }
        if(!separate)targets.add(new GlFeedbackLayout.Target(0,offset));
        // Pack the pieces into as few locations as possible; one location holds one numeric type.
        StringBuilder out=new StringBuilder(),copies=new StringBuilder();
        List<Character> bases=new ArrayList<>();List<Integer> used=new ArrayList<>();
        for(int i=0;i<pieces.size();i++) {
            var piece=pieces.get(i);int location=0;
            while(location<bases.size()&&(bases.get(location)!=piece.base||used.get(location)+piece.components>4))location++;
            if(location==bases.size()){bases.add(piece.base);used.add(0);}
            String prefix=piece.base=='f'?"":String.valueOf(piece.base);
            String type=piece.components==1?piece.base=='f'?"float":piece.base=='i'?"int":"uint":prefix+"vec"+piece.components;
            out.append("layout(location=").append(firstLocation+location).append(",component=").append(used.get(location))
                    .append(",xfb_buffer=0,xfb_offset=").append(piece.offset).append(",xfb_stride=").append(offset)
                    .append(") out ").append(type).append(" vulkanmod_xfb").append(i).append(";\n");
            copies.append("vulkanmod_xfb").append(i).append('=').append(piece.reference).append(";\n");
            used.set(location,used.get(location)+piece.components);
        }
        var properties=net.vulkanmod.vulkan.device.DeviceManager.deviceProperties;
        if(properties!=null&&stage.type==VERTEX&&(firstLocation+bases.size())*4L>Integer.toUnsignedLong(properties.limits().maxVertexOutputComponents()))
            throw new Failure("vertex outputs plus transform feedback varyings exceed the device's vertex output components");
        return new Feedback(new GlFeedbackLayout(mode,varyings,targets,offset),out.toString(),copies.toString());
    }
    /**
     * The captured output, {@code name} being how the shader itself spells it. GL names a member of a block that has an
     * instance name {@code Block.member}, and a member of one without just {@code member}.
     */
    private static InterfaceMember feedbackOutput(Stage stage,String name) {
        for(var d:stage.ordinary())if(d.storage.equals("out")&&glName(d.name).equals(name))return new InterfaceMember("",d.type,d.name,d.count,d.array);
        for(var b:stage.declared.interfaces())if(b.storage.equals("out"))for(var m:b.members)
            if(name.equals(glName(b.instance==null?m.name:b.name+"."+m.name))) {
                components(m.type); // Struct members cannot be captured.
                return new InterfaceMember("",m.type,b.instance==null?m.name:b.instance+"."+m.name,m.count,m.array);
            }
        return null;
    }
    private static final Pattern RECT_TYPE=Pattern.compile("\\b([iu]?)sampler2DRect(Shadow)?\\b");
    private static final Pattern RECT_PARAMETER=Pattern.compile("\\b[iu]?sampler2DRect(?:Shadow)?\\s+([A-Za-z_]\\w*)");
    private static final String[] RECT_FUNCTIONS={"textureProjGrad","textureGradOffset","textureGrad","textureProjOffset",
            "textureProj","textureOffset","texelFetchOffset","texelFetch","texture"};
    /**
     * Vulkan has no rectangle sampler dimension: rectangle samplers become 2D samplers and every call that takes
     * unnormalized coordinates divides them by the level-0 size. Calls are recognized by the sampler name as the first
     * argument (uniforms and function parameters declared with a rectangle type).
     */
    private static String rectangleSamplers(String body,StageDeclarations stage,StringBuilder state) {
        Set<String> names=new LinkedHashSet<>();
        for(var d:stage.ordinary()) {
            GlSamplerType type=d.storage.equals("uniform")?GlSamplerType.fromGlsl(d.type):null;
            if(type!=null&&type.rectangle())names.add(d.name);
        }
        Matcher parameters=RECT_PARAMETER.matcher(body);
        while(parameters.find())names.add(parameters.group(1));
        if(names.isEmpty())return body;
        body=RECT_TYPE.matcher(body).replaceAll("$1sampler2D$2");
        for(String name:names) {
            String quoted=Pattern.quote(name);
            body=body.replaceAll("\\btextureSize\\s*\\(\\s*"+quoted+"\\s*\\)","textureSize("+Matcher.quoteReplacement(name)+",0)");
            for(String function:RECT_FUNCTIONS)
                body=body.replaceAll("\\b"+function+"\\s*\\(\\s*"+quoted+"\\s*,","vulkanmod_rect_"+function+"("+Matcher.quoteReplacement(name)+",");
        }
        String size="vec2(textureSize(s,0))";
        for(String g:new String[]{"","i","u"}) {
            state.append("vec2 vulkanmod_rectCoord(").append(g).append("sampler2D s,vec2 p){return p/").append(size).append(";}\n")
                 .append("vec2 vulkanmod_rectProj(").append(g).append("sampler2D s,vec3 p){return p.xy/p.z/").append(size).append(";}\n")
                 .append("vec2 vulkanmod_rectProj(").append(g).append("sampler2D s,vec4 p){return p.xy/p.w/").append(size).append(";}\n");
        }
        state.append("vec3 vulkanmod_rectCoord(sampler2DShadow s,vec3 p){return vec3(p.xy/").append(size).append(",p.z);}\n")
             .append("vec3 vulkanmod_rectProj(sampler2DShadow s,vec4 p){return vec3(p.xy/p.w/").append(size).append(",p.z/p.w);}\n")
             .append("#define vulkanmod_rect_texture(s,p) texture(s,vulkanmod_rectCoord(s,p))\n")
             .append("#define vulkanmod_rect_textureOffset(s,p,o) textureOffset(s,vulkanmod_rectCoord(s,p),o)\n")
             .append("#define vulkanmod_rect_textureProj(s,p) texture(s,vulkanmod_rectProj(s,p))\n")
             .append("#define vulkanmod_rect_textureProjOffset(s,p,o) textureOffset(s,vulkanmod_rectProj(s,p),o)\n")
             .append("#define vulkanmod_rect_textureGrad(s,p,x,y) textureGrad(s,vulkanmod_rectCoord(s,p),(x)/vec2(textureSize(s,0)),(y)/vec2(textureSize(s,0)))\n")
             .append("#define vulkanmod_rect_textureGradOffset(s,p,x,y,o) textureGradOffset(s,vulkanmod_rectCoord(s,p),(x)/vec2(textureSize(s,0)),(y)/vec2(textureSize(s,0)),o)\n")
             .append("#define vulkanmod_rect_textureProjGrad(s,p,x,y) textureGrad(s,vulkanmod_rectProj(s,p),(x)/vec2(textureSize(s,0)),(y)/vec2(textureSize(s,0)))\n")
             .append("#define vulkanmod_rect_texelFetch(s,p) texelFetch(s,p,0)\n")
             .append("#define vulkanmod_rect_texelFetchOffset(s,p,o) texelFetchOffset(s,p,0,o)\n");
        return body;
    }
    private static final Pattern USER_MAIN=Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void\\s*)?\\)");
    private static final Pattern CLIP_REDECLARATION=Pattern.compile("\\bout\\s+float\\s+gl_ClipDistance\\s*\\[\\s*(\\d+)\\s*]\\s*;");
    private static final Pattern CLIP_SIZE=Pattern.compile("\\bfloat\\s+gl_ClipDistance\\s*\\[\\s*(\\d+)\\s*]\\s*;");
    /** The preprocessor may leave spaces after the dot. */
    private static final String NOT_MEMBER="(?<![.\\w])(?<!\\.\\s{1,8})";
    /** A stage's own output, as opposed to {@code gl_in[i].gl_ClipDistance}. */
    private static final Pattern CLIP_OUTPUT=Pattern.compile(NOT_MEMBER+"gl_ClipDistance\\b"),POINT_SIZE_OUTPUT=Pattern.compile(NOT_MEMBER+"gl_PointSize\\b"),
            LAYER_OUTPUT=Pattern.compile("\\bgl_Layer\\b"),CLIP_INDEX=Pattern.compile(NOT_MEMBER+"gl_ClipDistance\\s*(?:\\[\\s*(\\d+)\\s*])?");
    private static final Pattern EMIT_VERTEX=Pattern.compile("\\bEmitVertex\\s*\\(\\s*\\)");
    /** Size of the gl_ClipDistance output array: as declared, else the device maximum. */
    private static int clipCount(String source,int type) {
        int max=GlShaderSpecialization.maxClipDistances();
        if(max==0)throw new Failure("gl_ClipDistance requires the Vulkan shaderClipDistance feature");
        Matcher declared=CLIP_REDECLARATION.matcher(source);
        if(declared.find()) {
            int count=Integer.parseInt(declared.group(1));
            if(count<1||count>max)throw new Failure("gl_ClipDistance size exceeds GL_MAX_CLIP_DISTANCES "+max);
            return count;
        }
        if(type!=GEOMETRY)return max;
        // A geometry shader pays for every component of every vertex it may emit: take the size its constant indices need.
        int count=0;Matcher uses=CLIP_INDEX.matcher(source);
        while(uses.find()) {
            if(uses.group(1)==null)return max;
            count=Math.max(count,Integer.parseInt(uses.group(1))+1);
        }
        if(count>max)throw new Failure("gl_ClipDistance size exceeds GL_MAX_CLIP_DISTANCES "+max);
        return count;
    }
    /**
     * Vulkan clips against every clip distance the shader writes; GL only against enabled GL_CLIP_DISTANCEi planes.
     * Disabled planes get a non-clipping distance from the pipeline's clip mask. Unwritten planes start non-clipping.
     */
    private static void clipDistances(String body,int type,boolean last,StringBuilder state,StringBuilder preamble,StringBuilder epilogue) {
        int count=clipCount(body,type);
        if(!CLIP_REDECLARATION.matcher(body).find())state.append("out float gl_ClipDistance[").append(count).append("];\n");
        preamble.append("for(int vulkanmod_i=0;vulkanmod_i<").append(count).append(";vulkanmod_i++)gl_ClipDistance[vulkanmod_i]=1.0;\n");
        if(!last)return; // A geometry shader follows: it reads the distances as written and decides what is clipped.
        state.append("layout(constant_id=").append(GlShaderSpecialization.CLIP_MASK)
                .append(") const uint vulkanmod_ClipMask=0u;\n");
        epilogue.append("for(int vulkanmod_i=0;vulkanmod_i<").append(count).append(";vulkanmod_i++)")
                .append("if(((vulkanmod_ClipMask>>uint(vulkanmod_i))&1u)==0u)gl_ClipDistance[vulkanmod_i]=1.0;\n");
    }
    /**
     * Vulkan rasterizes points with the size the vertex stage writes; GL uses glPointSize unless GL_PROGRAM_POINT_SIZE
     * is enabled. Every vertex program starts from glPointSize; a program that writes gl_PointSize itself keeps its
     * value only while GL_PROGRAM_POINT_SIZE is enabled.
     */
    private static void pointSize(String body,boolean last,StringBuilder state,StringBuilder epilogue) {
        state.append("layout(constant_id=").append(GlShaderSpecialization.POINT_SIZE)
                .append(") const float vulkanmod_PointSize=1.0;\n");
        if(!last||!GlUniformBlocks.word(body,"gl_PointSize"))return;
        state.append("layout(constant_id=").append(GlShaderSpecialization.PROGRAM_POINT_SIZE)
                .append(") const uint vulkanmod_ProgramPointSize=0u;\n");
        epilogue.append("if(vulkanmod_ProgramPointSize==0u)gl_PointSize=vulkanmod_PointSize;\n");
    }
    /**
     * The same for a geometry shader that emits points. Without the device feature that lets this stage write a point
     * size, points stay one pixel wide and the shader's own value goes to a private variable.
     */
    private static String geometryPointSize(String body,GlGeometryLayout layout,StringBuilder state,StringBuilder epilogue) {
        boolean written=POINT_SIZE_OUTPUT.matcher(body).find();
        if(!GlShaderSpecialization.geometryPointSize()) {
            if(!written)return body;
            state.append("float vulkanmod_UnusedPointSize;\n");
            return POINT_SIZE_OUTPUT.matcher(body).replaceAll("vulkanmod_UnusedPointSize");
        }
        if(layout.output()!=0)return body;
        state.append("layout(constant_id=").append(GlShaderSpecialization.POINT_SIZE)
                .append(") const float vulkanmod_PointSize=1.0;\n");
        if(written)state.append("layout(constant_id=").append(GlShaderSpecialization.PROGRAM_POINT_SIZE)
                .append(") const uint vulkanmod_ProgramPointSize=0u;\n");
        epilogue.append(written?"if(vulkanmod_ProgramPointSize==0u)gl_PointSize=vulkanmod_PointSize;\n":"gl_PointSize=vulkanmod_PointSize;\n");
        return body;
    }
    /**
     * GL stores color unencoded into an sRGB attachment while GL_FRAMEBUFFER_SRGB is disabled; Vulkan always encodes.
     * Outputs flagged in the pipeline's sRGB-raw mask are decoded first, so the hardware encode yields the GL value.
     * Blending of those outputs then happens on decoded values (documented divergence).
     */
    private static void srgbOutputs(StageDeclarations stage,Map<String,Integer> locations,Map<String,Integer> indices,
                                    StringBuilder state,StringBuilder epilogue) {
        StringBuilder body=new StringBuilder();
        for(var d:stage.ordinary()) {
            if(!d.storage.equals("out"))continue;
            Integer location=locations.get(d.name);
            if(location==null||location<0)continue;
            if(indices!=null&&indices.getOrDefault(d.name,0)!=0)continue; // Second dual-source input: never stored.
            String lhs,expression;
            switch(d.type) {
                case "vec4"->{lhs="%s.rgb";expression="vulkanmod_srgbDecode(%s.rgb)";}
                case "vec3"->{lhs="%s";expression="vulkanmod_srgbDecode(%s)";}
                case "vec2"->{lhs="%s";expression="vulkanmod_srgbDecode(vec3(%s,0.0)).xy";}
                case "float"->{lhs="%s";expression="vulkanmod_srgbDecode(vec3(%s)).x";}
                default->{continue;} // Integer outputs never target sRGB formats.
            }
            for(int k=0;k<d.count;k++) {
                int slot=location+k;
                if(slot>=32)break;
                String ref=d.array?d.name+"["+k+"]":d.name;
                body.append("if(((vulkanmod_SrgbRaw>>").append(slot).append("u)&1u)!=0u)")
                        .append(String.format(lhs,ref)).append('=').append(String.format(expression,ref)).append(";\n");
            }
        }
        if(body.length()==0)return;
        state.append("layout(constant_id=").append(GlShaderSpecialization.SRGB_RAW)
                .append(") const uint vulkanmod_SrgbRaw=0u;\n")
                .append("vec3 vulkanmod_srgbDecode(vec3 c){c=clamp(c,0.0,1.0);")
                .append("return mix(c/12.92,pow((c+0.055)/1.055,vec3(2.4)),step(vec3(0.04045),c));}\n");
        epilogue.append(body);
    }
    static int align(int value,int alignment) {return (value+alignment-1)/alignment*alignment;}
    static int columns(String type){return type.matches("mat[234](?:x[234])?")?type.charAt(3)-'0':0;}
    static int rows(String type){int c=columns(type);return c==0?(type.matches("[biu]?vec[234]")?type.charAt(type.length()-1)-'0':1):type.length()>4?type.charAt(5)-'0':c;}
    static int dimension(String type){int c=columns(type);return c==rows(type)?c:0;}
    static int components(String type) {
        int c=columns(type);if(c>0)return c*rows(type);
        if(type.matches("[biu]?vec[234]"))return type.charAt(type.length()-1)-'0';
        if(Set.of("float","int","uint","bool").contains(type)||GlSamplerType.fromGlsl(type)!=null)return 1;
        throw new Failure("unsupported uniform/interface type: "+type);
    }
    static boolean integer(String type){return type.equals("int")||type.equals("uint")||type.equals("bool")||type.startsWith("ivec")||type.startsWith("uvec")||type.startsWith("bvec");}
    static int alignment(String type){int c=columns(type),n=components(type);return c>0||n>=3?16:n==2?8:4;}
    private static int locationWidth(Declaration d){return d.width;}
    private static int[] nativeDefaults(Declaration d,List<Stage> stages) {
        var initial=stages.stream().map(stage->stage.initial.get(d.name)).filter(value->value!=null&&value.initialized()).findFirst().orElse(null);
        // A declaration with no initializer has the GL-defined zero initial value. Initialized values must be emitted by shaderc.
        if(d.initial==null)return new int[components(d.type)*d.count];
        if(initial==null)throw new Failure("native initializer was not emitted for "+d.name);
        if(initial.count()!=d.count||initial.array()!=d.array||!initial.type().equals(canonicalType(d.type)))
            throw new Failure("native initializer type mismatch: "+d.name);
        int[] bits=initial.bits();if(bits.length!=components(d.type)*d.count)throw new Failure("native initializer size mismatch: "+d.name);
        return bits;
    }
    private static String canonicalType(String type){return type.matches("mat([234])x\\1")?type.substring(0,4):type;}
    private static double[] decodeDefaults(String type,int[] bits) {
        double[] result=new double[bits.length];boolean unsigned=type.equals("uint")||type.startsWith("uvec");
        boolean signed=integer(type);
        for(int i=0;i<bits.length;i++)result[i]=unsigned?Integer.toUnsignedLong(bits[i]):signed?bits[i]:Float.intBitsToFloat(bits[i]);
        return result;
    }
    private record Reflected(List<GlShaderProgramStore.UniformBlock> blocks,List<Integer> bindings,GlProgramReflection.Result reflection) { }
    private static Reflected reflectLinked(LinkedHashMap<String,Uniform> uniforms,List<GlShaderProgramStore.Sampler> samplers,
            List<GlShaderProgramStore.UniformBlock> planned,List<Integer> bindings,Map<String,GlUniformBlocks.Block> declarations,
            List<Stage> stageList) {
        for(var stage:stageList) {
            stage.blocks=GlProgramReflection.nativeBlocks(stage.layout);stage.activeCounts=GlProgramReflection.activeCounts(stage.code,0);
        }
        List<GlProgramReflection.ActiveUniform> reflected=new ArrayList<>();
        for(var iterator=uniforms.entrySet().iterator();iterator.hasNext();) {
            var entry=iterator.next();Uniform u=entry.getValue();int stages=0,activeCount=0;
            if(u.sampler())for(var sampler:samplers) {
                if(!GlShaderProgramStore.Sampler.arrayName(sampler.name()).equals(u.name()))continue;
                stages|=sampler.stages();activeCount=Math.max(activeCount,GlShaderProgramStore.Sampler.arrayElement(sampler.name())+1);
            }
            else {
                for(var stage:stageList) {
                    Integer count=stage.activeCounts.get(u.offset());
                    var member=memberAt(stage.blocks.get(0),u.offset());
                    if(count!=null) {
                        if(member==null)throw new Failure("native synthetic uniform layout missing: "+u.name());
                        stages|=stage.bit;activeCount=Math.max(activeCount,count);
                    }
                    if(member!=null)verifyMember(member,u.type(),u.count(),u.array(),u.offset(),u.stride(),u.columns()>0?16:0,false);
                }
            }
            if(stages==0){iterator.remove();continue;}
            if(!u.array())activeCount=u.count();
            if(activeCount<1||activeCount>u.count())throw new Failure("native active uniform array length mismatch: "+u.name());
            u=new Uniform(u.name(),u.type(),activeCount,u.offset(),u.stride(),u.components(),u.dimension(),u.integer(),u.sampler(),
                    Arrays.copyOf(u.defaults(),activeCount*u.components()),u.array(),u.columns(),u.rows(),u.matrixStride(),u.rowMajor(),u.glType(),stages,
                    Arrays.copyOf(u.defaultBits(),activeCount*u.components()));entry.setValue(u);
            if(!u.name().equals(GlslNormalizer.FRAME))
                reflected.add(new GlProgramReflection.ActiveUniform(u.array()?u.name()+"[0]":u.name(),u.type(),u.glType(),u.count(),u.array(),-1,-1,-1,-1,false,stages));
        }
        List<GlShaderProgramStore.UniformBlock> activeBlocks=new ArrayList<>();List<Integer> activeBindings=new ArrayList<>();
        List<GlProgramReflection.Block> reflectedBlocks=new ArrayList<>();var sources=List.copyOf(declarations.values());
        for(var block:planned) {
            // std140 guarantees all block members remain active. The unoptimized native Block variables
            // prove stage presence and layout even where the executable optimizer removed every read.
            int stages=0;List<GlProgramReflection.NativeBlock> layouts=new ArrayList<>();
            for(var stage:stageList) {
                var used=stage.blocks.get(block.binding());if(used==null)continue;
                stages|=stage.bit;layouts.add(used);
            }
            var layout=layouts.isEmpty()?null:layouts.get(0);
            if(layout==null||layout.size()!=block.size())throw new Failure("native external uniform block size mismatch: "+block.name());
            var expected=sources.get(block.index());int index=activeBlocks.size();List<Integer> indices=new ArrayList<>();
            for(var declared:expected.members()) {
                var actual=memberAt(layout,declared.offset());if(actual==null)throw new Failure("native external member missing: "+declared.name());
                int matrix=columns(declared.type())>0?16:0;
                for(var used:layouts) {
                    var member=memberAt(used,declared.offset());
                    if(member!=null)verifyMember(member,declared.type(),declared.count(),declared.array(),declared.offset(),declared.stride(),matrix,declared.rowMajor());
                }
                // Explicit std140 retains every declared member when the block is active, including unused members.
                String name=(expected.instance()==null?"":GlShaderProgramStore.Sampler.arrayName(block.name())+".")+glName(actual.name())+(actual.shape().array()?"[0]":"");indices.add(reflected.size());
                reflected.add(new GlProgramReflection.ActiveUniform(name,declared.type(),GlProgramReflection.glType(declared.type()),actual.shape().count(),actual.shape().array(),
                        index,actual.offset(),actual.arrayStride(),actual.matrixStride(),actual.rowMajor(),stages));
            }
            activeBlocks.add(new GlShaderProgramStore.UniformBlock(index,block.name(),layout.size(),block.binding(),block.members()));
            activeBindings.add(bindings.get(block.index()));
            reflectedBlocks.add(new GlProgramReflection.Block(index,block.name(),layout.size(),block.binding(),stages,indices));
        }
        return new Reflected(List.copyOf(activeBlocks),List.copyOf(activeBindings),new GlProgramReflection.Result(reflected,reflectedBlocks));
    }
    private static GlProgramReflection.Member memberAt(GlProgramReflection.NativeBlock block,int offset) {
        if(block==null)return null;return block.members().stream().filter(m->m.offset()==offset).findFirst().orElse(null);
    }
    private static void verifyMember(GlProgramReflection.Member actual,String type,int count,boolean array,int offset,int stride,int matrixStride,boolean rowMajor) {
        if(!GlProgramReflection.equivalent(actual.shape(),GlProgramReflection.declaredShape(type,count,array))||actual.offset()!=offset||
                array&&actual.arrayStride()!=stride||actual.matrixStride()!=matrixStride||matrixStride>0&&actual.rowMajor()!=rowMajor)
            throw new Failure("native std140 member layout/type mismatch: "+actual.name());
    }
    @Override public void close(){if(compiler!=0){shaderc_compiler_release(compiler);compiler=0;}}
}
