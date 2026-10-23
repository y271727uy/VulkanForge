package net.vulkanmod.mixin.compatibility.sinytra;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ResourceKey.class)
public abstract class ResourceKeyLocationAliasMixin {
    public ResourceLocation m_135782_() {
        return ((ResourceKey<?>) (Object) this).location();
    }
}
