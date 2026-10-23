package net.vulkanmod.mixin.chunk;

import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ChunkRenderDispatcher.class)
public class SectionRenderDispatcherM {
	// Upstream currently leaves this hook disabled.
	// The previous Forge redirect targeted a 1.20.1 constructor path that does not match runtime bytecode.
}
