package net.vulkanmod.mixin.util;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Screenshot;
import net.vulkanmod.vulkan.util.ScreenshotUtil;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Screenshot.class)
public class ScreenshotMixin {

    /**
     * Route screenshot capture through the Vulkan-backed framebuffer readback path.
     */
    @WrapMethod(method = "takeScreenshot")
    private static NativeImage vulkanmod$takeScreenshot(RenderTarget renderTarget, Operation<NativeImage> original) {
        return ScreenshotUtil.takeScreenshot(renderTarget);
    }

}
