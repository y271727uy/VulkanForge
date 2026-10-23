package net.vulkanmod.api.render;

/**
 * A renderer-owned target identity and metadata description.
 * It is not a bindable resource and never exposes native handles.
 */
public interface RenderTarget {
    String id();

    RenderTargetInfo info();
}
