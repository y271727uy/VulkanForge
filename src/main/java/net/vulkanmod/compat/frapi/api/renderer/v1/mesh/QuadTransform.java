package net.vulkanmod.compat.frapi.api.renderer.v1.mesh;

@FunctionalInterface
public interface QuadTransform {
    boolean transform(MutableQuadView quad);
}
