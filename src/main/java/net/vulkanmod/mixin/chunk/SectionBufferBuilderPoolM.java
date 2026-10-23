package net.vulkanmod.mixin.chunk;

import net.minecraft.client.renderer.ChunkBufferBuilderPack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.multiplayer.ClientLevel;

import java.util.concurrent.Executor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ChunkRenderDispatcher.class)
public class SectionBufferBuilderPoolM {

	@ModifyVariable(
			method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/renderer/LevelRenderer;Ljava/util/concurrent/Executor;ZLnet/minecraft/client/renderer/ChunkBufferBuilderPack;I)V",
			at = @At("STORE"),
			index = 10
	)
	private int skipAllocation(int value, ClientLevel level, LevelRenderer levelRenderer, Executor executor,
	                           boolean allowMoreThreads, ChunkBufferBuilderPack fixedBuffers, int countRenderBuilders) {
		return 0;
	}
}
