package net.vulkanmod.api.shader;

import java.util.Set;

/**
 * Loader-independent ownership access for an addon-provided shader pipeline.
 *
 * <p>VulkanMod deliberately does not implement shader-pack discovery,
 * parsing, compilation, or activation. An addon that provides those
 * responsibilities claims this capability and uses the other services on its
 * {@code ExtensionContext} for resources, GPU images, render observations,
 * and world composition.</p>
 */
public interface ShaderLoaderAccess {
    /**
     * Returns whether the single global claim slot is currently unclaimed.
     * Availability is not owner-specific: it is false for every access object
     * while any registration is active.
     */
    boolean isAvailable();

    /**
     * Returns the implemented, optional handoff capabilities. The set is
     * immutable. Shader compilation, descriptor binding, programmable pass
     * insertion, G-buffer routing, and renderer-pipeline replacement are not
     * included because this release does not expose them.
     */
    default Set<ShaderLoaderCapability> capabilities() {
        return Set.of();
    }

    /**
     * Claims the single shader-loader orchestration slot for this extension.
     * The claim operation is synchronized and may be called from any thread;
     * it is not a render-thread assertion. GPU resource upload, composition,
     * and close operations retain the thread rules of their own services.
     *
     * @throws IllegalStateException if another extension already owns the slot
     * @throws IllegalStateException if the slot is not available
     */
    ShaderLoaderRegistration claim();

    /** Legacy contexts can expose a stable unavailable object. */
    static ShaderLoaderAccess unavailable() {
        return new ShaderLoaderAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public Set<ShaderLoaderCapability> capabilities() {
                return Set.of();
            }

            @Override
            public ShaderLoaderRegistration claim() {
                throw new IllegalStateException("The shader-loader capability is unavailable");
            }
        };
    }
}
