package net.vulkanmod.mixin.compatibility;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.PostPass;
import net.vulkanmod.interfaces.EffectMixed;
import net.vulkanmod.render.PostGpuRouting;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Objects;
import java.util.function.IntSupplier;

@Mixin(PostPass.class)
public abstract class PostPassM {
    @Shadow @Final public RenderTarget inTarget;
    @Shadow @Final public RenderTarget outTarget;
    @Shadow @Final private EffectInstance effect;
    @Shadow @Final private List<IntSupplier> auxAssets;
    @Shadow @Final private List<String> auxNames;
    @Shadow @Final private List<Integer> auxWidths;
    @Shadow @Final private List<Integer> auxHeights;
    @Shadow private Matrix4f shaderOrthoMatrix;

    /**
     * Vanilla {@code process} runs up to {@code effect.apply()}: it sets the samplers and uniforms, and mods inject
     * there (Shimmer sets {@code EnableFilter} and {@code iTime} at {@code safeGetUniform}). Only the draw is
     * replaced: through the GPU API when the pass can be routed, otherwise the older Vulkan-safe flow below.
     * Wrapping the whole method instead dropped every such injection.
     */
    @Inject(method = "process", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/EffectInstance;apply()V"), cancellable = true)
    private void vulkanmod$process(float time, CallbackInfo ci) {
        ci.cancel();
        if (PostGpuRouting.process(this.effect, this.inTarget, this.outTarget, this.shaderOrthoMatrix,
                time, this.auxAssets, this.auxNames, this.auxWidths, this.auxHeights)) {
            return;
        }

        float outWidth = (float) this.outTarget.width;
        float outHeight = (float) this.outTarget.height;

        if (net.vulkanmod.interfaces.PrimaryMainTarget.isPrimary(this.inTarget)) {
            this.inTarget.bindRead();
        }

        this.outTarget.clear(Minecraft.ON_OSX);
        this.outTarget.bindWrite(false);

        boolean previousCull = VRenderSystem.cull;
        int previousDepthFunc = VRenderSystem.depthFun;
        VRenderSystem.disableCull();
        VRenderSystem.depthFunc(519);
        VRenderSystem.setPrimitiveTopologyGL(GL11.GL_TRIANGLES);

        Renderer.setInvertedViewport(0, 0, this.outTarget.width, this.outTarget.height);
        Renderer.resetScissor();

        this.effect.apply();
        GraphicsPipeline pipeline = EffectMixed.of(this.effect).getPipeline();
        if (pipeline != null) {
            Renderer renderer = Renderer.getInstance();
            renderer.bindGraphicsPipeline(pipeline);
            renderer.uploadAndBindUBOs(pipeline);
        }

        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        bufferBuilder.vertex(0.0D, 0.0D, 500.0D).endVertex();
        bufferBuilder.vertex(outWidth, 0.0D, 500.0D).endVertex();
        bufferBuilder.vertex(outWidth, outHeight, 500.0D).endVertex();
        bufferBuilder.vertex(0.0D, outHeight, 500.0D).endVertex();
        BufferUploader.draw(bufferBuilder.end());

        RenderSystem.depthFunc(previousDepthFunc);
        this.effect.clear();
        this.outTarget.unbindWrite();
        this.inTarget.unbindRead();

        for (Object auxAsset : this.auxAssets) {
            if (auxAsset instanceof RenderTarget renderTarget) {
                renderTarget.unbindRead();
            }
        }

        if (previousCull) {
            VRenderSystem.enableCull();
        } else {
            VRenderSystem.disableCull();
        }
    }
}
