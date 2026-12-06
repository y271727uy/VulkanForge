package net.vulkanmod.integration.frapi.api.renderer.v1.mesh;

public interface QuadEmitter extends MutableQuadView {
    void pushTransform(QuadTransform transform);
    void popTransform();
    QuadEmitter emit();
}
