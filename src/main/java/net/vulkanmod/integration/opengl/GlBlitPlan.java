package net.vulkanmod.integration.opengl;

import org.lwjgl.vulkan.*;
import java.util.*;
import static org.lwjgl.vulkan.VK10.*;
import static net.vulkanmod.integration.opengl.GlFramebufferPlan.*;

/** Immutable validated transfer work for production recording.
 * GL3.3 core 4.3.2 pp225-227: one read color -> every enabled draw buffer;
 * missing buffers are ignored, integer categories must match, depth/stencil
 * formats must match and require NEAREST. Layered blits operate on layer zero.
 * The p227 original first specifies N->1 resolve / 1->N replication, then has a
 * contradictory blanket SAMPLES-equality clause. N->1 here follows its explicit
 * resolve paragraph. RASTER transfers have no Vulkan command and are drawn.
 */
public final class GlBlitPlan {
    public static final int COLOR_BIT=0x4000,DEPTH_BIT=0x100,STENCIL_BIT=0x400;
    public static final int NEAREST=0x2600,LINEAR=0x2601;
    /** RESOLVE_BLIT: resolve into an intermediate image, then blit; Vulkan resolves neither mirror nor convert. */
    public enum Mode { COPY, BLIT, RESOLVE, RESOLVE_BLIT, RASTER }
    public record Rect(int x0,int y0,int x1,int y1){
        public long width(){return Math.abs((long)x1-x0);}public long height(){return Math.abs((long)y1-y0);}
        public int left(){return Math.min(x0,x1);}public int bottom(){return Math.min(y0,y1);}
        public boolean inside(Attachment a){return left()>=0&&bottom()>=0&&Math.max(x0,x1)<=a.width()&&Math.max(y0,y1)<=a.height();}
        public boolean overlaps(Rect b){return left()<Math.max(b.x0,b.x1)&&b.left()<Math.max(x0,x1)&&bottom()<Math.max(b.y0,b.y1)&&b.bottom()<Math.max(y0,y1);}
    }
    /** {@code clip}: the part of {@code to} that may be written, for RASTER; the other modes write all of it. */
    public record Transfer(Mode mode,Attachment source,Attachment destination,int aspect,Rect from,Rect to,int filter,Rect clip){
        public Transfer drawn(){return new Transfer(Mode.RASTER,source,destination,aspect,from,to,filter,clip);}
        /** RASTER, first half: part of the source to an image of that size. */
        public void describeSourceCopy(VkImageCopy out,int x,int y,int width,int height){
            sub(out.srcSubresource(),source,aspect);out.dstSubresource().aspectMask(aspect).mipLevel(0).baseArrayLayer(0).layerCount(1);
            out.srcOffset().set(x,y,z(source));out.dstOffset().set(0,0,0);out.extent().set(width,height,1);
        }
        private static int layer(Attachment a){return a.layered()?0:a.layer();}
        private static int z(Attachment a){return a.textureTarget()==0x806F?layer(a):0;} // GL_TEXTURE_3D
        private static int arrayLayer(Attachment a){return a.textureTarget()==0x806F?0:layer(a);}
        private static void sub(VkImageSubresourceLayers out,Attachment a,int aspect){out.aspectMask(aspect).mipLevel(a.mip()).baseArrayLayer(arrayLayer(a)).layerCount(1);}
        /** Caller owns struct allocation and command-buffer ordering/layout barriers. */
        public boolean describeCopy(VkImageCopy out){
            if(mode!=Mode.COPY||out==null)return false;
            sub(out.srcSubresource(),source,aspect);sub(out.dstSubresource(),destination,aspect);
            out.srcOffset().set(from.left(),from.bottom(),z(source));out.dstOffset().set(to.left(),to.bottom(),z(destination));
            out.extent().set((int)from.width(),(int)from.height(),1);return true;
        }
        public boolean describeBlit(VkImageBlit out){
            if(mode!=Mode.BLIT||out==null)return false;
            sub(out.srcSubresource(),source,aspect);sub(out.dstSubresource(),destination,aspect);
            out.srcOffsets(0).set(from.x0,from.y0,z(source));out.srcOffsets(1).set(from.x1,from.y1,z(source)+1);
            out.dstOffsets(0).set(to.x0,to.y0,z(destination));out.dstOffsets(1).set(to.x1,to.y1,z(destination)+1);return true;
        }
        public boolean describeResolve(VkImageResolve out){
            if(mode!=Mode.RESOLVE||out==null)return false;
            sub(out.srcSubresource(),source,aspect);sub(out.dstSubresource(),destination,aspect);
            out.srcOffset().set(from.left(),from.bottom(),z(source));out.dstOffset().set(to.left(),to.bottom(),z(destination));
            out.extent().set((int)from.width(),(int)from.height(),1);return true;
        }
        /** RESOLVE_BLIT, first half: the source rectangle to the origin of an intermediate image of its size. */
        public boolean describeIntermediateResolve(VkImageResolve out){
            if(mode!=Mode.RESOLVE_BLIT||out==null)return false;
            sub(out.srcSubresource(),source,aspect);out.dstSubresource().aspectMask(aspect).mipLevel(0).baseArrayLayer(0).layerCount(1);
            out.srcOffset().set(from.left(),from.bottom(),z(source));out.dstOffset().set(0,0,0);
            out.extent().set((int)from.width(),(int)from.height(),1);return true;
        }
        /** RESOLVE_BLIT, second half: the intermediate image to the destination, keeping both rectangles' directions. */
        public boolean describeIntermediateBlit(VkImageBlit out){
            if(mode!=Mode.RESOLVE_BLIT||out==null)return false;
            out.srcSubresource().aspectMask(aspect).mipLevel(0).baseArrayLayer(0).layerCount(1);sub(out.dstSubresource(),destination,aspect);
            out.srcOffsets(0).set(from.x0-from.left(),from.y0-from.bottom(),0);out.srcOffsets(1).set(from.x1-from.left(),from.y1-from.bottom(),1);
            out.dstOffsets(0).set(to.x0,to.y0,z(destination));out.dstOffsets(1).set(to.x1,to.y1,z(destination)+1);return true;
        }
    }
    /** GL_RGBA8/GL_SRGB8_ALPHA8 storage may be RGBA or BGRA (the main target follows the swapchain); GL cannot tell. */
    static boolean sameGlFormat(int a,int b){return canonical(a)==canonical(b);}
    private static int canonical(int format){
        return format==VK_FORMAT_B8G8R8A8_UNORM?VK_FORMAT_R8G8B8A8_UNORM:format==VK_FORMAT_B8G8R8A8_SRGB?VK_FORMAT_R8G8B8A8_SRGB:format;
    }
    public record Result(GlBlitPlan plan,int error,String limit){public boolean ok(){return plan!=null&&error==0&&limit==null;}}
    private final List<Transfer> transfers;
    private GlBlitPlan(List<Transfer> transfers){this.transfers=List.copyOf(transfers);}
    public List<Transfer> transfers(){return transfers;}
    public boolean empty(){return transfers.isEmpty();}
    private static Result fail(int error,String limit){return new Result(null,error,limit);}
    public static Result prepare(GlFramebufferPlan source,GlFramebufferPlan destination,Rect from,Rect to,
            int mask,int filter,GlClearPlan.Rect scissor){
        if((mask&~(COLOR_BIT|DEPTH_BIT|STENCIL_BIT))!=0)return fail(INVALID_VALUE,null);
        if(filter!=NEAREST&&filter!=LINEAR)return fail(INVALID_ENUM,null);
        if((mask&(DEPTH_BIT|STENCIL_BIT))!=0&&filter!=NEAREST)return fail(INVALID_OPERATION,null);
        if(source==null||destination==null)return fail(INVALID_FRAMEBUFFER_OPERATION,null);
        if(from==null||to==null)return fail(INVALID_VALUE,null);
        if(from.width()>Integer.MAX_VALUE||from.height()>Integer.MAX_VALUE||to.width()>Integer.MAX_VALUE||to.height()>Integer.MAX_VALUE)
            return fail(INVALID_OPERATION,"Coordinates require overflow-safe clipping before Vulkan command construction");
        List<Transfer> operations=new ArrayList<>();
        if((mask&COLOR_BIT)!=0&&source.readColor()!=null){
            for(int i=0;i<COLOR_SLOTS;i++){
                Attachment target=destination.colorAtLocation(i);if(target==null)continue;
                Result result=add(operations,source.readColor(),target,VK_IMAGE_ASPECT_COLOR_BIT,from,to,filter,scissor);
                if(result!=null)return result;
            }
        }
        if((mask&DEPTH_BIT)!=0&&source.depth()!=null&&destination.depth()!=null){
            Result result=add(operations,source.depth(),destination.depth(),VK_IMAGE_ASPECT_DEPTH_BIT,from,to,filter,scissor);if(result!=null)return result;
        }
        if((mask&STENCIL_BIT)!=0&&source.stencil()!=null&&destination.stencil()!=null){
            Result result=add(operations,source.stencil(),destination.stencil(),VK_IMAGE_ASPECT_STENCIL_BIT,from,to,filter,scissor);if(result!=null)return result;
        }
        return new Result(new GlBlitPlan(operations),0,null);
    }
    private static Result add(List<Transfer> operations,Attachment source,Attachment destination,int aspect,Rect from,Rect to,int filter,GlClearPlan.Rect scissor){
        if(source.image()==0||destination.image()==0)return fail(INVALID_OPERATION,"Transfer image handles must be prepared before recording");
        boolean color=aspect==VK_IMAGE_ASPECT_COLOR_BIT;
        if(color&&source.category().numericClass()!=destination.category().numericClass())return fail(INVALID_OPERATION,null);
        if(!color&&source.format()!=destination.format())return fail(INVALID_OPERATION,null);
        if(color&&source.category().integer()&&filter==LINEAR)return fail(INVALID_OPERATION,null);
        boolean equalExtent=from.width()==to.width()&&from.height()==to.height();
        boolean flipped=(from.x1<from.x0)!=(to.x1<to.x0)||(from.y1<from.y0)!=(to.y1<to.y0);
        boolean multisample=source.samples()>0||destination.samples()>0;
        Mode mode;
        if(multisample){
            if(!equalExtent||!sameGlFormat(source.format(),destination.format()))return fail(INVALID_OPERATION,null);
            if(source.samples()>0&&destination.samples()>0&&source.samples()!=destination.samples())return fail(INVALID_OPERATION,null);
            if(source.samples()==0)mode=Mode.RASTER;
            // vkCmdResolveImage averages, which it can do for neither integers nor depth/stencil.
            else if(destination.samples()==0)mode=!color||source.category().integer()?Mode.RASTER:flipped||source.format()!=destination.format()?Mode.RESOLVE_BLIT:Mode.RESOLVE;
            else mode=flipped||source.format()!=destination.format()?Mode.RASTER:Mode.COPY;
        }else mode=source.format()==destination.format()&&equalExtent&&!flipped?Mode.COPY:Mode.BLIT;
        // GL defines overlapping copies as undefined rather than a GL error.
        if(sameImage(source,destination)&&from.overlaps(to))return fail(0,"Overlapping identical-image blit is undefined in GL3.3 p226; Vulkan overlap is not submitted");
        if(from.width()==0||from.height()==0||to.width()==0||to.height()==0)return null;
        // Pixels outside the scissor or the destination are not written, nor are those whose source does not exist.
        long left=Math.max(0,to.left()),bottom=Math.max(0,to.bottom()),right=Math.min(destination.width(),Math.max(to.x0,to.x1)),top=Math.min(destination.height(),Math.max(to.y0,to.y1));
        if(scissor!=null){
            left=Math.max(left,scissor.x());bottom=Math.max(bottom,scissor.y());
            right=Math.min(right,(long)scissor.x()+Math.max(0,scissor.width()));top=Math.min(top,(long)scissor.y()+Math.max(0,scissor.height()));
        }
        if(left>=right||bottom>=top)return null;
        Rect clip=new Rect((int)left,(int)bottom,(int)right,(int)top);
        if(!from.inside(source)||clip.width()!=to.width()||clip.height()!=to.height()){
            if(!equalExtent||flipped)mode=Mode.RASTER; // Trimming a scaled blit would shift its sample positions.
            else{
                // Every pixel keeps its counterpart, so both rectangles shrink alike.
                long dx=(long)from.left()-to.left(),dy=(long)from.bottom()-to.bottom();
                left=Math.max(left,-dx);bottom=Math.max(bottom,-dy);right=Math.min(right,source.width()-dx);top=Math.min(top,source.height()-dy);
                if(left>=right||bottom>=top)return null;
                to=clip=new Rect((int)left,(int)bottom,(int)right,(int)top);
                from=new Rect((int)(left+dx),(int)(bottom+dy),(int)(right+dx),(int)(top+dy));
            }
        }
        // Device BLIT_SRC/BLIT_DST and linear-format features must be checked by
        // the recorder before calling describeBlit; plan never claims GPU support.
        operations.add(new Transfer(mode,source,destination,aspect,from,to,filter,clip));return null;
    }
}
