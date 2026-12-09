package net.vulkanmod.mixin.render.target;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.vulkanmod.interfaces.PrimaryMainTarget;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(MainTarget.class)
public abstract class MainTargetMixin extends RenderTarget {
    protected MainTargetMixin(boolean useDepth) {
        super(useDepth);
    }

    /**
     * @author
     * @reason Backport MainTarget setup to 1.20.1's FBO-style RenderTarget while sourcing attachments from Vulkan swapchain images.
     * Only the MainTarget Minecraft constructs for itself is the swapchain target; one a mod constructs later is a
     * private canvas and gets ordinary offscreen storage.
     */
    @Overwrite
    private void createFrameBuffer(int width, int height) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.getMainRenderTarget() == null || minecraft.getMainRenderTarget() == (Object) this) {
            ((PrimaryMainTarget) this).vulkanmod$markPrimaryMain();
            this.vulkanmod$setMainTargetState(width, height);
        } else {
            this.createBuffers(width, height, Minecraft.ON_OSX);
        }
    }

    private void vulkanmod$setMainTargetState(int width, int height) {
        this.width = width;
        this.height = height;
        this.viewWidth = width;
        this.viewHeight = height;
        this.filterMode = GL11.GL_NEAREST;
        this.frameBufferId = 0; // default framebuffer = main pass (see RenderTargetMixin.createBuffers)
        this.colorTextureId = -1;
        this.depthBufferId = -1;
    }
}
