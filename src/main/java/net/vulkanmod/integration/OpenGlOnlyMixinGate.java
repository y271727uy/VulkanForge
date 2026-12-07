package net.vulkanmod.integration;

import com.bawnorton.mixinsquared.canceller.MixinCancellerRegistrar;

public final class OpenGlOnlyMixinGate {
    private OpenGlOnlyMixinGate() {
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
                        // Cancel rendering hooks, not ImmediatelyFast's plugin or Forge mod construction.
                        || mixin.startsWith("net.raphimc.immediatelyfast.injection.mixins.")
                        || mixin.startsWith("net.raphimc.immediatelyfast.forge.injection.mixins."));
    }
}
