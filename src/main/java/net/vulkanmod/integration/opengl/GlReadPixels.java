package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryUtil;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;

import static org.lwjgl.vulkan.VK10.*;

/**
 * {@code glReadPixels}: any GL 3.3 format and type from the read framebuffer's colour, depth or stencil attachment to
 * client memory or the bound pixel pack buffer. Everything recorded so far is submitted and waited for first
 * ({@link GlFrameSync#submitAndWait}), so a read into a pack buffer has finished when the call returns, too.
 */
public final class GlReadPixels {
    private static final int INVALID_VALUE = 0x501, INVALID_OPERATION = 0x502, INVALID_FRAMEBUFFER_OPERATION = 0x506;
    private static final int RGBA = 0x1908, BGRA = 0x80E1, UNSIGNED_BYTE = 0x1401, CLAMP_ALWAYS = 1;

    private GlReadPixels() {
    }

    private static void error(int error) { VRenderSystem.getCompatState().errors().record(error); }

    /** Bytes per row and offset of the first pixel under the current pack state. */
    private record Packing(long row, long start) {
        static Packing of(int width, int pixel) {
            GlCompatState state = VRenderSystem.getCompatState();
            int rowLength = state.getInteger(0x0D02), alignment = state.packAlignment();
            long row = (long) (rowLength == 0 ? width : rowLength) * pixel;
            row = (row + alignment - 1) / alignment * alignment;
            return new Packing(row, state.getInteger(0x0D03) * row + (long) state.getInteger(0x0D04) * pixel);
        }
        long bytes(int width, int height, int pixel) {
            return width <= 0 || height <= 0 ? 0 : start + (height - 1) * row + (long) width * pixel;
        }
    }

    /** False, with the GL error recorded, when the arguments are wrong in themselves. */
    private static boolean valid(int width, int height, int format, int type) {
        int wrong = GlPixelTransfer.error(format, type);
        if (wrong != 0) { error(wrong); return false; }
        if (width < 0 || height < 0) { error(INVALID_VALUE); return false; }
        return true;
    }

    /** Raw client pointer, or an offset into the bound pixel pack buffer (nglReadPixels / the long overload). */
    public static void read(int x, int y, int width, int height, int format, int type, long pixels) {
        if (!valid(width, height, format, type)) return;
        int pixel = GlPixelTransfer.pixelBytes(format, type);
        long bytes = Packing.of(width, pixel).bytes(width, height, pixel);
        VkGlBuffer buffer = VkGlBuffer.getPixelPackBufferBound();
        if (buffer != null) {
            if (buffer.isMapped() || pixels < 0 || pixels % GlPixelTransfer.alignment(type) != 0 || bytes > buffer.byteSize() - pixels) {
                error(INVALID_OPERATION);
                return;
            }
            pixels += MemoryUtil.memAddress(buffer.getData());
        } else if (pixels == 0 && bytes != 0) {
            error(INVALID_VALUE);
            return;
        }
        if (bytes != 0) read(x, y, width, height, format, type, pixel, MemoryUtil.memByteBuffer(pixels, Math.toIntExact(bytes)));
    }

    public static void read(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        client(x, y, width, height, format, type, pixels, 1, staging -> staging.put(pixels.duplicate()), staging -> pixels.duplicate().put(staging));
    }

    public static void read(int x, int y, int width, int height, int format, int type, IntBuffer pixels) {
        client(x, y, width, height, format, type, pixels, 4, staging -> staging.asIntBuffer().put(pixels.duplicate()),
                staging -> pixels.duplicate().put(staging.asIntBuffer()));
    }

    public static void read(int x, int y, int width, int height, int format, int type, ShortBuffer pixels) {
        client(x, y, width, height, format, type, pixels, 2, staging -> staging.asShortBuffer().put(pixels.duplicate()),
                staging -> pixels.duplicate().put(staging.asShortBuffer()));
    }

    public static void read(int x, int y, int width, int height, int format, int type, FloatBuffer pixels) {
        client(x, y, width, height, format, type, pixels, 4, staging -> staging.asFloatBuffer().put(pixels.duplicate()),
                staging -> pixels.duplicate().put(staging.asFloatBuffer()));
    }

    public static void read(int x, int y, int width, int height, int format, int type, int[] pixels) {
        read(x, y, width, height, format, type, pixels == null ? null : IntBuffer.wrap(pixels));
    }

    public static void read(int x, int y, int width, int height, int format, int type, short[] pixels) {
        read(x, y, width, height, format, type, pixels == null ? null : ShortBuffer.wrap(pixels));
    }

    public static void read(int x, int y, int width, int height, int format, int type, float[] pixels) {
        read(x, y, width, height, format, type, pixels == null ? null : FloatBuffer.wrap(pixels));
    }

    private interface Copy { void run(ByteBuffer staging); }

    /** Goes through a copy of the destination, so pixels the read does not cover keep their contents. */
    private static void client(int x, int y, int width, int height, int format, int type, Buffer pixels, int elementBytes, Copy fill, Copy store) {
        if (!valid(width, height, format, type)) return;
        int pixel = GlPixelTransfer.pixelBytes(format, type);
        long bytes = Packing.of(width, pixel).bytes(width, height, pixel);
        if (VkGlBuffer.getPixelPackBufferBound() != null || pixels == null || pixels.isReadOnly() || (long) pixels.remaining() * elementBytes < bytes) {
            error(INVALID_OPERATION);
            return;
        }
        if (bytes == 0) return;
        ByteBuffer staging = MemoryUtil.memAlloc(Math.multiplyExact(pixels.remaining(), elementBytes));
        try {
            fill.run(staging);
            staging.clear();
            read(x, y, width, height, format, type, pixel, staging);
            store.run(staging);
        } finally {
            MemoryUtil.memFree(staging);
        }
    }

    private static void read(int x, int y, int width, int height, int format, int type, int pixel, ByteBuffer out) {
        if (!RenderSystem.isOnRenderThread()) throw new IllegalStateException("glReadPixels requires the render thread");
        boolean depth = format == GlPixelTransfer.DEPTH_COMPONENT || format == GlPixelTransfer.DEPTH_STENCIL;
        boolean stencil = format == GlPixelTransfer.STENCIL_INDEX || format == GlPixelTransfer.DEPTH_STENCIL;
        GlFramebufferPlan plan = VkGlFramebuffer.readPlan(!depth && !stencil);
        if (plan == null) { error(INVALID_FRAMEBUFFER_OPERATION); return; }
        GlFramebufferPlan.Attachment first = depth ? plan.depth() : stencil ? plan.stencil() : plan.readColor();
        if (first == null || depth && stencil && plan.stencil() == null || first.samples() != 0) { error(INVALID_OPERATION); return; }
        if (!depth && !stencil && GlPixelTransfer.colorError(first.format(), format, type) != 0) { error(INVALID_OPERATION); return; }

        // GL leaves pixels outside the attachment undefined: read the intersection, leave the rest untouched.
        int x0 = Math.max(x, 0), y0 = Math.max(y, 0);
        int x1 = (int) Math.min((long) x + width, first.width()), y1 = (int) Math.min((long) y + height, first.height());
        if (x0 >= x1 || y0 >= y1) return;
        int columns = x1 - x0, rows = y1 - y0;
        // Mod FBOs store GL row order, as does a target drawn through an explicitly inverted viewport; the others top-down.
        boolean glRowOrder = VkGlFramebuffer.readRowsGlOrder();
        int imageY = glRowOrder ? y0 : first.height() - y1;
        int aspect = depth ? VK_IMAGE_ASPECT_DEPTH_BIT : stencil ? VK_IMAGE_ASPECT_STENCIL_BIT : VK_IMAGE_ASPECT_COLOR_BIT;
        ByteBuffer[] data = GlFrameSync.submitAndWait(() -> new ByteBuffer[]{download(first, aspect, x0, imageY, columns, rows),
                depth && stencil ? download(plan.stencil(), VK_IMAGE_ASPECT_STENCIL_BIT, x0, imageY, columns, rows) : null});

        try {
            Packing packing = Packing.of(width, pixel);
            ByteBuffer target = out.duplicate().order(ByteOrder.nativeOrder());
            ByteBuffer source = data[0];
            int image = first.format(), texel = depth || stencil ? ImageUtil.aspectBytes(image, aspect) : GlPixelTransfer.texelBytes(image);
            boolean copied = (format == RGBA || format == BGRA) && type == UNSIGNED_BYTE
                    && (image >= VK_FORMAT_R8G8B8A8_UNORM && image <= VK_FORMAT_B8G8R8A8_SRGB) && !GlPixelTransfer.integerTexels(image)
                    && image != VK_FORMAT_R8G8B8A8_SNORM && image != VK_FORMAT_B8G8R8A8_SNORM;
            boolean swapped = image >= VK_FORMAT_B8G8R8A8_UNORM != (format == BGRA);
            boolean clamp = VRenderSystem.getCompatState().clampReadColor() == CLAMP_ALWAYS;
            byte[] bytes = new byte[copied ? columns * 4 : 0];
            for (int row = 0; row < rows; row++) {
                int from = (glRowOrder ? row : rows - 1 - row) * columns * texel;
                int to = Math.toIntExact(packing.start + (y0 - (long) y + row) * packing.row + (x0 - (long) x) * pixel);
                if (copied) {
                    source.get(from, bytes);
                    if (swapped) for (int i = 0; i < bytes.length; i += 4) { byte b = bytes[i]; bytes[i] = bytes[i + 2]; bytes[i + 2] = b; }
                    target.put(to, bytes);
                } else if (depth) {
                    for (int i = 0; i < columns; i++)
                        GlPixelTransfer.depth(target, to + i * pixel, type, GlDepthReadback.depth(source, from + i * texel, image),
                                stencil ? data[1].get(from / texel + i) & 0xFF : 0);
                } else if (stencil) {
                    for (int i = 0; i < columns; i++) GlPixelTransfer.element(target, to + i * pixel, type, source.get(from + i) & 0xFF, true);
                } else GlPixelTransfer.color(source, from, image, target, to, columns, format, type, clamp);
            }
        } finally {
            for (ByteBuffer plane : data) MemoryUtil.memFree(plane);
        }
    }

    private static ByteBuffer download(GlFramebufferPlan.Attachment from, int aspect, int x, int y, int width, int height) {
        VulkanImage image = (VulkanImage) from.identity();
        int layer = from.layered() ? 0 : from.layer();
        boolean volume = from.textureTarget() == 0x806F; // GL_TEXTURE_3D
        return ImageUtil.downloadAspect(image, aspect, from.mip(), volume ? 0 : layer, x, y, volume ? layer : 0, width, height)
                .order(ByteOrder.nativeOrder());
    }
}
