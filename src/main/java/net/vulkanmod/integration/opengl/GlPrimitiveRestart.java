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
    private static long segmentCount(int mode,int count) {
        return switch(mode) {
            case 0->count;
            case 1->count/2L*2;
            case 3->Math.max(0L,count-1L)*2;
            case 4->count/3L*3;
            case 5,6->Math.max(0L,count-2L)*3;
            default->throw new IllegalArgumentException("Unsupported primitive topology");
        };
    }
    /** source==null denotes a nonindexed draw, for which primitive restart is ignored. */
    public static long outputCount(int[] source,int count,int mode) {
        if(source==null)return segmentCount(mode,count);
        long total=0;int start=0;
        for(int i=0;i<=count;i++) {
            if(i==count||source[i]==MARKER) {total+=segmentCount(mode,i-start);start=i+1;}
        }
        return total;
    }
    /** Emit only complete list primitives, resetting fan anchors and strip parity at each marker. */
    public static void emit(int[] source,int count,int first,int mode,boolean lastProvoking,IntConsumer output) {
        if(source==null){emitSegment(null,0,count,first,mode,lastProvoking,output);return;}
        int start=0;
        for(int i=0;i<=count;i++) {
            if(i==count||source[i]==MARKER) {
                emitSegment(source,start,i-start,first,mode,lastProvoking,output);start=i+1;
            }
        }
    }
    private static void emitSegment(int[] source,int start,int count,int first,int mode,boolean last,IntConsumer output) {
        long total=segmentCount(mode,count);
        for(long i=0;i<total;i++) {
            int p=(int)i,local;
            if(mode==1)local=p/2*2+(last?1-p%2:p%2);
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
}
