package net.vulkanmod.mixin.texture.update;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.texture.TextureManager;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.texture.SpriteUpdateUtil;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(TextureManager.class)
public abstract class MTextureManager {

    /**
     * Keep vanilla texture ticking alive even while Vulkan skips a frame so GUI/world textures keep uploading
     * and transitioning normally across resize/minimize/screen changes.
     */
    @WrapMethod(method = "tick")
    private void vulkanmod$tick(Operation<Void> original) {
        if (!Initializer.CONFIG.textureAnimations) {
            return;
        }

        original.call();
        SpriteUpdateUtil.transitionLayouts();
    }
}
