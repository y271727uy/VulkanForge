package net.vulkanmod.compat.frapi.api.renderer.v1.mesh;

import java.util.function.Consumer;

public interface MeshView {
    void forEach(Consumer<? super QuadView> action);
    void outputTo(QuadEmitter emitter);
    int size();
}
