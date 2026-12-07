package net.vulkanmod.gl;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.texture.SpriteUpdateUtil;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.SamplerManager;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.vulkan.VK10.*;

@SuppressWarnings("all")
public class VkGlTexture {
    private static int ID_COUNTER = 1;
    private static final Int2ReferenceOpenHashMap<VkGlTexture> map = new Int2ReferenceOpenHashMap<>();
    private static int boundTextureId = 0;
    private static VkGlTexture boundTexture;
    public static void bindIdToImage(int id, VulkanImage vulkanImage) {
        VkGlTexture texture = map.get(id);
        texture.setVulkanImage(vulkanImage);
    }

    /** Registers an image whose lifetime belongs to the target that allocated it. */
    public static void bindBorrowedImage(int id, VulkanImage image) {
        map.get(id).setVulkanImage(image, true);
    }

    public static int genTextureId() {
        int id = ID_COUNTER;
        map.put(id, new VkGlTexture(id));
        ID_COUNTER++;
        return id;
    }

    public static void bindTexture(int id) {
        boundTextureId = id;
        boundTexture = map.get(id);

        if (id <= 0) {
            VRenderSystem.getCompatState().bindTexture2D(0);
            VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(), null);
            return;
        }

        if (boundTexture == null) {
            Initializer.LOGGER.error("Invalid id({}) value", id);
            VRenderSystem.getCompatState().errors().record(net.vulkanmod.integration.opengl.GlCompatErrors.GL_INVALID_VALUE);
            VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(), null);
            return;
        }

        VulkanImage vulkanImage = boundTexture.vulkanImage;
        if (vulkanImage != null) {
            VRenderSystem.getCompatState().bindTexture2D(id);
            VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(), vulkanImage);
        }
    }

    public static void glDeleteTextures(IntBuffer intBuffer) {
        for (int i = intBuffer.position(); i < intBuffer.limit(); i++) {
            glDeleteTextures(intBuffer.get(i));
        }
    }

    public static void glDeleteTextures(int i) {
        VkGlTexture glTexture = map.remove(i);
        VulkanImage image = glTexture != null ? glTexture.vulkanImage : null;
        if (image != null && !glTexture.borrowedImage) {
            VkGlFramebuffer.onGlObjectDeleted(image);
        }
        if (glTexture != null && glTexture.borrowedImage && boundTexture == glTexture) {
            bindTexture(0);
        }
    }

    public static VkGlTexture getTexture(int id) {
        if (id == 0)
            return null;

        return map.get(id);
    }

    public static void activeTexture(int i) {
        VRenderSystem.getCompatState().activeTexture(i);
        if (VRenderSystem.getCompatState().activeTexture() == i) {
            VTextureSelector.setActiveTexture(vulkanmod$activeTextureIndex());
        }
    }

    public static void texImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, long pixels) {
        if (checkParams(level, width, height))
            return;

        boundTexture.updateParams(level, width, height, internalFormat, type);
        boundTexture.allocateIfNeeded();

        VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(), boundTexture.vulkanImage);

        texSubImage2D(target, level, 0, 0, width, height, format, type, pixels);
    }

    public static void texImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, @Nullable ByteBuffer pixels) {
        if (checkParams(level, width, height))
            return;

        boundTexture.updateParams(level, width, height, internalFormat, type);
        boundTexture.allocateIfNeeded();

        VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(), boundTexture.vulkanImage);

        texSubImage2D(target, level, 0, 0, width, height, format, type, pixels);
    }

    /** Uploads a tightly packed full image without inheriting ambient GL_UNPACK skips/row length. */
    public static void texImage2DPacked(int target, int level, int internalFormat, int width, int height,
                                        int border, int format, int type, @Nullable ByteBuffer pixels) {
        var state = VRenderSystem.getCompatState();
        int unpackAlignment = state.unpackAlignment();
        int unpackRowLength = state.unpackRowLength();
        int unpackSkipPixels = state.unpackSkipPixels();
        int unpackSkipRows = state.unpackSkipRows();

        try {
            pixelStoreI(GL11.GL_UNPACK_ALIGNMENT, 1);
            pixelStoreI(GL12.GL_UNPACK_ROW_LENGTH, 0);
            pixelStoreI(GL12.GL_UNPACK_SKIP_PIXELS, 0);
            pixelStoreI(GL12.GL_UNPACK_SKIP_ROWS, 0);
            texImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } finally {
            pixelStoreI(GL11.GL_UNPACK_ALIGNMENT, unpackAlignment);
            pixelStoreI(GL12.GL_UNPACK_ROW_LENGTH, unpackRowLength);
            pixelStoreI(GL12.GL_UNPACK_SKIP_PIXELS, unpackSkipPixels);
            pixelStoreI(GL12.GL_UNPACK_SKIP_ROWS, unpackSkipRows);
        }
    }

    /** Uploads a tightly packed subimage without inheriting ambient GL_UNPACK skips/row length. */
    public static void texSubImage2DPacked(int target, int level, int xOffset, int yOffset,
                                           int width, int height, int format, int type,
                                           @Nullable ByteBuffer pixels) {
        var state = VRenderSystem.getCompatState();
        int unpackAlignment = state.unpackAlignment();
        int unpackRowLength = state.unpackRowLength();
        int unpackSkipPixels = state.unpackSkipPixels();
        int unpackSkipRows = state.unpackSkipRows();

        try {
            pixelStoreI(GL11.GL_UNPACK_ALIGNMENT, 1);
            pixelStoreI(GL12.GL_UNPACK_ROW_LENGTH, 0);
            pixelStoreI(GL12.GL_UNPACK_SKIP_PIXELS, 0);
            pixelStoreI(GL12.GL_UNPACK_SKIP_ROWS, 0);
            texSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } finally {
            pixelStoreI(GL11.GL_UNPACK_ALIGNMENT, unpackAlignment);
            pixelStoreI(GL12.GL_UNPACK_ROW_LENGTH, unpackRowLength);
            pixelStoreI(GL12.GL_UNPACK_SKIP_PIXELS, unpackSkipPixels);
            pixelStoreI(GL12.GL_UNPACK_SKIP_ROWS, unpackSkipRows);
        }
    }

    private static boolean checkParams(int level, int width, int height) {
        if (width == 0 || height == 0)
            return true;

        return false;
    }

    public static void texSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, long pixels) {
        if (width == 0 || height == 0)
            return;

        VkGlBuffer glBuffer = VkGlBuffer.getPixelUnpackBufferBound();
        UploadPixels src;
        if (glBuffer != null) {
            ByteBuffer byteBuffer = glBuffer.data.duplicate();
            byteBuffer.position((int) pixels);
            src = prepareUploadPixels(width, height, format, type, byteBuffer);
        } else {
            src = pixels != 0L ? prepareUploadPixels(width, height, format, type, pixels) : UploadPixels.EMPTY;
        }

        if (src.buffer() != null) {
            boundTexture.uploadSubImage(level, xOffset, yOffset, width, height, format, src);
        }
    }

    private static UploadPixels prepareUploadPixels(int width, int height, int format, int type, long pixels) {
        int formatSize = GlUtil.getFormatSize(format, type);
        int rowLength = VRenderSystem.getCompatState().unpackRowLength() != 0
                ? VRenderSystem.getCompatState().unpackRowLength() : width;
        int packedRowSize = width * formatSize;
        int sourceRowSize = vulkanmod$alignRowSize(rowLength * formatSize);
        long srcPtr = pixels + (long) VRenderSystem.getCompatState().unpackSkipRows() * sourceRowSize
                + (long) VRenderSystem.getCompatState().unpackSkipPixels() * formatSize;

        if (rowLength == width && VRenderSystem.getCompatState().unpackSkipPixels() == 0
                && sourceRowSize == packedRowSize) {
            return new UploadPixels(MemoryUtil.memByteBuffer(srcPtr, packedRowSize * height), false);
        }

        ByteBuffer packed = MemoryUtil.memAlloc(packedRowSize * height);
        long dstPtr = MemoryUtil.memAddress(packed);
        for (int row = 0; row < height; row++) {
            MemoryUtil.memCopy(srcPtr + (long) row * sourceRowSize, dstPtr + (long) row * packedRowSize, packedRowSize);
        }

        return new UploadPixels(packed, true);
    }

    public static void texSubImage2D(int target, int level, int xOffset, int yOffset, int width , int height, int format, int type, @Nullable ByteBuffer pixels) {
        if (width == 0 || height == 0)
            return;

        VkGlBuffer glBuffer = VkGlBuffer.getPixelUnpackBufferBound();
        UploadPixels src;
        if (glBuffer != null) {
            if (pixels != null) {
                throw new IllegalStateException("Trying to use pixel buffer when there is a Pixel Unpack Buffer bound.");
            }

            src = prepareUploadPixels(width, height, format, type, glBuffer.data.duplicate());
        } else {
            src = prepareUploadPixels(width, height, format, type, pixels);
        }

        if (src.buffer() != null) {
            boundTexture.uploadSubImage(level, xOffset, yOffset, width, height, format, src);
        }
    }

    public static void texParameteri(int target, int pName, int param) {
        if (target != GL11.GL_TEXTURE_2D)
            throw new UnsupportedOperationException("target != GL_TEXTURE_2D not supported");

        if (boundTexture == null)
            return;

        switch (pName) {
            case GL30.GL_TEXTURE_MAX_LEVEL -> boundTexture.setMaxLevel(param);
            case GL30.GL_TEXTURE_MAX_LOD -> boundTexture.setMaxLod(param);
            case GL30.GL_TEXTURE_MIN_LOD -> {}
            case GL30.GL_TEXTURE_LOD_BIAS -> {}

            case GL11.GL_TEXTURE_MAG_FILTER -> boundTexture.setMagFilter(param);
            case GL11.GL_TEXTURE_MIN_FILTER -> boundTexture.setMinFilter(param);

            case GL11.GL_TEXTURE_WRAP_S, GL11.GL_TEXTURE_WRAP_T -> boundTexture.setClamp(param);

            default -> {}
        }

        // NOTE: texture parity work is still pending
    }

    public static void texParameterf(int target, int pName, float param) {
        if (pName == GL30.GL_TEXTURE_MAX_LOD || pName == GL30.GL_TEXTURE_MIN_LOD || pName == GL30.GL_TEXTURE_LOD_BIAS) {
            texParameteri(target, pName, Math.round(param));
            return;
        }

        texParameteri(target, pName, Math.round(param));
    }

    public static int getTexParameteri(int target, int pName) {
        if (target != GL11.GL_TEXTURE_2D)
            throw new UnsupportedOperationException("target != GL_TEXTURE_2D not supported");

        if (boundTexture == null)
            return -1;

        return switch (pName) {
            case GL11.GL_TEXTURE_INTERNAL_FORMAT -> GlUtil.getGlFormat(boundTexture.vulkanImage.format);
            case GL11.GL_TEXTURE_WIDTH -> boundTexture.vulkanImage.width;
            case GL11.GL_TEXTURE_HEIGHT -> boundTexture.vulkanImage.height;

            case GL30.GL_TEXTURE_MAX_LEVEL -> boundTexture.maxLevel;
            case GL30.GL_TEXTURE_MAX_LOD -> boundTexture.maxLod;

            case GL11.GL_TEXTURE_MAG_FILTER -> boundTexture.magFilter;
            case GL11.GL_TEXTURE_MIN_FILTER -> boundTexture.minFilter;

            default -> -1;
        };
    }

    public static int getTexLevelParameter(int target, int level, int pName) {
        if (target != GL11.GL_TEXTURE_2D)
            throw new UnsupportedOperationException("target != GL_TEXTURE_2D not supported");

        if (boundTexture == null)
            return -1;

        return switch (pName) {
            case GL11.GL_TEXTURE_INTERNAL_FORMAT -> GlUtil.getGlFormat(boundTexture.vulkanImage.format);
            case GL11.GL_TEXTURE_WIDTH -> boundTexture.vulkanImage.width;
            case GL11.GL_TEXTURE_HEIGHT -> boundTexture.vulkanImage.height;

            default -> -1;
        };
    }

    public static void pixelStoreI(int pName, int value) {
        VRenderSystem.getCompatState().pixelStore(pName, value);
    }

    public static void generateMipmap(int target) {
        if (target != GL11.GL_TEXTURE_2D)
            throw new UnsupportedOperationException("target != GL_TEXTURE_2D not supported");

        if (boundTexture == null || boundTexture.vulkanImage == null) {
            return;
        }

        if (boundTexture.vulkanImage.mipLevels <= 1 || VulkanImage.isDepthOrStencilFormat(boundTexture.vulkanImage.format)) {
            return;
        }

        boundTexture.generateMipmaps();
    }

    public static void getTexImage(int tex, int level, int format, int type, long pixels) {
        VulkanImage image = boundTexture.vulkanImage;

        VkGlBuffer buffer = VkGlBuffer.getPixelPackBufferBound();
        long ptr;
        if (buffer != null) {
            buffer.data.position((int) pixels);

            ptr = MemoryUtil.memAddress(buffer.data);
        } else {
            ptr = pixels;
        }


        ImageUtil.downloadTexture(image, ptr);
    }

    public static void copyTexSubImage2D(int target, int level, int xOffset, int yOffset, int x, int y, int width, int height) {
        if (target != GL11.GL_TEXTURE_2D)
            throw new UnsupportedOperationException("target != GL_TEXTURE_2D not supported");

        if (boundTexture == null || boundTexture.vulkanImage == null || width == 0 || height == 0) {
            return;
        }

        VulkanImage srcImage = VkGlFramebuffer.getReadColorAttachment();
        if (srcImage == null) {
            throw new IllegalStateException("No framebuffer color attachment is available for glCopyTexSubImage2D");
        }

        ImageUtil.copyImage(srcImage, boundTexture.vulkanImage, 0, level, xOffset, yOffset, x, y, width, height);
    }

    public static void setVulkanImage(int id, VulkanImage vulkanImage) {
        VkGlTexture texture = map.get(id);
        texture.setVulkanImage(vulkanImage);
    }

    public static VkGlTexture getBoundTexture() {
        return boundTexture;
    }

    /** Scoped atlas/lightmap state; selectors are saved separately because they also carry mip/view metadata. */
    public static TextureState captureTextureState() {
        var state = VRenderSystem.getCompatState();
        return new TextureState(boundTextureId, boundTexture, state.activeTexture(),
                state.textureBinding2D(0), state.textureBinding2D(1), state.textureBinding2D(2));
    }

    public record TextureState(int id, VkGlTexture texture, int active, int unit0, int unit1, int unit2) {
        public void restore() {
            // Do not bind the global object into the active unit: these may differ at entry.
            boundTextureId = id;
            boundTexture = texture;
            var state = VRenderSystem.getCompatState();
            int[] bindings = {unit0, unit1, unit2};
            for (int unit = 0; unit < bindings.length; unit++) {
                state.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0 + unit);
                state.bindTexture2D(bindings[unit]);
            }
            activeTexture(active);
        }
    }


    public final int id;
    VulkanImage vulkanImage;
    private boolean borrowedImage;

    int width, height;
    int vkFormat;

    boolean needsUpdate = false;
    int maxLevel = 0;
    int maxLod = 0;
    int minFilter = GL11.GL_NEAREST, magFilter = GL11.GL_NEAREST;

    boolean clamp = true;

    public VkGlTexture(int id) {
        this.id = id;
    }

    void updateParams(int level, int width, int height, int internalFormat, int type) {
        // A storage definition makes this name GL-owned, even when the new size and format match.
        if (this.borrowedImage) this.needsUpdate = true;
        if (level > this.maxLevel) {
            this.maxLevel = level;

            this.needsUpdate = true;
        }

        if (level == 0) {
            int vkFormat = GlUtil.vulkanFormat(internalFormat, type);

            if (this.vulkanImage == null || this.width != width || this.height != height || vkFormat != vulkanImage.format) {
                this.width = width;
                this.height = height;
                this.vkFormat = vkFormat;

                this.needsUpdate = true;
            }
        }
    }

    void allocateIfNeeded() {
        if (needsUpdate) {
            allocateImage(width, height, vkFormat);
            updateSampler();

            needsUpdate = false;
        }
    }

    void allocateImage(int width, int height, int vkFormat) {
        VulkanImage oldImage = this.vulkanImage;
        VulkanImage newImage;

        if (VulkanImage.isDepthOrStencilFormat(vkFormat)) {
            newImage = VulkanImage.createDepthImage(
                    vkFormat, width, height,
                    VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT
                            | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT,
                    false, true);
        }
        else {
            newImage = new VulkanImage.Builder(width, height)
                    .setName(String.format("GlTexture %d", this.id))
                    .setMipLevels(maxLevel + 1)
                    .setFormat(vkFormat)
                    .addUsage(VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT
                            | VK_IMAGE_USAGE_TRANSFER_SRC_BIT
                            | VK_IMAGE_USAGE_TRANSFER_DST_BIT)
                    .createVulkanImage();
        }

        boolean retireOldImage = !this.borrowedImage;
        this.borrowedImage = false;
        this.vulkanImage = newImage;
        VkGlFramebuffer.onImageReplaced(oldImage, newImage, retireOldImage);
    }

    void updateSampler() {
        if (vulkanImage == null)
            return;

        int addressMode = clamp ? VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE : VK_SAMPLER_ADDRESS_MODE_REPEAT;
        int vkMagFilter, vkMinFilter, mipmapMode;

        switch (minFilter) {
            case GL11.GL_LINEAR_MIPMAP_LINEAR, GL11.GL_LINEAR -> {
                vkMinFilter = VK_FILTER_LINEAR; mipmapMode = VK_SAMPLER_MIPMAP_MODE_LINEAR;
            }
            case GL11.GL_LINEAR_MIPMAP_NEAREST -> {
                vkMinFilter = VK_FILTER_LINEAR; mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
            }
            case GL11.GL_NEAREST_MIPMAP_NEAREST, GL11.GL_NEAREST -> {
                vkMinFilter = VK_FILTER_NEAREST; mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
            }
            case GL11.GL_NEAREST_MIPMAP_LINEAR -> {
                vkMinFilter = VK_FILTER_NEAREST; mipmapMode = VK_SAMPLER_MIPMAP_MODE_LINEAR;
            }
            default -> throw new IllegalStateException("Unexpected min filter value: %d".formatted(minFilter));
        }

        vkMagFilter = switch (magFilter) {
            case GL11.GL_LINEAR -> VK_FILTER_LINEAR;
            case GL11.GL_NEAREST -> VK_FILTER_NEAREST;
            default -> throw new IllegalStateException("Unexpected mag filter value: %d".formatted(magFilter));
        };

        long sampler = SamplerManager.getSampler(addressMode, addressMode, vkMinFilter, vkMagFilter, mipmapMode, maxLod, false, 0, -1);

        vulkanImage.setSampler(sampler);
    }

    private void uploadSubImage(int level, int xOffset, int yOffset, int width, int height, int format, UploadPixels uploadPixels) {
        ByteBuffer pixels = uploadPixels.buffer();
        ByteBuffer src;
        if (format == GL11.GL_RGB && vulkanImage.format == VK_FORMAT_R8G8B8A8_UNORM) {
            src = GlUtil.RGBtoRGBA_buffer(pixels);
        } else if ((format == GL30.GL_RG || format == GL11.GL_LUMINANCE_ALPHA) && vulkanImage.format == VK_FORMAT_R8G8B8A8_UNORM) {
            src = vulkanmod$twoChannelToRgba(pixels, format == GL11.GL_LUMINANCE_ALPHA);
        } else if (format == GL11.GL_LUMINANCE && vulkanImage.format == VK_FORMAT_R8G8B8A8_UNORM) {
            src = vulkanmod$luminanceToRgba(pixels);
        } else {
            src = format == GL30.GL_BGRA && vulkanImage.format == VK_FORMAT_R8G8B8A8_UNORM
                    ? GlUtil.BGRAtoRGBA_buffer(pixels)
                    : pixels;
        }

        // texSubImage2D already slices the source ByteBuffer using the current GL unpack state,
        // so the Vulkan upload must treat the provided data as tightly packed just like the older
        // working Forge path did. Reapplying unpackRowLength here corrupts standalone GUI/title textures.
        this.vulkanImage.uploadSubTextureAsync(level, width, height, xOffset, yOffset, 0, 0, 0, src);
        SpriteUpdateUtil.addTransitionedLayout(this.vulkanImage);

        if (src != pixels) {
            MemoryUtil.memFree(src);
        }
        uploadPixels.close();
    }

    private static ByteBuffer vulkanmod$twoChannelToRgba(ByteBuffer in, boolean luminanceAlpha) {
        int outSize = in.remaining() * 2;
        ByteBuffer out = MemoryUtil.memAlloc(outSize);

        for (int src = 0, dst = 0; src < in.remaining(); src += 2, dst += 4) {
            int c0 = in.get(src) & 0xFF;
            int c1 = in.get(src + 1) & 0xFF;

            if (luminanceAlpha) {
                out.put(dst, (byte) c0);
                out.put(dst + 1, (byte) c0);
                out.put(dst + 2, (byte) c0);
                out.put(dst + 3, (byte) c1);
            } else {
                out.put(dst, (byte) c0);
                out.put(dst + 1, (byte) c1);
                out.put(dst + 2, (byte) 0);
                out.put(dst + 3, (byte) 0xFF);
            }
        }

        return out;
    }

    private static ByteBuffer vulkanmod$luminanceToRgba(ByteBuffer in) {
        ByteBuffer out = MemoryUtil.memAlloc(in.remaining() * 4);

        for (int src = 0, dst = 0; src < in.remaining(); src++, dst += 4) {
            byte value = in.get(src);
            out.put(dst, value);
            out.put(dst + 1, value);
            out.put(dst + 2, value);
            out.put(dst + 3, (byte) 0xFF);
        }

        return out;
    }

    private static int vulkanmod$alignRowSize(int rowSize) {
        int alignment = Math.max(VRenderSystem.getCompatState().unpackAlignment(), 1);
        int remainder = rowSize % alignment;
        return remainder == 0 ? rowSize : rowSize + (alignment - remainder);
    }

    private static UploadPixels prepareUploadPixels(int width, int height, int format, int type, @Nullable ByteBuffer pixels) {
        if (pixels == null) {
            return UploadPixels.EMPTY;
        }

        int formatSize = GlUtil.getFormatSize(format, type);
        int rowLength = VRenderSystem.getCompatState().unpackRowLength() != 0
                ? VRenderSystem.getCompatState().unpackRowLength() : width;
        int packedRowSize = width * formatSize;
        int sourceRowSize = vulkanmod$alignRowSize(rowLength * formatSize);

        ByteBuffer source = pixels.duplicate();
        source.position(Math.min(source.limit(), source.position()
                + VRenderSystem.getCompatState().unpackSkipRows() * sourceRowSize
                + VRenderSystem.getCompatState().unpackSkipPixels() * formatSize));

        if (rowLength == width && VRenderSystem.getCompatState().unpackSkipPixels() == 0
                && sourceRowSize == packedRowSize) {
            return new UploadPixels(source.slice(), false);
        }

        ByteBuffer packed = MemoryUtil.memAlloc(packedRowSize * height);
        long srcPtr = MemoryUtil.memAddress(source);
        long dstPtr = MemoryUtil.memAddress(packed);
        for (int row = 0; row < height; row++) {
            MemoryUtil.memCopy(srcPtr + (long) row * sourceRowSize, dstPtr + (long) row * packedRowSize, packedRowSize);
        }

        return new UploadPixels(packed, true);
    }

    private static int vulkanmod$activeTextureIndex() {
        return VRenderSystem.getCompatState().activeTexture() - GL30.GL_TEXTURE0;
    }

    void generateMipmaps() {
        // NOTE: this path still needs targeted coverage
        ImageUtil.generateMipmaps(vulkanImage);
    }

    void setMaxLevel(int l) {
        if (l < 0)
            throw new IllegalStateException("max level cannot be < 0.");

        if (maxLevel != l) {
            maxLevel = l;
            needsUpdate = true;
        }
    }

    void setMaxLod(int l) {
        if (l < 0)
            throw new IllegalStateException("max level cannot be < 0.");

        if (maxLod != l) {
            maxLod = l;
            updateSampler();
        }
    }

    void setMagFilter(int v) {
        switch (v) {
            case GL11.GL_LINEAR, GL11.GL_NEAREST -> {
            }

            default -> throw new IllegalArgumentException("illegal mag filter value: " + v);
        }

        this.magFilter = v;
        updateSampler();
    }

    void setMinFilter(int v) {
        switch (v) {
            case GL11.GL_LINEAR, GL11.GL_NEAREST,
                 GL11.GL_LINEAR_MIPMAP_LINEAR, GL11.GL_NEAREST_MIPMAP_LINEAR,
                 GL11.GL_LINEAR_MIPMAP_NEAREST, GL11.GL_NEAREST_MIPMAP_NEAREST -> {
            }

            default -> throw new IllegalArgumentException("illegal min filter value: " + v);
        }

        this.minFilter = v;
        updateSampler();
    }

    void setClamp(int v) {
        if (v == GL30.GL_CLAMP_TO_EDGE) {
            this.clamp = true;
        } else {
            this.clamp = false;
        }

        updateSampler();
    }

    public VulkanImage getVulkanImage() {
        return vulkanImage;
    }

    public void setVulkanImage(VulkanImage vulkanImage) {
        this.setVulkanImage(vulkanImage, false);
    }

    private void setVulkanImage(VulkanImage vulkanImage, boolean borrowed) {
        VulkanImage oldImage = this.vulkanImage;
        boolean retireOldImage = !this.borrowedImage;
        this.borrowedImage = borrowed || (this.borrowedImage && oldImage == vulkanImage);
        this.vulkanImage = vulkanImage;
        this.width = vulkanImage.width;
        this.height = vulkanImage.height;
        this.maxLevel = Math.max(vulkanImage.mipLevels - 1, 0);
        this.vkFormat = vulkanImage.format;
        this.updateSampler();
        VkGlFramebuffer.onImageReplaced(oldImage, vulkanImage, retireOldImage);
    }

    private record UploadPixels(@Nullable ByteBuffer buffer, boolean freeOnClose) {
        private static final UploadPixels EMPTY = new UploadPixels(null, false);

        private void close() {
            if (this.freeOnClose && this.buffer != null) {
                MemoryUtil.memFree(this.buffer);
            }
        }
    }

}
