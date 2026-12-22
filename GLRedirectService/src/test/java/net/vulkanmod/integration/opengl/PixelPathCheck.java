package net.vulkanmod.integration.opengl;

import net.vulkanmod.vulkan.shader.SPIRVUtils;
import net.vulkanmod.vulkan.texture.RasterTransfer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static net.vulkanmod.integration.opengl.GlFramebufferPlan.Category;
import static org.lwjgl.vulkan.VK10.*;

/** Offline: pixel conversions, which path a framebuffer blit or clear takes, and the shaders of the drawn ones. */
final class PixelPathCheck {
    private static void check(boolean ok, Object message) { if (!ok) throw new AssertionError(message); }

    private static ByteBuffer bytes(int size) { return ByteBuffer.allocate(size).order(ByteOrder.nativeOrder()); }

    private static ByteBuffer color(ByteBuffer texel, int vk, int format, int type) {
        check(GlPixelTransfer.colorError(vk, format, type) == 0, "convertible " + vk + " " + Integer.toHexString(format));
        ByteBuffer out = bytes(GlPixelTransfer.clientBytes(format, type));
        GlPixelTransfer.color(texel, 0, vk, out, 0, 1, format, type, false);
        return out;
    }

    private static void conversions() {
        for (int half = 0; half < 0x10000; half++) {
            float value = GlPixelTransfer.halfToFloat(half);
            check(Float.isNaN(value) ? (GlPixelTransfer.floatToHalf(value) & 0x7FFF) > 0x7C00 : GlPixelTransfer.floatToHalf(value) == half, "half " + half);
        }
        check(GlPixelTransfer.floatToHalf(65519) == 0x7BFF && GlPixelTransfer.floatToHalf(65520) == 0x7C00 && GlPixelTransfer.floatToHalf(2047.9999f) == 0x6800, "half rounding");
        ByteBuffer rgba = bytes(4).put(new byte[]{(byte) 255, (byte) 128, 0, 51}).flip().order(ByteOrder.nativeOrder());
        check(color(rgba, VK_FORMAT_R8G8B8A8_UNORM, 0x80E1, 0x1401).equals(ByteBuffer.wrap(new byte[]{0, (byte) 128, (byte) 255, 51})), "BGRA order");
        check(color(rgba, VK_FORMAT_B8G8R8A8_UNORM, 0x1907, 0x1401).equals(ByteBuffer.wrap(new byte[]{0, (byte) 128, (byte) 255})), "BGRA image as RGB");
        check(color(rgba, VK_FORMAT_R8G8B8A8_UNORM, 0x1908, 0x1406).getFloat(12) == 0.2f, "float");
        check(color(rgba, VK_FORMAT_R8G8B8A8_UNORM, 0x1907, 0x8363).getShort(0) == (short) (31 << 11 | 32 << 5), "5_6_5");
        check(color(rgba, VK_FORMAT_R8G8B8A8_UNORM, 0x1908, 0x8367).getInt(0) == (51 << 24 | 128 << 8 | 255), "8_8_8_8_REV");
        check(color(rgba, VK_FORMAT_R8G8B8A8_UNORM, 0x1908, 0x8035).getInt(0) == (255 << 24 | 128 << 16 | 51), "8_8_8_8");
        check(color(rgba, VK_FORMAT_R8G8B8A8_UNORM, 0x1908, 0x8368).getInt(0) == (1 << 30 | 514 << 10 | 1023), "2_10_10_10_REV");
        check(color(rgba, VK_FORMAT_R8G8B8A8_SINT, 0x8D99, 0x1405).getInt(0) == 0 && color(rgba, VK_FORMAT_R8G8B8A8_SINT, 0x8D99, 0x1404).getInt(0) == -1, "integers clamp");
        ByteBuffer wide = bytes(16).putFloat(0, 1.5f).putFloat(4, -2).putFloat(8, 0.25f).putFloat(12, 1);
        check(color(wide, VK_FORMAT_R32G32B32A32_SFLOAT, 0x1907, 0x8C3B).getInt(0) == (0x3E00 >> 4 | (0x3400 >> 5) << 22), "11F_11F_10F");
        check(color(wide, VK_FORMAT_R32G32B32A32_SFLOAT, 0x1907, 0x8C3E).getInt(0) == (16 << 27 | 64 << 18 | 384), "5_9_9_9");
        ByteBuffer small = color(wide, VK_FORMAT_R32G32B32A32_SFLOAT, 0x1907, 0x8C3B);
        check(color(small, VK_FORMAT_B10G11R11_UFLOAT_PACK32, 0x1907, 0x1406).getFloat(8) == 0.25f, "11F_11F_10F image");
        check(color(wide, VK_FORMAT_R32G32B32A32_SFLOAT, 0x1908, 0x1400).get(4 - 3) == -127, "signed normalized");
        ByteBuffer ds = bytes(8);
        GlPixelTransfer.depth(ds, 0, 0x84FA, 1, 7);
        check(ds.getInt(0) == 0xFFFFFF07, "24_8");
        GlPixelTransfer.depth(ds, 0, 0x8DAD, 0.5, 9);
        check(ds.getFloat(0) == 0.5f && ds.getInt(4) == 9, "32F_24_8");
        GlPixelTransfer.depth(ds, 0, 0x1405, 1, 0);
        check(ds.getInt(0) == -1, "depth as UNSIGNED_INT");
        check(GlPixelTransfer.error(0x1908, 0x8363) == 0x502 && GlPixelTransfer.error(0x1908, 1) == 0x500 && GlPixelTransfer.error(1, 0x1401) == 0x500
                && GlPixelTransfer.error(0x1902, 0x84FA) == 0x502 && GlPixelTransfer.error(0x84F9, 0x1406) == 0x500
                && GlPixelTransfer.colorError(VK_FORMAT_R8G8B8A8_UINT, 0x1908, 0x1401) == 0x502, "errors");
    }

    private static ByteBuffer direct(int size) { return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()); }

    private static ByteBuffer upload(ByteBuffer pixel, int format, int type, int internal) {
        var stored = GlTextureFormats.of(internal);
        int vk = stored.candidates()[0];
        ByteBuffer out = direct(GlPixelTransfer.texelBytes(vk));
        check(GlPixelTransfer.uploadError(format, type, false, GlPixelTransfer.integerTexels(vk)) == 0, "accepted " + Integer.toHexString(internal));
        GlPixelTransfer.upload(pixel, 1, format, type, out, vk, stored.channels());
        return out;
    }

    /** Client pixels into every internal format, against the readback conversions checked above. */
    private static void uploads() throws ReflectiveOperationException {
        var size = Class.forName("net.vulkanmod.vulkan.texture.VulkanImage$Builder").getDeclaredMethod("formatSize", int.class);
        size.setAccessible(true);
        int formats = 0;
        for (int internal = 0x1900; internal < 0x9100; internal++) {
            var format = GlTextureFormats.of(internal);
            if (format == null || format.depth()) continue;
            formats++;
            for (int vk : format.candidates()) {
                check((int) size.invoke(null, vk) == GlPixelTransfer.texelBytes(vk), "texel size " + vk);
                boolean integer = GlPixelTransfer.integerTexels(vk);
                ByteBuffer pixel = direct(16), back = direct(16);
                for (int i = 0; i < 4; i++) if (integer) pixel.putInt(i * 4, i & 1); else pixel.putFloat(i * 4, i & 1);
                int client = integer ? 0x8D99 : 0x1908, type = integer ? 0x1405 : 0x1406;
                ByteBuffer texel = direct(16);
                GlPixelTransfer.upload(pixel, 1, client, type, texel, vk, format.channels());
                GlPixelTransfer.color(texel, 0, vk, format.channels(), back, 0, 1, client, type, false);
                for (int c = 0; c < 4; c++) {
                    boolean held = false;
                    for (int channel : format.channels()) held |= channel == c;
                    double value = integer ? back.getInt(c * 4) : back.getFloat(c * 4);
                    check(value == (held ? c & 1 : c == 3 ? 1 : 0), "round trip " + Integer.toHexString(internal) + " component " + c + ": " + value);
                }
            }
        }
        check(formats > 70, "formats " + formats);
        ByteBuffer rgba = direct(4).put(new byte[]{10, 20, 30, 40}).flip().order(ByteOrder.nativeOrder());
        check(upload(rgba, 0x80E1, 0x1401, 0x8058).equals(ByteBuffer.wrap(new byte[]{30, 20, 10, 40})), "BGRA upload");
        check(upload(rgba, 0x1908, 0x8035, 0x8058).equals(ByteBuffer.wrap(new byte[]{40, 30, 20, 10})), "8_8_8_8 upload");
        check(upload(rgba, 0x1907, 0x1401, 0x8051).equals(ByteBuffer.wrap(new byte[]{10, 20, 30, -1})), "RGB gets an alpha of one");
        check(upload(rgba, 0x1908, 0x1401, 0x8051).equals(ByteBuffer.wrap(new byte[]{10, 20, 30, -1})), "RGBA into RGB");
        check(upload(rgba, 0x190A, 0x1401, 0x8045).equals(ByteBuffer.wrap(new byte[]{10, 20})), "luminance alpha");
        check(upload(rgba, 0x1909, 0x1401, 0x8058).equals(ByteBuffer.wrap(new byte[]{10, 10, 10, -1})), "luminance into RGBA");
        check(upload(direct(2).putShort(0, (short) (31 << 11 | 1)), 0x1907, 0x8363, 0x8051).equals(ByteBuffer.wrap(new byte[]{-1, 0, 8, -1})), "5_6_5 upload");
        check(upload(direct(16).putFloat(0, 0.5f).putFloat(4, 2).putFloat(12, 1), 0x1908, 0x1406, 0x881A).getShort(2) == 0x4000, "half floats");
        check(upload(direct(4).putInt(0, 16 << 27 | 64 << 18 | 384), 0x1907, 0x8C3E, 0x8815).getFloat(0) == 1.5f, "5_9_9_9 upload");
        check(GlPixelTransfer.uploadError(0x1908, 0x1401, false, true) == 0x502 && GlPixelTransfer.uploadError(0x1908, 0x1401, true, false) == 0x502
                && GlPixelTransfer.uploadError(0x1902, 0x1406, false, false) == 0x502, "mismatched uploads");
        ByteBuffer ds = direct(8);
        GlPixelTransfer.uploadDepth(direct(4).putInt(0, 0x80000007), 1, 0x84F9, 0x84FA, ds, VK_FORMAT_D24_UNORM_S8_UINT, false);
        check(ds.getInt(0) == 0x800000, "24_8 depth");
        GlPixelTransfer.uploadDepth(direct(4).putInt(0, 0x80000007), 1, 0x84F9, 0x84FA, ds, VK_FORMAT_D24_UNORM_S8_UINT, true);
        check(ds.get(0) == 7, "24_8 stencil");
        GlPixelTransfer.uploadDepth(direct(4).putInt(0, -1), 1, 0x1902, 0x1405, ds, VK_FORMAT_D32_SFLOAT, false);
        check(ds.getFloat(0) == 1, "UNSIGNED_INT depth");
    }

    private static GlFramebufferPlan plan(int samples, int format, Category category, long image) {
        boolean color = category.color();
        int aspect = color ? VK_IMAGE_ASPECT_COLOR_BIT : VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT;
        var attachment = new GlFramebufferPlan.Attachment(0x1702, 1, new Object(), samples > 0 ? 0x9100 : 0xDE1, 0, 0, false, 1, 100, 80, samples, true,
                format, category, aspect, image, image, true);
        var colors = new GlFramebufferPlan.Attachment[8];
        if (color) colors[0] = attachment;
        var build = GlFramebufferPlan.build(false, true, colors, color ? null : attachment, color ? null : attachment,
                new int[]{color ? 0x8CE0 : 0, 0, 0, 0, 0, 0, 0, 0}, color ? 0x8CE0 : 0, false);
        check(build.complete(), "plan");
        return build.plan();
    }

    private static List<GlBlitPlan.Transfer> blit(GlFramebufferPlan from, GlFramebufferPlan to, int[] r, int filter, GlClearPlan.Rect scissor) {
        var result = GlBlitPlan.prepare(from, to, new GlBlitPlan.Rect(r[0], r[1], r[2], r[3]), new GlBlitPlan.Rect(r[4], r[5], r[6], r[7]),
                from.readColor() != null ? 0x4000 : 0x500, filter, scissor);
        check(result.ok(), result);
        return result.plan().transfers();
    }

    private static void blits() {
        int rgba = VK_FORMAT_R8G8B8A8_UNORM, ds = VK_FORMAT_D24_UNORM_S8_UINT, nearest = 0x2600;
        var single = plan(0, rgba, Category.UNORM, 1);
        var other = plan(0, rgba, Category.UNORM, 2);
        var multi = plan(4, rgba, Category.UNORM, 3);
        int[] full = {0, 0, 100, 80, 0, 0, 100, 80};
        check(blit(single, other, full, nearest, null).get(0).mode() == GlBlitPlan.Mode.COPY, "copy");
        check(blit(multi, other, full, nearest, null).get(0).mode() == GlBlitPlan.Mode.RESOLVE, "resolve");
        check(blit(single, multi, full, nearest, null).get(0).mode() == GlBlitPlan.Mode.RASTER, "replicate");
        var depth = blit(plan(4, ds, Category.DEPTH_STENCIL, 4), plan(0, ds, Category.DEPTH_STENCIL, 5), full, nearest, null);
        check(depth.size() == 2 && depth.stream().allMatch(t -> t.mode() == GlBlitPlan.Mode.RASTER), "depth/stencil resolve");
        var trimmed = blit(single, other, new int[]{-10, 5, 40, 35, 60, 0, 110, 30}, nearest, new GlClearPlan.Rect(65, 10, 20, 100)).get(0);
        check(trimmed.mode() == GlBlitPlan.Mode.COPY && trimmed.from().equals(new GlBlitPlan.Rect(0, 15, 15, 35))
                && trimmed.to().equals(new GlBlitPlan.Rect(70, 10, 85, 30)), "trimmed copy " + trimmed.from() + trimmed.to());
        var scaled = blit(single, other, new int[]{0, 0, 50, 40, -10, 0, 90, 80}, 0x2601, new GlClearPlan.Rect(0, 0, 30, 30)).get(0);
        check(scaled.mode() == GlBlitPlan.Mode.RASTER && scaled.clip().equals(new GlBlitPlan.Rect(0, 0, 30, 30)) && scaled.to().x0() == -10, "clipped scaling");
        check(blit(single, other, full, nearest, new GlClearPlan.Rect(200, 0, 5, 5)).isEmpty()
                && blit(single, other, new int[]{-50, 0, -10, 40, 0, 0, 40, 40}, nearest, null).isEmpty(), "nothing to write");
    }

    private static void clears() {
        var ds = plan(0, VK_FORMAT_D24_UNORM_S8_UINT, Category.DEPTH_STENCIL, 6);
        var both = GlClearPlan.prepare(ds, GlClearPlan.DEPTH_STENCIL, 0, GlClearPlan.Value.depthStencil(1, 3), new int[8], true, 0x0F, null).plan();
        check(both.select(false).clears().size() == 1 && both.select(true).clears().get(0).mask() == 0x0F, "partial stencil mask");
        check(GlClearPlan.prepare(ds, GlClearPlan.DEPTH_STENCIL, 0, GlClearPlan.Value.depthStencil(1, 3), new int[8], true, 0xFF, null).plan().select(true).empty(), "full stencil mask");
        var color = GlClearPlan.prepare(plan(0, VK_FORMAT_R8G8B8A8_UNORM, Category.UNORM, 7), GlClearPlan.COLOR, 0,
                GlClearPlan.Value.floating(1, 1, 1, 1), new int[]{7, 0, 0, 0, 0, 0, 0, 0}, true, 0xFF, null).plan();
        check(color.select(true).clears().get(0).mask() == 7 && color.select(false).empty(), "partial colour mask");
        check(GlClearPlan.Value.floating(0, 0.5f, 0, 0).opaque().floats()[3] == 1 && GlClearPlan.Value.floating(0, 0.5f, 0, 0).opaque().floats()[1] == 0.5f
                && GlClearPlan.Value.unsigned(5, 6, 7, 0).opaque().integers()[3] == 1, "opaque clear");
        check(GlTextureFormats.of(0x8051).opaque(VK_FORMAT_R8G8B8A8_UNORM) && !GlTextureFormats.of(0x8058).opaque(VK_FORMAT_R8G8B8A8_UNORM)
                && !GlTextureFormats.of(0x8C3A).opaque(VK_FORMAT_B10G11R11_UFLOAT_PACK32), "padding alpha");
    }

    private static void shaders() {
        for (String output : new String[]{"FLOAT", "SIGNED", "UNSIGNED", "DEPTH", "STENCIL"})
            for (int samples : new int[]{0, 1, 4})
                for (boolean multisample : new boolean[]{false, true})
                    SPIRVUtils.compileShader("raster_" + output + samples + multisample, RasterTransfer.fragment(output, samples, multisample),
                            SPIRVUtils.ShaderKind.FRAGMENT_SHADER).free();
    }

    static void verify() throws ReflectiveOperationException {
        conversions();
        uploads();
        blits();
        clears();
        shaders();
        System.out.println("Pixel conversions, blit and clear paths OK");
    }
}
