package net.vulkanmod.api.shader;

/**
 * The lifecycle claim held by an addon that supplies its own shader loader.
 * Closing is idempotent and releases only that addon's claim.
 */
public interface ShaderLoaderRegistration extends AutoCloseable {
    /** Returns whether the claim is still active. */
    boolean isActive();

    /** Releases the claim; repeated calls have no effect. */
    @Override
    void close();
}
