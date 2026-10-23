package net.vulkanmod.compat.minecraft.client.renderer.block.model;

import net.vulkanmod.compat.frapi.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.core.Direction;

import java.util.function.Predicate;

@FunctionalInterface
public interface BlockModelPart {
    void emitQuads(QuadEmitter emitter, Predicate<Direction> cullTest);
}
