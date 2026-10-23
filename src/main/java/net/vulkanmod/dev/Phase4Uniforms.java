package net.vulkanmod.dev;

import net.vulkanmod.vulkan.shader.descriptor.UBO;
import net.vulkanmod.vulkan.shader.layout.Uniform;
import org.lwjgl.system.MemoryUtil;
import java.util.*;

/** Counts byte-identical field ranges after the normal upload, without changing any writes. */
public final class Phase4Uniforms {
    public static final boolean ENABLED = PerformanceProbe.ENABLED && PerformanceProbe.DETAIL
            && Boolean.getBoolean("vulkanmod.performance.uniformCensus");
    public static final class Entry {
        public String program,buffer,field;
        public int bytes;
        public long evaluated,dirty,identicalBytes;
        private transient byte[] previous;
        private transient boolean initialized;
    }
    private static final Map<UBO,IdentityHashMap<Uniform,Entry>> buffers=new IdentityHashMap<>();
    public static void clear(){if(ENABLED)buffers.clear();}
    public static Object snapshot(){List<Entry> out=new ArrayList<>();buffers.values().forEach(m->out.addAll(m.values()));return out;}
    public static void observe(String program,UBO ubo,long pointer) {
        if(!ENABLED || !PerformanceProbe.active())return;
        var fields=buffers.computeIfAbsent(ubo,ignored->new IdentityHashMap<>());
        for(Uniform field:ubo.getUniforms()) {
            Entry e=fields.get(field);
            int bytes=field.getSize()*4;
            if(e==null || e.bytes!=bytes) {
                e=new Entry();e.program=program;e.buffer=ubo.name;e.field=field.getName();e.bytes=bytes;e.previous=new byte[bytes];fields.put(field,e);
            }
            long source=pointer+field.getOffset()*4L;
            boolean same=e.initialized;
            for(int i=0;i<bytes;i++) {byte value=MemoryUtil.memGetByte(source+i);if(value!=e.previous[i])same=false;e.previous[i]=value;}
            e.initialized=true;
            if(PerformanceProbe.settledSample()){e.evaluated++;if(same)e.identicalBytes+=bytes;else e.dirty++;}
        }
    }
}
