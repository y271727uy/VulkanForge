package net.vulkanmod.mixin.texture.update;

import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.Tickable;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.texture.SpriteUpdateUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Set;

@Mixin(TextureManager.class)
public abstract class MTextureManager {

    @Shadow @Final private Set<Tickable> tickableTextures;

    /**
     * @author
     * @reason Keep vanilla texture ticking alive even while Vulkan skips a frame so GUI/world textures keep uploading
     * and transitioning normally across resize/minimize/screen changes.
     */
    @Overwrite
    public void tick() {
        if (!Initializer.CONFIG.textureAnimations)
            return;

        for (Tickable tickable : this.tickableTextures) {
            tickable.tick();
        }

        SpriteUpdateUtil.transitionLayouts();
    }
}
