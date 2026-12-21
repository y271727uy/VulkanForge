package net.vulkanmod.integration.mixingate;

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
        RendererMixinGate renderer = new RendererMixinGate(OpenGlOnlyMixinGate::cancelByName);
        MixinCancellerRegistrar.register((targets, mixin) -> {
            if (cancelByName(mixin)) return true;
            // Transition: the structural Embeddium/Oculus rules run beside the former name-based ones, and
            // disagreements are logged, until the logs show the structural rules cover them.
            boolean legacy = legacyRendererRule(mixin);
            String reason = renderer.reason(targets, mixin);
            renderer.compare(mixin, legacy, reason);
            return legacy || reason != null;
        });
    }

    /** Mods that are OpenGL-only as a whole: their mixins target vanilla code, so no structural rule sees them. */
    static boolean cancelByName(String mixin) {
        return cancelChlorideMixin(mixin)
                || mixin.startsWith("com.moepus.flerovium.mixins.")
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
                || mixin.startsWith("net.raphimc.immediatelyfast.forge.injection.mixins.");
    }

    /** Former name-based Embeddium/Oculus rules, now covered by RendererMixinGate; kept for comparison. */
    private static boolean legacyRendererRule(String mixin) {
        // TODO: 光影待处理。接入 Vulkan 光影管线后再启用相应的 Oculus 渲染阶段。
        return mixin.startsWith("net.irisshaders.iris.mixin.")
                || (mixin.startsWith("net.irisshaders.iris.compat.") && mixin.contains(".mixin."))
                || mixin.startsWith("net.irisshaders.batchedentityrendering.mixin.")
                || mixin.startsWith("top.leonx.irisflw.mixin.")
                || mixin.startsWith("top.leonx.irisflw.forge.mixin.")
                || mixin.startsWith("me.jellysquid.mods.sodium.mixin.modcompat.")
                || mixin.startsWith("forge.fun.qu_an.minecraft.asyncparticles.client.mixin.compat.forge.flerovium.")
                || isOculusCompatMixin(mixin);
    }

    private static boolean cancelChlorideMixin(String mixin) {
        // Chloride's Forge hook redirects the completed Embeddium screen and
        // can skip its normal initialization. Leave both steps to Embeddium.
        if (mixin.equals("me.srrapero720.chloride.forge.mixins.SodiumOptionsGUIMixin")) return true;
        // The Forge particle redirect casts to IParticleTypeData, supplied by the cancelled ParticleTypeMixin.
        if (mixin.equals("me.srrapero720.chloride.forge.mixins.ParticleEngineMixin")) return true;
        if (!mixin.startsWith("me.srrapero720.chloride.mixins.")) return false;

        // Keep the SaltyConfigBuilder contract and option accessors together, and the design button on
        // Embeddium's screen (ChlorideOptionLifecycleMixin opens the selected design under Vulkan).
        String options = "me.srrapero720.chloride.mixins.impl.sodium.";
        if (!mixin.startsWith(options)) return true;
        return switch (mixin.substring(options.length())) {
            case "ConfigBuilderMixin", "ModOptionsBuilderMixin", "SodiumConfigBuilderMixin",
                    "OptionGroupBuilderMixin", "OptionPageBuilderMixin", "StatefulOptionMixin",
                    "OptionAccessor", "OptionBuilderAccessor", "OptionGroupBuilderAccessor",
                    "PageBuilderAccessor", "VideoSettingsScreenMixin" -> false;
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
