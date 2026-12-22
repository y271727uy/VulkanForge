package net.vulkanmod.integration.opengl;

import org.lwjgl.vulkan.*;
import java.util.*;
import static org.lwjgl.vulkan.VK10.*;
import static net.vulkanmod.integration.opengl.GlFramebufferPlan.*;

/** Production clear command plan. GL3.3 core 4.2.2 pp214-215, 4.2.3 pp216-218:
 * ClearBuffer indexes DRAW_BUFFERi, applies masks/scissor, and a missing buffer
 * has no effect. A mismatched typed value is undefined, explicitly NOT a GL error.
 * Native Vk clear ignores write masks: clears under a partial mask are drawn.
 */
public final class GlClearPlan {
    public static final int COLOR=0x1800, DEPTH=0x1801, STENCIL=0x1802, DEPTH_STENCIL=0x84F9;
    public enum Kind { FLOAT, SIGNED, UNSIGNED, DEPTH_STENCIL }
    public record Value(Kind kind,float[] floats,int[] integers,float depth,int stencil){
        public Value{floats=floats==null?null:floats.clone();integers=integers==null?null:integers.clone();}
        @Override public float[] floats(){return floats==null?null:floats.clone();}
        @Override public int[] integers(){return integers==null?null:integers.clone();}
        public static Value floating(float... values){return new Value(Kind.FLOAT,values,null,0,0);}
        public static Value signed(int... values){return new Value(Kind.SIGNED,null,values,0,0);}
        public static Value unsigned(int... values){return new Value(Kind.UNSIGNED,null,values,0,0);}
        /** The same colour with an alpha of one. */
        public Value opaque(){
            if(kind==Kind.FLOAT){float[] v=floats();v[3]=1;return floating(v);}
            int[] v=integers();v[3]=1;return new Value(kind,null,v,0,0);
        }
        public static Value depthStencil(float depth,int stencil){return new Value(Kind.DEPTH_STENCIL,null,null,depth,stencil);}
    }
    public record Rect(int x,int y,int width,int height){
        public Rect intersect(int width,int height){
            long left=Math.max(0L,x),bottom=Math.max(0L,y);
            long right=Math.min(width,(long)x+Math.max(0,this.width)),top=Math.min(height,(long)y+Math.max(0,this.height));
            return new Rect((int)Math.min(width,left),(int)Math.min(height,bottom),(int)Math.max(0,right-left),(int)Math.max(0,top-bottom));
        }
    }
    /** {@code mask}: the write mask if it is partial, so that the clear has to be drawn, else -1. */
    public record Clear(int aspect,int location,Value value,int layers,int mask){
        public boolean drawn(){return mask!=-1;}
    }
    /** The clears of this plan that are drawn, or those that are not. */
    public GlClearPlan select(boolean drawn){return new GlClearPlan(clears.stream().filter(clear->clear.drawn()==drawn).toList(),rect,layers);}
    public record Result(GlClearPlan plan,int error,String limit){
        public boolean ok(){return plan!=null&&error==0&&limit==null;}
    }
    private final List<Clear> clears;
    private final Rect rect;
    private final int layers;
    private GlClearPlan(List<Clear> clears,Rect rect,int layers){this.clears=List.copyOf(clears);this.rect=rect;this.layers=layers;}
    public List<Clear> clears(){return clears;}
    public Rect rect(){return rect;}
    public int layers(){return layers;}
    public boolean empty(){return clears.isEmpty()||rect.width==0||rect.height==0;}
    private static Result fail(int error,String limit){return new Result(null,error,limit);}
    /** masks use Vulkan RGBA bits; stencilMask already refers to the GL front
     * write mask. Unknown buffer/index errors are checked even for missing images.
     */
    public static Result prepare(GlFramebufferPlan framebuffer,int buffer,int drawbuffer,Value value,
            int[] colorMasks,boolean depthWrite,int stencilMask,Rect scissor){
        if(buffer!=COLOR&&buffer!=DEPTH&&buffer!=STENCIL&&buffer!=DEPTH_STENCIL)return fail(INVALID_ENUM,null);
        if(buffer==COLOR?(drawbuffer<0||drawbuffer>=COLOR_SLOTS):drawbuffer!=0)return fail(INVALID_VALUE,null);
        if(value==null||value.kind==null)return fail(INVALID_VALUE,null);
        if(value.kind==Kind.DEPTH_STENCIL?buffer!=DEPTH_STENCIL:buffer==DEPTH_STENCIL)return fail(INVALID_ENUM,null);
        if(framebuffer==null)return fail(INVALID_FRAMEBUFFER_OPERATION,null);
        Rect region=scissor==null?new Rect(0,0,framebuffer.width(),framebuffer.height()):scissor.intersect(framebuffer.width(),framebuffer.height());
        int layers=framebuffer.layered()?framebuffer.layers():1;
        List<Clear> clears=new ArrayList<>();
        if(buffer==COLOR){
            if(value.kind==Kind.FLOAT?(value.floats==null||value.floats.length<4):(value.integers==null||value.integers.length<4))return fail(INVALID_VALUE,null);
            if(colorMasks==null||colorMasks.length<COLOR_SLOTS)return fail(INVALID_VALUE,null);
            var image=framebuffer.colorAtLocation(drawbuffer);
            if(image!=null){
                boolean correct=image.category()==Category.SINT?value.kind==Kind.SIGNED:
                    image.category()==Category.UINT?value.kind==Kind.UNSIGNED:value.kind==Kind.FLOAT;
                if(!correct)return fail(0,"GL3.3 p218 defines mismatched typed clear as undefined, not an error; backend refuses undefined conversion");
                int mask=colorMasks[drawbuffer]&15;
                if(mask!=0){
                    Value converted=value;
                    if(value.kind==Kind.FLOAT&&(image.category()==Category.UNORM||image.category()==Category.SNORM)){
                        float min=image.category()==Category.UNORM?0:-1;float[] components=value.floats();
                        for(int i=0;i<4;i++)components[i]=Math.max(min,Math.min(1,components[i]));
                        converted=Value.floating(components);
                    }
                    if(image.identity() instanceof net.vulkanmod.vulkan.texture.VulkanImage stored&&stored.opaque)converted=converted.opaque();
                    clears.add(new Clear(VK_IMAGE_ASPECT_COLOR_BIT,drawbuffer,converted,image.layered()?image.layerCount():1,mask==15?-1:mask));
                }
            }
        } else {
            if(buffer==DEPTH&&value.kind!=Kind.FLOAT||buffer==STENCIL&&value.kind!=Kind.SIGNED)
                return fail(0,"GL3.3 p218 defines this typed depth/stencil clear conversion as undefined");
            if(buffer==DEPTH&&(value.floats==null||value.floats.length<1)||buffer==STENCIL&&(value.integers==null||value.integers.length<1))return fail(INVALID_VALUE,null);
            boolean depth=(buffer==DEPTH||buffer==DEPTH_STENCIL)&&framebuffer.depth()!=null&&depthWrite;
            boolean stencil=(buffer==STENCIL||buffer==DEPTH_STENCIL)&&framebuffer.stencil()!=null;
            int effective=stencilMask&0xff;
            boolean partial=effective!=0xff;
            stencil&=effective!=0;
            float d=buffer==DEPTH_STENCIL?value.depth:buffer==DEPTH?value.floats[0]:0;
            int s=buffer==DEPTH_STENCIL?value.stencil:buffer==STENCIL?value.integers[0]:0;
            Value v=Value.depthStencil(Math.max(0,Math.min(1,d)),s&0xff);
            if(depth&&stencil&&!partial&&GlFramebufferPlan.sameImage(framebuffer.depth(),framebuffer.stencil()))
                clears.add(new Clear(VK_IMAGE_ASPECT_DEPTH_BIT|VK_IMAGE_ASPECT_STENCIL_BIT,0,v,framebuffer.depth().layered()?framebuffer.depth().layerCount():1,-1));
            else{
                if(depth)clears.add(new Clear(VK_IMAGE_ASPECT_DEPTH_BIT,0,v,framebuffer.depth().layered()?framebuffer.depth().layerCount():1,-1));
                if(stencil)clears.add(new Clear(VK_IMAGE_ASPECT_STENCIL_BIT,0,v,framebuffer.stencil().layered()?framebuffer.stencil().layerCount():1,partial?effective:-1));
            }
        }
        return new Result(new GlClearPlan(clears,region,layers),0,null);
    }
    public boolean describe(VkClearAttachment.Buffer out,VkClearRect rectOut){
        if(out==null||out.remaining()<clears.size()||rectOut==null)return false;
        for(Clear c:clears)if(c.layers!=layers)return false; // use describeOne for differing layered attachment counts
        for(int i=0;i<clears.size();i++){
            Clear c=clears.get(i);VkClearAttachment a=out.get(out.position()+i);
            a.aspectMask(c.aspect).colorAttachment(c.location);
            if(c.aspect==VK_IMAGE_ASPECT_COLOR_BIT){
                for(int j=0;j<4;j++)switch(c.value.kind){
                    case FLOAT->a.clearValue().color().float32(j,c.value.floats[j]);
                    case SIGNED->a.clearValue().color().int32(j,c.value.integers[j]);
                    case UNSIGNED->a.clearValue().color().uint32(j,c.value.integers[j]);
                    default->{return false;}
                }
            }else a.clearValue().depthStencil().set(c.value.depth,c.value.stencil);
        }
        rectOut.rect().offset().set(rect.x,rect.y);rectOut.rect().extent().set(rect.width,rect.height);
        rectOut.baseArrayLayer(0).layerCount(layers);return true;
    }
    /** Validate the real active framebuffer before writing either output struct.
     * GL scissor coordinates are lower-left, as are the rows of a target in GL
     * row order; other targets store the top row first.
     * A layered attachment may have more layers than the active framebuffer's
     * minimum layer count; that requires a different pass, never an oversized clear.
     */
    public boolean describeOneInFramebuffer(int index,VkClearAttachment.Buffer out,VkClearRect rectOut,
            int framebufferWidth,int framebufferHeight,int framebufferLayers,boolean glRowOrder){
        if(index<0||index>=clears.size()||out==null||out.remaining()<1||rectOut==null
                ||framebufferWidth<0||framebufferHeight<0||framebufferLayers<1)return false;
        Clear clear=clears.get(index);
        if(rect.x<0||rect.y<0||rect.width<0||rect.height<0
                ||(long)rect.x+rect.width>framebufferWidth||(long)rect.y+rect.height>framebufferHeight
                ||clear.layers<1||clear.layers>framebufferLayers)return false;
        if(!describeOne(index,out,rectOut))return false;
        if(!glRowOrder)rectOut.rect().offset().y(framebufferHeight-rect.y-rect.height);
        return true;
    }
    /** Record each attachment separately when their layered counts differ. */
    public boolean describeOne(int index,VkClearAttachment.Buffer out,VkClearRect rectOut){
        if(index<0||index>=clears.size())return false;
        Clear clear=clears.get(index);
        return new GlClearPlan(List.of(clear),rect,clear.layers).describe(out,rectOut);
    }
}
