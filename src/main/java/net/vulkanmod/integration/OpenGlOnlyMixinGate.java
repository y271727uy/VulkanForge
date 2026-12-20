package net.vulkanmod.integration;

import com.bawnorton.mixinsquared.canceller.MixinCancellerRegistrar;

public final class OpenGlOnlyMixinGate {
    private OpenGlOnlyMixinGate() {
    }

    public static void registerFabricRendererBridge() {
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
                        || cancelChlorideMixin(mixin)
                        || mixin.startsWith("com.moepus.flerovium.mixins.")
                        // Embeddium's adapters for other mods (e.g. Brandon's Core iterating block entities via
                        // SodiumWorldRenderer.instance()) assume its world renderer, which is off under Vulkan.
                        // Embeddium's config has no switch for them, so cancel the package here.
                        || mixin.startsWith("me.jellysquid.mods.sodium.mixin.modcompat.")
                        // Third-party mixins that target the mixins cancelled above (MixinSquared) would fail to
                        // find their handler with defaultRequire 1, so they go with them.
                        || mixin.startsWith("forge.fun.qu_an.minecraft.asyncparticles.client.mixin.compat.forge.flerovium.")
                        // Other mods' Oculus/Iris compat mixins assume Oculus's mixins applied (e.g. casting
                        // RenderType to its BlendingStateHolder duck interface, ShoulderSurfing's SheetsMixin).
                        // With those cancelled, treat Oculus as absent for every such compat package.
                        || isOculusCompatMixin(mixin)
                        // Accelerated Rendering replaces MC buffers with GL compute/DSA/SSBO paths. Its own
                        // availability switch is forced off separately so reload listeners skip GL setup.
                        || mixin.startsWith("com.github.argon4w.acceleratedrendering.")
                        // Super Resolution (+opengl build) is a GL 4.x upscaling pipeline: GL compute
                        // (glDispatchCompute/glMemoryBarrier), its own GL helper context and presentation
                        // takeover. None of it exists on the GL 3.3 compat layer. Its startup is skipped
                        // separately (SuperResolutionStartupMixin) so the mod stays loaded but inert.
                        || mixin.startsWith("io.homo.superresolution.")
                        // Cancel rendering hooks, not ImmediatelyFast's plugin or Forge mod construction.
                        || mixin.startsWith("net.raphimc.immediatelyfast.injection.mixins.")
                        || mixin.startsWith("net.raphimc.immediatelyfast.forge.injection.mixins."));
    }

    private static boolean cancelChlorideMixin(String mixin) {
        // Chloride's Forge hook redirects the completed Embeddium screen and
        // can skip its normal initialization. Leave both steps to Embeddium.
        if (mixin.equals("me.srrapero720.chloride.forge.mixins.SodiumOptionsGUIMixin")) return true;
        // The Forge particle redirect casts to IParticleTypeData, supplied by the cancelled ParticleTypeMixin.
        if (mixin.equals("me.srrapero720.chloride.forge.mixins.ParticleEngineMixin")) return true;
        if (!mixin.startsWith("me.srrapero720.chloride.mixins.")) return false;

        // Keep the SaltyConfigBuilder contract and option accessors together.
        String options = "me.srrapero720.chloride.mixins.impl.sodium.";
        if (!mixin.startsWith(options)) return true;
        return switch (mixin.substring(options.length())) {
            case "ConfigBuilderMixin", "ModOptionsBuilderMixin", "SodiumConfigBuilderMixin",
                    "OptionGroupBuilderMixin", "OptionPageBuilderMixin", "StatefulOptionMixin",
                    "OptionAccessor", "OptionBuilderAccessor", "OptionGroupBuilderAccessor",
                    "PageBuilderAccessor" -> false;
            default -> true;
        };
    }

    /** A third-party mixin in a package segment named iris, oculus or iris_like (any case). */
    static boolean isOculusCompatMixin(String mixin) {
        if (mixin.startsWith("net.vulkanmod.")) return false;
        String[] segments = mixin.split("\\.");
        // The last segment is the class name; only packages count.
        for (int i = 0; i < segments.length - 1; i++) {
            String s = segments[i].toLowerCase(java.util.Locale.ROOT);
            if (s.equals("iris") || s.equals("oculus") || s.equals("iris_like")) return true;
        }
        return false;
    }
}
