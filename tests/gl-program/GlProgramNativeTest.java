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
            System.out.println("PASS assertions="+assertions+" statistics="+store.statistics());
        }
    }
}
