package net.vulkanmod.api.render;

/** Minimal world metadata exposed to render callbacks. */
public interface WorldInfo {
    String dimensionId();

    long gameTime();
}
