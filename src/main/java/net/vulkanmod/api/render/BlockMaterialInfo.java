package net.vulkanmod.api.render;

/** Read-only material metadata reserved for future GPU extraction adapters. */
public interface BlockMaterialInfo {
    String id();

    boolean opaque();

    boolean translucent();

    boolean emissive();
}
