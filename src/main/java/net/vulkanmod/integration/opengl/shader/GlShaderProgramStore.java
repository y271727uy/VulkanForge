package net.vulkanmod.integration.opengl.shader;

import net.vulkanmod.gl.GlObjectNames;
import java.nio.*;
import java.util.*;

/** Render-thread-owned GL object semantics; independent from Minecraft, a GL context and GPU pipelines. */
public final class GlShaderProgramStore implements AutoCloseable {
    public static final int MAX_UNIFORM_BUFFER_BINDINGS=net.vulkanmod.gl.GlBufferLimits.UNIFORM_BUFFER_BINDINGS,
            MAX_UNIFORM_BLOCKS=net.vulkanmod.gl.GlBufferLimits.MAX_EXTERNAL_UNIFORM_BLOCKS,
            MAX_UNIFORM_BLOCK_SIZE=net.vulkanmod.gl.GlBufferLimits.MAX_UNIFORM_BLOCK_SIZE;
    static final int INVALID_ENUM=0x500, INVALID_VALUE=0x501, INVALID_OPERATION=0x502;
    private final Map<Integer,Shader> shaders=new LinkedHashMap<>();
    private final Map<Integer,Program> programs=new LinkedHashMap<>();
    private final Map<Integer,Location> locations=new HashMap<>();
    private final Map<String,Long> stats=new LinkedHashMap<>();
    private GlProgramCompiler compiler;
    private int current, nextLocation=1;
    private long generation;
    private boolean closed;

    public GlShaderProgramStore() { }
    public static final class ApiException extends RuntimeException {
        private final int errorCode;
        public ApiException(int errorCode,String message) { super(message); this.errorCode=errorCode; }
        public int errorCode() { return errorCode; }
    }
    public static final int MAX_VERTEX_ATTRIBS=16;
    /** One active attribute: matrices occupy columns() locations per array element. */
    public record Input(int location,String name,String type,int count,boolean array) {
        public Input(int location,String name,String type) { this(location,name,type,1,false); }
        public Input(int location,String name,String type,int count) { this(location,name,type,count,count>1); }
        public int columns() { return type.matches("mat[234](?:x[234])?")?type.charAt(3)-'0':1; }
        public int componentsPerColumn() {
            if(type.matches("mat[234](?:x[234])?"))return type.charAt(type.length()-1)-'0';
            return type.matches("[iu]?vec[234]")?type.charAt(type.length()-1)-'0':1;
        }
        public int locationWidth() { return columns()*count; }
    }
    public record Sampler(int binding,int slot,String name) { }
    /** Descriptor binding is deliberately independent of the mutable GL binding point. */
    public record UniformBlock(int index,String name,int size,int binding,List<UniformBlockMember> members) {
        public UniformBlock { members=List.copyOf(members); }
    }
    public record UniformBlockMember(String name,String type,int count,boolean array,int offset,int stride) { }
    public static final class Executable {
        private final int program;
        private final long generation;
        private final byte[] vertex,fragment;
        final ByteBuffer data;
        final LinkedHashMap<String,GlProgramCompiler.Uniform> uniforms;
        final Map<String,Integer> units=new HashMap<>();
        private final List<Input> inputs;
        private final List<Sampler> samplers;
        private final List<UniformBlock> blocks;
        private final int[] blockBindings;
        Executable(int program,long generation,GlProgramCompiler.Linked linked) {
            this.program=program; this.generation=generation; vertex=linked.vertex(); fragment=linked.fragment();
            uniforms=linked.uniforms(); inputs=List.copyOf(linked.inputs()); samplers=List.copyOf(linked.samplers());
            blocks=List.copyOf(linked.blocks());blockBindings=linked.blockBindings().stream().mapToInt(Integer::intValue).toArray();
            data=ByteBuffer.allocateDirect(linked.size()).order(ByteOrder.nativeOrder());
            for(var u:uniforms.values()) {
                if(u.sampler()) units.put(u.name(),0);
                else write(u,u.defaults(),false);
            }
        }
        public int program() { return program; }
        public long generation() { return generation; }
        public byte[] vertexSpirv() { return vertex.clone(); }
        public byte[] fragmentSpirv() { return fragment.clone(); }
        public ByteBuffer uniformData() { return data.asReadOnlyBuffer().order(ByteOrder.nativeOrder()); }
        public int uniformSize() { return data.capacity(); }
        public List<Input> inputs() { return inputs; }
        public List<Sampler> samplers() { return samplers; }
        public List<UniformBlock> uniformBlocks() { return blocks; }
        public int uniformBlockBinding(int index) {
            if(index<0||index>=blocks.size())throw new ApiException(INVALID_VALUE,"uniform block index out of range");
            return blockBindings[index];
        }
        public int samplerUnit(String name) { return units.getOrDefault(name,0); }
        void write(GlProgramCompiler.Uniform u,double[] values,boolean transpose) {
            int n=u.components(),dim=u.dimension();
            for(int i=0;i<values.length;i++) {
                int element=i/n,component=i%n;
                int offset=u.offset()+element*u.stride();
                if(dim>0) { int col=component/dim,row=component%dim; offset+=col*16+row*4;
                    int src=element*n+(transpose?row*dim+col:component); data.putFloat(offset,(float)values[src]);
                } else if(u.integer()) data.putInt(offset+component*4,(int)values[i]);
                else data.putFloat(offset+component*4,(float)values[i]);
            }
        }
    }
    private static final class Shader {
        final int id,type; String source="",log="",compiledSource; boolean compiled,deleted; int references;
        Shader(int id,int type) { this.id=id;this.type=type; }
    }
    private static final class Program {
        final int id; final LinkedHashSet<Shader> attached=new LinkedHashSet<>();
        String log="";boolean linked,deleted;Executable executable;
        final Map<String,Integer> locations=new HashMap<>();
        final Map<String,Integer> attributeBindings=new LinkedHashMap<>();
        Program(int id) { this.id=id; }
    }
    private record Location(Executable executable,GlProgramCompiler.Uniform uniform) { }
    private void count(String name) { stats.merge(name,1L,Long::sum); }
    private void live() { if(closed) throw new ApiException(INVALID_OPERATION,"store closed"); }
    private Shader shader(int id) { live();Shader s=shaders.get(id);if(s==null) throw new ApiException(INVALID_VALUE,"unknown shader "+id);return s; }
    private Program program(int id) { live();Program p=programs.get(id);if(p==null) throw new ApiException(INVALID_VALUE,"unknown program "+id);return p; }
    private GlProgramCompiler compiler() { if(compiler==null) compiler=new GlProgramCompiler();return compiler; }
    public int createShader(int type) {
        live();if(type!=0x8B31 && type!=0x8B30) throw new ApiException(INVALID_ENUM,"only vertex/fragment shaders supported");
        int id=GlObjectNames.allocate();shaders.put(id,new Shader(id,type));count("shaderCreated");return id;
    }
    public void shaderSource(int id,String source) { var s=shader(id);if(source==null) throw new ApiException(INVALID_VALUE,"null source");s.source=source;s.compiled=false;s.compiledSource=null;s.log=""; }
    public void compileShader(int id) {
        var s=shader(id);s.compiled=false;s.compiledSource=null;s.log="";count("shaderCompileAttempts");
        try { var result=compiler().validate(s.type,s.source);s.compiledSource=result.source();s.log=result.log();s.compiled=true;count("shaderCompileSuccess");if(result.versionRaised())count("glsl150VersionFloorRetries"); }
        catch(GlUniformBlocks.Failure failure) { s.log=failure.getMessage();count("shaderCompileFailure"); }
    }
    public int getShaderi(int id,int pname) {
        var s=shader(id);return switch(pname) {
            case 0x8B81->s.compiled?1:0;case 0x8B80->s.deleted?1:0;case 0x8B84->s.log.isEmpty()?0:utf8Length(s.log)+1;
            case 0x8B88->utf8Length(s.source)+1;case 0x8B4F->s.type;default->throw new ApiException(INVALID_ENUM,"unknown shader query");};
    }
    public String getShaderInfoLog(int id,int maxLength) { return log(shader(id).log,maxLength); }
    public void deleteShader(int id) { if(id==0)return;var s=shader(id);s.deleted=true;if(s.references==0)shaders.remove(id);count("shaderDeleted"); }
    public int createProgram() { live();int id=GlObjectNames.allocate();programs.put(id,new Program(id));count("programCreated");return id; }
    public void attachShader(int program,int shader) {
        var p=program(program);var s=shader(shader);
        if(!p.attached.add(s))throw new ApiException(INVALID_OPERATION,"shader already attached");s.references++;
    }
    /** Records a binding for the next link; explicit shader locations take precedence. */
    public void bindAttribLocation(int program,int index,CharSequence name) {
        var p=attributeProgram(program);
        if(index<0||index>=MAX_VERTEX_ATTRIBS)throw new ApiException(INVALID_VALUE,"attribute index out of range");
        if(name==null)throw new ApiException(INVALID_VALUE,"null attribute name");
        String key=name.toString();
        if(key.startsWith("gl_"))throw new ApiException(INVALID_OPERATION,"reserved attribute name");
        if(key.endsWith("[0]"))key=key.substring(0,key.length()-3);
        p.attributeBindings.put(key,index);
    }
    public int getAttribLocation(int program,CharSequence name) {
        var p=attributeProgram(program);
        if(!p.linked||p.executable==null)throw new ApiException(INVALID_OPERATION,"attribute lookup requires linked program");
        if(name==null)throw new ApiException(INVALID_VALUE,"null attribute name");
        String key=name.toString();if(key.startsWith("gl_"))return -1;
        for(var input:p.executable.inputs) {
            if(input.name().equals(key))return input.location();
            String prefix=input.name()+"[";
            if(input.array()&&key.startsWith(prefix)&&key.endsWith("]")) {
                String element=key.substring(prefix.length(),key.length()-1);
                if(!element.matches("0|[1-9][0-9]*"))return -1;
                try {int index=Integer.parseInt(element);return index<input.count()?input.location()+index*input.columns():-1;}
                catch(NumberFormatException ignored) {return -1;}
            }
        }
        return -1;
    }
    private Program attributeProgram(int id) {
        live();if(shaders.containsKey(id))throw new ApiException(INVALID_OPERATION,"object is not a program: "+id);
        return program(id);
    }
    public void linkProgram(int id) {
        var p=program(id);p.linked=false;p.log="";count("programLinkAttempts");
        Shader vs=null,fs=null;
        try {
            for(var s:p.attached) {
                if(!s.compiled)throw new GlProgramCompiler.Failure("attached shader not compiled: "+s.id);
                if(s.type==0x8B31) { if(vs!=null)throw new GlProgramCompiler.Failure("multiple vertex shaders unsupported");vs=s; }
                else { if(fs!=null)throw new GlProgramCompiler.Failure("multiple fragment shaders unsupported");fs=s; }
            }
            if(vs==null||fs==null)throw new GlProgramCompiler.Failure("vertex and fragment stages required");
            var linked=compiler().link(vs.compiledSource,fs.compiledSource,p.attributeBindings);
            invalidateLocations(p);
            p.executable=new Executable(id,++generation,linked);p.log=linked.log();p.linked=true;count("programLinkSuccess");
        } catch(GlUniformBlocks.Failure failure) { p.log=failure.getMessage();count("programLinkFailure"); }
    }
    private void invalidateLocations(Program p) { for(int id:p.locations.values())locations.remove(id);p.locations.clear(); }
    public int getProgrami(int id,int pname) {
        var p=program(id);return switch(pname) {
            case 0x8B82->p.linked?1:0;case 0x8B80->p.deleted?1:0;case 0x8B84->p.log.isEmpty()?0:utf8Length(p.log)+1;
            case 0x8B85->p.attached.size();case 0x8B86->p.executable==null?0:p.executable.uniforms.size();
            default->throw new ApiException(INVALID_ENUM,"unknown program query");};
    }
    public String getProgramInfoLog(int id,int maxLength) { return log(program(id).log,maxLength); }
    private static int utf8Length(String value) { return value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length; }
    private static String log(String value,int max) {
        if(max<0)throw new ApiException(INVALID_VALUE,"negative maxLength");
        int end=0,bytes=0;
        while(end<value.length()) {int cp=value.codePointAt(end);int width=utf8Length(new String(Character.toChars(cp)));if(bytes+width>Math.max(0,max-1))break;bytes+=width;end+=Character.charCount(cp);}
        return value.substring(0,end);
    }
    public void deleteProgram(int id) { if(id==0)return;var p=program(id);p.deleted=true;if(current!=id)retire(p); }
    private void retire(Program p) { invalidateLocations(p);programs.remove(p.id);for(var s:p.attached) {s.references--;if(s.deleted&&s.references==0)shaders.remove(s.id);}p.attached.clear();count("programDeleted"); }
    public void useProgram(int id) {
        live();if(id!=0) {var p=program(id);if(!p.linked||p.executable==null)throw new ApiException(INVALID_OPERATION,"program not successfully linked");}
        int old=current;current=id;if(old!=id&&old!=0) {var p=programs.get(old);if(p!=null&&p.deleted)retire(p);}
    }
    public int currentProgram() { live();return current; }
    public int getUniformLocation(int program,CharSequence name) {
        var p=program(program);if(!p.linked)throw new ApiException(INVALID_OPERATION,"uniform lookup requires linked program");
        if(name==null)throw new ApiException(INVALID_VALUE,"null uniform name");
        String key=name.toString();if(key.endsWith("[0]"))key=key.substring(0,key.length()-3);
        var u=p.executable.uniforms.get(key);if(u==null)return -1;
        final String lookup=key;
        return p.locations.computeIfAbsent(lookup,k->{int id=nextLocation++;locations.put(id,new Location(p.executable,u));return id;});
    }
    private Program linkedBlockProgram(int id) {
        // GL distinguishes an unknown name from the name of a shader object.
        live();if(shaders.containsKey(id))throw new ApiException(INVALID_OPERATION,"object is not a program: "+id);
        var p=program(id);if(!p.linked||p.executable==null)throw new ApiException(INVALID_OPERATION,"uniform block operation requires linked program");
        return p;
    }
    public int getUniformBlockIndex(int program,CharSequence name) {
        var p=linkedBlockProgram(program);if(name==null)throw new ApiException(INVALID_VALUE,"null uniform block name");
        String key=name.toString();
        for(var block:p.executable.blocks)if(block.name().equals(key))return block.index();
        return -1; // GL_INVALID_INDEX is not an error.
    }
    public void uniformBlockBinding(int program,int blockIndex,int binding) {
        var p=linkedBlockProgram(program);
        if(blockIndex<0||blockIndex>=p.executable.blocks.size())throw new ApiException(INVALID_VALUE,"uniform block index out of range");
        if(binding<0||binding>=MAX_UNIFORM_BUFFER_BINDINGS)throw new ApiException(INVALID_VALUE,"uniform block binding out of range");
        p.executable.blockBindings[blockIndex]=binding;
    }
    private Location location(int id) {
        if(id==-1)return null;live();var l=locations.get(id);
        if(l==null||current==0||programs.get(current).executable!=l.executable)throw new ApiException(INVALID_OPERATION,"stale or foreign uniform location");return l;
    }
    public void uniformFloats(int location,float... values) {
        var l=location(location);if(l==null)return;var u=l.uniform;
        if(values==null||u.integer()||u.sampler()||u.dimension()>0||values.length!=u.components()*u.count())throw new ApiException(INVALID_OPERATION,"float uniform type/count mismatch");
        double[] v=new double[values.length];for(int i=0;i<v.length;i++)v[i]=values[i];l.executable.write(u,v,false);count("uniformWrites");
    }
    public void uniformInts(int location,int... values) {
        var l=location(location);if(l==null)return;var u=l.uniform;
        if(values==null||(!u.integer()&&!u.sampler())||values.length!=u.components()*u.count())throw new ApiException(INVALID_OPERATION,"integer uniform type/count mismatch");
        if(u.sampler()) {if(values[0]<0||values[0]>=32)throw new ApiException(INVALID_VALUE,"sampler unit out of range");l.executable.units.put(u.name(),values[0]);}
        else {double[] v=new double[values.length];for(int i=0;i<v.length;i++)v[i]=u.type().startsWith("b")?(values[i]==0?0:1):values[i];l.executable.write(u,v,false);}count("uniformWrites");
    }
    public void uniformMatrix(int location,int dimension,boolean transpose,FloatBuffer values) {
        var l=location(location);if(l==null)return;var u=l.uniform;
        if(values==null||dimension!=u.dimension()||dimension<2||values.remaining()!=u.components()*u.count())throw new ApiException(INVALID_OPERATION,"matrix uniform type/count mismatch");
        var copy=values.duplicate();double[] v=new double[copy.remaining()];for(int i=0;i<v.length;i++)v[i]=copy.get();l.executable.write(u,v,transpose);count("uniformWrites");
    }
    public Executable currentExecutable() { live();var p=programs.get(current);return p==null?null:p.executable; }
    public boolean isExecutableLive(Executable executable) { if(closed||executable==null)return false;var p=programs.get(executable.program);return p!=null&&p.executable==executable; }
    public Map<String,Long> statistics() {var copy=new LinkedHashMap<>(stats);copy.put("liveShaders",(long)shaders.size());copy.put("livePrograms",(long)programs.size());return Collections.unmodifiableMap(copy);}
    @Override public void close() { if(closed)return;closed=true;current=0;locations.clear();programs.clear();shaders.clear();if(compiler!=null)compiler.close(); }
}
