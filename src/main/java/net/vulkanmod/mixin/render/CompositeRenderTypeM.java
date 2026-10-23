package net.vulkanmod.mixin.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;

@Mixin(RenderType.class)
public abstract class CompositeRenderTypeM {
    @Shadow @Final private boolean sortOnUpload;

    /**
     * @author
     * @reason Preserve vanilla 1.20.1 batch finalization semantics before routing the draw through the Vulkan immediate path.
     */
    @Overwrite
    public void end(BufferBuilder bufferBuilder, VertexSorting vertexSorting) {
        if (bufferBuilder.building()) {
            if (this.sortOnUpload) {
                bufferBuilder.setQuadSorting(vertexSorting);
            }

            ((RenderType) (Object) this).setupRenderState();
            BufferUploader.drawWithShader(bufferBuilder.end());
            ((RenderType) (Object) this).clearRenderState();
        }
    }
}
