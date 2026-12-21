package net.vulkanmod.integration.opengl;

import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore.ApiException;
import net.vulkanmod.vulkan.VRenderSystem;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import static net.vulkanmod.integration.opengl.GlProgramRuntime.store;
import static org.lwjgl.opengl.GL43C.*;

final class GlResources {
    private GlResources() {}
    private static void report(ApiException e) { VRenderSystem.getCompatState().errors().record(e.errorCode()); }
    private static ApiException invalid() { return new ApiException(GL_INVALID_ENUM,"unsupported interface or property"); }

    private static int count(int p,int type) {
        if (store().getProgrami(p,GL_LINK_STATUS)==0) throw new ApiException(GL_INVALID_OPERATION,"program unlinked");
        var compute=store().computeProgram(p);
        return switch(type) {
            case GL_PROGRAM_INPUT -> store().getProgrami(p,GL_ACTIVE_ATTRIBUTES);
            case GL_PROGRAM_OUTPUT -> store().outputs(p).size();
            case GL_UNIFORM -> compute==null ? store().getProgrami(p,GL_ACTIVE_UNIFORMS) : compute.uniformCount()+compute.images().size();
            case GL_UNIFORM_BLOCK -> store().getProgrami(p,GL_ACTIVE_UNIFORM_BLOCKS);
            case GL_SHADER_STORAGE_BLOCK -> compute==null ? 0 : compute.blocks().size();
            default -> throw invalid();
        };
    }

    static int query(int p,int type,int pname) {
        try {
            int n=count(p,type);
            if (pname==GL_ACTIVE_RESOURCES) return n;
            if (pname!=GL_MAX_NAME_LENGTH && !(pname==GL_MAX_NUM_ACTIVE_VARIABLES && type==GL_UNIFORM_BLOCK))
                throw invalid();
            int max=0;
            for(int i=0;i<n;i++) max=Math.max(max,pname==GL_MAX_NAME_LENGTH ?
                    length(resource(p,type,i)) : store().activeUniformBlockProperty(p,i,GL_UNIFORM_BLOCK_ACTIVE_UNIFORMS)[0]);
            return max;
        } catch(ApiException e) { report(e); return 0; }
    }

    private static int length(String s) { return s.getBytes(StandardCharsets.UTF_8).length+1; }
    private static String resource(int p,int type,int i) {
        if (i<0 || i>=count(p,type)) throw new ApiException(GL_INVALID_VALUE,"resource index");
        return switch(type) {
            case GL_PROGRAM_INPUT -> store().activeAttrib(p,i).name();
            case GL_PROGRAM_OUTPUT -> store().outputs(p).get(i).name();
            case GL_UNIFORM -> computeImage(p,i)<0 ? store().activeUniform(p,i).name()
                    : store().computeProgram(p).images().get(computeImage(p,i)).name();
            case GL_UNIFORM_BLOCK -> store().activeUniformBlockName(p,i);
            case GL_SHADER_STORAGE_BLOCK -> store().computeProgram(p).blocks().get(i).name();
            default -> throw invalid();
        };
    }
    /** A compute program lists its uniforms and samplers first, then its storage images; -1 when not an image. */
    private static int computeImage(int p,int i) {
        var compute=store().computeProgram(p);
        return compute==null || i<compute.uniformCount() ? -1 : i-compute.uniformCount();
    }
    static String name(int p,int type,int i) { return name(p,type,i,Integer.MAX_VALUE); }
    static String name(int p,int type,int i,int size) {
        try {
            if(size<0) throw new ApiException(GL_INVALID_VALUE,"negative buffer size");
            String value=resource(p,type,i);
            int end=0, bytes=0;
            while(end<value.length()) {
                int next=value.offsetByCodePoints(end,1);
                bytes+=length(value.substring(end,next))-1;
                if (bytes>=size) break;
                end=next;
            }
            return value.substring(0,end);
        } catch(ApiException e) { report(e); return ""; }
    }

    private static int property(int p,int type,int i,String name,int key) {
        if(key==GL_NAME_LENGTH) return length(name);
        if(key==GL_REFERENCED_BY_COMPUTE_SHADER) return store().computeProgram(p)==null ? 0 : 1;
        if(type==GL_SHADER_STORAGE_BLOCK && key==GL_BUFFER_BINDING)
            return store().computeProgram(p).blocks().get(i).binding();
        if(type==GL_UNIFORM_BLOCK) {
            int prop=switch(key) {
                case GL_BUFFER_BINDING -> GL_UNIFORM_BLOCK_BINDING;
                case GL_BUFFER_DATA_SIZE -> GL_UNIFORM_BLOCK_DATA_SIZE;
                case GL_NUM_ACTIVE_VARIABLES -> GL_UNIFORM_BLOCK_ACTIVE_UNIFORMS;
                case GL_REFERENCED_BY_FRAGMENT_SHADER -> GL_UNIFORM_BLOCK_REFERENCED_BY_FRAGMENT_SHADER;
                case GL_REFERENCED_BY_VERTEX_SHADER -> GL_UNIFORM_BLOCK_REFERENCED_BY_VERTEX_SHADER;
                default -> throw invalid();
            };
            return store().activeUniformBlockProperty(p,i,prop)[0];
        }
        if(type==GL_PROGRAM_INPUT) {
            var a=store().activeAttrib(p,i);
            return switch(key) {
                case GL_TYPE -> a.type();
                case GL_ARRAY_SIZE -> a.size();
                case GL_LOCATION -> store().getAttribLocation(p,name);
                default -> throw invalid();
            };
        }
        if(type==GL_PROGRAM_OUTPUT) {
            var a=store().outputs(p).get(i);
            return switch(key) {
                case GL_LOCATION -> a.location();
                case GL_LOCATION_INDEX -> a.index();
                case GL_ARRAY_SIZE -> a.count();
                case GL_TYPE -> a.components()==1 ? new int[]{GL_FLOAT,GL_INT,GL_UNSIGNED_INT}[a.numericType()]
                        : new int[]{GL_FLOAT_VEC2,GL_INT_VEC2,GL_UNSIGNED_INT_VEC2}[a.numericType()]+a.components()-2;
                default -> throw invalid();
            };
        }
        if(type==GL_UNIFORM) {
            if (computeImage(p,i)>=0) return switch(key) {
                case GL_TYPE -> GL_IMAGE_2D;
                case GL_ARRAY_SIZE -> 1;
                case GL_LOCATION,GL_BLOCK_INDEX -> -1;
                default -> throw invalid();
            };
            var u=store().activeUniform(p,i);
            return switch(key) {
                case GL_TYPE -> u.type();
                case GL_ARRAY_SIZE -> u.size();
                case GL_LOCATION -> u.blockIndex()<0 ? store().getUniformLocation(p,name) : -1;
                case GL_BLOCK_INDEX -> u.blockIndex();
                case GL_OFFSET -> u.offset();
                case GL_ARRAY_STRIDE -> u.arrayStride();
                case GL_MATRIX_STRIDE -> u.matrixStride();
                case GL_IS_ROW_MAJOR -> u.rowMajor()?1:0;
                case GL_REFERENCED_BY_VERTEX_SHADER -> (u.stages()&1)!=0?1:0;
                case GL_REFERENCED_BY_FRAGMENT_SHADER -> (u.stages()&16)!=0?1:0;
                default -> throw invalid();
            };
        }
        throw invalid();
    }

    static void properties(int p,int type,int i,int[] keys,int[] length,int[] out) {
        properties(p,type,i,keys==null?null:IntBuffer.wrap(keys),length==null?null:IntBuffer.wrap(length),
                out==null?null:IntBuffer.wrap(out));
    }
    static void properties(int p,int type,int i,IntBuffer keys,IntBuffer length,IntBuffer out) {
        try {
            if(keys==null || !keys.hasRemaining() || out==null || out.isReadOnly()
                    || length!=null && (!length.hasRemaining() || length.isReadOnly()))
                throw new ApiException(GL_INVALID_VALUE,"invalid query buffers");
            String name=resource(p,type,i);
            var values=IntBuffer.allocate(out.remaining());
            for(int k=keys.position();k<keys.limit();k++) {
                int key=keys.get(k);
                if (key==GL_ACTIVE_VARIABLES && type==GL_UNIFORM_BLOCK) {
                    for(int n:store().activeUniformBlockProperty(p,i,GL_UNIFORM_BLOCK_ACTIVE_UNIFORM_INDICES))
                        if(values.hasRemaining()) values.put(n);
                } else {
                    int value=property(p,type,i,name,key);
                    if(values.hasRemaining()) values.put(value);
                }
            }
            int written=values.position();
            out.duplicate().put(values.flip());
            if(length!=null) length.put(length.position(),written);
        } catch(ApiException e) { report(e); }
    }
}
