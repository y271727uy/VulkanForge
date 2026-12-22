package net.vulkanmod.integration.opengl;

import java.util.function.IntConsumer;

/** CPU primitive assembly. Internal -1 separators never reach a Vulkan index buffer. */
public final class GlPrimitiveRestart {
    public static final int MARKER=-1;
    private GlPrimitiveRestart() { }

    /** Compare the original unsigned element before applying baseVertex. No index-width truncation. */
    public static boolean isRestart(long unsignedElement,boolean enabled,int restartIndex) {
        return enabled&&unsignedElement==Integer.toUnsignedLong(restartIndex);
    }
    /** {@code adjacency}: whether a geometry shader reads the adjacent vertices; without one GL ignores them. */
    private static long segmentCount(int mode,int count,boolean adjacency) {
        return switch(mode) {
            case 0->count;
            case 1->count/2L*2;
            case 2->count<2?0:count*2L; // LINE_LOOP: as many segments as vertices, the last one closes the loop
            case 3->Math.max(0L,count-1L)*2;
            case 4->count/3L*3;
            case 5,6->Math.max(0L,count-2L)*3;
            case 0xA->count/4L*(adjacency?4:2);
            case 0xB->Math.max(0L,count-3L)*(adjacency?4:2);
            case 0xC->count/6L*(adjacency?6:3);
            case 0xD->count<6?0:(count-4L)/2*(adjacency?6:3);
            default->throw new IllegalArgumentException("Unsupported primitive topology");
        };
    }
    /** source==null denotes a nonindexed draw, for which primitive restart is ignored. */
    public static long outputCount(int[] source,int count,int mode) { return outputCount(source,count,mode,false); }
    public static long outputCount(int[] source,int count,int mode,boolean adjacency) {
        if(source==null)return segmentCount(mode,count,adjacency);
        long total=0;int start=0;
        for(int i=0;i<=count;i++) {
            if(i==count||source[i]==MARKER) {total+=segmentCount(mode,i-start,adjacency);start=i+1;}
        }
        return total;
    }
    /**
     * Emit only complete list primitives, resetting fan anchors and strip parity at each marker.
     * With {@code lastProvoking}, {@code rotate} moves GL's provoking (last) vertex to the front for pipelines that
     * flat-shade from the first vertex; without it GL's own order is kept for pipelines that use the last one.
     */
    public static void emit(int[] source,int count,int first,int mode,boolean lastProvoking,boolean rotate,IntConsumer output) {
        emit(source,count,first,mode,lastProvoking,rotate,false,output);
    }
    public static void emit(int[] source,int count,int first,int mode,boolean lastProvoking,boolean rotate,boolean adjacency,IntConsumer output) {
        if(source==null){emitSegment(null,0,count,first,mode,lastProvoking,rotate,adjacency,output);return;}
        int start=0;
        for(int i=0;i<=count;i++) {
            if(i==count||source[i]==MARKER) {
                emitSegment(source,start,i-start,first,mode,lastProvoking,rotate,adjacency,output);start=i+1;
            }
        }
    }
    /** Position in the rotated output of the vertex that GL's order has at {@code v}: lines (1,0), triangles (2,0,1). */
    static long unrotated(long v,int size) {
        return v/size*size+(v%size+1)%size;
    }
    private static void emitSegment(int[] source,int start,int count,int first,int mode,boolean last,boolean rotate,boolean adjacency,IntConsumer output) {
        if(mode>=0xA) {
            emitAdjacency(count,mode,last,rotate,adjacency,local->output.accept(source==null?first+local:source[start+local]));
            return;
        }
        long total=segmentCount(mode,count,adjacency);
        int size=mode==0?1:mode<4?2:3;
        for(long i=0;i<total;i++) {
            int p=(int)(last&&!rotate?unrotated(i,size):i),local;
            if(mode==1)local=p/2*2+(last?1-p%2:p%2);
            else if(mode==2)local=(p/2+(last?1-p%2:p%2))%count;
            else if(mode==3)local=p/2+(last?1-p%2:p%2);
            else if(mode==4)local=p/3*3+(last?(p%3+2)%3:p%3);
            else if(mode==6)local=last?(p%3==0?p/3+2:p%3==1?0:p/3+1):(p%3==0?p/3+1:p%3==1?p/3+2:0);
            else if(mode==5) {
                int tri=p/3,corner=last?(p%3+2)%3:p%3;
                local=last?tri+(corner==2?2:((tri&1)==0?corner:1-corner)):
                        tri+(corner==0?0:((tri&1)==0?corner:3-corner));
            } else local=p;
            output.accept(source==null?first+local:source[start+local]);
        }
    }
    private static void emitAdjacency(int count,int mode,boolean last,boolean rotate,boolean adjacency,IntConsumer output) {
        boolean strip=(mode&1)!=0;
        if(mode<=0xB) {
            int step=strip?1:4;
            for(int i=0;i+4<=count;i+=step) {
                if(adjacency)for(int v=0;v<4;v++)output.accept(i+v);
                else {boolean swap=last&&rotate;output.accept(i+(swap?2:1));output.accept(i+(swap?1:2));}
            }
            return;
        }
        int triangles=strip?count<6?0:(count-4)/2:count/6;
        for(int i=0;i<triangles;i++) {
            // Corners alternate with the vertex adjacent to the edge towards the next corner (GL 3.2 table 2.4).
            int[] v;
            if(!strip)v=new int[]{6*i,6*i+1,6*i+2,6*i+3,6*i+4,6*i+5};
            else {
                int a=2*i,before=i==0?1:a-2,after=i==triangles-1?a+5:a+6;
                v=(i&1)==0?new int[]{a,before,a+2,after,a+4,a+3}:new int[]{a+2,before,a,a+3,a+4,after};
            }
            // Bring the provoking corner to the front where the triangle must start with it.
            int shift=last?rotate?4:0:strip&&(i&1)==1?2:0;
            for(int k=0;k<6;k+=adjacency?1:2)output.accept(v[(k+shift)%6]);
        }
    }
}
