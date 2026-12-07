package net.vulkanmod.mixin.render.vertex;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.render.vertex.MeshUploadData;
import net.vulkanmod.render.VBO;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VertexBuffer.class)
public class VertexBufferM {
    @Unique
    private VBO vulkanmod$vbo;
    @Unique
    private net.vulkanmod.render.LegacyGpuRouting.Mesh vulkanmod$mesh;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vulkanmod$initVbo(VertexBuffer.Usage usage, CallbackInfo ci) {
        if (net.vulkanmod.render.LegacyGpuRouting.ENABLED) {
            this.vulkanmod$mesh = new net.vulkanmod.render.LegacyGpuRouting.Mesh(usage == VertexBuffer.Usage.DYNAMIC);
        } else {
            this.vulkanmod$vbo = new VBO(usage == VertexBuffer.Usage.STATIC);
        }
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenBuffers()I"))
    private int vulkanmod$skipGlBufferIds() {
        return 0;
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenVertexArrays()I"))
    private int vulkanmod$skipGlVertexArrayId() {
        return 0;
    }

    /**
     * @author
     * @reason Replace vanilla GL buffer ownership with VulkanMod's VBO-backed path, matching the older working Forge implementation.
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
     * @reason Upload rendered buffers into VulkanMod's VBO instead of fake GL buffers that are later read back.
     */
    @Overwrite
    public void upload(BufferBuilder.RenderedBuffer renderedBuffer) {
        if (this.vulkanmod$mesh != null) {
            try {
                this.vulkanmod$mesh.upload(renderedBuffer);
            } finally {
                renderedBuffer.release();
            }
            return;
        }
        try {
            BufferBuilder.DrawState drawState = renderedBuffer.drawState();
            java.nio.ByteBuffer explicitIndexBuffer = drawState.sequentialIndex() || drawState.indexOnly()
                    ? null
                    : renderedBuffer.indexBuffer();
            MeshUploadData meshData = MeshUploadData.borrowed(
                    new MeshUploadData.DrawState(
                            drawState.format(),
                            drawState.vertexCount(),
                            drawState.indexCount(),
                            drawState.mode(),
                            drawState.indexType(),
                            drawState.indexOnly(),
                            drawState.sequentialIndex()
                    ),
                    renderedBuffer.vertexBuffer(),
                    explicitIndexBuffer
            );
            this.vulkanmod$vbo.upload(meshData);
        } finally {
            renderedBuffer.release();
        }
    }

    /**
     * @author
     * @reason Route immediate shader draws through the VBO-backed Vulkan path.
     */
    @Overwrite
    public void drawWithShader(Matrix4f modelView, Matrix4f projection, ShaderInstance shader) {
        if (this.vulkanmod$mesh != null) {
            this.vulkanmod$mesh.drawWithShader(modelView, projection, shader);
            return;
        }
        this.vulkanmod$vbo.drawWithShader(modelView, projection, shader);
    }

    /**
     * @author
     * @reason Route draw calls through the VBO-backed Vulkan path.
     */
    @Overwrite
    public void draw() {
        if (this.vulkanmod$mesh != null) {
            this.vulkanmod$mesh.draw();
            return;
        }
        this.vulkanmod$vbo.draw();
    }

    /**
     * @author
     * @reason Release VBO-backed resources on close.
     */
    @Overwrite
    public void close() {
        if (this.vulkanmod$mesh != null) {
            this.vulkanmod$mesh.close();
            return;
        }
        this.vulkanmod$vbo.close();
    }
}
