package net.vulkanmod.vulkan.texture;

import org.lwjgl.vulkan.VkBufferImageCopy;
import org.lwjgl.vulkan.VkImageCopy;
import org.lwjgl.vulkan.VkMemoryBarrier;
import static org.lwjgl.vulkan.VK10.*;

/** Tight packed transfer geometry. Array layers and 3D depth are explicitly different axes. */
public record ImageTransferPlan(int mip, int baseLayer, int layerCount, int x, int y, int z,
                                int width, int height, int depth) {
    public void validate(ImageSubresourcePlan.Image image, GlCompressedFormats.BlockInfo block) {
        image.checkMip(mip);
        if (baseLayer < 0 || layerCount <= 0 || baseLayer > image.layers() - layerCount ||
                x < 0 || y < 0 || z < 0 || width <= 0 || height <= 0 || depth <= 0 ||
                x > image.mipWidth(mip) - width || y > image.mipHeight(mip) - height || z > image.mipDepth(mip) - depth)
            throw new IllegalArgumentException("Transfer region exceeds image subresource");
        if (image.type() != VK_IMAGE_TYPE_3D && (z != 0 || depth != 1))
            throw new IllegalArgumentException("Non-3D transfers require z=0 and depth=1");
        if (block != null) {
            blockAxis(x, width, image.mipWidth(mip), block.blockWidth());
            blockAxis(y, height, image.mipHeight(mip), block.blockHeight());
            blockAxis(z, depth, image.mipDepth(mip), block.blockDepth());
        }
    }
    private static void blockAxis(int offset, int extent, int full, int block) {
        if (offset % block != 0 || extent % block != 0 && extent != full - offset)
            throw new IllegalArgumentException("Compressed region must be block aligned or reach the mip edge");
    }
    public long byteSize(int bytesPerTexel, GlCompressedFormats.BlockInfo block) {
        if (block != null) return block.byteSize(width, height, depth, layerCount);
        if (bytesPerTexel <= 0) throw new IllegalArgumentException("A real texel size or compressed block layout is required");
        return Math.multiplyExact(Math.multiplyExact(Math.multiplyExact(Math.multiplyExact((long)width, height), depth), layerCount), bytesPerTexel);
    }
    public VkBufferImageCopy describe(VkBufferImageCopy out, int aspect, long bufferOffset) {
        if (Integer.bitCount(aspect) != 1 || bufferOffset < 0) throw new IllegalArgumentException("Copy requires one aspect and nonnegative buffer offset");
        out.bufferOffset(bufferOffset).bufferRowLength(0).bufferImageHeight(0);
        out.imageSubresource().aspectMask(aspect).mipLevel(mip).baseArrayLayer(baseLayer).layerCount(layerCount);
        out.imageOffset().set(x,y,z);
        out.imageExtent().set(width,height,depth);
        return out;
    }
    public static VkImageCopy describeCopy(VkImageCopy out, ImageTransferPlan source, ImageTransferPlan destination, int sourceAspect, int destinationAspect) {
        if (source.width != destination.width || source.height != destination.height || source.depth != destination.depth ||
                source.layerCount != destination.layerCount || Integer.bitCount(sourceAspect) != 1 || sourceAspect != destinationAspect)
            throw new IllegalArgumentException("Copy source/destination geometry or aspect differs");
        out.srcSubresource().aspectMask(sourceAspect).mipLevel(source.mip).baseArrayLayer(source.baseLayer).layerCount(source.layerCount);
        out.dstSubresource().aspectMask(destinationAspect).mipLevel(destination.mip).baseArrayLayer(destination.baseLayer).layerCount(destination.layerCount);
        out.srcOffset().set(source.x,source.y,source.z);
        out.dstOffset().set(destination.x,destination.y,destination.z);
        out.extent().set(source.width,source.height,source.depth);
        return out;
    }
    /** Independent native result; caller must memFree it. Source position/limit and its lifetime stay unchanged. */
    public static java.nio.ByteBuffer copyDownloadedBytes(java.nio.ByteBuffer source) {
        java.nio.ByteBuffer result = org.lwjgl.system.MemoryUtil.memAlloc(source.remaining()).order(java.nio.ByteOrder.nativeOrder());
        try { result.put(source.duplicate()).flip(); return result; }
        catch (RuntimeException | Error failure) { org.lwjgl.system.MemoryUtil.memFree(result); throw failure; }
    }
    /** GENERAL->GENERAL copies still need visibility even when there is no layout transition. */
    public static VkMemoryBarrier visibility(VkMemoryBarrier out, boolean beforeCopy) {
        return out.sType$Default().srcAccessMask(beforeCopy ? VK_ACCESS_MEMORY_WRITE_BIT : VK_ACCESS_TRANSFER_WRITE_BIT)
            .dstAccessMask(beforeCopy ? VK_ACCESS_TRANSFER_READ_BIT | VK_ACCESS_TRANSFER_WRITE_BIT : VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT);
    }
    public static int stagingAlignment(int bytesPerTexel, GlCompressedFormats.BlockInfo block) {
        if (block != null) return block.bytesPerBlock();
        if (bytesPerTexel <= 0) throw new IllegalArgumentException("Positive texel size required");
        int gcd = gcd(4, bytesPerTexel);
        return Math.multiplyExact(4 / gcd,bytesPerTexel);
    }
    private static int gcd(int a,int b) { while (b != 0) { int r=a%b; a=b; b=r; } return a; }
    public boolean overlaps(ImageTransferPlan other) {
        return mip == other.mip && overlap(baseLayer,layerCount,other.baseLayer,other.layerCount) &&
            overlap(x,width,other.x,other.width) && overlap(y,height,other.y,other.height) && overlap(z,depth,other.z,other.depth);
    }
    private static boolean overlap(int a,int n,int b,int m) { return (long)a < (long)b+m && (long)b < (long)a+n; }
}
