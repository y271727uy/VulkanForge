package net.vulkanmod.vulkan.texture;
import java.nio.ByteBuffer;import net.vulkanmod.integration.opengl.GlFrameSync;import org.lwjgl.system.MemoryUtil;import static org.lwjgl.vulkan.VK10.*;
/** GPU transfer boundary spy. No layout/format/GL validation lives here. */
public final class ImageUtil {
 public static boolean failCopy,canGenerate=true;public static int copies;public static int[] sourceRegion;public static byte[] download=new byte[16];
 public static void copySubresource(VulkanImage a,int am,int al,int ax,int ay,int az,VulkanImage b,int bm,int bl,int bx,int by,int bz,int w,int h,int d,int layers){GlFrameSync.check("copy");sourceRegion=new int[]{am,al,ax,ay,az,w,h,d,layers};copies++;if(failCopy)throw new IllegalStateException("test copy failure");b.layouts[bm]=VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;}
 public static ByteBuffer downloadSubresourceTightlyPacked(VulkanImage a,int m,int l,int n,int x,int y,int z,int w,int h,int d){GlFrameSync.check("download");ByteBuffer b=MemoryUtil.memAlloc(download.length);b.put(download).flip();return b;}
 public static boolean canGenerateMipmaps(VulkanImage a){return canGenerate;}
 public static void generateMipmaps(VulkanImage image){GlFrameSync.check("mipmap");for(int m=0;m<image.mipLevels;m++)image.layouts[m]=VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;}
 public static void downloadTexture(VulkanImage a,long ptr){}public static void copyImage(VulkanImage a,VulkanImage b,int am,int bm,int x,int y,int sx,int sy,int w,int h){}
}
