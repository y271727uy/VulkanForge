package net.vulkanmod.mixin.render.vertex;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import it.unimi.dsi.fastutil.ints.IntList;
import net.vulkanmod.interfaces.VertexFormatMixed;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

@Mixin(VertexFormat.class)
public class VertexFormatMixin implements VertexFormatMixed {
    @Shadow @Final private IntList offsets;
    @Shadow @Final private ImmutableList<VertexFormatElement> elements;

    @Override
    public int getOffset(int i) {
        return this.offsets.getInt(i);
    }

    @Override
    public List<VertexFormatElement> getFastList() {
        return this.elements;
    }
}
