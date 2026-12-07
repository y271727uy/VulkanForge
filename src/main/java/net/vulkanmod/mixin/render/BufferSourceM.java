package net.vulkanmod.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.injection.At;
import java.util.function.Consumer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.vulkanmod.integration.render.GuiBufferSourceAccess;
import net.vulkanmod.integration.render.GuiRenderBatchState;
import net.vulkanmod.integration.render.GuiRenderScope;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Deferred GUI ownership follows this source's actual builders; every invocation has its own token. */
@Mixin(MultiBufferSource.BufferSource.class)
public abstract class BufferSourceM implements GuiBufferSourceAccess {
    @Shadow @Final protected BufferBuilder builder;
    @Shadow @Final protected Map<RenderType, BufferBuilder> fixedBuffers;
    @Shadow protected Optional<RenderType> lastState;
    @Shadow @Final protected Set<BufferBuilder> startedBuffers;
    @Unique private final GuiRenderBatchState vulkanmod$guiBatches = new GuiRenderBatchState(this);

    @Override
    public GuiRenderBatchState vulkanmod$guiBatches() { return this.vulkanmod$guiBatches; }

    @Override
    public boolean vulkanmod$isBatchLive(RenderType type, BufferBuilder candidate) {
        return candidate == fixedBuffers.getOrDefault(type, builder) && candidate.building()
                && startedBuffers.contains(candidate)
                && (candidate != builder || lastState.equals(type.asOptional()));
    }

    @Override
    public void vulkanmod$discardBatch(RenderType type, BufferBuilder candidate) {
        if (candidate != fixedBuffers.getOrDefault(type, builder)) return;
        startedBuffers.remove(candidate);
        if (lastState.equals(type.asOptional())) lastState = Optional.empty();
        if (candidate.building()) {
            BufferBuilder.RenderedBuffer discarded = candidate.endOrDiscardIfEmpty();
            if (discarded != null) discarded.release();
        }
    }

    @WrapMethod(method = "getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;")
    private VertexConsumer vulkanmod$recordGuiBatch(RenderType type, Operation<VertexConsumer> original) {
        boolean internalLookup = this.vulkanmod$guiBatches.claimInternalLookup();
        // getBuffer may flush the previous type: register only AFTER that switch has completed.
        VertexConsumer consumer = original.call(type);
        if (!internalLookup) {
            GuiRenderScope.onBuffer(this.vulkanmod$guiBatches, type, fixedBuffers.getOrDefault(type, builder));
        }
        return consumer;
    }

    @WrapOperation(method = "endBatch()V", at = @At(value = "INVOKE",
            target = "Ljava/util/Optional;ifPresent(Ljava/util/function/Consumer;)V", remap = false))
    private void vulkanmod$scopeInternalLookup(Optional<RenderType> state, Consumer<RenderType> action,
                                              Operation<Void> original) {
        try (var lookup = this.vulkanmod$guiBatches.beginInternalLookup()) {
            original.call(state, action);
        }
    }

    @WrapMethod(method = "endBatch()V")
    private void vulkanmod$scopeFullBatch(Operation<Void> original) {
        try (var flush = this.vulkanmod$guiBatches.beginFlush(null)) {
            try {
                original.call();
            } catch (RuntimeException | Error failure) {
                flush.failed();
                // Also stop builders whose pending was consumed before a failing typed draw.
                for (RenderType type : this.fixedBuffers.keySet()) {
                    vulkanmod$discardBatch(type, this.fixedBuffers.get(type));
                }
                if (this.lastState.isPresent()) vulkanmod$discardBatch(this.lastState.get(), this.builder);
                throw failure;
            }
        }
    }

    @WrapMethod(method = "endBatch(Lnet/minecraft/client/renderer/RenderType;)V")
    private void vulkanmod$scopeTypedBatch(RenderType type, Operation<Void> original) {
        try (var flush = this.vulkanmod$guiBatches.beginFlush(type)) {
            try {
                original.call(type);
            } catch (RuntimeException | Error failure) {
                flush.failed();
                vulkanmod$discardBatch(type, fixedBuffers.getOrDefault(type, builder));
                throw failure;
            }
        }
    }
}
