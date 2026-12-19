package net.vulkanmod.mixin.render.vertex;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.render.LegacyGpuRouting;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VertexBuffer.class)
public class VertexBufferM {
    @Unique
    private LegacyGpuRouting.Mesh vulkanmod$mesh;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vulkanmod$initVbo(VertexBuffer.Usage usage, CallbackInfo ci) {
        this.vulkanmod$mesh = new LegacyGpuRouting.Mesh(usage == VertexBuffer.Usage.DYNAMIC);
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenBuffers()I"))
    private int vulkanmod$skipGlBufferIds(Operation<Integer> original) {
        return 0;
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenVertexArrays()I"))
    private int vulkanmod$skipGlVertexArrayId(Operation<Integer> original) {
        return 0;
    }

    /**
     * @author
     * @reason No GL buffer to bind: the GPU API mesh owns the data.
     */
    @Overwrite
    public void bind() {
    }

    /**
     * @author
     * @reason No-op on Vulkan path.
     */
    @Overwrite
    public static void unbind() {
    }

    /**
     * @author
     * @reason Upload rendered buffers into a GPU API mesh instead of fake GL buffers that are later read back.
     */
    @Overwrite
    public void upload(BufferBuilder.RenderedBuffer renderedBuffer) {
        try {
            this.vulkanmod$mesh.upload(renderedBuffer);
        } finally {
            renderedBuffer.release();
        }
    }

    /**
     * @author
     * @reason Draw through the GPU API with the given shader.
     */
    @Overwrite
    public void drawWithShader(Matrix4f modelView, Matrix4f projection, ShaderInstance shader) {
        this.vulkanmod$mesh.drawWithShader(modelView, projection, shader);
    }

    /**
     * @author
     * @reason Draw through the GPU API with the bound program.
     */
    @Overwrite
    public void draw() {
        this.vulkanmod$mesh.draw();
    }

    /**
     * @author
     * @reason Release the GPU API mesh.
     */
    @Overwrite
    public void close() {
        this.vulkanmod$mesh.close();
    }
}
