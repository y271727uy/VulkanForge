package net.vulkanmod.api.gpu;

/** Owner-bound lifetime handle for an active world-compositor source. */
public interface CompositorRegistration extends AutoCloseable {
    boolean isActive();

    /** Idempotently stops future world composition; it does not close the image. */
    @Override
    void close();
}
