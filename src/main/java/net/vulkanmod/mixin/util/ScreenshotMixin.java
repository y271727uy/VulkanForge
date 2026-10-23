package net.vulkanmod.mixin.util;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Screenshot;
import net.vulkanmod.vulkan.util.ScreenshotUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(Screenshot.class)
public class ScreenshotMixin {

    /**
     * @author
     * @reason Route screenshot capture through the Vulkan-backed framebuffer readback path.
     */
    @Overwrite
    public static NativeImage takeScreenshot(RenderTarget renderTarget) {
        return ScreenshotUtil.takeScreenshot(renderTarget);
    }

}
