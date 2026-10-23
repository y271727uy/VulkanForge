package net.vulkanmod.dev;

import org.lwjgl.vulkan.*;
import org.lwjgl.system.MemoryUtil;
import java.nio.*;
import java.util.Arrays;

/** Observes exact consecutive state only; never suppresses a command. Profiling cohorts only. */
public final class Phase4Commands {
    public static final boolean ENABLED = PerformanceProbe.ENABLED && PerformanceProbe.DETAIL
            && Boolean.getBoolean("vulkanmod.performance.commandCensus");
    private static final long[][] totals = new long[5][2];
    private static long commandBuffer, pipeline, descriptor, descriptorLayout, pushLayout;
    private static int pipelinePoint, descriptorPoint, descriptorFirst, pushStages, pushOffset;
    private static int[] offsets = new int[0];
    private static byte[] viewport = new byte[0], scissor = new byte[0], push = new byte[0];
    private static boolean hasPipeline, hasDescriptor, hasViewport, hasScissor, hasPush;
    public static void resetFrame() { if (!ENABLED) return; commandBuffer=0; hasPipeline=hasDescriptor=hasViewport=hasScissor=hasPush=false; }
    public static void clear() { for(var t:totals) Arrays.fill(t,0);resetFrame(); }
    public static long[][] snapshot() { return totals; }
    private static boolean observing(VkCommandBuffer cb) {
        if (!ENABLED || !PerformanceProbe.settledSample()) return false;
        if(commandBuffer!=cb.address()) {resetFrame();commandBuffer=cb.address();}
        return true;
    }
    private static void count(int kind,boolean redundant) {totals[kind][0]++; if(redundant)totals[kind][1]++;}
    private static boolean same(byte[] previous,long address,int bytes) {
        if(previous.length!=bytes)return false;
        for(int i=0;i<bytes;i++)if(previous[i]!=MemoryUtil.memGetByte(address+i))return false;
        return true;
    }
    private static byte[] copy(byte[] previous,long address,int bytes) {
        if(previous.length!=bytes)previous=new byte[bytes];
        for(int i=0;i<bytes;i++)previous[i]=MemoryUtil.memGetByte(address+i);
        return previous;
    }
    public static void vkCmdBindPipeline(VkCommandBuffer cb,int point,long value) {
        if(observing(cb)){count(0,hasPipeline&&pipelinePoint==point&&pipeline==value);pipelinePoint=point;pipeline=value;hasPipeline=true;}
        VK10.vkCmdBindPipeline(cb,point,value);
    }
    public static void vkCmdBindDescriptorSets(VkCommandBuffer cb,int point,long layout,int first,LongBuffer sets,IntBuffer dynamic) {
        if(observing(cb)) {
            boolean supported=sets.remaining()==1;
            int n=dynamic==null?0:dynamic.remaining();
            boolean equal=supported&&hasDescriptor&&point==descriptorPoint&&layout==descriptorLayout&&first==descriptorFirst&&sets.get(sets.position())==descriptor&&offsets.length==n;
            for(int i=0;equal&&i<n;i++)equal=offsets[i]==dynamic.get(dynamic.position()+i);
            count(1,equal);hasDescriptor=supported;descriptorPoint=point;descriptorLayout=layout;descriptorFirst=first;
            if(supported)descriptor=sets.get(sets.position());
            if(offsets.length!=n)offsets=new int[n];
            for(int i=0;i<n;i++)offsets[i]=dynamic.get(dynamic.position()+i);
        }
        VK10.vkCmdBindDescriptorSets(cb,point,layout,first,sets,dynamic);
    }
    public static void vkCmdSetViewport(VkCommandBuffer cb,int first,VkViewport.Buffer values) {
        if(observing(cb)){int n=values.remaining()*VkViewport.SIZEOF;count(2,hasViewport&&first==0&&same(viewport,values.address(),n));viewport=copy(viewport,values.address(),n);hasViewport=first==0;}
        VK10.vkCmdSetViewport(cb,first,values);
    }
    public static void vkCmdSetScissor(VkCommandBuffer cb,int first,VkRect2D.Buffer values) {
        if(observing(cb)){int n=values.remaining()*VkRect2D.SIZEOF;count(3,hasScissor&&first==0&&same(scissor,values.address(),n));scissor=copy(scissor,values.address(),n);hasScissor=first==0;}
        VK10.vkCmdSetScissor(cb,first,values);
    }
    public static void nvkCmdPushConstants(VkCommandBuffer cb,long layout,int stages,int offset,int bytes,long address) {
        if(observing(cb)){count(4,hasPush&&layout==pushLayout&&stages==pushStages&&offset==pushOffset&&same(push,address,bytes));push=copy(push,address,bytes);pushLayout=layout;pushStages=stages;pushOffset=offset;hasPush=true;}
        VK10.nvkCmdPushConstants(cb,layout,stages,offset,bytes,address);
    }
    public static void vkCmdPushConstants(VkCommandBuffer cb,long layout,int stages,int offset,ByteBuffer values) {
        nvkCmdPushConstants(cb,layout,stages,offset,values.remaining(),MemoryUtil.memAddress(values));
    }
}
