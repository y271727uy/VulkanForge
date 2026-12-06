package net.vulkanmod.integration.frapi.api.renderer.v1.mesh;

import java.util.function.Consumer;

public interface MutableMesh extends Mesh {
    QuadEmitter emitter();
    void forEachMutable(Consumer<? super MutableQuadView> action);
    Mesh immutableCopy();
    void clear();
}
