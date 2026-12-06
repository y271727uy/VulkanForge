package net.vulkanmod.integration.minecraft.client.renderer.block.model;

import net.vulkanmod.integration.frapi.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

@SuppressWarnings("deprecation")
public interface BlockStateModel extends BakedModel {
    default void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
        for (Direction direction : Direction.values()) {
            if (cullTest.test(direction)) {
                continue;
            }

            for (BakedQuad quad : this.getQuads(state, direction, random)) {
                emitter.fromBakedQuad(quad).emit();
            }
        }

        for (BakedQuad quad : this.getQuads(state, null, random)) {
            emitter.fromBakedQuad(quad).emit();
        }
    }

    default List<BlockModelPart> collectParts(RandomSource random) {
        List<BlockModelPart> parts = new ArrayList<>();
        parts.add((emitter, cullTest) -> {
            for (Direction direction : Direction.values()) {
                if (cullTest.test(direction)) {
                    continue;
                }

                for (BakedQuad quad : this.getQuads(null, direction, random)) {
                    emitter.fromBakedQuad(quad).emit();
                }
            }

            for (BakedQuad quad : this.getQuads(null, null, random)) {
                emitter.fromBakedQuad(quad).emit();
            }
        });
        return parts;
    }
}
