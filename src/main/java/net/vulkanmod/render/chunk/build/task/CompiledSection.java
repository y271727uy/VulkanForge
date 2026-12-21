package net.vulkanmod.render.chunk.build.task;

import com.google.common.collect.Lists;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.vulkanmod.render.vertex.QuadSorter;

import org.jetbrains.annotations.Nullable;
import java.util.List;

public class CompiledSection {
    public static final CompiledSection UNCOMPILED = new CompiledSection();

    boolean isCompletelyEmpty = false;
    final List<BlockEntity> blockEntities = Lists.newArrayList();
    @Nullable QuadSorter.SortState transparencyState;
    /** {@link net.vulkanmod.render.chunk.build.SectionPointLights} layout. */
    float[] pointLights = net.vulkanmod.render.chunk.build.SectionPointLights.NONE;
    /** Holds geometry marked by {@link net.vulkanmod.render.chunk.build.SectionBloom}. */
    boolean hasBloom;

    public boolean hasTransparencyState() {
        return this.transparencyState != null;
    }

    public List<BlockEntity> getBlockEntities() {
        return this.blockEntities;
    }

    public float[] getPointLights() {
        return this.pointLights;
    }

    public boolean hasBloom() {
        return this.hasBloom;
    }
}
