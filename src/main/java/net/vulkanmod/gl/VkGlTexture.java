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
    private final GlTextureObjectState objectState = new GlTextureObjectState(VkGlTexture::compatError);
    private boolean genericParameters;
    private boolean legacyParameters;
    /** What the channels of storage allocated by the general path hold; null for storage of the MC path or of others. */
    private net.vulkanmod.integration.opengl.GlTextureFormats.Format storage;
    private int allocatedLevels;
    private static void drawResourceChanged(){net.vulkanmod.integration.opengl.GlDrawStateVersion.resourceChanged();}
    private static void compatError(int code) { VRenderSystem.getCompatState().errors().record(code); }

    /** GL names are reserved by GenTextures but become objects only on first binding. */
    public static boolean isTexture(int id) { var texture=map.get(id); return texture!=null && texture.objectState.created(); }
    public int getTarget() { return objectState.target(); }
    public GlTextureObjectState.Level definedLevel(int faceOrTarget,int level) { return objectState.level(faceOrTarget,level); }
    public net.vulkanmod.integration.opengl.GlSamplerParameters samplerParameters() {
        if(genericParameters)return objectState.sampler();
        var p=net.vulkanmod.integration.opengl.GlSamplerParameters.defaults();
        p=p.withScalar(0x2801,minFilter).withScalar(0x2800,magFilter)
                .withScalar(0x2802,clamp?0x812F:0x2901).withScalar(0x2803,clamp?0x812F:0x2901).withScalar(0x8072,clamp?0x812F:0x2901)
                .withScalar(0x813B,maxLod);
        return p;
    }
    public int baseLevel() { return objectState.baseLevel(); }
    public int maxLevel() { return objectState.maxLevel(); }
    public int[] swizzle() { return objectState.swizzle(); }
    public static VkGlTexture getBoundTexture(int target) {
        int binding=GlTextureObjectState.bindingTarget(target);
        if(!GlTextureObjectState.supportedTarget(binding)) { compatError(0x500);return null; }
        return map.get(VRenderSystem.getCompatState().textureBinding(vulkanmod$activeTextureIndex(),binding));
    }
    public static void bindTexture(int target,int id) {
        if(!GlTextureObjectState.bindableTarget(target)){compatError(0x500);return;}
        VkGlTexture texture=null;
        if(id!=0) {
            texture=map.get(id);
            if(texture==null) { texture=new VkGlTexture(id); map.put(id,texture); }
            boolean firstBinding=!texture.objectState.created();
            if(!texture.objectState.bind(target))return;
            if(firstBinding)texture.genericParameters=true;
        }
        if(!VRenderSystem.getCompatState().bindTexture(target,id))return;
        drawResourceChanged();
        if(target==GL11.GL_TEXTURE_2D) { boundTextureId=id;boundTexture=texture; }
        if(target==GL11.GL_TEXTURE_2D)VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(),texture==null?null:texture.vulkanImage);
    }
    public static void bindIdToImage(int id, VulkanImage vulkanImage) {
        VkGlTexture texture = map.get(id);
        texture.setVulkanImage(vulkanImage);
    }

    /** Registers an image whose lifetime belongs to the target that allocated it. */
    public static void bindBorrowedImage(int id, VulkanImage image) {
        map.get(id).setVulkanImage(image, true);
    }

    /**
     * Repoints a borrowed alias name at another externally owned image (the main color alias follows the
     * acquired swapchain image). No GL transfer can be pending on such an alias, so no completion wait;
     * framebuffers that attach it are rebuilt through onImageReplaced.
     */
    public static void retargetBorrowed(int id, VulkanImage image) {
        VkGlTexture texture = map.get(id);
        if (texture == null || image == null || texture.vulkanImage == image) return;
        texture.setVulkanImageAfterCompletion(image, true);
    }

    public static int genTextureId() {
        while (ID_COUNTER != 0 && map.containsKey(ID_COUNTER)) ID_COUNTER++;
        if(ID_COUNTER==0) { compatError(0x505); return 0; }
        int id = ID_COUNTER;
        map.put(id, new VkGlTexture(id));
        ID_COUNTER++;
        return id;
    }

    public static void bindTexture(int id) {
        drawResourceChanged();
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

        if (!boundTexture.objectState.bind(GL11.GL_TEXTURE_2D)) return;
        VRenderSystem.getCompatState().bindTexture2D(id);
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
        net.vulkanmod.integration.opengl.GlCompute.deleted(i);
        VkGlTexture texture=map.get(i);
        if(texture==null)return;
        var state=VRenderSystem.getCompatState();
        int drawId=state.drawFramebuffer(),readId=state.readFramebuffer();
        if(texture.vulkanImage==null){deleteTextureAfterCompletion(i,texture,drawId,readId);return;}
        completeTransfer(() -> {deleteTextureAfterCompletion(i,texture,drawId,readId);return true;},false);
    }
    private static void deleteTextureAfterCompletion(int i,VkGlTexture glTexture,int drawId,int readId) {
        map.remove(i);
        net.vulkanmod.integration.opengl.GlDebugState.deleted(0x1702, i);
        drawResourceChanged();
        net.vulkanmod.integration.opengl.GlTexelBuffers.textureDeleted(i);
        VulkanImage image=glTexture.vulkanImage;
        var state=VRenderSystem.getCompatState();
        for(int unit=0;unit<state.samplers().unitCount();unit++)
            if(glTexture.getTarget()==GL11.GL_TEXTURE_2D&&state.textureBinding(unit,GL11.GL_TEXTURE_2D)==i&&image!=null&&VTextureSelector.getBoundTexture(unit)==image)VTextureSelector.bindTexture(unit,null);
        state.deleteTextureBindings(i);
        if(boundTexture==glTexture){boundTexture=null;boundTextureId=0;}
        VkGlFramebuffer.onGlNamedObjectDeleted(0x1702,i,glTexture,image,!glTexture.borrowedImage,drawId,readId);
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
        if(target!=GL11.GL_TEXTURE_2D){compatError(0x500);return;}
        if (checkParams(level, width, height))
            return;

        if (!legacyImage(internalFormat, format, type, pixels != 0L)) {
            boundTexture.generalImage(() -> texImage(target, level, internalFormat, width, height, 1, border, format, type, pixels, 2));
            return;
        }

        boundTexture.updateParams(level, width, height, internalFormat, type);
        boundTexture.allocateIfNeeded();

        VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(), boundTexture.vulkanImage);

        texSubImage2D(target, level, 0, 0, width, height, format, type, pixels);
    }

    public static void texImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, @Nullable ByteBuffer pixels) {
        if(target!=GL11.GL_TEXTURE_2D){compatError(0x500);return;}
        if (checkParams(level, width, height))
            return;

        if (!legacyImage(internalFormat, format, type, pixels != null)) {
            boundTexture.generalImage(() -> texImage(target, level, internalFormat, width, height, 1, border, format, type, pixels, 2));
            return;
        }

        boundTexture.updateParams(level, width, height, internalFormat, type);
        boundTexture.allocateIfNeeded();

        VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(), boundTexture.vulkanImage);

        texSubImage2D(target, level, 0, 0, width, height, format, type, pixels);
    }

    /** Whether the MC upload path stores this image, and any pixels given for it, as GL would. */
    private static boolean legacyImage(int internal,int format,int type,boolean pixels) {
        if(boundTexture==null)return true;
        if(internal==GL11.GL_RGB)return false; // the MC path would leave the stored alpha to whoever draws to it
        try {
            int storage=GlUtil.vulkanFormat(internal,type);
            return !pixels&&VkGlBuffer.getPixelUnpackBufferBound()==null||internal==GL30.GL_BGRA||legacyPixels(storage,format,type);
        } catch(IllegalArgumentException|IllegalStateException unknown) {return false;}
    }
    private static boolean legacyPixels(int storage,int format,int type) {
        return switch(storage) {
            case VK_FORMAT_R8G8B8A8_UNORM -> switch(format) {
                case GL11.GL_RGBA -> type==GL11.GL_UNSIGNED_BYTE||type==GL30.GL_UNSIGNED_INT_8_8_8_8_REV;
                case GL30.GL_BGRA -> type==GL30.GL_UNSIGNED_INT_8_8_8_8;
                case GL11.GL_RGB,GL30.GL_RG,GL11.GL_LUMINANCE_ALPHA,GL11.GL_LUMINANCE -> type==GL11.GL_UNSIGNED_BYTE;
                default -> false;
            };
            case VK_FORMAT_R8_UNORM -> (format==GL11.GL_RED||format==GL11.GL_LUMINANCE)&&type==GL11.GL_UNSIGNED_BYTE;
            case VK_FORMAT_B8G8R8A8_UNORM -> format==GL30.GL_BGRA&&(type==GL11.GL_UNSIGNED_BYTE||type==GL30.GL_UNSIGNED_INT_8_8_8_8_REV);
            default -> false;
        };
    }
    /** Runs a general-path definition of this texture, then gives the image the sampler MC draws use. */
    private void generalImage(Runnable definition) {
        definition.run();
        if(vulkanImage!=null)updateSampler();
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
        if(target!=GL11.GL_TEXTURE_2D){compatError(0x500);return;}
        if (width == 0 || height == 0)
            return;

        if (boundTexture != null && boundTexture.vulkanImage != null && !(boundTexture.storage == null && legacyPixels(boundTexture.vulkanImage.format, format, type))) {
            if (pixels != 0L || VkGlBuffer.getPixelUnpackBufferBound() != null) texSubImage(target, level, xOffset, yOffset, 0, width, height, 1, format, type, pixels, 2);
            return;
        }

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
        if(target!=GL11.GL_TEXTURE_2D){compatError(0x500);return;}
        if (width == 0 || height == 0)
            return;

        if (boundTexture != null && boundTexture.vulkanImage != null && !(boundTexture.storage == null && legacyPixels(boundTexture.vulkanImage.format, format, type))) {
            if (pixels != null) texSubImage(target, level, xOffset, yOffset, 0, width, height, 1, format, type, pixels, 2);
            else if (VkGlBuffer.getPixelUnpackBufferBound() != null) texSubImage(target, level, xOffset, yOffset, 0, width, height, 1, format, type, 0L, 2);
            return;
        }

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
        if (target != GL11.GL_TEXTURE_2D) { compatError(0x500); return; }

        if (boundTexture == null)
            return;

        boundTexture.legacyParameters = true;
        if (boundTexture.genericParameters) boundTexture.objectState.parameter(pName, param);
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
        if (target != GL11.GL_TEXTURE_2D) { compatError(0x500); return 0; }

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
        if (target != GL11.GL_TEXTURE_2D) { compatError(0x500); return 0; }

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
        if (target != GL11.GL_TEXTURE_2D) { compatError(0x500); return; }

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
            buffer.written();
            buffer.data.position((int) pixels);

            ptr = MemoryUtil.memAddress(buffer.data);
        } else {
            ptr = pixels;
        }


        ImageUtil.downloadTexture(image, ptr);
    }

    public static void copyTexSubImage2D(int target, int level, int xOffset, int yOffset, int x, int y, int width, int height) {
        copyTexSubImage(target, level, xOffset, yOffset, 0, x, y, width, height, 2);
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
            drawResourceChanged();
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
        objectState.bind(GL11.GL_TEXTURE_2D);
        objectState.define(GL11.GL_TEXTURE_2D,level,new GlTextureObjectState.Level(width,height,1,internalFormat,false,0));
        // A storage definition makes this name GL-owned, even when the new size and format match.
        if (this.borrowedImage) this.needsUpdate = true;
        if (level > this.maxLevel) {
            this.maxLevel = level;

            this.needsUpdate = true;
        }

        if (level == 0) {
            this.storage = null;
            int vkFormat = GlUtil.vulkanFormat(internalFormat, type);

            if (this.vulkanImage == null || this.width != width || this.height != height || vkFormat != vulkanImage.format || vulkanImage.opaque) {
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

    void allocateImage(int width,int height,int vkFormat) {
        if(vulkanImage==null){allocateImageAfterCompletion(width,height,vkFormat);return;}
        completeTransfer(() -> {allocateImageAfterCompletion(width,height,vkFormat);return true;},false);
    }
    private void allocateImageAfterCompletion(int width, int height, int vkFormat) {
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
                            | net.vulkanmod.integration.opengl.GlCompute.storageUsage(vkFormat)
                            | VK_IMAGE_USAGE_TRANSFER_SRC_BIT
                            | VK_IMAGE_USAGE_TRANSFER_DST_BIT)
                    .createVulkanImage();
        }

        boolean retireOldImage = !this.borrowedImage;
        this.borrowedImage = false;
        this.storage = null;
        this.vulkanImage = newImage;
        drawResourceChanged();
        VkGlFramebuffer.onImageReplaced(oldImage, newImage, retireOldImage);
    }

    void updateSampler() {
        drawResourceChanged();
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
        drawResourceChanged();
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
        drawResourceChanged();
    }

    void setMaxLevel(int l) {
        if (l < 0)
            throw new IllegalStateException("max level cannot be < 0.");

        if (maxLevel != l) {
            maxLevel = l;
            needsUpdate = true;
            drawResourceChanged();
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

    private void setVulkanImage(VulkanImage image,boolean borrowed) {
        if(vulkanImage==null||vulkanImage==image){setVulkanImageAfterCompletion(image,borrowed);return;}
        completeTransfer(() -> {setVulkanImageAfterCompletion(image,borrowed);return true;},false);
    }
    private void setVulkanImageAfterCompletion(VulkanImage vulkanImage, boolean borrowed) {
        VulkanImage oldImage = this.vulkanImage;
        boolean retireOldImage = !this.borrowedImage;
        this.borrowedImage = borrowed || (this.borrowedImage && oldImage == vulkanImage);
        if (oldImage != vulkanImage) this.storage = null;
        this.vulkanImage = vulkanImage;
        drawResourceChanged();
        this.width = vulkanImage.width;
        this.height = vulkanImage.height;
        this.maxLevel = Math.max(vulkanImage.mipLevels - 1, 0);
        this.vkFormat = vulkanImage.format;
        this.allocatedLevels=vulkanImage.mipLevels;
        objectState.bind(GL11.GL_TEXTURE_2D);
        for(int m=0;m<vulkanImage.mipLevels;m++)objectState.define(GL11.GL_TEXTURE_2D,m,new GlTextureObjectState.Level(Math.max(1,vulkanImage.width>>m),Math.max(1,vulkanImage.height>>m),1,GlUtil.getGlFormat(vulkanImage.format),false,0));
        this.updateSampler();
        VkGlFramebuffer.onImageReplaced(oldImage, vulkanImage, retireOldImage);
    }

    // General GL object path. MC's original 2D upload entry points remain above.
    private static VkGlTexture editable(int target) {
        if(!GlTextureObjectState.supportedTarget(GlTextureObjectState.bindingTarget(target))){compatError(0x500);return null;}
        VkGlTexture t=getBoundTexture(target);
        if(t==null){compatError(0x502);return null;}
        return t;
    }
    private static int viewType(int target) {
        return switch(target) { case 0x0DE0->VK_IMAGE_VIEW_TYPE_1D;case 0x806F->VK_IMAGE_VIEW_TYPE_3D;case 0x8C1A,0x9102->VK_IMAGE_VIEW_TYPE_2D_ARRAY;case 0x8C18->VK_IMAGE_VIEW_TYPE_1D_ARRAY;case 0x8513->VK_IMAGE_VIEW_TYPE_CUBE;default->VK_IMAGE_VIEW_TYPE_2D;};
    }
    private static final java.util.concurrent.ConcurrentHashMap<Integer,Boolean> COLOR_ATTACHMENTS=new java.util.concurrent.ConcurrentHashMap<>();
    /** Whether the device renders to a colour format; textures of the others can only be sampled. */
    private static boolean colorAttachment(int format) {
        if(net.vulkanmod.vulkan.device.DeviceManager.physicalDevice==null)return true;
        return COLOR_ATTACHMENTS.computeIfAbsent(format,f->{
            try(var stack=org.lwjgl.system.MemoryStack.stackPush()) {
                var properties=org.lwjgl.vulkan.VkFormatProperties.calloc(stack);
                vkGetPhysicalDeviceFormatProperties(net.vulkanmod.vulkan.device.DeviceManager.physicalDevice,f,properties);
                return (properties.optimalTilingFeatures()&VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT)!=0;
            }
        });
    }
    private static int imageUsage(int format) {
        int usage=VK_IMAGE_USAGE_SAMPLED_BIT|VK_IMAGE_USAGE_TRANSFER_SRC_BIT|VK_IMAGE_USAGE_TRANSFER_DST_BIT;
        if(net.vulkanmod.vulkan.texture.GlCompressedFormats.forVk(format)==null) {
            if(VulkanImage.isDepthOrStencilFormat(format))usage|=VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT;
            else if(colorAttachment(format))usage|=VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
        }
        return usage;
    }
    /** The Vulkan format to store a colour format in: a renderable candidate if there is one; 0 if the device has none. */
    static int selectStorage(net.vulkanmod.integration.opengl.GlTextureFormats.Format format,int viewType) {
        int sampled=0;
        for(int candidate:format.candidates()) {
            if(!VulkanImage.isFormatSupported(candidate,viewType,imageUsage(candidate),1,1,1,viewType==VK_IMAGE_VIEW_TYPE_CUBE?6:1,1))continue;
            if(colorAttachment(candidate))return candidate;
            if(sampled==0)sampled=candidate;
        }
        return sampled;
    }
    /** Vulkan format of a texture image of {@code internal}; 0 when it is no (or no supported) internal format. */
    private static int storageFormat(net.vulkanmod.integration.opengl.GlTextureFormats.Format format,int internal,int target) {
        if(format==null)return 0;
        if(!format.depth())return selectStorage(format,viewType(target));
        try{return VkGlRenderbuffer.storageFormat(internal);}catch(IllegalArgumentException|IllegalStateException unsupported){return 0;}
    }
    /** True when sampling needs no component remapping, so the image's default view is equivalent. */
    public boolean hasIdentitySwizzle() {
        int[] s=effectiveSwizzle();
        return s[0]==0x1903&&s[1]==0x1904&&s[2]==0x1905&&s[3]==0x1906;
    }
    /** The GL swizzle applied after the one that makes the storage look like the internal format. */
    private int[] effectiveSwizzle() {
        int[] s=swizzle(),stored=storage==null?null:storage.swizzle();
        if(stored==null)return s;
        int[] result=s.clone();
        for(int i=0;i<4;i++)if(s[i]>=0x1903&&s[i]<=0x1906)result[i]=stored[s[i]-0x1903];
        return result;
    }
    /** First sampled mip level of {@link #getSampledView()}. */
    public int sampledBaseLevel() { return genericParameters?baseLevel():0; }
    /** Mip level count of {@link #getSampledView()}; 0 when the range is empty. */
    public int sampledLevelCount() {
        if(vulkanImage==null)return 0;
        int last=genericParameters?Math.min(maxLevel(),vulkanImage.mipLevels-1):vulkanImage.mipLevels-1;
        return Math.max(0,last-sampledBaseLevel()+1);
    }
    public long getSampledView() {
        if(vulkanImage==null)return 0;
        int base=genericParameters?baseLevel():0;
        int last=genericParameters?Math.min(maxLevel(),vulkanImage.mipLevels-1):vulkanImage.mipLevels-1;
        if(base>last){compatError(0x502);return 0;}
        int[] s=effectiveSwizzle();
        try {return vulkanImage.getSubresourceView(vulkanImage.viewType,VulkanImage.isDepthOrStencilFormat(vulkanImage.format)?VK_IMAGE_ASPECT_DEPTH_BIT:vulkanImage.aspect,base,last-base+1,0,vulkanImage.arrayLayers,
                vkSwizzle(s[0]),vkSwizzle(s[1]),vkSwizzle(s[2]),vkSwizzle(s[3]));}
        catch(IllegalArgumentException failure){compatError(0x502);return 0;}
    }
    private static int vkSwizzle(int value) {
        return switch(value){case 0->VK_COMPONENT_SWIZZLE_ZERO;case 1->VK_COMPONENT_SWIZZLE_ONE;case 0x1903->VK_COMPONENT_SWIZZLE_R;case 0x1904->VK_COMPONENT_SWIZZLE_G;case 0x1905->VK_COMPONENT_SWIZZLE_B;case 0x1906->VK_COMPONENT_SWIZZLE_A;default->VK_COMPONENT_SWIZZLE_IDENTITY;};
    }
    /** What the stored channels hold: R, G, B, A in order for storage that the MC path allocated. */
    private int[] storedChannels() {
        if(storage!=null)return storage.channels();
        var level=objectState.level(getTarget()==0x8513?GlTextureObjectState.POSITIVE_X:getTarget(),0);
        var format=level==null?null:net.vulkanmod.integration.opengl.GlTextureFormats.of(level.internalFormat());
        return new int[]{0,1,2,format!=null&&(format.base()==net.vulkanmod.integration.opengl.GlTextureFormats.RGB||format.base()==0x1909)?-1:3};
    }
    private static int pixelBytes(int format,int type) {return net.vulkanmod.integration.opengl.GlPixelTransfer.uploadBytes(format,type);}
    /** Records the GL error, if any, for client pixels given to an image of {@code format}. */
    private static boolean uploadable(int format,int type,int texels) {
        boolean depth=VulkanImage.isDepthOrStencilFormat(texels);
        int wrong=net.vulkanmod.integration.opengl.GlPixelTransfer.uploadError(format,type,depth,!depth&&net.vulkanmod.integration.opengl.GlPixelTransfer.integerTexels(texels));
        if(wrong!=0)compatError(wrong);
        return wrong==0;
    }
    private static void texImageAfterCompletion(int target,int level,int internal,int w,int h,int d,int border,int format,int type,long pixels,int dims) {
        VkGlTexture t=editable(target);if(t==null)return;
        if(!t.objectState.validateImage(target,level,w,h,d,border,dims))return;
        var wanted=net.vulkanmod.integration.opengl.GlTextureFormats.of(internal);
        int vk=storageFormat(wanted,internal,t.getTarget());
        if(vk==0){compatError(wanted==null?0x501:0x500);return;}
        if(!uploadable(format,type,vk))return;
        ByteBuffer packed=packPixels(w,h,d,format,type,pixels,true);
        if(packed==null&&pixels!=0)return;
        if(packed==null&&VkGlBuffer.getPixelUnpackBufferBound()!=null)return;
        try {
            if(!t.allocateGeneric(target,level,w,h,d,vk,wanted.opaque(vk)))return;
            t.storage=wanted;
            if(packed!=null)t.uploadPixels(target,level,0,0,0,w,h,d,format,type,packed);
            t.objectState.define(target,level,new GlTextureObjectState.Level(w,h,d,internal,false,0));
            t.takeParameters();
        } finally {MemoryUtil.memFree(packed);}
    }
    public static void texImage(int target,int level,int internal,int w,int h,int d,int border,int format,int type,ByteBuffer pixels,int dims) {
        if(proxyBase(target)!=0){proxyImage(target,level,internal,w,h,d,border,format,type,dims);return;}
        if(VkGlBuffer.getPixelUnpackBufferBound()!=null){compatError(0x502);return;}
        long required=requiredUnpack(w,h,d,format,type);
        if(required<0)return;
        if(pixels!=null&&pixels.remaining()<required){compatError(0x502);return;}
        if(pixels==null){texImage(target,level,internal,w,h,d,border,format,type,0L,dims);return;}
        ByteBuffer nativeInput=MemoryUtil.memAlloc(pixels.remaining());
        try {nativeInput.put(pixels.duplicate()).flip();texImage(target,level,internal,w,h,d,border,format,type,MemoryUtil.memAddress(nativeInput),dims);}
        finally{MemoryUtil.memFree(nativeInput);}
    }
    private static long requiredUnpack(int w,int h,int d,int format,int type) {
        int bytes=pixelBytes(format,type);if(bytes==0){compatError(0x500);return -1;}
        var s=VRenderSystem.getCompatState();
        try {return GlTextureObjectState.unpackBytes(w,h,d,bytes,s.unpackAlignment(),s.unpackRowLength(),s.unpackImageHeight(),s.unpackSkipPixels(),s.unpackSkipRows(),s.unpackSkipImages());}
        catch(ArithmeticException|IllegalArgumentException e){compatError(0x501);return -1;}
    }
    private static ByteBuffer packPixels(int w,int h,int d,int format,int type,long pixels,boolean allowNull) {
        long required=requiredUnpack(w,h,d,format,type);if(required<0)return null;
        var pbo=VkGlBuffer.getPixelUnpackBufferBound();
        if(pbo!=null) {
            if(pbo.isMapped()||pixels<0||pixels>pbo.byteSize()||required>pbo.byteSize()-pixels){compatError(0x502);return null;}
            pixels=MemoryUtil.memAddress(pbo.getData())+pixels;
        } else if(pixels==0) {if(!allowNull&&required!=0)compatError(0x501);return null;}
        int bytes=pixelBytes(format,type);long size;
        try {size=Math.multiplyExact(Math.multiplyExact(Math.multiplyExact((long)w,h),d),bytes);}
        catch(ArithmeticException e){compatError(0x505);return null;}
        if(size>Integer.MAX_VALUE){compatError(0x505);return null;}
        ByteBuffer out;
        try {out=MemoryUtil.memAlloc((int)size);}catch(OutOfMemoryError e){compatError(0x505);return null;}
        var s=VRenderSystem.getCompatState();
        long row=(long)(s.unpackRowLength()==0?w:s.unpackRowLength())*bytes;
        row=(row+s.unpackAlignment()-1)/s.unpackAlignment()*s.unpackAlignment();
        long image=row*(s.unpackImageHeight()==0?h:s.unpackImageHeight());
        long start=pixels+(long)s.unpackSkipImages()*image+(long)s.unpackSkipRows()*row+(long)s.unpackSkipPixels()*bytes;
        for(int z=0;z<d;z++)for(int y=0;y<h;y++)MemoryUtil.memCopy(start+z*image+y*row,MemoryUtil.memAddress(out)+((long)z*h+y)*w*bytes,(long)w*bytes);
        return out;
    }
    /** {@code opaque}: see VulkanImage.opaque. */
    private boolean allocateGeneric(int target,int level,int w,int h,int d,int format,boolean opaque) {
        if(w==0||h==0||d==0)return true;
        boolean rowLayers=GlTextureObjectState.layersInRows(getTarget());
        long bw=(long)w<<level,bh=getTarget()==GlTextureObjectState.TEXTURE_1D||rowLayers?1:(long)h<<level,bd=getTarget()==0x806F?(long)d<<level:d;
        if(bw>Integer.MAX_VALUE||bh>Integer.MAX_VALUE||bd>Integer.MAX_VALUE){compatError(0x501);return false;}
        int layers=getTarget()==0x8513?6:getTarget()==0x8C1A?d:rowLayers?h:1;
        int depth=getTarget()==0x806F?(int)bd:1;
        int levels=Math.max(level+1,allocatedLevels);
        int usage=imageUsage(format);
        if(!VulkanImage.isFormatSupported(format,viewType(getTarget()),usage,(int)bw,(int)bh,depth,layers,levels)){compatError(0x501);return false;}
        VulkanImage old=vulkanImage;
        if(old!=null&&level!=0)opaque=old.opaque;
        if(old!=null&&old.opaque==opaque&&old.width==(int)bw&&old.height==(int)bh&&old.depth==depth&&old.arrayLayers==layers&&old.format==format&&old.mipLevels>=levels)return true;
        if(old!=null&&!borrowedImage&&(old.width!=(int)bw||old.height!=(int)bh||old.depth!=depth||old.arrayLayers!=layers||old.format!=format)&&level!=0){compatError(0x502);return false;}
        VulkanImage replacement=new VulkanImage.Builder((int)bw,(int)bh).setDepth(depth).setArrayLayers(layers).setMipLevels(levels)
                .setFormat(format).setViewType(viewType(getTarget())).setUsage(usage).setName("GlTexture "+id).createVulkanImage();
        replacement.opaque=opaque;
        try {
            if(opaque)ImageUtil.clearToOpaqueBlack(replacement);
            if(old!=null&&old.opaque==opaque&&old.width==replacement.width&&old.height==replacement.height&&old.depth==replacement.depth&&old.format==replacement.format&&old.arrayLayers==replacement.arrayLayers) {
                for(int m=0;m<Math.min(old.mipLevels,replacement.mipLevels);m++) {
                    int face=getTarget()==0x8513?GlTextureObjectState.POSITIVE_X:getTarget();
                    if(objectState.level(face,m)==null||old.getCurrentLayout(m)==VK_IMAGE_LAYOUT_UNDEFINED)continue;
                    ImageUtil.copySubresource(old,m,0,0,0,0,replacement,m,0,0,0,0,
                        Math.max(1,old.width>>m),Math.max(1,old.height>>m),Math.max(1,old.depth>>m),old.arrayLayers);
                }
            }
        } catch(RuntimeException|Error failure) {
            replacement.free();
            throw failure;
        }
        boolean retire=!borrowedImage;borrowedImage=false;vulkanImage=replacement;allocatedLevels=levels;drawResourceChanged();
        width=replacement.width;height=replacement.height;vkFormat=format;
        VkGlFramebuffer.onImageReplaced(old,replacement,retire);
        if(getTarget()==GL11.GL_TEXTURE_2D)VTextureSelector.bindTexture(vulkanmod$activeTextureIndex(),replacement);
        return true;
    }
    /** Sampler parameters set through the MC path keep applying once the general path owns the texture. */
    private void takeParameters() {
        if(!genericParameters&&legacyParameters)objectState.sampler(samplerParameters());
        genericParameters=true;
    }
    /** Tightly packed client pixels, converted to the texels of the image. */
    private void uploadPixels(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,ByteBuffer packed) {
        int count=Math.multiplyExact(Math.multiplyExact(w,h),d);
        if(count==0)return;
        packed.order(java.nio.ByteOrder.nativeOrder());
        if(!VulkanImage.isDepthOrStencilFormat(vulkanImage.format)) {
            ByteBuffer texels=MemoryUtil.memAlloc(Math.multiplyExact(count,vulkanImage.formatSize));
            try {
                net.vulkanmod.integration.opengl.GlPixelTransfer.upload(packed,count,format,type,texels,vulkanImage.format,storedChannels());
                uploadGeneric(target,level,x,y,z,w,h,d,texels);
            } finally {MemoryUtil.memFree(texels);}
            return;
        }
        for(int aspect:new int[]{VK_IMAGE_ASPECT_DEPTH_BIT,VK_IMAGE_ASPECT_STENCIL_BIT}) {
            boolean stencil=aspect==VK_IMAGE_ASPECT_STENCIL_BIT;
            if((vulkanImage.aspect&aspect)==0||stencil&&format!=0x84F9)continue;
            int bytes=ImageUtil.aspectBytes(vulkanImage.format,aspect);
            ByteBuffer texels=MemoryUtil.memAlloc(Math.multiplyExact(count,bytes));
            try {
                net.vulkanmod.integration.opengl.GlPixelTransfer.uploadDepth(packed,count,format,type,texels,vulkanImage.format,stencil);
                uploadGeneric(aspect,bytes,target,level,x,y,z,w,h,d,texels);
            } finally {MemoryUtil.memFree(texels);}
        }
    }
    private void uploadGeneric(int target,int level,int x,int y,int z,int w,int h,int d,ByteBuffer packed) {
        uploadGeneric(vulkanImage.aspect,vulkanImage.formatSize,target,level,x,y,z,w,h,d,packed);
    }
    private void uploadGeneric(int aspect,int texelBytes,int target,int level,int x,int y,int z,int w,int h,int d,ByteBuffer packed) {
        if(w==0||h==0||d==0)return;
        if(GlTextureObjectState.layersInRows(getTarget())) {
            // Rows are layers: h layers of w texels each have exactly the tightly packed row layout.
            vulkanImage.uploadSubresourceTightlyPacked(aspect,texelBytes,level,y,h,x,0,0,w,1,1,packed);
            SpriteUpdateUtil.addTransitionedLayout(vulkanImage);
            drawResourceChanged();
            return;
        }
        int layer=GlTextureObjectState.cubeFace(target)?GlTextureObjectState.face(target):getTarget()==0x8C1A?z:0;
        int count=getTarget()==0x8C1A?d:1;
        vulkanImage.uploadSubresourceTightlyPacked(aspect,texelBytes,level,layer,count,x,y,getTarget()==0x806F?z:0,w,h,getTarget()==0x806F?d:1,packed);
        SpriteUpdateUtil.addTransitionedLayout(vulkanImage);
        drawResourceChanged();
    }
    private static void texSubImageAfterCompletion(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,long pixels,int dims) {
        VkGlTexture t=editable(target);if(t==null)return;
        if(!GlTextureObjectState.imageTarget(target,dims)){compatError(0x500);return;}
        if(!t.objectState.subImage(target,level,x,y,z,w,h,d))return;
        var description=t.objectState.level(target,level);
        if(w==0||h==0||d==0)return;
        if(t.vulkanImage==null||description.compressed()){compatError(0x502);return;}
        if(!uploadable(format,type,t.vulkanImage.format))return;
        ByteBuffer packed=packPixels(w,h,d,format,type,pixels,false);if(packed==null)return;
        try{t.uploadPixels(target,level,x,y,z,w,h,d,format,type,packed);}finally{MemoryUtil.memFree(packed);}
    }
    public static void texSubImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,ByteBuffer pixels,int dims) {
        if(VkGlBuffer.getPixelUnpackBufferBound()!=null){compatError(0x502);return;}
        long required=requiredUnpack(w,h,d,format,type);if(required<0)return;
        if(pixels==null||pixels.remaining()<required){compatError(0x502);return;}
        ByteBuffer nativeInput=MemoryUtil.memAlloc(pixels.remaining());
        try{nativeInput.put(pixels.duplicate()).flip();texSubImage(target,level,x,y,z,w,h,d,format,type,MemoryUtil.memAddress(nativeInput),dims);}finally{MemoryUtil.memFree(nativeInput);}
    }
    /** {@code inFrame}: record into the frame's commands; false, with nothing done, when the copy has to run after completion. */
    private static boolean copyTexSubImage(int target,int level,int xOffset,int yOffset,int zOffset,int x,int y,int w,int h,int dims,boolean inFrame) {
        VkGlTexture t=editable(target);if(t==null)return true;
        if(!GlTextureObjectState.imageTarget(target,dims)){compatError(0x500);return true;}
        if(!t.objectState.subImage(target,level,xOffset,yOffset,zOffset,w,h,1))return true;
        if(t.vulkanImage==null||t.objectState.level(target,level).compressed()){compatError(0x502);return true;}
        ReadSource source=readSource(t.vulkanImage.format);
        return source==null||t.copyFrom(source,target,level,xOffset,yOffset,zOffset,x,y,w,h,inFrame);
    }

    public static void textureParameter(int target,int pname,float value) {
        VkGlTexture t=editable(target);if(t==null)return;
        if(!GlTextureObjectState.supportedTarget(target)){compatError(0x500);return;}
        if(!t.genericParameters)t.objectState.sampler(t.samplerParameters());
        if(t.objectState.parameter(pname,value)){if(!t.genericParameters)drawResourceChanged();t.genericParameters=true;}
    }
    public static void textureParameteriv(int target,int pname,int[] values,int integerKind) {
        VkGlTexture t=editable(target);if(t==null)return;
        if(!GlTextureObjectState.supportedTarget(target)){compatError(0x500);return;}
        if(!t.genericParameters)t.objectState.sampler(t.samplerParameters());
        if(t.objectState.parameterInts(pname,values,integerKind)){if(!t.genericParameters)drawResourceChanged();t.genericParameters=true;}
    }
    public static void textureParameterfv(int target,int pname,float[] values) {
        VkGlTexture t=editable(target);if(t==null)return;
        if(!GlTextureObjectState.supportedTarget(target)){compatError(0x500);return;}
        if(!t.genericParameters)t.objectState.sampler(t.samplerParameters());
        if(t.objectState.parameterFloats(pname,values)){if(!t.genericParameters)drawResourceChanged();t.genericParameters=true;}
    }
    public static double[] textureParameter(int target,int pname) {
        if(!GlTextureObjectState.supportedTarget(target)){compatError(0x500);return null;}
        VkGlTexture t=editable(target);return t==null?null:t.objectState.parameter(pname);
    }
    public static boolean getTextureParameteriv(int target,int pname,int[] out,int integerKind) {
        if(!GlTextureObjectState.supportedTarget(target)){compatError(0x500);return false;}
        VkGlTexture t=editable(target);if(t==null)return false;
        return parameterInts(t,pname,out,integerKind);
    }
    private static boolean parameterInts(VkGlTexture t,int pname,int[] out,int integerKind) {
        double[] values=t.objectState.parameter(pname);if(values==null)return false;
        if(out==null||out.length<values.length){compatError(0x501);return false;}
        var sampler=t.samplerParameters();
        for(int i=0;i<values.length;i++)out[i]=pname==0x1004?integerKind==0?net.vulkanmod.integration.opengl.GlSamplerParameters.denormalizedSigned((float)values[i]):
                sampler.borderKind()==net.vulkanmod.integration.opengl.GlSamplerParameters.BorderKind.FLOAT?(int)values[i]:sampler.borderInteger(i):(int)values[i];
            return true;
    }
    public static boolean getTextureParameterfv(int target,int pname,float[] out) {
        double[] values=textureParameter(target,pname);if(values==null)return false;
        if(out==null||out.length<values.length){compatError(0x501);return false;}
        for(int i=0;i<values.length;i++)out[i]=(float)values[i];
            return true;
    }
    public static int textureLevelParameter(int target,int level,int pname) {
        Integer value=textureLevelParameterValue(target,level,pname);return value==null?0:value;
    }
    // Proxy targets: GL context state per proxy target and level. Absent = never specified; FAILED = did not fit.
    private static final java.util.Map<Integer,java.util.Map<Integer,GlTextureObjectState.Level>> PROXIES=new java.util.HashMap<>();
    private static final GlTextureObjectState.Level PROXY_FAILED=new GlTextureObjectState.Level(0,0,0,0,false,0);
    /** The texture target a GL_PROXY_TEXTURE_* target stands for, or 0. */
    private static int proxyBase(int target) {
        return switch(target){case 0x8063->0x0DE0;case 0x8064->0x0DE1;case 0x8070->0x806F;case 0x851B->0x8513;
            case 0x8C19->0x8C18;case 0x8C1B->0x8C1A;case 0x84F7->0x84F5;
            case 0x9101->0x9100;case 0x9103->0x9102;default->0;};
    }
    /** Proxy TexImage: validates like TexImage, then records whether the image could be allocated, without storage. */
    private static void proxyImage(int target,int level,int internal,int w,int h,int d,int border,int format,int type,int dims) {
        int base=proxyBase(target);
        boolean family=switch(dims){case 1->base==0x0DE0;case 2->base==0x0DE1||base==0x8513||base==0x8C18||base==0x84F5;
            case 3->base==0x806F||base==0x8C1A;default->false;};
        if(!family){compatError(0x500);return;}
        if(level<0||level>30||w<0||h<0||d<0||border!=0){compatError(0x501);return;}
        if(pixelBytes(format,type)==0){compatError(0x500);return;}
        var wanted=net.vulkanmod.integration.opengl.GlTextureFormats.of(internal);
        int vk=storageFormat(wanted,internal,base);
        if(wanted==null||wanted.depth()&&vk==0){compatError(wanted==null?0x501:0x500);return;}
        if(vk!=0&&!uploadable(format,type,vk))return;
        boolean rows=GlTextureObjectState.layersInRows(base);
        long bw=(long)w<<level,bh=base==0x0DE0||rows?1:(long)h<<level,bd=base==0x806F?(long)d<<level:1;
        int layers=base==0x8513?6:base==0x8C1A?d:rows?h:1;
        boolean fits=(base!=0x84F5||level==0)&&(base!=0x8513||w==h);
        fits&=vk!=0;
        if(fits&&w!=0&&h!=0&&d!=0)fits=bw<=Integer.MAX_VALUE&&bh<=Integer.MAX_VALUE&&bd<=Integer.MAX_VALUE
                &&VulkanImage.isFormatSupported(vk,viewType(base),imageUsage(vk),(int)bw,(int)bh,(int)bd,layers,level+1);
        PROXIES.computeIfAbsent(target,k->new java.util.HashMap<>())
                .put(level,fits?new GlTextureObjectState.Level(w,h,d,internal,false,0):PROXY_FAILED);
    }
    private static Integer proxyLevelParameter(int target,int level,int pname) {
        if(level<0||level>30){compatError(0x501);return null;}
        var l=PROXIES.getOrDefault(target,java.util.Map.of()).get(level);
        return switch(pname){
            case 0x1000->l==null?0:l.width();
            case 0x1001->l==null?0:l.height();
            case 0x8071->l==null?0:l.depth();
            case 0x1003->l==null?GL11.GL_RGBA:l.internalFormat();
            case 0x1005,0x86A1->0;
            case 0x9106->l==null?0:l.samples();
            case 0x9107->l==null||l.fixedSampleLocations()?1:0;
            // Component sizes/types (RED..ALPHA, DEPTH, STENCIL sizes; component types): not tracked for proxies.
            case 0x805C,0x805D,0x805E,0x805F,0x884A,0x88F1,0x8C10,0x8C11,0x8C12,0x8C13,0x8C16,0x8C17->0;
            default->{compatError(0x500);yield null;}
        };
    }
    public static Integer textureLevelParameterValue(int target,int level,int pname) {
        if(target==GlTextureObjectState.TEXTURE_BUFFER)return net.vulkanmod.integration.opengl.GlTexelBuffers.levelParameter(level,pname);
        if(proxyBase(target)!=0)return proxyLevelParameter(target,level,pname);
        VkGlTexture t=editable(target);if(t==null)return null;
        return levelValue(t,target,level,pname);
    }

    public static void namedTextureParameter(int id,int target,int pname,int[] out) {
        VkGlTexture t=namedForQuery(id,target);
        if(t!=null) parameterInts(t,pname,out,0);
    }

    private static VkGlTexture namedForQuery(int id,int target) {
        VkGlTexture t=getTexture(id);
        if(t==null || t.objectState.target()==0 || (target!=0 && target!=t.objectState.target())) {
            compatError(0x502);return null;
        }
        return t;
    }

    public static void namedTextureLevel(int id,int target,int level,int pname,int[] out) {
        VkGlTexture t=namedForQuery(id,target);
        if(t==null)return;
        if(out==null || out.length==0){compatError(0x501);return;}
        Integer result=levelValue(t,t.objectState.target(),level,pname);
        if(result!=null)out[0]=result;
    }

    private static Integer levelValue(VkGlTexture t,int target,int level,int pname) {
        if(!GlTextureObjectState.levelTarget(target)){compatError(0x500);return null;}
        if(level<0||level>30){compatError(0x501);return null;}
        var l=t.objectState.level(target,level);
        if(pname==0x1000)return l==null?0:l.width();
        if(pname==0x1001)return l==null?0:l.height();
        if(pname==0x8071)return l==null?0:l.depth();
        if(pname==0x1003)return l==null?GL11.GL_RGBA:l.internalFormat();
        if(pname==0x1005)return 0; // core texture border is always zero
        if(pname==0x9106)return l==null?0:l.samples();
        if(pname==0x9107)return l==null||l.fixedSampleLocations()?1:0;
        if(pname==0x86A1)return l!=null&&l.compressed()?1:0;
        if(pname==0x86A0){if(l==null||!l.compressed()){compatError(0x502);return null;}return l.byteSize();}
        // Per-component sizes come from the actual Vulkan storage, never source upload format.
        int vk=t.vulkanImage==null?0:t.vulkanImage.format;
        var format=l==null||l.compressed()?null:net.vulkanmod.integration.opengl.GlTextureFormats.of(l.internalFormat());
        boolean depth=vk!=0&&VulkanImage.isDepthOrStencilFormat(vk);
        if(pname>=0x805C&&pname<=0x805F||pname>=0x8C10&&pname<=0x8C13){
            boolean size=pname<=0x805F;int component=pname-(size?0x805C:0x8C10);
            if(l==null||vk==0||depth||format!=null&&!format.has(component))return 0;
            int bits=net.vulkanmod.integration.opengl.GlPixelTransfer.channelBits(vk,component);
            return size?bits:bits==0?0:net.vulkanmod.integration.opengl.GlPixelTransfer.channelType(vk);
        }
        if(pname==0x884A)return l==null?0:VkGlRenderbuffer.depthBits(t.vulkanImage);
        if(pname==0x88F1)return l==null?0:VkGlRenderbuffer.stencilBits(t.vulkanImage);
        if(pname==0x8C3F)return 0; // shared exponents are stored as half floats
        if(pname==0x8C16)return l==null||VkGlRenderbuffer.depthBits(t.vulkanImage)==0?0:vk==VK_FORMAT_D32_SFLOAT||vk==VK_FORMAT_D32_SFLOAT_S8_UINT?0x1406:0x8C17;
        compatError(0x500);return null;
    }
    public static int[] compressedTextureFormats() {
        return net.vulkanmod.vulkan.texture.GlCompressedFormats.formats().stream().filter(f->VulkanImage.isFormatSupported(f.vkFormat(),VK_IMAGE_VIEW_TYPE_2D,imageUsage(f.vkFormat()),4,4,1,1,1)).mapToInt(f->f.glFormat()).toArray();
    }
    private static void compressedTexImageAfterCompletion(int target,int level,int internal,int w,int h,int d,int border,int imageSize,long data,int dims) {
        VkGlTexture t=editable(target);if(t==null)return;
        if(!t.objectState.validateImage(target,level,w,h,d,border,dims))return;
        // Every compressed format here (S3TC/RGTC/BPTC/ETC2) is a 2D block format: none supports 1D images.
        if(dims==1){compatError(0x500);return;}
        var f=net.vulkanmod.vulkan.texture.GlCompressedFormats.forGl(internal);
        if(f==null){compatError(0x500);return;}
        long bytes=compressedBytes(f,w,h,d);
        if(bytes<0||bytes!=imageSize){compatError(0x501);return;}
        ByteBuffer input=compressedInput(data,imageSize,true);if(input==null&&(data!=0||VkGlBuffer.getPixelUnpackBufferBound()!=null))return;
        if(!VulkanImage.isFormatSupported(f.vkFormat(),viewType(t.getTarget()),imageUsage(f.vkFormat()),Math.max(1,w),Math.max(1,h),t.getTarget()==0x806F?Math.max(1,d):1,t.getTarget()==0x8513?6:t.getTarget()==0x8C1A?Math.max(1,d):1,level+1)){compatError(0x500);return;}
        if(!t.allocateGeneric(target,level,w,h,d,f.vkFormat(),false))return;
        t.storage=null;
        if(input!=null)t.uploadGeneric(target,level,0,0,0,w,h,d,input);
        t.objectState.define(target,level,new GlTextureObjectState.Level(w,h,d,internal,true,imageSize));t.takeParameters();
    }
    private static long compressedBytes(net.vulkanmod.vulkan.texture.GlCompressedFormats.BlockInfo f,int w,int h,int d) {
        try {return Math.multiplyExact(Math.multiplyExact(Math.multiplyExact(((long)w+f.blockWidth()-1)/f.blockWidth(),((long)h+f.blockHeight()-1)/f.blockHeight()),((long)d+f.blockDepth()-1)/f.blockDepth()),f.bytesPerBlock());}
        catch(ArithmeticException e){compatError(0x501);return -1;}
    }
    private static ByteBuffer compressedInput(long data,int size,boolean allowNull) {
        if(size<0){compatError(0x501);return null;}
        var pbo=VkGlBuffer.getPixelUnpackBufferBound();
        if(pbo!=null){if(pbo.isMapped()||data<0||data>pbo.byteSize()||size>pbo.byteSize()-data){compatError(0x502);return null;}return MemoryUtil.memByteBuffer(MemoryUtil.memAddress(pbo.getData())+data,size);}
        if(data==0){if(!allowNull&&size>0)compatError(0x501);return null;}
        return MemoryUtil.memByteBuffer(data,size);
    }
    private static void compressedTexSubImageAfterCompletion(int target,int level,int x,int y,int z,int w,int h,int d,int format,int imageSize,long data,int dims) {
        VkGlTexture t=editable(target);if(t==null)return;
        if(!GlTextureObjectState.imageTarget(target,dims)){compatError(0x500);return;}
        if(!t.objectState.subImage(target,level,x,y,z,w,h,d))return;
        var l=t.objectState.level(target,level);
        var f=net.vulkanmod.vulkan.texture.GlCompressedFormats.forGl(format);
        if(f==null){compatError(0x500);return;}
        if(!l.compressed()||l.internalFormat()!=format){compatError(0x502);return;}
        if(x%f.blockWidth()!=0||y%f.blockHeight()!=0||z%f.blockDepth()!=0||w%f.blockWidth()!=0&&x+w!=l.width()||h%f.blockHeight()!=0&&y+h!=l.height()||d%f.blockDepth()!=0&&z+d!=l.depth()){compatError(0x502);return;}
        long bytes=compressedBytes(f,w,h,d);if(bytes<0||bytes!=imageSize){compatError(0x501);return;}
        ByteBuffer input=compressedInput(data,imageSize,false);if(input!=null)t.uploadGeneric(target,level,x,y,z,w,h,d,input);
    }
    private static boolean getCompressedTexImageAfterCompletion(int target,int level,long destination) {
        if(!imageQueryTarget(target,level))return false;
        VkGlTexture t=editable(target);if(t==null)return false;
        var l=t.objectState.level(target,level);
        if(l==null||!l.compressed()||t.vulkanImage==null){compatError(0x502);return false;}
        int layer=GlTextureObjectState.cubeFace(target)?GlTextureObjectState.face(target):0;
        boolean rowLayers=GlTextureObjectState.layersInRows(t.getTarget());
        int count=t.getTarget()==0x8C1A?l.depth():rowLayers?l.height():1;
        ByteBuffer bytes=nativeDownload(t.vulkanImage,level,layer,count,0,0,0,l.width(),rowLayers?1:l.height(),t.getTarget()==0x806F?l.depth():1);
        try{
            var pbo=VkGlBuffer.getPixelPackBufferBound();long ptr=destination;
            if(pbo!=null){if(pbo.isMapped()||destination<0||destination>pbo.byteSize()||bytes.remaining()>pbo.byteSize()-destination){compatError(0x502);return false;}ptr=MemoryUtil.memAddress(pbo.getData())+destination;}
            else if(ptr==0&&bytes.remaining()!=0){compatError(0x501);return false;}
            MemoryUtil.memCopy(MemoryUtil.memAddress(bytes),ptr,bytes.remaining());
        }finally{MemoryUtil.memFree(bytes);}
            return true;
    }

    private static boolean getTextureImageAfterCompletion(int target,int level,int format,int type,long destination) {
        VkGlTexture t=editable(target);if(t==null)return false;
        if(!GlTextureObjectState.levelTarget(target)){compatError(0x500);return false;}
        if(level<0||level>30){compatError(0x501);return false;}
        var l=t.objectState.level(target,level);
        if(l==null||t.vulkanImage==null||l.compressed()){compatError(0x502);return false;}
        boolean depth=VulkanImage.isDepthOrStencilFormat(t.vulkanImage.format);
        int wrong=depth?net.vulkanmod.integration.opengl.GlPixelTransfer.uploadError(format,type,true,false):net.vulkanmod.integration.opengl.GlPixelTransfer.colorError(t.vulkanImage.format,format,type);
        if(wrong==0&&format==0x84F9&&!VulkanImage.isStencilFormat(t.vulkanImage.format))wrong=0x502;
        if(wrong!=0){compatError(wrong);return false;}
        long required=requiredPack(l.width(),l.height(),l.depth(),format,type);if(required<0)return false;
        var pbo=VkGlBuffer.getPixelPackBufferBound();long ptr=destination;
        if(pbo!=null){if(pbo.isMapped()||destination<0||destination>pbo.byteSize()||required>pbo.byteSize()-destination){compatError(0x502);return false;}ptr=MemoryUtil.memAddress(pbo.getData())+destination;}
        else if(ptr==0&&required!=0){compatError(0x501);return false;}
        int layer=GlTextureObjectState.cubeFace(target)?GlTextureObjectState.face(target):0;
        boolean rowLayers=GlTextureObjectState.layersInRows(t.getTarget());
        int count=t.getTarget()==0x8C1A?l.depth():rowLayers?l.height():1;
        int texels=Math.multiplyExact(Math.multiplyExact(l.width(),l.height()),l.depth());
        if(texels==0)return true;
        ByteBuffer bytes=MemoryUtil.memAlloc(Math.multiplyExact(texels,packedPixelBytes(format,type))).order(java.nio.ByteOrder.nativeOrder());
        try {
            if(depth)t.readDepth(level,layer,l.width(),l.height(),l.depth(),format,type,bytes);
            else {
                ByteBuffer stored=nativeDownload(t.vulkanImage,level,layer,count,0,0,0,l.width(),rowLayers?1:l.height(),t.getTarget()==0x806F?l.depth():1).order(java.nio.ByteOrder.nativeOrder());
                try {net.vulkanmod.integration.opengl.GlPixelTransfer.color(stored,0,t.vulkanImage.format,t.storedChannels(),bytes,0,texels,format,type,false);}
                finally {MemoryUtil.memFree(stored);}
            }
            var s=VRenderSystem.getCompatState();int pixel=packedPixelBytes(format,type);
            long row=(long)(s.getInteger(0x0D02)==0?l.width():s.getInteger(0x0D02))*pixel;
            row=(row+s.packAlignment()-1)/s.packAlignment()*s.packAlignment();
            long image=row*(s.packImageHeight()==0?l.height():s.packImageHeight());
            long start=ptr+(long)s.packSkipImages()*image+(long)s.getInteger(0x0D03)*row+(long)s.getInteger(0x0D04)*pixel;
            for(int z=0;z<l.depth();z++)for(int y=0;y<l.height();y++)MemoryUtil.memCopy(MemoryUtil.memAddress(bytes)+((long)z*l.height()+y)*l.width()*pixel,start+z*image+y*row,(long)l.width()*pixel);
        }finally{MemoryUtil.memFree(bytes);}
            return true;
    }
    private void readDepth(int level,int layer,int w,int h,int d,int format,int type,ByteBuffer out) {
        boolean rows=GlTextureObjectState.layersInRows(getTarget()),both=format==0x84F9;
        int layers=rows?h:d,height=rows?1:h,pixel=packedPixelBytes(format,type),texel=ImageUtil.aspectBytes(vulkanImage.format,VK_IMAGE_ASPECT_DEPTH_BIT),count=w*height;
        for(int n=0;n<layers;n++) {
            ByteBuffer depth=ImageUtil.downloadAspect(vulkanImage,VK_IMAGE_ASPECT_DEPTH_BIT,level,layer+n,0,0,0,w,height).order(java.nio.ByteOrder.nativeOrder()),stencil=null;
            try {
                if(both)stencil=ImageUtil.downloadAspect(vulkanImage,VK_IMAGE_ASPECT_STENCIL_BIT,level,layer+n,0,0,0,w,height);
                for(int i=0;i<count;i++)net.vulkanmod.integration.opengl.GlPixelTransfer.depth(out,(n*count+i)*pixel,type,
                        net.vulkanmod.integration.opengl.GlDepthReadback.depth(depth,i*texel,vulkanImage.format),both?stencil.get(i)&0xFF:0);
            } finally {MemoryUtil.memFree(depth);MemoryUtil.memFree(stencil);}
        }
    }
    private static int packedPixelBytes(int format,int type) {
        int known=pixelBytes(format,type);
        return known!=0?known:net.vulkanmod.integration.opengl.GlPixelTransfer.clientBytes(format,type);
    }
    private static long requiredPack(int w,int h,int d,int format,int type) {
        int pixel=packedPixelBytes(format,type);if(pixel==0){compatError(0x500);return -1;}
        var s=VRenderSystem.getCompatState();
        try{return GlTextureObjectState.unpackBytes(w,h,d,pixel,s.packAlignment(),s.getInteger(0x0D02),s.packImageHeight(),s.getInteger(0x0D04),s.getInteger(0x0D03),s.packSkipImages());}
        catch(ArithmeticException|IllegalArgumentException e){compatError(0x501);return -1;}
    }
    public static boolean getTextureImage(int target,int level,int format,int type,ByteBuffer destination) {
        if(!imageQueryTarget(target,level))return false;
        if(VkGlBuffer.getPixelPackBufferBound()!=null){compatError(0x502);return false;}
        VkGlTexture t=editable(target);if(t==null)return false;
        var l=t.objectState.level(target,level);if(l==null){compatError(0x502);return false;}
        long required=requiredPack(l.width(),l.height(),l.depth(),format,type);if(required<0)return false;
        if(destination==null||destination.isReadOnly()||destination.remaining()<required){compatError(0x502);return false;}
        ByteBuffer copy=MemoryUtil.memAlloc(destination.remaining());
        try{copy.put(destination.duplicate()).flip();if(!getTextureImage(target,level,format,type,MemoryUtil.memAddress(copy)))return false;destination.duplicate().put(copy);}
        finally{MemoryUtil.memFree(copy);}
            return true;
    }
    public static void compressedTexImage(int target,int level,int internal,int w,int h,int d,int border,int imageSize,ByteBuffer data,int dims) {
        if(VkGlBuffer.getPixelUnpackBufferBound()!=null){compatError(0x502);return;}
        if(data==null||imageSize<0||data.remaining()<imageSize){compatError(0x501);return;}
        ByteBuffer copy=MemoryUtil.memAlloc(imageSize);
        try{copy.put(data.duplicate().limit(data.position()+imageSize)).flip();compressedTexImage(target,level,internal,w,h,d,border,imageSize,MemoryUtil.memAddress(copy),dims);}
        finally{MemoryUtil.memFree(copy);}
    }
    public static void compressedTexSubImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int imageSize,ByteBuffer data,int dims) {
        if(VkGlBuffer.getPixelUnpackBufferBound()!=null){compatError(0x502);return;}
        if(data==null||imageSize<0||data.remaining()<imageSize){compatError(0x501);return;}
        ByteBuffer copy=MemoryUtil.memAlloc(imageSize);
        try{copy.put(data.duplicate().limit(data.position()+imageSize)).flip();compressedTexSubImage(target,level,x,y,z,w,h,d,format,imageSize,MemoryUtil.memAddress(copy),dims);}
        finally{MemoryUtil.memFree(copy);}
    }
    public static boolean getCompressedTexImage(int target,int level,ByteBuffer destination) {
        if(!imageQueryTarget(target,level))return false;
        if(VkGlBuffer.getPixelPackBufferBound()!=null){compatError(0x502);return false;}
        VkGlTexture t=editable(target);if(t==null)return false;
        var l=t.objectState.level(target,level);
        if(l==null||!l.compressed()){compatError(0x502);return false;}
        if(destination==null||destination.isReadOnly()||destination.remaining()<l.byteSize()){compatError(0x502);return false;}
        ByteBuffer copy=MemoryUtil.memAlloc(l.byteSize());
        try{if(!getCompressedTexImage(target,level,MemoryUtil.memAddress(copy)))return false;destination.duplicate().put(copy);}
        finally{MemoryUtil.memFree(copy);}
            return true;
    }
    private static int parameterComponents(int pname){return pname==0x1004||pname==0x8E46?4:1;}
    public static void textureParameteriv(int target,int pname,IntBuffer values,int kind){
        int n=parameterComponents(pname);if(values==null||values.remaining()<n){compatError(0x501);return;}
        int[] a=new int[n];for(int i=0;i<n;i++)a[i]=values.get(values.position()+i);textureParameteriv(target,pname,a,kind);
    }
    public static void textureParameterfv(int target,int pname,java.nio.FloatBuffer values){
        int n=parameterComponents(pname);if(values==null||values.remaining()<n){compatError(0x501);return;}
        float[] a=new float[n];for(int i=0;i<n;i++)a[i]=values.get(values.position()+i);textureParameterfv(target,pname,a);
    }
    public static boolean getTextureParameteriv(int target,int pname,IntBuffer values,int kind){
        if(textureParameter(target,pname)==null)return false;int n=parameterComponents(pname);
        if(values==null||values.isReadOnly()||values.remaining()<n){compatError(0x501);return false;}
        int[] a=new int[n];if(!getTextureParameteriv(target,pname,a,kind))return false;for(int i=0;i<n;i++)values.put(values.position()+i,a[i]);
            return true;
    }
    public static boolean getTextureParameterfv(int target,int pname,java.nio.FloatBuffer values){
        double[] a=textureParameter(target,pname);if(a==null)return false;
        if(values==null||values.isReadOnly()||values.remaining()<a.length){compatError(0x501);return false;}
        for(int i=0;i<a.length;i++)values.put(values.position()+i,(float)a[i]);
            return true;
    }
    public static void textureParameteriv(int target,int pname,long values,int kind){
        if(textureParameter(target,pname)==null)return;
        if(values==0){compatError(0x501);return;}int[] a=new int[parameterComponents(pname)];for(int i=0;i<a.length;i++)a[i]=MemoryUtil.memGetInt(values+4L*i);textureParameteriv(target,pname,a,kind);
    }
    public static void textureParameterfv(int target,int pname,long values){
        if(textureParameter(target,pname)==null)return;
        if(values==0){compatError(0x501);return;}float[] a=new float[parameterComponents(pname)];for(int i=0;i<a.length;i++)a[i]=MemoryUtil.memGetFloat(values+4L*i);textureParameterfv(target,pname,a);
    }
    public static boolean getTextureParameteriv(int target,int pname,long values,int kind){
        if(textureParameter(target,pname)==null)return false;if(values==0){compatError(0x501);return false;}int[] a=new int[parameterComponents(pname)];if(!getTextureParameteriv(target,pname,a,kind))return false;for(int i=0;i<a.length;i++)MemoryUtil.memPutInt(values+4L*i,a[i]);
            return true;
    }
    public static boolean getTextureParameterfv(int target,int pname,long values){
        double[] a=textureParameter(target,pname);if(a==null)return false;if(values==0){compatError(0x501);return false;}for(int i=0;i<a.length;i++)MemoryUtil.memPutFloat(values+4L*i,(float)a[i]);
            return true;
    }

    public boolean samplingComplete(net.vulkanmod.integration.opengl.GlSamplerParameters effective) {
        int base=genericParameters?baseLevel():0;
        int max=genericParameters?maxLevel():Math.max(0,vulkanImage==null?0:vulkanImage.mipLevels-1);
        if(vulkanImage==null||base>max)return false;
        int face=getTarget()==0x8513?GlTextureObjectState.POSITIVE_X:getTarget();
        var first=objectState.level(face,base);
        if(first==null||first.width()==0||first.height()==0||first.depth()==0)return false;
        if(GlTextureObjectState.multisample(getTarget()))return base==0; // one level; filters do not apply
        // Integer texels cannot be filtered: any linear filter makes the texture incomplete.
        if(net.vulkanmod.integration.opengl.GlSamplerBindings.isIntegerFormat(vulkanImage.format)
                &&(effective.magFilter()!=0x2600||effective.minFilter()!=0x2600&&effective.minFilter()!=0x2700))return false;
        int last=base;
        if(effective.minFilter()>=0x2700&&effective.minFilter()<=0x2703) {
            int size=GlTextureObjectState.layersInRows(getTarget())?first.width():Math.max(first.width(),first.height());
            if(getTarget()==0x806F)size=Math.max(size,first.depth());
            last=Math.min(max,base+(31-Integer.numberOfLeadingZeros(size)));
        }
        if(last>=vulkanImage.mipLevels)return false;
        for(int level=base;level<=last;level++) {
            var l=objectState.level(face,level);
            int height=GlTextureObjectState.layersInRows(getTarget())?first.height():Math.max(1,first.height()>>(level-base));
            if(l==null||l.width()!=Math.max(1,first.width()>>(level-base))||l.height()!=height
                    ||l.depth()!=(getTarget()==0x806F?Math.max(1,first.depth()>>(level-base)):first.depth())||l.internalFormat()!=first.internalFormat())return false;
            if(getTarget()==0x8513&&!objectState.cubeComplete(level))return false;
        }
        return true;
    }
    /** Return -1 after recording an error. Includes pack skips and alignment. */
    public static long textureImageByteCount(int target,int level,int format,int type) {
        if(!imageQueryTarget(target,level))return -1;
        VkGlTexture t=editable(target);if(t==null)return -1;
        if(level<0||level>30){compatError(0x501);return -1;}
        var l=t.objectState.level(target,level);if(l==null||l.compressed()){compatError(0x502);return -1;}
        return requiredPack(l.width(),l.height(),l.depth(),format,type);
    }
    public static int compressedTextureImageByteCount(int target,int level) {
        if(!imageQueryTarget(target,level))return -1;
        VkGlTexture t=editable(target);if(t==null)return -1;
        if(level<0||level>30){compatError(0x501);return -1;}
        var l=t.objectState.level(target,level);if(l==null||!l.compressed()){compatError(0x502);return -1;}return l.byteSize();
    }

    private static ByteBuffer nativeDownload(VulkanImage image,int level,int layer,int count,int x,int y,int z,int w,int h,int d) {
        ByteBuffer result=ImageUtil.downloadSubresourceTightlyPacked(image,level,layer,count,x,y,z,w,h,d);
        if(result.isDirect())return result;
        ByteBuffer nativeCopy=MemoryUtil.memAlloc(result.remaining());nativeCopy.put(result.duplicate()).flip();return nativeCopy;
    }
    public static boolean getTextureLevelParameteriv(int target,int level,int pname,long out) {
        Integer value=textureLevelParameterValue(target,level,pname);if(value==null)return false;
        if(out==0){compatError(0x501);return false;}MemoryUtil.memPutInt(out,value);return true;
    }
    public static boolean getTextureLevelParameterfv(int target,int level,int pname,long out) {
        Integer value=textureLevelParameterValue(target,level,pname);if(value==null)return false;
        if(out==0){compatError(0x501);return false;}MemoryUtil.memPutFloat(out,value.floatValue());return true;
    }
    public static boolean getTextureLevelParameteriv(int target,int level,int pname,int[] out) {
        Integer value=textureLevelParameterValue(target,level,pname);if(value==null)return false;
        if(out==null||out.length<1){compatError(0x501);return false;}out[0]=value;return true;
    }
    public static boolean getTextureLevelParameterfv(int target,int level,int pname,float[] out) {
        Integer value=textureLevelParameterValue(target,level,pname);if(value==null)return false;
        if(out==null||out.length<1){compatError(0x501);return false;}out[0]=value;return true;
    }
    public static boolean getTextureLevelParameteriv(int target,int level,int pname,IntBuffer out) {
        Integer value=textureLevelParameterValue(target,level,pname);if(value==null)return false;
        if(out==null||out.isReadOnly()||out.remaining()<1){compatError(0x501);return false;}out.put(out.position(),value);return true;
    }
    public static boolean getTextureLevelParameterfv(int target,int level,int pname,java.nio.FloatBuffer out) {
        Integer value=textureLevelParameterValue(target,level,pname);if(value==null)return false;
        if(out==null||out.isReadOnly()||out.remaining()<1){compatError(0x501);return false;}out.put(out.position(),value);return true;
    }

    private record ReadSource(net.vulkanmod.integration.opengl.GlFramebufferPlan.Attachment attachment,VulkanImage image,boolean glRowOrder,boolean stencil) { }
    /** What a copy into an image of {@code format} reads, or null with the GL error recorded. */
    private static ReadSource readSource(int format) {
        boolean depth=VulkanImage.isDepthOrStencilFormat(format);
        var plan=VkGlFramebuffer.readPlan(!depth);
        if(plan==null){compatError(0x506);return null;}
        var from=depth?plan.depth():plan.readColor();
        if(from==null||!(from.identity() instanceof VulkanImage image)||from.samples()!=0
                ||!depth&&net.vulkanmod.integration.opengl.GlPixelTransfer.integerTexels(image.format)!=net.vulkanmod.integration.opengl.GlPixelTransfer.integerTexels(format)
                ||!depth&&from.category().integer()&&from.category()!=categoryOf(format)){compatError(0x502);return null;}
        boolean stencil=depth&&VulkanImage.isStencilFormat(format)&&plan.stencil()!=null&&plan.stencil().identity()==image;
        return new ReadSource(from,image,VkGlFramebuffer.readRowsGlOrder(),stencil);
    }
    private static net.vulkanmod.integration.opengl.GlFramebufferPlan.Category categoryOf(int format) {
        return switch(net.vulkanmod.integration.opengl.GlPixelTransfer.channelType(format)){case 0x1404->net.vulkanmod.integration.opengl.GlFramebufferPlan.Category.SINT;
            case 0x1405->net.vulkanmod.integration.opengl.GlFramebufferPlan.Category.UINT;default->net.vulkanmod.integration.opengl.GlFramebufferPlan.Category.UNORM;};
    }
    private static boolean oneDimensional(VulkanImage image) {return image.viewType==VK_IMAGE_VIEW_TYPE_1D||image.viewType==VK_IMAGE_VIEW_TYPE_1D_ARRAY;}
    private static boolean srgb(int format) {return format==VK_FORMAT_R8G8B8A8_SRGB||format==VK_FORMAT_B8G8R8A8_SRGB;}

    /**
     * Copies a region of the read framebuffer, in GL coordinates, into this texture, whose row 0 is GL's first. Pixels outside
     * the framebuffer are undefined in GL and left alone.
     */
    private boolean copyFrom(ReadSource source,int target,int level,int dx,int dy,int dz,int x,int y,int w,int h,boolean inFrame) {
        var from=source.attachment();
        int left=Math.max(x,0),bottom=Math.max(y,0);
        int right=(int)Math.min((long)x+w,from.width()),top=(int)Math.min((long)y+h,from.height());
        if(left>=right||bottom>=top)return true;
        dx+=left-x;dy+=bottom-y;w=right-left;h=top-bottom;
        int storedY=source.glRowOrder()?bottom:from.height()-top;
        boolean depth=VulkanImage.isDepthOrStencilFormat(vulkanImage.format);
        int[] aspects=!depth?new int[]{VK_IMAGE_ASPECT_COLOR_BIT}:source.stencil()?new int[]{VK_IMAGE_ASPECT_DEPTH_BIT,VK_IMAGE_ASPECT_STENCIL_BIT}:new int[]{VK_IMAGE_ASPECT_DEPTH_BIT};
        if(inFrame) {
            var transfers=new java.util.ArrayList<net.vulkanmod.integration.opengl.GlBlitPlan.Transfer>();
            for(int aspect:aspects) {
                var transfer=deviceCopy(source,aspect,target,level,dx,dy,dz,left,storedY,w,h);
                if(transfer==null||!ImageUtil.recordableFramebufferBlit(transfer))return false;
                transfers.add(transfer);
            }
            net.vulkanmod.integration.opengl.GlFrameSync.outsideRenderPass(()->{
                for(var transfer:transfers)ImageUtil.recordFramebufferBlit(net.vulkanmod.vulkan.Renderer.getCommandBuffer(),transfer,source.image(),vulkanImage);
            });
            drawResourceChanged();
            return true;
        }
        for(int aspect:aspects)
            if(!copyOnDevice(source,aspect,target,level,dx,dy,dz,left,storedY,w,h))copyThroughHost(source,aspect,target,level,dx,dy,dz,left,storedY,w,h);
        drawResourceChanged();
        return true;
    }

    /** False when no Vulkan command does this copy: another channel meaning, sRGB on one side only, 1D images, missing blit support. */
    private boolean copyOnDevice(ReadSource source,int aspect,int target,int level,int dx,int dy,int dz,int x,int storedY,int w,int h) {
        var transfer=deviceCopy(source,aspect,target,level,dx,dy,dz,x,storedY,w,h);
        if(transfer==null)return false;
        ImageUtil.executeFramebufferBlit(transfer,source.image(),vulkanImage);
        return true;
    }

    /** The Vulkan transfer that does this copy, or null when there is none. */
    private net.vulkanmod.integration.opengl.GlBlitPlan.Transfer deviceCopy(ReadSource source,int aspect,int target,int level,int dx,int dy,int dz,int x,int storedY,int w,int h) {
        var from=source.attachment();
        VulkanImage image=source.image();
        int[] channels=storedChannels();
        if(aspect==VK_IMAGE_ASPECT_COLOR_BIT) {
            if(srgb(image.format)!=srgb(vulkanImage.format))return null;
            for(int i=0;i<channels.length;i++)if(channels[i]<0?!vulkanImage.opaque:channels[i]!=i)return null;
        }
        if(oneDimensional(image)||oneDimensional(vulkanImage))return null;
        int layer=GlTextureObjectState.cubeFace(target)?GlTextureObjectState.face(target):getTarget()==0x8C1A||getTarget()==0x806F?dz:0;
long view=(vulkanImage.usage&(VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT|VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT))==0?0:
                vulkanImage.getSubresourceView(VK_IMAGE_VIEW_TYPE_2D,vulkanImage.aspect,level,1,layer,1,VK_COMPONENT_SWIZZLE_IDENTITY,VK_COMPONENT_SWIZZLE_IDENTITY,VK_COMPONENT_SWIZZLE_IDENTITY,VK_COMPONENT_SWIZZLE_IDENTITY);
                var to=new net.vulkanmod.integration.opengl.GlFramebufferPlan.Attachment(0x1702,id,vulkanImage,target,level,layer,false,1,
                Math.max(1,vulkanImage.width>>level),Math.max(1,vulkanImage.height>>level),0,true,vulkanImage.format,VkGlFramebuffer.category(vulkanImage),vulkanImage.aspect,vulkanImage.getId(),view,true);
        var read=source.glRowOrder()?new net.vulkanmod.integration.opengl.GlBlitPlan.Rect(x,storedY,x+w,storedY+h):new net.vulkanmod.integration.opengl.GlBlitPlan.Rect(x,storedY+h,x+w,storedY);
        var written=new net.vulkanmod.integration.opengl.GlBlitPlan.Rect(dx,dy,dx+w,dy+h);
        var mode=source.glRowOrder()&&image.format==vulkanImage.format?net.vulkanmod.integration.opengl.GlBlitPlan.Mode.COPY:net.vulkanmod.integration.opengl.GlBlitPlan.Mode.BLIT;
        var transfer=new net.vulkanmod.integration.opengl.GlBlitPlan.Transfer(mode,from,to,aspect,read,written,GL11.GL_NEAREST,written);
        if(!ImageUtil.canExecuteFramebufferBlit(transfer,image,vulkanImage))transfer=transfer.drawn();
        if(!ImageUtil.canExecuteFramebufferBlit(transfer,image,vulkanImage))return null;
        return transfer;
    }

    private void copyThroughHost(ReadSource source,int aspect,int target,int level,int dx,int dy,int dz,int x,int storedY,int w,int h) {
        var from=source.attachment();
        VulkanImage image=source.image();
        int layer=from.layered()?0:from.layer();
        boolean volume=from.textureTarget()==GlTextureObjectState.TEXTURE_3D,color=aspect==VK_IMAGE_ASPECT_COLOR_BIT;
        int in=color?image.formatSize:ImageUtil.aspectBytes(image.format,aspect),out=color?vulkanImage.formatSize:ImageUtil.aspectBytes(vulkanImage.format,aspect);
        ByteBuffer read=ImageUtil.downloadAspect(image,aspect,from.mip(),volume?0:layer,x,storedY,volume?layer:0,w,h).order(java.nio.ByteOrder.nativeOrder()),texels=null;
        try {
            texels=MemoryUtil.memAlloc(Math.multiplyExact(Math.multiplyExact(w,h),out)).order(java.nio.ByteOrder.nativeOrder());
            int[] channels=storedChannels();
            for(int row=0;row<h;row++) {
                int first=(source.glRowOrder()?row:h-1-row)*w;
                if(color)net.vulkanmod.integration.opengl.GlPixelTransfer.convert(read,first*in,image.format,texels,row*w*out,vulkanImage.format,channels,w);
                else if(aspect==VK_IMAGE_ASPECT_STENCIL_BIT)for(int i=0;i<w;i++)texels.put(row*w+i,read.get(first+i));
                else for(int i=0;i<w;i++)net.vulkanmod.integration.opengl.GlPixelTransfer.storeDepth(texels,row*w+i,vulkanImage.format,
                            net.vulkanmod.integration.opengl.GlDepthReadback.depth(read,(first+i)*in,image.format));
            }
            uploadGeneric(aspect,out,target,level,dx,dy,dz,w,h,1,texels);
        } finally {MemoryUtil.memFree(read);MemoryUtil.memFree(texels);}
    }

    private static void copyTexImageAfterCompletion(int target,int level,int internal,int x,int y,int w,int h,int border,int dims) {
        VkGlTexture t=editable(target);if(t==null)return;
        if(!t.objectState.validateImage(target,level,w,h,1,border,dims))return;
        var wanted=net.vulkanmod.integration.opengl.GlTextureFormats.of(internal);
        int format=storageFormat(wanted,internal,t.getTarget());
        if(format==0){compatError(0x500);return;}
        ReadSource source=readSource(format);
        if(source==null)return;
        // The image being replaced may be the one that is read; GL leaves that undefined.
        if(source.image()==t.vulkanImage){compatError(0x502);return;}
        if(!t.allocateGeneric(target,level,w,h,1,format,wanted.opaque(format)))return;
        t.storage=wanted;
        t.objectState.define(target,level,new GlTextureObjectState.Level(w,h,1,internal,false,0));t.takeParameters();
        if(w!=0&&h!=0)t.copyFrom(source,target,level,0,0,0,x,y,w,h,false);
    }
    private static void generateTextureMipmapAfterCompletion(int target) {
        if(!GlTextureObjectState.supportedTarget(target)||target==GlTextureObjectState.TEXTURE_RECTANGLE
                ||GlTextureObjectState.multisample(target)){compatError(0x500);return;}
        VkGlTexture t=editable(target);if(t==null)return;
        int base=t.genericParameters?t.baseLevel():0;
        int face=target==0x8513?GlTextureObjectState.POSITIVE_X:target;
        var l=t.objectState.level(face,base);
        if(l==null||l.width()==0||l.height()==0||l.depth()==0||base!=0||target==0x8513&&!t.objectState.cubeComplete(base)) {compatError(0x502);return;}
        if(l.compressed()||t.vulkanImage==null||!ImageUtil.canGenerateMipmaps(t.vulkanImage)){compatError(0x502);return;}
        boolean rowLayers=GlTextureObjectState.layersInRows(target);
        int size=rowLayers?l.width():Math.max(l.width(),l.height());if(target==0x806F)size=Math.max(size,l.depth());
        int end=Math.min(t.maxLevel(),31-Integer.numberOfLeadingZeros(size));
        if(end<=base)return;
        int oldLevels=t.allocatedLevels;t.allocatedLevels=end+1;
        boolean allocated=false;
        try {allocated=t.allocateGeneric(face,0,l.width(),l.height(),l.depth(),t.vulkanImage.format,t.vulkanImage.opaque);if(!allocated)return;}
        finally{if(!allocated)t.allocatedLevels=oldLevels;}
        ImageUtil.generateMipmaps(t.vulkanImage);
        drawResourceChanged();
        for(int m=base+1;m<=end;m++) {
            var generated=new GlTextureObjectState.Level(Math.max(1,l.width()>>m),rowLayers?l.height():Math.max(1,l.height()>>m),target==0x806F?Math.max(1,l.depth()>>m):l.depth(),l.internalFormat(),false,0);
            if(target==0x8513)for(int f=GlTextureObjectState.POSITIVE_X;f<=GlTextureObjectState.NEGATIVE_Z;f++)t.objectState.define(f,m,generated);
            else t.objectState.define(target,m,generated);
        }
    }

    /** Blocking correctness boundary shared by redirect and native-provider routes.
     * GlFrameSync submits ImageUploadHelper uploads in and outside frames before running this callback.
     */
    private static <T> T completeTransfer(java.util.function.Supplier<T> operation,T failureValue) {
        try{return net.vulkanmod.integration.opengl.GlFrameSync.submitAndWait(operation);}
        catch(IllegalArgumentException|IllegalStateException failure){compatError(0x502);return failureValue;}
        catch(OutOfMemoryError failure){compatError(0x505);return failureValue;}
    }
    public static void texImage(int target,int level,int internal,int w,int h,int d,int border,int format,int type,long pixels,int dims) {
        if(proxyBase(target)!=0){proxyImage(target,level,internal,w,h,d,border,format,type,dims);return;}
        completeTransfer(() -> { texImageAfterCompletion(target,level,internal,w,h,d,border,format,type,pixels,dims);return null; },null);
    }
    public static void texSubImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,long pixels,int dims) {
        try{if(texSubImageInFrame(target,level,x,y,z,w,h,d,format,type,pixels,dims))return;}
        catch(IllegalArgumentException|IllegalStateException failure){compatError(0x502);return;}
        catch(OutOfMemoryError failure){compatError(0x505);return;}
        completeTransfer(() -> { texSubImageAfterCompletion(target,level,x,y,z,w,h,d,format,type,pixels,dims);return null; },null);
    }
    /** Updates a plain 2D color texture within the frame's commands. False, with nothing done, for any other upload. */
    private static boolean texSubImageInFrame(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,long pixels,int dims) {
        if(target!=0x0DE1||dims!=2||d!=1||net.vulkanmod.vulkan.Renderer.getInstance()==null||!net.vulkanmod.vulkan.Renderer.isRecording())return false;
        VkGlTexture t=getBoundTexture(target);
        if(t==null||t.vulkanImage==null||t.vulkanImage.aspect!=VK_IMAGE_ASPECT_COLOR_BIT||t.vulkanImage.blockInfo!=null
                ||level<0||level>=t.vulkanImage.mipLevels||t.vulkanImage.getCurrentLayout(level)!=VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)return false;
        if(!t.objectState.subImage(target,level,x,y,z,w,h,d)||w==0||h==0)return true;
        if(t.objectState.level(target,level).compressed()){compatError(0x502);return true;}
        if(!uploadable(format,type,t.vulkanImage.format))return true;
        ByteBuffer packed=packPixels(w,h,d,format,type,pixels,false);if(packed==null)return true;
        ByteBuffer texels=null;
        try {
            int count=Math.multiplyExact(w,h);
            texels=MemoryUtil.memAlloc(Math.multiplyExact(count,t.vulkanImage.formatSize));
            net.vulkanmod.integration.opengl.GlPixelTransfer.upload(packed.order(java.nio.ByteOrder.nativeOrder()),count,format,type,texels,t.vulkanImage.format,t.storedChannels());
            ByteBuffer data=texels;
            net.vulkanmod.integration.opengl.GlFrameSync.outsideRenderPass(()->
                    t.vulkanImage.recordUpload(net.vulkanmod.vulkan.Renderer.getCommandBuffer(),level,x,y,w,h,data));
            drawResourceChanged();
        } finally {MemoryUtil.memFree(packed);MemoryUtil.memFree(texels);}
        return true;
    }
    public static void copyTexSubImage(int target,int level,int xOffset,int yOffset,int zOffset,int x,int y,int w,int h,int dims) {
        try{if(net.vulkanmod.vulkan.Renderer.getInstance()!=null&&net.vulkanmod.vulkan.Renderer.isRecording()&&copyTexSubImage(target,level,xOffset,yOffset,zOffset,x,y,w,h,dims,true))return;}
        catch(IllegalArgumentException|IllegalStateException failure){compatError(0x502);return;}
        completeTransfer(() -> copyTexSubImage(target,level,xOffset,yOffset,zOffset,x,y,w,h,dims,false),false);
    }
    public static void compressedTexImage(int target,int level,int internal,int w,int h,int d,int border,int imageSize,long data,int dims) { completeTransfer(() -> { compressedTexImageAfterCompletion(target,level,internal,w,h,d,border,imageSize,data,dims);return null; },null); }
    public static void compressedTexSubImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int imageSize,long data,int dims) { completeTransfer(() -> { compressedTexSubImageAfterCompletion(target,level,x,y,z,w,h,d,format,imageSize,data,dims);return null; },null); }
    public static boolean getCompressedTexImage(int target,int level,long destination) {
        if(!imageQueryTarget(target,level))return false; return completeTransfer(() -> getCompressedTexImageAfterCompletion(target,level,destination),false); }
    public static boolean getTextureImage(int target,int level,int format,int type,long destination) {
        if(!imageQueryTarget(target,level))return false; return completeTransfer(() -> getTextureImageAfterCompletion(target,level,format,type,destination),false); }
    // Boolean forms (false = 2D family, true = 3D family) kept for existing callers.
    public static void texImage(int target,int level,int internal,int w,int h,int d,int border,int format,int type,ByteBuffer pixels,boolean threeD){texImage(target,level,internal,w,h,d,border,format,type,pixels,threeD?3:2);}
    public static void texImage(int target,int level,int internal,int w,int h,int d,int border,int format,int type,long pixels,boolean threeD){texImage(target,level,internal,w,h,d,border,format,type,pixels,threeD?3:2);}
    public static void texSubImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,ByteBuffer pixels,boolean threeD){texSubImage(target,level,x,y,z,w,h,d,format,type,pixels,threeD?3:2);}
    public static void texSubImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,long pixels,boolean threeD){texSubImage(target,level,x,y,z,w,h,d,format,type,pixels,threeD?3:2);}
    public static void copyTexSubImage(int target,int level,int xOffset,int yOffset,int zOffset,int x,int y,int w,int h,boolean threeD){copyTexSubImage(target,level,xOffset,yOffset,zOffset,x,y,w,h,threeD?3:2);}
    public static void compressedTexImage(int target,int level,int internal,int w,int h,int d,int border,int imageSize,ByteBuffer data,boolean threeD){compressedTexImage(target,level,internal,w,h,d,border,imageSize,data,threeD?3:2);}
    public static void compressedTexImage(int target,int level,int internal,int w,int h,int d,int border,int imageSize,long data,boolean threeD){compressedTexImage(target,level,internal,w,h,d,border,imageSize,data,threeD?3:2);}
    public static void compressedTexSubImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int imageSize,ByteBuffer data,boolean threeD){compressedTexSubImage(target,level,x,y,z,w,h,d,format,imageSize,data,threeD?3:2);}
    public static void compressedTexSubImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int imageSize,long data,boolean threeD){compressedTexSubImage(target,level,x,y,z,w,h,d,format,imageSize,data,threeD?3:2);}
    /** GL 1.1 CopyTexImage1D / CopyTexSubImage1D: one row of the read framebuffer. */
    public static void copyTexImage1D(int target,int level,int internal,int x,int y,int w,int border) { completeTransfer(() -> { copyTexImageAfterCompletion(target,level,internal,x,y,w,1,border,1);return null; },null); }
    public static void copyTexImage2D(int target,int level,int internal,int x,int y,int w,int h,int border) { completeTransfer(() -> { copyTexImageAfterCompletion(target,level,internal,x,y,w,h,border,2);return null; },null); }
    public static void generateTextureMipmap(int target) { completeTransfer(() -> { generateTextureMipmapAfterCompletion(target);return null; },null); }

    /**
     * GL 3.2 TexImage2DMultisample ({@code dims}==2) / TexImage3DMultisample ({@code dims}==3). The previous contents are
     * always replaced by undefined ones. A shader reads the image through sampler2DMS, which Vulkan only allows on an
     * image that really has several samples, so a request for one sample gets the smallest multisample count.
     */
    public static void texImageMultisample(int target,int samples,int internal,int w,int h,int d,boolean fixedLocations,int dims) {
        int base=proxyBase(target)!=0?proxyBase(target):target;
        if(base!=(dims==2?GlTextureObjectState.TEXTURE_2D_MULTISAMPLE:GlTextureObjectState.TEXTURE_2D_MULTISAMPLE_ARRAY)){compatError(0x500);return;}
        if(samples<1||w<0||h<0||d<0){compatError(0x501);return;}
        int format;
        try{format=VkGlRenderbuffer.storageFormat(internal);}
        catch(IllegalArgumentException|IllegalStateException bad){compatError(0x500);return;}
        int usage=imageUsage(format),view=viewType(base),requested=Math.max(2,samples);
        var properties=net.vulkanmod.vulkan.device.DeviceManager.deviceProperties;
        if(properties==null){compatError(0x502);return;}
        var limits=properties.limits();
        boolean fits=w<=limits.maxImageDimension2D()&&h<=limits.maxImageDimension2D()&&(dims==2||d<=limits.maxImageArrayLayers());
        int supported=fits?VulkanImage.supportedSampleCounts(format,view,usage,Math.max(1,w),Math.max(1,h),1,dims==2?1:Math.max(1,d),1):0;
        int selected=supported==0?0:VulkanImage.chooseSupportedSampleCount(requested,supported);
        if(base!=target) {
            PROXIES.computeIfAbsent(target,k->new java.util.HashMap<>()).put(0,selected==0?PROXY_FAILED
                    :new GlTextureObjectState.Level(w,h,d,internal,false,0,selected,fixedLocations));
            return;
        }
        if(!fits){compatError(0x501);return;}
        if(selected<2){compatError(0x502);return;} // more samples than this format supports
        completeTransfer(() -> {
            VkGlTexture t=editable(target);if(t==null)return null;
            VulkanImage replacement=w==0||h==0||d==0?null:new VulkanImage.Builder(w,h).setArrayLayers(dims==2?1:d).setMipLevels(1)
                    .setFormat(format).setSamples(selected).setViewType(view).setUsage(usage).setName("GlTexture "+t.id).createVulkanImage();
            var stored=net.vulkanmod.integration.opengl.GlTextureFormats.of(internal);
            if(replacement!=null&&stored!=null&&stored.opaque(format)){replacement.opaque=true;ImageUtil.clearToOpaqueBlack(replacement);}
            VulkanImage old=t.vulkanImage;boolean retire=!t.borrowedImage;
            t.borrowedImage=false;t.vulkanImage=replacement;t.allocatedLevels=1;t.genericParameters=true;t.storage=net.vulkanmod.integration.opengl.GlTextureFormats.of(internal);
            t.width=w;t.height=h;t.vkFormat=format;
            t.objectState.define(target,0,new GlTextureObjectState.Level(w,h,d,internal,false,0,selected,fixedLocations));
            drawResourceChanged();
            VkGlFramebuffer.onImageReplaced(old,replacement,retire);
            return null;
        },null);
    }
    /** GL_MAX_COLOR_TEXTURE_SAMPLES (0x910E), GL_MAX_DEPTH_TEXTURE_SAMPLES (0x910F), GL_MAX_INTEGER_SAMPLES (0x9110). */
    public static int maxTextureSamples(int pname) {
        int[] formats=switch(pname){
            case 0x910E->new int[]{VK_FORMAT_R8G8B8A8_UNORM,VK_FORMAT_R16G16B16A16_SFLOAT};
            case 0x910F->new int[]{VK_FORMAT_D16_UNORM,VK_FORMAT_D32_SFLOAT};
            default->new int[]{VK_FORMAT_R8G8B8A8_UINT,VK_FORMAT_R32G32B32A32_SINT};};
        int mask=0;
        for(int format:formats)mask|=VulkanImage.supportedSampleCounts(format,VK_IMAGE_VIEW_TYPE_2D,imageUsage(format),1,1,1,1,1);
        return Math.max(1,Integer.highestOneBit(mask));
    }

    private static boolean imageQueryTarget(int target,int level) {
        if(!GlTextureObjectState.levelTarget(target)||GlTextureObjectState.multisample(target)){compatError(0x500);return false;}
        if(level<0||level>30){compatError(0x501);return false;}return true;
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
