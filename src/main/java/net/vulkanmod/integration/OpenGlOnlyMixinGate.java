package net.vulkanmod.integration;

import com.bawnorton.mixinsquared.canceller.MixinCancellerRegistrar;

public final class OpenGlOnlyMixinGate {
    private OpenGlOnlyMixinGate() {
    }

    public static void registerConstancyRendererBridge() {
        // Keep the API's BakedModel interface and Indigo's renderer/material registration.
        // These four hooks own Indigo-specific contexts or vanilla chunk building; Vulkan supplies them instead.
        MixinCancellerRegistrar.register((targets, mixin) ->
                mixin.equals("net.fabricmc.fabric.mixin.client.indigo.renderer.BakedModelMixin")
                        || mixin.equals("net.fabricmc.fabric.mixin.client.indigo.renderer.BlockModelRendererMixin")
                        || mixin.equals("net.fabricmc.fabric.mixin.client.indigo.renderer.ItemRendererMixin")
                        || mixin.equals("net.fabricmc.fabric.mixin.client.indigo.renderer.ChunkBuilderBuiltChunkRebuildTaskMixin"));
    }

    public static void register() {
        // TODO: 光影待处理。接入 Vulkan 光影管线后再启用相应的 Oculus 渲染阶段。
        MixinCancellerRegistrar.register((targets, mixin) ->
                mixin.startsWith("net.irisshaders.iris.mixin.")
                        || (mixin.startsWith("net.irisshaders.iris.compat.") && mixin.contains(".mixin."))
                        || mixin.startsWith("net.irisshaders.batchedentityrendering.mixin.")
                        || mixin.startsWith("top.leonx.irisflw.mixin.")
                        || mixin.startsWith("top.leonx.irisflw.forge.mixin.")
                        || mixin.startsWith("me.srrapero720.chloride.mixins.")
                        || mixin.startsWith("com.moepus.flerovium.mixins.")
                        // Third-party mixins that target the mixins cancelled above (MixinSquared) would fail to
                        // find their handler with defaultRequire 1, so they go with them.
                        || mixin.startsWith("forge.fun.qu_an.minecraft.asyncparticles.client.mixin.compat.forge.flerovium.")
                        // Accelerated Rendering replaces MC buffers with GL compute/DSA/SSBO paths. Its own
                        // availability switch is forced off separately so reload listeners skip GL setup.
                        || mixin.startsWith("com.github.argon4w.acceleratedrendering.")
                        // Cancel rendering hooks, not ImmediatelyFast's plugin or Forge mod construction.
                        || mixin.startsWith("net.raphimc.immediatelyfast.injection.mixins.")
                        || mixin.startsWith("net.raphimc.immediatelyfast.forge.injection.mixins."));
    }
}
