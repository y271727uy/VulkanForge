package net.vulkanmod.mixin.compatibility;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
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
     * Restore the older Vulkan-safe post-pass flow instead of relying on vanilla GL framebuffer behavior.
     */
    @WrapMethod(method = "process")
    private void vulkanmod$process(float time, Operation<Void> original) {
        if (PostGpuRouting.process(this.effect, this.inTarget, this.outTarget, this.shaderOrthoMatrix,
                time, this.auxAssets, this.auxNames, this.auxWidths, this.auxHeights)) {
            return;
        }

        this.inTarget.unbindWrite();

        float outWidth = (float) this.outTarget.width;
        float outHeight = (float) this.outTarget.height;
        RenderSystem.viewport(0, 0, (int) outWidth, (int) outHeight);

        Objects.requireNonNull(this.inTarget);
        this.effect.setSampler("DiffuseSampler", this.inTarget::getColorTextureId);

        if (net.vulkanmod.interfaces.PrimaryMainTarget.isPrimary(this.inTarget)) {
            this.inTarget.bindRead();
        }

        for (int i = 0; i < this.auxAssets.size(); ++i) {
            this.effect.setSampler(this.auxNames.get(i), this.auxAssets.get(i));
            this.effect.safeGetUniform("AuxSize" + i).set(this.auxWidths.get(i).floatValue(), this.auxHeights.get(i).floatValue());
        }

        this.effect.safeGetUniform("ProjMat").set(this.shaderOrthoMatrix);
        this.effect.safeGetUniform("InSize").set((float) this.inTarget.width, (float) this.inTarget.height);
        this.effect.safeGetUniform("OutSize").set(outWidth, outHeight);
        this.effect.safeGetUniform("Time").set(time);

        Minecraft minecraft = Minecraft.getInstance();
        this.effect.safeGetUniform("ScreenSize").set((float) minecraft.getWindow().getWidth(), (float) minecraft.getWindow().getHeight());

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
