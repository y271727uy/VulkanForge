package net.vulkanmod.mixin.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(AbstractTexture.class)
public abstract class MAbstractTexture {
    @Shadow protected boolean blur;
    @Shadow protected boolean mipmap;
    @Shadow protected int id;

    /**
     * @author
     * @reason Route vanilla texture binds through the Vulkan-backed texture registry.
     */
    @Overwrite
    public void bind() {
        if (!RenderSystem.isOnRenderThreadOrInit()) {
            RenderSystem.recordRenderCall(this::vulkanmod$bindTexture);
        } else {
            this.vulkanmod$bindTexture();
        }
    }

    /**
     * @author
     * @reason Keep the Vulkan sampler in sync with vanilla blur/mipmap filter changes.
     */
    @Overwrite
    public void setFilter(boolean blur, boolean mipmap) {
        if (blur == this.blur && mipmap == this.mipmap) {
            return;
        }

        this.blur = blur;
        this.mipmap = mipmap;

        this.vulkanmod$bindTexture();
        net.vulkanmod.gl.VkGlTexture.texParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, blur ? GL11.GL_LINEAR : GL11.GL_NEAREST);
        net.vulkanmod.gl.VkGlTexture.texParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_MIN_FILTER,
                blur
                        ? (mipmap ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_LINEAR)
                        : (mipmap ? GL11.GL_NEAREST_MIPMAP_LINEAR : GL11.GL_NEAREST)
        );
    }

    private void vulkanmod$bindTexture() {
        net.vulkanmod.gl.VkGlTexture.bindTexture(this.id);
    }
}
