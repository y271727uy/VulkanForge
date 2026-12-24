package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlVertexArray;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.VertexInputLayout;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import static org.lwjgl.vulkan.VK10.*;

/** CPU-only validation and packing. No pipeline or renderer is touched until a complete packet exists. */
public final class GlVertexDraw {
    public static final long MAX_PACKET_BYTES = 256L * 1024 * 1024;
    /** Expanded scalar/vector input at one shader location (matrix columns and arrays are expanded by caller). */
    public record Input(int location, String type) { }
    public static final class Packet implements AutoCloseable {
        public final ByteBuffer vertices, instances, indices;
        public final VertexInputLayout layout;
        public final int vertexCount, firstVertex, indexCount, indexType, instanceCount, topology;
        /** Indices were reordered to put GL's last (provoking) vertex first; see {@link GlPrimitiveRestart#emit}. */
        final boolean rotated;
        /** Set when the draw reads GL's buffers in place; vertices, instances and indices are null then. */
        final GlDirectDraw.Streams direct;
        Packet(ByteBuffer vertices, ByteBuffer instances, ByteBuffer indices, VertexInputLayout layout,
               int vertexCount, int firstVertex, int indexCount, int indexType, int instanceCount, int topology, boolean rotated) {
            this.rotated=rotated; this.direct=null;
            this.vertices=vertices; this.instances=instances; this.indices=indices; this.layout=layout;
            this.vertexCount=vertexCount; this.firstVertex=firstVertex; this.indexCount=indexCount;
            this.indexType=indexType; this.instanceCount=instanceCount; this.topology=topology;
        }
        Packet(GlDirectDraw.Streams direct, VertexInputLayout layout, int count, int firstVertex, boolean indexed,
               int indexType, int instanceCount, int topology) {
            this.direct=direct; this.layout=layout; this.indexType=indexType; this.instanceCount=instanceCount;
            this.topology=topology; this.rotated=false; this.vertices=null; this.instances=null; this.indices=null;
            this.vertexCount=indexed?0:count; this.firstVertex=indexed?0:firstVertex; this.indexCount=indexed?count:0;
        }
        private boolean indexed() { return indices!=null || direct!=null && indexCount!=0; }
        public boolean empty() { return instanceCount==0 || (!indexed() ? vertexCount==0 : indexCount==0); }
        /** Primitives the input assembler hands on, over all instances. */
        long primitives() {
            int size=switch(topology) {
                case VK_PRIMITIVE_TOPOLOGY_POINT_LIST -> 1;
                case VK_PRIMITIVE_TOPOLOGY_LINE_LIST -> 2;
                case VK_PRIMITIVE_TOPOLOGY_LINE_LIST_WITH_ADJACENCY -> 4;
                case VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST_WITH_ADJACENCY -> 6;
                default -> 3;
            };
            return (long)((indexed() ? indexCount : vertexCount)/size)*instanceCount;
        }
        @Override public void close() { MemoryUtil.memFree(vertices); MemoryUtil.memFree(instances); MemoryUtil.memFree(indices); if(direct!=null)MemoryUtil.memFree(direct.constants()); }
    }
    private static final class Invalid extends RuntimeException {
        final int code;
        Invalid(int code) { this.code=code; }
    }
    private static void require(boolean valid, int error) { if (!valid) throw new Invalid(error); }
    private static int bytes(long value) { require(value>=0 && value<=MAX_PACKET_BYTES && value<=Integer.MAX_VALUE,0x505); return (int)value; }
    private static ByteBuffer allocate(long size) { return MemoryUtil.memAlloc(bytes(size)).order(ByteOrder.nativeOrder()); }
    public static void rejectClientArray() { VRenderSystem.getCompatState().errors().record(0x502); }
    private GlVertexDraw() { }

    public static Packet prepare(List<Input> inputs, boolean programValid, int mode, int first, int count,
                                 boolean indexed, int indexType, long offset, int instanceCount, int baseVertex) {
        return prepare(inputs, programValid, mode, first, count, indexed, indexType, offset, instanceCount, baseVertex, 0);
    }

    /** baseInstance (GL 4.2) offsets only instanced-array fetches: element = baseInstance + instance / divisor. */
    public static Packet prepare(List<Input> inputs, boolean programValid, int mode, int first, int count,
                                 boolean indexed, int indexType, long offset, int instanceCount, int baseVertex,
                                 int baseInstance) {
        return prepare(inputs, programValid, mode, first, count, indexed, indexType, offset, instanceCount, baseVertex, baseInstance, null);
    }

    /** {@code geometry}: the program's geometry shader, which must read the primitives {@code mode} assembles; or null. */
    public static Packet prepare(List<Input> inputs, boolean programValid, int mode, int first, int count,
                                 boolean indexed, int indexType, long offset, int instanceCount, int baseVertex,
                                 int baseInstance, net.vulkanmod.integration.opengl.shader.GlGeometryLayout geometry) {
        boolean adjacency=geometry!=null && mode>=0xA;
        ByteBuffer vertices=null, instances=null, indices=null;
        Packet result=null;
        try {
            require(programValid,0x502);
            VkGlVertexArray vao=VkGlVertexArray.current(); require(vao!=null,0x502);
            int topology=switch(mode) {
                case 0 -> VK_PRIMITIVE_TOPOLOGY_POINT_LIST;
                case 1,2,3 -> VK_PRIMITIVE_TOPOLOGY_LINE_LIST;
                case 4,5,6 -> VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
                case 0xA,0xB -> adjacency?VK_PRIMITIVE_TOPOLOGY_LINE_LIST_WITH_ADJACENCY:VK_PRIMITIVE_TOPOLOGY_LINE_LIST;
                case 0xC,0xD -> adjacency?VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST_WITH_ADJACENCY:VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
                default -> throw new Invalid(0x500);
            };
            require(geometry==null || geometry.accepts(mode),0x502);
            require(first>=0 && count>=0 && instanceCount>=0 && (!indexed || offset>=0),0x501);
            int indexBytes=indexed?switch(indexType) {case 0x1401->1;case 0x1403->2;case 0x1405->4;default->throw new Invalid(0x500);}:0;
            for(int i=0;i<VkGlVertexArray.MAX_ATTRIBUTES;i++) {
                var a=vao.attribute(i);
                if(a.enabled) require(a.buffer!=null && !a.buffer.isMapped(),0x502);
            }
            if(indexed) require(VkGlVertexArray.elementBuffer()!=null && !VkGlVertexArray.elementBuffer().isMapped(),0x502);
            if(count==0 || instanceCount==0) return result=new Packet(null,null,null,new VertexInputLayout(List.of(),List.of()),0,0,0,VK_INDEX_TYPE_UINT16,0,topology,false);
            result=GlDirectDraw.prepare(inputs,vao,mode,topology,first,count,indexed,indexType,offset,instanceCount,baseVertex,baseInstance,geometry);
            if(result!=null)return result;
            bytes((long)count*4);
            long max=indexed?-1:(long)first+count-1;
            require(max<Integer.MAX_VALUE,0x502);
            int[] source=null;
            if(indexed) {
                VkGlBuffer element=VkGlVertexArray.elementBuffer();
                long length=(long)count*indexBytes;
                require(offset<=element.byteSize() && length<=element.byteSize()-offset,0x502);
                ByteBuffer data=element.vertexView(offset,length); require(data!=null,0x502);
                var state=VRenderSystem.getCompatState();
                boolean restart=state.primitiveRestartEnabled();int restartIndex=state.primitiveRestartIndex();
                source=new int[count];
                for(int i=0;i<count;i++) {
                    long value=switch(indexBytes) {case 1->Byte.toUnsignedInt(data.get(i));case 2->Short.toUnsignedInt(data.getShort(i*2));default->Integer.toUnsignedLong(data.getInt(i*4));};
                    if(GlPrimitiveRestart.isRestart(value,restart,restartIndex)) {
                        source[i]=GlPrimitiveRestart.MARKER;continue;
                    }
                    value+=baseVertex;
                    require(value>=0 && value<Integer.MAX_VALUE,0x502);
                    source[i]=(int)value; max=Math.max(max,value);
                }
            }
            int outputCount=bytes(GlPrimitiveRestart.outputCount(source,count,mode,adjacency)*4L)/4;
            if(outputCount==0)return result=new Packet(null,null,null,new VertexInputLayout(List.of(),List.of()),0,0,0,VK_INDEX_TYPE_UINT16,instanceCount,topology,false);
            int vertexTotal=(int)max+1;
            // Check every enabled array, including arrays not consumed by this shader, before allocating anything.
            for(int i=0;i<VkGlVertexArray.MAX_ATTRIBUTES;i++) {
                var a=vao.attribute(i); if(!a.enabled)continue;
                long element=a.divisor==0?max:Integer.toUnsignedLong(baseInstance)+(instanceCount-1L)/Integer.toUnsignedLong(a.divisor);
                int width=VkGlVertexArray.componentBytes(a.type)*a.size;
                long stride=a.stride; // effective: VertexAttribPointer already resolved tight packing
                long last=a.offset+element*stride;
                require(last>=a.offset && last<=a.buffer.byteSize() && width<=a.buffer.byteSize()-last,0x502);
            }
            List<VertexInputLayout.Attribute> attributes=new ArrayList<>();
            int vertexStride=0,instanceStride=0;
            boolean[] seen=new boolean[VkGlVertexArray.MAX_ATTRIBUTES];
            for(Input input:inputs) {
                require(input.location>=0 && input.location<seen.length && !seen[input.location],0x502); seen[input.location]=true;
                var a=vao.attribute(input.location);
                int category=category(input.type);
                require(!a.enabled || a.integer==(category!=0),0x502);
                int binding=a.enabled && a.divisor!=0?1:0;
                int position=binding==0?vertexStride:instanceStride;
                attributes.add(new VertexInputLayout.Attribute(input.location,binding,
                        category==0?VK_FORMAT_R32G32B32A32_SFLOAT:category==1?VK_FORMAT_R32G32B32A32_SINT:VK_FORMAT_R32G32B32A32_UINT,position));
                if(binding==0)vertexStride+=16;else instanceStride+=16;
            }
            bytes((long)vertexStride*vertexTotal+(long)instanceStride*instanceCount);
            vertices=allocate((long)vertexStride*vertexTotal); instances=allocate((long)instanceStride*instanceCount);
            int vOffset=0,iOffset=0;
            for(Input input:inputs) {
                var a=vao.attribute(input.location); boolean perInstance=a.enabled && a.divisor!=0;
                int total=perInstance?instanceCount:vertexTotal, stride=perInstance?instanceStride:vertexStride;
                int attrOffset=perInstance?iOffset:vOffset; ByteBuffer out=perInstance?instances:vertices;
                ByteBuffer data=a.enabled?a.buffer.vertexView(0,a.buffer.byteSize()):null;
                int category=category(input.type),componentBytes=a.enabled?VkGlVertexArray.componentBytes(a.type):0;
                // 32-bit components keep their bits: no conversion. The ranges were checked above.
                boolean raw=a.enabled && (a.type==0x1406 || a.integer && componentBytes==4);
                long from=raw?MemoryUtil.memAddress0(data):0,to=raw?MemoryUtil.memAddress0(out):0;
                for(int i=0;i<total;i++) {
                    long record=perInstance?Integer.toUnsignedLong(baseInstance)+i/Integer.toUnsignedLong(a.divisor):i;
                    long address=a.offset+record*(long)a.stride;
                    if(raw) {
                        long target=to+(long)i*stride+attrOffset;
                        for(int c=0;c<4;c++)MemoryUtil.memPutInt(target+c*4L,c<a.size?MemoryUtil.memGetInt(from+address+c*4L):c<3?0:category==0?0x3F800000:1);
                        continue;
                    }
                    for(int c=0;c<4;c++) {
                        int position=i*stride+attrOffset+c*4;
                        if(!a.enabled) {
                            var constants=VRenderSystem.getCompatState().vertexAttributes();
                            if(category==0)out.putFloat(position,constants.floatValue(input.location,c));
                            else out.putInt(position,constants.integerValue(input.location,c,category==2));
                        } else if(c>=a.size) {
                            if(category==0)out.putFloat(position,c==3?1:0);else out.putInt(position,c==3?1:0);
                        } else if(a.integer)out.putInt(position,(int)integer(data,(int)address+c*componentBytes,a.type));
                        else out.putFloat(position,(float)number(data,(int)address+c*componentBytes,a.type,a.normalized));
                    }
                }
                if(perInstance)iOffset+=16;else vOffset+=16;
            }
            // GL3.3 table 2.14 selects the source vertex, including fan/strip exceptions. GraphicsPipeline selects
            // Vulkan's LAST mode where the device has it; otherwise Vulkan uses FIRST and the indices are rotated.
            boolean lastProvoking=VRenderSystem.getCompatState().provokingVertex()==0x8E4E;
            // A geometry shader sees the vertices in GL's order, so nothing is rotated in front of one.
            boolean rotate=lastProvoking && mode!=0 && geometry==null && !net.vulkanmod.vulkan.device.DeviceManager.provokingVertexLastEnabled;
            boolean converted=mode!=0;
            int outputIndexType=max<=65535?VK_INDEX_TYPE_UINT16:VK_INDEX_TYPE_UINT32;
            if(indexed && indexType==0x1405)outputIndexType=VK_INDEX_TYPE_UINT32;
            if(indexed || converted) {
                int width=outputIndexType==VK_INDEX_TYPE_UINT16?2:4;
                bytes((long)vertices.remaining()+instances.remaining()+(long)outputCount*width);
                indices=allocate((long)outputCount*width);
                ByteBuffer output=indices;
                GlPrimitiveRestart.emit(source,count,first,mode,lastProvoking,rotate,adjacency,value->{
                    if(width==2)output.putShort((short)value);else output.putInt(value);
                });
                indices.flip();
            }
            List<VertexInputLayout.Binding> bindings=new ArrayList<>();
            if(vertexStride>0)bindings.add(new VertexInputLayout.Binding(0,vertexStride,VK_VERTEX_INPUT_RATE_VERTEX));
            if(instanceStride>0)bindings.add(new VertexInputLayout.Binding(1,instanceStride,VK_VERTEX_INPUT_RATE_INSTANCE));
            return result=new Packet(vertices,instances,indices,new VertexInputLayout(bindings,attributes),
                    indexed||converted?vertexTotal:count,indexed||converted?0:first,indices==null?0:outputCount,outputIndexType,instanceCount,topology,rotate);
        } catch(Invalid failure) {
            VRenderSystem.getCompatState().errors().record(failure.code);
        } catch(OutOfMemoryError failure) {
            VRenderSystem.getCompatState().errors().record(0x505);
        } finally {
            if (result == null) {
                MemoryUtil.memFree(vertices);MemoryUtil.memFree(instances);MemoryUtil.memFree(indices);
            }
        }
        return null;
    }
    static int category(String type) {
        return switch(type) {
            case "float","vec2","vec3","vec4"->0;
            case "int","ivec2","ivec3","ivec4"->1;
            case "uint","uvec2","uvec3","uvec4"->2;
            default->throw new Invalid(0x502);
        };
    }
    private static boolean unsigned(int type) { return type==0x1401 || type==0x1403 || type==0x1405; }
    private static long integer(ByteBuffer data,int offset,int type) {
        return switch(type) {
            case 0x1400->data.get(offset);case 0x1401->Byte.toUnsignedInt(data.get(offset));
            case 0x1402->data.getShort(offset);case 0x1403->Short.toUnsignedInt(data.getShort(offset));
            case 0x1404->data.getInt(offset);case 0x1405->Integer.toUnsignedLong(data.getInt(offset));
            default->throw new Invalid(0x500);
        };
    }
    private static double number(ByteBuffer data,int offset,int type,boolean normalized) {
        if(type==0x1406)return data.getFloat(offset);
        if(type==0x140A)return data.getDouble(offset);
        if(type==0x140B)return half(data.getShort(offset));
        long value=integer(data,offset,type);
        if(!normalized)return value;
        int bits=VkGlVertexArray.componentBytes(type)*8;
        return GlVertexAttributeConstants.normalized(value,bits,unsigned(type));
    }
    private static float half(short raw) {
        int bits=Short.toUnsignedInt(raw),sign=(bits&0x8000)<<16,exp=(bits>>>10)&31,mantissa=bits&1023;
        if(exp==0) return (bits&0x8000)==0?(float)Math.scalb((double)mantissa,-24):-(float)Math.scalb((double)mantissa,-24);
        return Float.intBitsToFloat(sign|(exp==31?0x7f800000:(exp+112)<<23)|(mantissa<<13));
    }
}
