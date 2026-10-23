package net.vulkanmod.dev;

import net.vulkanmod.render.chunk.build.UploadBuffer;
import java.util.*;

/** Compile-task observations include rebuild warm-up, separate from settled frame samples. */
public final class PerformanceChunks {
    public static volatile String scene="startup";
    public static volatile long lastBuildEndNs;
    private static final Map<String,List<long[]>> rows=new LinkedHashMap<>();
    public static synchronized void record(String phase, boolean shader, long start, Collection<UploadBuffer> layers) {
        if(!PerformanceProbe.ENABLED)return;
        lastBuildEndNs=System.nanoTime();
        long bytes=0,vertices=0,indices=0;
        for(var layer:layers){if(layer.getVertexBuffers()!=null)for(var b:layer.getVertexBuffers())if(b!=null)vertices+=b.remaining();if(layer.getIndexBuffer()!=null)indices+=layer.getIndexBuffer().remaining();}
        rows.computeIfAbsent(phase+":"+shader,k->new ArrayList<>()).add(new long[]{System.nanoTime()-start,vertices+indices,start,vertices,indices});
    }
    public static synchronized Map<String,List<long[]>> snapshot(){var result=new LinkedHashMap<String,List<long[]>>();rows.forEach((k,v)->result.put(k,new ArrayList<>(v)));return result;}
}
