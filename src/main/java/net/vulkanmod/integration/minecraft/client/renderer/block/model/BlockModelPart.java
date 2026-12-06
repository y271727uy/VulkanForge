package net.vulkanmod.integration.minecraft.client.renderer.block.model;

import net.vulkanmod.integration.frapi.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.core.Direction;

import java.util.function.Predicate;

@FunctionalInterface
public interface BlockModelPart {
    void emitQuads(QuadEmitter emitter, Predicate<Direction> cullTest);
}
