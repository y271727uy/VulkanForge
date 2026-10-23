package net.vulkanmod.mixin.texture;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import static org.lwjgl.vulkan.VK10.VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;

@Mixin(TextureUtil.class)
public abstract class MTextureUtil {

    /**
     * @author
     * @reason Allocate texture ids from the Vulkan-backed texture registry.
     */
    @Overwrite(remap = false)
    public static int generateTextureId() {
        RenderSystem.assertOnRenderThreadOrInit();
        return VkGlTexture.genTextureId();
    }

    /**
     * @author
     * @reason Allocate a backing Vulkan image when vanilla prepares a texture without initial pixels.
     */
    @Overwrite(remap = false)
    public static void prepareImage(NativeImage.InternalGlFormat internalGlFormat, int id, int mipLevels, int width, int height) {
        RenderSystem.assertOnRenderThreadOrInit();
        VkGlTexture.bindTexture(id);

        VkGlTexture glTexture = VkGlTexture.getBoundTexture();
        if (glTexture == null) {
            return;
        }

        if (mipLevels > 0) {
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_MAX_LEVEL, mipLevels);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_MIN_LOD, 0);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_MAX_LOD, mipLevels);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_LOD_BIAS, 0.0F);
        }

        int vkFormat = switch (internalGlFormat) {
            case RED -> org.lwjgl.vulkan.VK10.VK_FORMAT_R8_UNORM;
            case RGBA, RGB, RG -> org.lwjgl.vulkan.VK10.VK_FORMAT_R8G8B8A8_UNORM;
        };

        VulkanImage image = glTexture.getVulkanImage();
        if (image == null || image.mipLevels != mipLevels + 1 || image.width != width || image.height != height || image.format != vkFormat) {
            if (image != null) {
                image.free();
            }

            image = VulkanImage.builder(width, height)
                    .setName("TextureUtil " + id)
                    .setMipLevels(mipLevels + 1)
                    .setFormat(vkFormat)
                    .addUsage(VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT)
                    .createVulkanImage();

            glTexture.setVulkanImage(image);
            VkGlTexture.bindTexture(id);
        }
    }
}
