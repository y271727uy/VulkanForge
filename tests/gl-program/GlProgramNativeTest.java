package test.glprogram;

import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore;
import net.vulkanmod.gl.GlObjectNames;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class GlProgramNativeTest {
    private static int assertions;
    private static void check(boolean condition,String message){assertions++;if(!condition)throw new AssertionError(message);}
    private static int shader(GlShaderProgramStore store,int type,String source){int id=store.createShader(type);store.shaderSource(id,source);store.compileShader(id);check(store.getShaderi(id,0x8B81)==1,store.getShaderInfoLog(id,65536));return id;}
    private static int program(GlShaderProgramStore store,int vertex,int fragment){int id=store.createProgram();store.attachShader(id,vertex);store.attachShader(id,fragment);store.linkProgram(id);check(store.getProgrami(id,0x8B82)==1,store.getProgramInfoLog(id,65536));return id;}
    private static void apiError(int code,Runnable action,String message) {
        try {action.run();throw new AssertionError("missing API error: "+message);}
        catch(GlShaderProgramStore.ApiException actual){check(actual.errorCode()==code,message+" code="+actual.errorCode());}
    }
    private static void rejectsBlock(GlShaderProgramStore store,String declaration,String diagnostic) {
        int id=store.createShader(0x8B30);
        store.shaderSource(id,"#version 450\nout vec4 color; "+declaration+" void main(){color=vec4(1);}");store.compileShader(id);
        check(store.getShaderi(id,0x8B81)==0,"unsupported declaration must fail: "+declaration);
        String log=store.getShaderInfoLog(id,65536);
        check(!log.isBlank()&&log.toLowerCase(Locale.ROOT).contains(diagnostic.toLowerCase(Locale.ROOT)),"explicit diagnostic expected: "+log);
    }
    private static int blockProgram(GlShaderProgramStore store,String vb,String fb,boolean success,String diagnostic) {
        int v=shader(store,0x8B31,"#version 450\n"+vb+" void main(){gl_Position=vec4(0,0,0,1);}");
        int f=shader(store,0x8B30,"#version 450\nout vec4 color; "+fb+" void main(){color=vec4(1);}");
        int p=store.createProgram();store.attachShader(p,v);store.attachShader(p,f);store.linkProgram(p);
        check(store.getProgrami(p,0x8B82)==(success?1:0),"block link outcome: "+store.getProgramInfoLog(p,65536));
        if(!success)check(store.getProgramInfoLog(p,65536).contains(diagnostic),store.getProgramInfoLog(p,65536));
        return p;
    }
    private record Decoration(int target,int member,int kind,int value) { }
    private static List<Decoration> decorations(byte[] spirv) {
        IntBuffer words=ByteBuffer.wrap(spirv).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();List<Decoration> result=new ArrayList<>();
        for(int i=5;i<words.limit();) {
            int header=words.get(i),count=header>>>16,op=header&65535;
            if(count==0)throw new AssertionError("invalid SPIR-V instruction");
            if(op==72&&count>=5)result.add(new Decoration(words.get(i+1),words.get(i+2),words.get(i+3),words.get(i+4)));
            if(op==71&&count>=4)result.add(new Decoration(words.get(i+1),-1,words.get(i+2),words.get(i+3)));
            i+=count;
        }
        return result;
    }
    private static void testUniformBlocks(GlShaderProgramStore store) {
        String layout="vec3 tint; float alpha; float weights[2]; mat3 transform; vec2 single[1]; mat2 matrices[2];";
        String block="layout(std140,binding=5) uniform Audit { "+layout+" } audit;";
        // Multiple declarations on a line and blocks after functions must never be missed.
        int v=shader(store,0x8B31,"#version 450\nuniform float scale; uniform sampler2D image; "+block+
                " void main(){gl_Position=vec4(audit.tint*scale,audit.alpha)+vec4(audit.weights[1]+audit.transform[1][1]+audit.single[0].x+audit.matrices[1][1][1]);}");
        int f=shader(store,0x8B30,"#version 450\nout vec4 color; layout(std140) uniform Audit { "+layout+" } other; "+
                "layout(std140) uniform Second { ivec2 pair; bool flag; uint value; }; "+
                "void main(){color=vec4(other.tint,other.alpha)+vec4(pair.x+int(flag)+int(value));}");
        int p=program(store,v,f);store.useProgram(p);var exe=store.currentExecutable();
        check(exe.uniformBlocks().size()==2,"cross-stage blocks merged by block name");
        var audit=exe.uniformBlocks().get(0);var second=exe.uniformBlocks().get(1);
        check(audit.index()==0&&audit.name().equals("Audit")&&audit.size()==176,"std140 block index/name/size: "+audit);
        int[] offsets={0,12,16,48,96,112},strides={12,4,16,48,16,32};
        for(int i=0;i<offsets.length;i++){var m=audit.members().get(i);check(m.offset()==offsets[i]&&m.stride()==strides[i],"audited offset/stride "+m);}
        check(audit.members().get(4).array()&&audit.members().get(4).count()==1,"array[1] still uses std140 array alignment");
        check(audit.binding()==2&&second.binding()==3&&exe.samplers().get(0).binding()==1,"external descriptors after samplers and GenericUniforms");
        check(exe.uniformSize()==16,"ordinary uniforms remain in independent GenericUniforms block");
        check(exe.uniformBlockBinding(0)==5&&exe.uniformBlockBinding(1)==0,"one-stage explicit binding and default zero binding");
        check(store.getUniformBlockIndex(p,"Audit")==0&&store.getUniformBlockIndex(p,"Second")==1,"name to index lookup");
        check(store.getUniformBlockIndex(p,"audit")==-1&&store.getUniformBlockIndex(p,"missing")==-1,"instance/unknown block returns INVALID_INDEX");
        check(store.getUniformLocation(p,"audit.tint")==-1&&store.getUniformLocation(p,"pair")==-1,"block members never become ordinary uniform locations");
        store.uniformBlockBinding(p,0,31);check(exe.uniformBlockBinding(0)==31&&audit.binding()==2,"mutable GL binding independent from descriptor");
        apiError(0x501,()->store.uniformBlockBinding(p,-1,0),"negative block index");
        apiError(0x501,()->store.uniformBlockBinding(p,2,0),"unknown block index");
        apiError(0x501,()->store.uniformBlockBinding(p,0,32),"binding upper bound");
        apiError(0x501,()->store.uniformBlockBinding(p,0,-1),"negative binding");
        apiError(0x501,()->store.getUniformBlockIndex(p,null),"null name");
        apiError(0x501,()->store.getUniformBlockIndex(Integer.MAX_VALUE,"Audit"),"unknown program");
        apiError(0x502,()->store.getUniformBlockIndex(v,"Audit"),"shader is not a program");
        int unlinked=store.createProgram();apiError(0x502,()->store.getUniformBlockIndex(unlinked,"Audit"),"unlinked lookup");
        apiError(0x502,()->store.uniformBlockBinding(unlinked,0,0),"unlinked block binding");
        List<Decoration> nativeLayout=decorations(exe.vertexSpirv());boolean matchingOffsets=false;
        for(var decoration:nativeLayout)if(decoration.member==0&&decoration.kind==35&&decoration.value==0) {
            int struct=decoration.target;boolean matches=true;
            for(int i=0;i<offsets.length;i++)matches&=nativeLayout.contains(new Decoration(struct,i,35,offsets[i]));
            if(matches){matchingOffsets=true;check(nativeLayout.contains(new Decoration(struct,3,7,16)),"real shaderc mat3 matrix stride 16");}
        }
        check(matchingOffsets,"real shaderc SPIR-V agrees with all std140 offsets");
        check(nativeLayout.stream().anyMatch(d->d.kind==6&&d.value==16),"real shaderc scalar/vec2 array stride 16");
        check(nativeLayout.stream().anyMatch(d->d.kind==6&&d.value==32),"real shaderc mat2 array stride 32");
        check(nativeLayout.stream().anyMatch(d->d.kind==33&&d.value==2),"real shaderc external descriptor binding 2");
        store.linkProgram(p);check(store.getProgrami(p,0x8B82)==1,store.getProgramInfoLog(p,65536));
        var relinked=store.currentExecutable();check(!store.isExecutableLive(exe)&&relinked.generation()>exe.generation(),"successful relink retires prior executable");
        check(relinked.uniformBlockBinding(0)==5&&relinked.uniformBlockBinding(1)==0,"relink restores explicit/default points");
        store.uniformBlockBinding(p,0,9);store.shaderSource(f,"#version 450\nnot valid GLSL");store.compileShader(f);store.linkProgram(p);
        check(store.getProgrami(p,0x8B82)==0&&store.currentExecutable()==relinked&&store.isExecutableLive(relinked),"failed relink retains current old executable like existing store");
        check(relinked.uniformBlockBinding(0)==9,"failed relink retains executable binding data");
        apiError(0x502,()->store.getUniformBlockIndex(p,"Audit"),"failed-link lookup rejected");
        int defaults=blockProgram(store,"layout(std140) uniform Plain { mat4 model; };","",true,"");store.useProgram(defaults);
        check(store.currentExecutable().uniformBlocks().get(0).binding()==1&&store.currentExecutable().uniformBlockBinding(0)==0,"no samplers still reserves GenericUniforms zero");
        int same=blockProgram(store,"layout(std140,binding=7) uniform Shared { vec4 value; };","layout(binding=7,std140) uniform Shared { vec4 value; };",true,"");
        store.useProgram(same);check(store.currentExecutable().uniformBlockBinding(0)==7,"matching explicit bindings accepted");
        int reverse=blockProgram(store,"layout(std140) uniform Reverse { mat2x2 value; };","layout(std140,binding=3) uniform Reverse { mat2x2 value; };",true,"");
        store.useProgram(reverse);check(store.currentExecutable().uniformBlockBinding(0)==3,"fragment-only explicit binding accepted");
        int afterFunction=blockProgram(store,"void helper(){} layout(std140) uniform After { vec4 value; };","",true,"");
        check(store.getUniformBlockIndex(afterFunction,"After")==0,"block after a function on same line is not missed");
        blockProgram(store,"layout(std140) uniform Clash { vec3 v; float f; };","layout(std140) uniform Clash { vec4 v; float f; };",false,"stage layout mismatch");
        blockProgram(store,"layout(std140) uniform Clash { float v[1]; };","layout(std140) uniform Clash { float v; };",false,"stage layout mismatch");
        blockProgram(store,"layout(std140,binding=1) uniform Clash { vec4 v; };","layout(std140,binding=2) uniform Clash { vec4 v; };",false,"stage binding mismatch");
        blockProgram(store,"layout(std140) uniform Named { vec4 v; } named;","layout(std140) uniform Named { vec4 v; };",false,"stage layout mismatch");
        int alias=blockProgram(store,"layout(std140) uniform Alias { mat3 v; };","layout(std140) uniform Alias { mat3x3 v; };",true,"");
        check(store.getUniformBlockIndex(alias,"Alias")==0,"square matrix aliases have matching block types");
        for(String bad:List.of("layout(shared) uniform Bad { vec4 v; };","layout(packed) uniform Bad { vec4 v; };","uniform Bad { vec4 v; };",
                "layout(std140,column_major) uniform Bad { mat3 v; };", "layout(std140,row_major) uniform Bad { mat3 v; };","layout(std140) uniform Bad { layout(offset=16) vec4 v; };",
                "layout(std140) uniform Bad { vec4 v[]; };","layout(std140) uniform Bad { vec4 v; } instances[2];",
                "layout(std140) uniform Bad { mat2x3 v; };","layout(std140) uniform Bad { double v; };",
                "layout(std140) uniform Bad { vec4 a,b; };"))rejectsBlock(store,bad,"unsupported");
        rejectsBlock(store,"layout(std430) buffer Bad { vec4 v; };","SSBO");
        rejectsBlock(store,"struct S { vec4 v; }; layout(std140) uniform Bad { S v; };","struct");
        rejectsBlock(store,"layout(std140,binding=32) uniform Bad { vec4 v; };","binding");
        rejectsBlock(store,"layout(std140) uniform Bad { vec4 v[4097]; };","64KiB");
        int max=blockProgram(store,"layout(std140,binding=31) uniform Max { vec4 v[4096]; };","",true,"");store.useProgram(max);
        check(store.currentExecutable().uniformBlocks().get(0).size()==65536,"64KiB block boundary accepted");
        StringBuilder many=new StringBuilder();for(int i=0;i<8;i++)many.append("layout(std140) uniform B").append(i).append(" { vec4 v; } b").append(i).append("; ");
        blockProgram(store,many.toString(),"",false,"7-block");
        int seventh=many.lastIndexOf("layout(std140)");
        int seven=blockProgram(store,many.substring(0,seventh),"",true,"");store.useProgram(seven);
        check(store.currentExecutable().uniformBlocks().size()==7,"exactly seven external blocks accepted");
        blockProgram(store,"layout(std140) uniform GenericUniforms { vec4 v; };","",false,"reserved");
        System.out.println("PASS real shaderc UBO declarations, layouts, reflection, binding APIs and relink semantics");
    }
    private static void testAttributes(GlShaderProgramStore store) {
        int f=shader(store,0x8B30,"#version 450\nout vec4 color; void main(){color=vec4(1);}");
        int v=shader(store,0x8B31,"#version 450\n"+
                "in vec4 automatic; layout(location=3) in mat2x3 explicitMatrix; in vec4 bound; "+
                "in mat2 transforms[2]; in vec2 singles[1]; in vec4 unused; in vec4 dead; "+
                "void main(){vec4 ignored=dead; gl_Position=automatic+bound+vec4(explicitMatrix[0]+explicitMatrix[1],1)+"+
                "vec4(transforms[0][0]+transforms[0][1]+transforms[1][0]+transforms[1][1]+singles[0],0,1);}");
        int p=store.createProgram();store.attachShader(p,v);store.attachShader(p,f);
        apiError(0x502,()->store.getAttribLocation(p,"bound"),"unlinked attribute query");
        apiError(0x501,()->store.bindAttribLocation(p,-1,"bound"),"negative attribute index");
        apiError(0x501,()->store.bindAttribLocation(p,16,"bound"),"attribute limit 16");
        apiError(0x501,()->store.bindAttribLocation(p,0,null),"null attribute binding");
        apiError(0x502,()->store.bindAttribLocation(p,0,"gl_Position"),"reserved attribute binding");
        apiError(0x501,()->store.bindAttribLocation(Integer.MAX_VALUE,0,"bound"),"unknown program binding");
        apiError(0x502,()->store.bindAttribLocation(v,0,"bound"),"shader object attribute binding");
        store.bindAttribLocation(p,0,"explicitMatrix");store.bindAttribLocation(p,2,"bound");
        store.bindAttribLocation(p,3,"unused");store.bindAttribLocation(p,3,"dead");
        store.linkProgram(p);check(store.getProgrami(p,0x8B82)==1,store.getProgramInfoLog(p,65536));store.useProgram(p);
        var exe=store.currentExecutable();
        check(store.getAttribLocation(p,"explicitMatrix")==3,"explicit location wins over prebinding");
        check(store.getAttribLocation(p,"bound")==2&&store.getAttribLocation(p,"automatic")==0,"prebinding wins over auto assignment");
        check(store.getAttribLocation(p,"transforms")==5&&store.getAttribLocation(p,"singles")==1,"auto allocation finds free contiguous matrix/array ranges");
        check(store.getAttribLocation(p,"transforms[0]")==5&&store.getAttribLocation(p,"transforms[1]")==7,"matrix array element locations");
        check(store.getAttribLocation(p,"transforms[2]")==-1&&store.getAttribLocation(p,"transforms[-1]")==-1&&store.getAttribLocation(p,"transforms[999999999999999]")==-1,"invalid array locations");
        check(store.getAttribLocation(p,"singles[0]")==1,"array of one preserved");
        check(store.getAttribLocation(p,"automatic[0]")==-1&&store.getAttribLocation(p,"explicitMatrix[0]")==-1,"non-array scalar/vector/matrix inputs reject element query");
        var single=exe.inputs().stream().filter(i->i.name().equals("singles")).findFirst().orElseThrow();
        check(single.array()&&single.count()==1,"single-element input array preserves shape metadata");
        check(!new GlShaderProgramStore.Input(0,"legacy","float").array()&&new GlShaderProgramStore.Input(0,"legacyArray","vec2",2).array(),"three/four argument Input constructors retained");
        check(store.getAttribLocation(p,"unused")==-1&&store.getAttribLocation(p,"dead")==-1&&store.getAttribLocation(p,"missing")==-1&&store.getAttribLocation(p,"gl_VertexID")==-1,"native reflection removes unused/dead inputs");
        check(exe.inputs().size()==5,"active metadata excludes dead attributes");
        var transforms=exe.inputs().stream().filter(i->i.name().equals("transforms")).findFirst().orElseThrow();
        check(transforms.count()==2&&transforms.columns()==2&&transforms.componentsPerColumn()==2&&transforms.locationWidth()==4,"matrix array draw metadata");
        var matrix=exe.inputs().stream().filter(i->i.name().equals("explicitMatrix")).findFirst().orElseThrow();
        check(matrix.columns()==2&&matrix.componentsPerColumn()==3&&matrix.locationWidth()==2,"non-square matrix draw metadata");
        check(new GlShaderProgramStore.Input(0,"legacy","vec3").count()==1,"three-argument Input constructor retained");
        Set<Integer> nativeLocations=new HashSet<>();for(var d:decorations(exe.vertexSpirv()))if(d.kind==30)nativeLocations.add(d.value);
        check(nativeLocations.equals(Set.of(0,1,2,3,5)),"real vertex SPIR-V location decorations agree with metadata: "+nativeLocations);
        check(decorations(exe.vertexSpirv()).stream().anyMatch(d->d.kind==11&&d.value==1),"real vertex SPIR-V has PointSize builtin member");
        apiError(0x501,()->store.getAttribLocation(p,null),"null attribute query");
        apiError(0x502,()->store.getAttribLocation(v,"bound"),"shader object attribute query");
        store.bindAttribLocation(p,10,"bound");check(store.getAttribLocation(p,"bound")==2&&store.currentExecutable()==exe,"binding change deferred until link");
        store.linkProgram(p);check(store.getProgrami(p,0x8B82)==1,store.getProgramInfoLog(p,65536));
        check(store.getAttribLocation(p,"bound")==10&&store.getAttribLocation(p,"explicitMatrix")==3&&!store.isExecutableLive(exe),"successful relink applies bindings and preserves explicit layout");
        var relinked=store.currentExecutable();store.bindAttribLocation(p,3,"bound");store.linkProgram(p);
        check(store.getProgrami(p,0x8B82)==0&&store.getProgramInfoLog(p,65536).contains("overlap"),"active prebind overlap fails link");
        check(store.currentExecutable()==relinked&&store.isExecutableLive(relinked),"failed attribute link preserves old executable");
        apiError(0x502,()->store.getAttribLocation(p,"bound"),"failed-link attribute query");
        int edge=shader(store,0x8B31,"#version 450\nin mat4 matrices[4]; void main(){gl_Position=matrices[0]*matrices[1]*matrices[2]*matrices[3]*vec4(1);}");
        int q=program(store,edge,f);store.useProgram(q);check(store.currentExecutable().inputs().get(0).locationWidth()==16,"exactly 16 matrix-array locations accepted");
        store.bindAttribLocation(q,1,"matrices");store.linkProgram(q);check(store.getProgrami(q,0x8B82)==0&&store.getProgramInfoLog(q,65536).contains("16"),"matrix-array range overflow fails link");
        int overflow=shader(store,0x8B31,"#version 450\nlayout(location=15) in mat2 m; void main(){gl_Position=vec4(m[0]+m[1],0,1);}");
        int r=store.createProgram();store.attachShader(r,overflow);store.attachShader(r,f);store.linkProgram(r);
        check(store.getProgrami(r,0x8B82)==0&&store.getProgramInfoLog(r,65536).contains("16"),"explicit matrix range overflow fails link");
        String[] unsupportedDeclarations={"layout(location=1) out vec4 color;",
                "layout(location=1) out vec4 value;","layout(location=1) uniform vec4 value;"};
        for(int i=0;i<unsupportedDeclarations.length;i++) {
            int unsupported=store.createShader(i==0?0x8B30:0x8B31);
            store.shaderSource(unsupported,"#version 450\n"+unsupportedDeclarations[i]+" void main(){} ");store.compileShader(unsupported);
            check(store.getShaderi(unsupported,0x8B81)==0&&store.getShaderInfoLog(unsupported,65536).contains("only for vertex inputs"),"unsupported explicit IO/uniform location rejected clearly: "+unsupportedDeclarations[i]);
        }
        store.bindAttribLocation(q,0,"matrices[0]");store.linkProgram(q);
        check(store.getProgrami(q,0x8B82)==1&&store.getAttribLocation(q,"matrices")==0&&store.getAttribLocation(q,"matrices[3]")==12,"array first-element prebinding canonicalizes to base name");
        int scalar=shader(store,0x8B31,"#version 450\nin float scalar; void main(){gl_Position=vec4(scalar);}");
        int scalarProgram=program(store,scalar,f);
        check(store.getAttribLocation(scalarProgram,"scalar")==0&&store.getAttribLocation(scalarProgram,"scalar[0]")==-1,"real scalar input has no array element zero");
        for(String body:List.of("gl_Position=vec4(0);gl_PointSize=3.0;","gl_Position=vec4(gl_PointSize);")) {
            int pointSize=store.createShader(0x8B31);store.shaderSource(pointSize,"#version 450\nvoid main(){"+body+"}");store.compileShader(pointSize);
            check(store.getShaderi(pointSize,0x8B81)==0&&store.getShaderInfoLog(pointSize,65536).contains("fixed-size points only"),"user programmable point size must be rejected explicitly");
        }
        System.out.println("PASS native active vertex attributes, explicit/prebind/auto priority, contiguous ranges, matrix/array metadata and relink APIs");
    }
    public static void main(String[] args)throws Exception{
        try(var store=new GlShaderProgramStore();var jar=new ZipFile(args[0])){
            var ids=new LinkedHashMap<String,Integer>();
            for(String resource:List.of("image.fsh","image.vsh","gui_image.vsh","screen.vsh","round.fsh","panel_bg.fsh","round_box.fsh","progress_round_box.fsh","frame_round_box.fsh","filled_frame_round_box.fsh","round_line.fsh")){
                String path="assets/ldlib/shaders/"+resource;String source=new String(jar.getInputStream(jar.getEntry(path)).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                ids.put(resource,shader(store,resource.endsWith("vsh")?0x8B31:0x8B30,source));System.out.println("PASS native stage "+resource);
            }
            for(String fragment:List.of("round.fsh","panel_bg.fsh","round_box.fsh","progress_round_box.fsh","frame_round_box.fsh","filled_frame_round_box.fsh","round_line.fsh")){
                int p=program(store,ids.get("screen.vsh"),ids.get(fragment));store.useProgram(p);var exe=store.currentExecutable();
                check(exe.vertexSpirv().length>20&&exe.fragmentSpirv().length>20,"real SPIR-V required");
                check(exe.inputs().size()==1&&exe.inputs().get(0).type().equals("vec3")&&exe.inputs().get(0).location()==0,"POSITION input");
                check(exe.uniformData().isDirect()&&exe.uniformData().order()==ByteOrder.nativeOrder()&&exe.uniformSize()%16==0,"native std140 data");
                store.uniformFloats(store.getUniformLocation(p,"GuiScale"),2f);store.uniformFloats(store.getUniformLocation(p,"ScreenSize"),1920,1080);
                System.out.println("PASS native linked pair screen.vsh + "+fragment+" ubo="+exe.uniformSize());
            }
            int bad=store.createShader(0x8B30);store.shaderSource(bad,"#version 150\nout vec4 color;void main(){this is not glsl;}");store.compileShader(bad);
            check(store.getShaderi(bad,0x8B81)==0,"syntax error must fail");check(!store.getShaderInfoLog(bad,65536).isBlank(),"real diagnostic required");
            int v=shader(store,0x8B31,"#version 150\nin vec3 Position;\nout vec2 uv;\nuniform mat3 M=mat3(2.0);\nvoid main(){uv=Position.xy;gl_Position=vec4(Position,1);}");
            int f=shader(store,0x8B30,"#version 150\nin vec2 uv;\nout vec4 color;\nuniform vec3 tint=vec3(0.1,0.2,0.3);\nuniform float alpha=0.75;\nuniform sampler2D image;\nvoid main(){color=texture(image,uv)*vec4(tint,alpha);}");
            int p=program(store,v,f);store.useProgram(p);var first=store.currentExecutable();
            check(first.samplers().size()==1&&first.samplers().get(0).binding()==1&&first.samplers().get(0).slot()==0,"stable sampler layout");
            int sampler=store.getUniformLocation(p,"image");store.uniformInts(sampler,7);check(first.samplerUnit("image")==7,"texture unit independent from slot");
            int matrix=store.getUniformLocation(p,"M");FloatBuffer data=FloatBuffer.wrap(new float[]{1,2,3,4,5,6,7,8,9});store.uniformMatrix(matrix,3,true,data);
            check(data.position()==0,"matrix input position preserved");ByteBuffer bytes=first.uniformData();check(bytes.getFloat(0)==1&&bytes.getFloat(4)==4&&bytes.getFloat(16)==2,"mat3 std140 transpose");
            check(Math.abs(bytes.getFloat(48)-.1)<.00001&&bytes.getFloat(60)==.75f,"vec3 plus float std140 packing/defaults actual="+bytes.getFloat(48)+","+bytes.getFloat(60)+" size="+first.uniformSize());
            boolean wrong=false;try{store.uniformInts(matrix,1);}catch(GlShaderProgramStore.ApiException expected){wrong=expected.errorCode()==0x502;}check(wrong,"typed setters reject mismatch");
            store.linkProgram(p);check(!store.isExecutableLive(first),"old executable invalid after successful relink");
            boolean stale=false;try{store.uniformMatrix(matrix,3,false,data);}catch(GlShaderProgramStore.ApiException expected){stale=true;}check(stale,"old locations stale");
            store.useProgram(p);var second=store.currentExecutable();check(second.generation()>first.generation()&&second.samplerUnit("image")==0,"relink resets defaults");
            store.deleteShader(v);check(store.getShaderi(v,0x8B80)==1,"attached shader pending delete");
            store.deleteProgram(p);check(store.currentExecutable()==second,"current deleted program retained until unbind");store.useProgram(0);check(!store.isExecutableLive(second),"deleted program retired on unbind");
            boolean removed=false;try{store.getShaderi(v,0x8B81);}catch(GlShaderProgramStore.ApiException expected){removed=true;}check(removed,"pending shader freed with program");
            int incompatible=shader(store,0x8B30,"#version 150\nin vec3 uv;\nout vec4 color;void main(){color=vec4(uv,1);}");
            int invalid=store.createProgram();store.attachShader(invalid,ids.get("screen.vsh"));store.attachShader(invalid,incompatible);store.linkProgram(invalid);check(store.getProgrami(invalid,0x8B82)==0,"IO mismatch fails actual link");
            store.uniformFloats(-1,1);check(GlObjectNames.allocate()!=store.createProgram(),"allocator never reuses names");
            int unicode=store.createShader(0x8B30);String unicodeSource="#version 150\n// 中文😀\nout vec4 color;void main(){color=vec4(1);}";
            store.shaderSource(unicode,unicodeSource);check(store.getShaderi(unicode,0x8B88)==unicodeSource.getBytes(java.nio.charset.StandardCharsets.UTF_8).length+1,"source length is UTF8 bytes");
            store.compileShader(unicode);check(store.getShaderi(unicode,0x8B81)==1,"comment/unicode valid shader compiles");
            String compileLog=store.getShaderInfoLog(unicode,65536);check(compileLog.contains("version-floor retry"),"version compatibility policy is explicit");
            check(store.getShaderi(unicode,0x8B84)==compileLog.getBytes(java.nio.charset.StandardCharsets.UTF_8).length+1,"log byte length");
            check(store.getShaderInfoLog(unicode,0).isEmpty()&&store.getShaderInfoLog(unicode,1).isEmpty(),"zero/terminator-only maxLog");
            int commentV=shader(store,0x8B31,"#version 150\n/* uniform vec4 bogus; */\nin vec3 Position;\nvoid main(){gl_Position=vec4(Position,1);}");
            int commentF=shader(store,0x8B30,"#version 150\nout vec4 color;\nuniform vec4 tint=vec4(30.0)/255.0; // real initializer\nvoid main(){color=tint;}");
            int comments=program(store,commentV,commentF);store.useProgram(comments);check(store.getUniformLocation(comments,"bogus")==-1,"comments are not declarations");check(Math.abs(store.currentExecutable().uniformData().getFloat(0)-30f/255f)<.00001,"constructor arithmetic defaults");
            testUniformBlocks(store);
            testAttributes(store);
            System.out.println("PASS assertions="+assertions+" statistics="+store.statistics());
        }
    }
}
