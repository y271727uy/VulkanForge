package net.vulkanmod.mixin.fix;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.vulkanmod.vulkan.Renderer;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererSkyM {
    private static final ResourceLocation SUN_LOCATION = ResourceLocation.parse("textures/environment/sun.png");
    private static final ResourceLocation MOON_LOCATION = ResourceLocation.parse("textures/environment/moon_phases.png");
    private static final int SUNRISE_SEGMENTS = 16;
    private static final float SUNRISE_RADIUS = 120.0F;
    private static final float SKY_DISC_RADIUS = 512.0F;

    @Shadow @Final private Minecraft minecraft;
    @Shadow @Nullable private ClientLevel level;
    @Shadow private VertexBuffer starBuffer;
    @Shadow protected abstract boolean doesMobEffectBlockSky(Camera camera);

    @Inject(method = "renderSky", at = @At("HEAD"))
    private void vulkanmod$disableCullForSky(PoseStack poseStack, Matrix4f projectionMatrix, float partialTick, Camera camera, boolean skyFoggy, Runnable fogSetup, CallbackInfo ci) {
        RenderSystem.disableCull();
    }

    @Inject(method = "renderSky", at = @At("RETURN"))
    private void vulkanmod$restoreCullAfterSky(PoseStack poseStack, Matrix4f projectionMatrix, float partialTick, Camera camera, boolean skyFoggy, Runnable fogSetup, CallbackInfo ci) {
        RenderSystem.enableCull();
    }

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V",
                    shift = At.Shift.AFTER
            )
    )
    private void vulkanmod$clearMainColorWithFog(PoseStack poseStack, float partialTick, long finishTimeNano, boolean renderBlockOutline, Camera camera, GameRenderer gameRenderer, net.minecraft.client.renderer.LightTexture lightTexture, Matrix4f projectionMatrix, CallbackInfo ci) {
        Renderer.clearAttachments(GL11.GL_COLOR_BUFFER_BIT);
    }

    @Inject(method = "renderSky", at = @At("HEAD"), cancellable = true)
    private void vulkanmod$renderFallbackSky(PoseStack poseStack, Matrix4f projectionMatrix, float partialTick, Camera camera, boolean skyFoggy, Runnable fogSetup, CallbackInfo ci) {
        if (this.level == null) {
            return;
        }

        DimensionSpecialEffects.SkyType skyType = this.level.effects().skyType();
        if (skyType == DimensionSpecialEffects.SkyType.NORMAL
                || skyType == DimensionSpecialEffects.SkyType.END
                || skyType == DimensionSpecialEffects.SkyType.NONE) {
            // Let vanilla/Forge renderSky own NORMAL, END, and no-sky dimensions.
            // Forge's renderSky hook remains ahead of vanilla renderEndSky in that path.
            return;
        }

        if (this.level.effects().renderSky(this.level, 0, partialTick, poseStack, camera, projectionMatrix, skyFoggy, fogSetup)) {
            ci.cancel();
            return;
        }

        fogSetup.run();
        if (skyFoggy) {
            ci.cancel();
            return;
        }

        FogType fogType = camera.getFluidInCamera();
        if (fogType == FogType.POWDER_SNOW || fogType == FogType.LAVA || this.doesMobEffectBlockSky(camera)) {
            ci.cancel();
            return;
        }

        Vec3 skyColor = this.level.getSkyColor(this.minecraft.gameRenderer.getMainCamera().getPosition(), partialTick);
        float red = (float) skyColor.x;
        float green = (float) skyColor.y;
        float blue = (float) skyColor.z;
        float rainAlpha = 1.0F - this.level.getRainLevel(partialTick);

        FogRenderer.levelFogColor();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        vulkanmod$drawSkyDisc(poseStack, projectionMatrix, red, green, blue);
        vulkanmod$drawSunrise(poseStack, partialTick, rainAlpha);
        vulkanmod$drawSunAndMoon(poseStack, partialTick);
        vulkanmod$drawStars(poseStack, projectionMatrix, partialTick, rainAlpha);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        // Cancelling the non-NORMAL dimension fallback bypasses the RETURN injection.
        // Release its route here so later position_tex UI draws cannot select skytextured.
        ci.cancel();
    }

    @WrapOperation(
            method = "renderSky",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel$ClientLevelData;getHorizonHeight(Lnet/minecraft/world/level/LevelHeightAccessor;)D"
            )
    )
    private double vulkanmod$skipDarkHorizonCheck(ClientLevel.ClientLevelData clientLevelData, LevelHeightAccessor levelHeightAccessor, Operation<Double> original) {
        if (this.level != null && this.level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL) {
            return Double.NEGATIVE_INFINITY;
        }

        return original.call(clientLevelData, levelHeightAccessor);
    }

    private void vulkanmod$drawSkyDisc(PoseStack poseStack, Matrix4f projectionMatrix, float red, float green, float blue) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Matrix4f matrix = poseStack.last().pose();
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        bufferBuilder.vertex(matrix, 0.0F, 16.0F, 0.0F).color(red, green, blue, 1.0F).endVertex();

        for (int angle = -180; angle <= 180; angle += 45) {
            float radians = (float) Math.toRadians(angle);
            bufferBuilder.vertex(matrix, SKY_DISC_RADIUS * Mth.cos(radians), 16.0F, SKY_DISC_RADIUS * Mth.sin(radians))
                    .color(red, green, blue, 1.0F)
                    .endVertex();
        }

        BufferUploader.drawWithShader(bufferBuilder.end());
    }

    private void vulkanmod$drawSunrise(PoseStack poseStack, float partialTick, float rainAlpha) {
        float[] sunriseColor = this.level.effects().getSunriseColor(this.level.getTimeOfDay(partialTick), partialTick);
        if (sunriseColor == null) {
            return;
        }

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        poseStack.pushPose();
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.sin(this.level.getSunAngle(partialTick)) < 0.0F ? 180.0F : 0.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(90.0F));

        Matrix4f matrix = poseStack.last().pose();
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        float alpha = sunriseColor[3] * rainAlpha;
        bufferBuilder.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        bufferBuilder.vertex(matrix, 0.0F, 100.0F, 0.0F).color(sunriseColor[0], sunriseColor[1], sunriseColor[2], alpha).endVertex();

        for (int segment = 0; segment <= SUNRISE_SEGMENTS; segment++) {
            float angle = (float) segment * ((float) Math.PI * 2.0F) / SUNRISE_SEGMENTS;
            float x = Mth.sin(angle);
            float y = Mth.cos(angle);
            bufferBuilder.vertex(matrix, x * SUNRISE_RADIUS, y * SUNRISE_RADIUS, -y * 40.0F * sunriseColor[3]).color(sunriseColor[0], sunriseColor[1], sunriseColor[2], 0.0F).endVertex();
        }

        BufferUploader.drawWithShader(bufferBuilder.end());
        poseStack.popPose();
        RenderSystem.disableBlend();
    }

    private void vulkanmod$drawSunAndMoon(PoseStack poseStack, float partialTick) {
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        float rainAlpha = 1.0F - this.level.getRainLevel(partialTick);

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, rainAlpha);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-90.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(this.level.getTimeOfDay(partialTick) * 360.0F));
        Matrix4f matrix = poseStack.last().pose();

        float sunSize = 30.0F;
        RenderSystem.setShaderTexture(0, SUN_LOCATION);
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bufferBuilder.vertex(matrix, -sunSize, 100.0F, -sunSize).uv(0.0F, 0.0F).endVertex();
        bufferBuilder.vertex(matrix, sunSize, 100.0F, -sunSize).uv(1.0F, 0.0F).endVertex();
        bufferBuilder.vertex(matrix, sunSize, 100.0F, sunSize).uv(1.0F, 1.0F).endVertex();
        bufferBuilder.vertex(matrix, -sunSize, 100.0F, sunSize).uv(0.0F, 1.0F).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());

        float moonSize = 20.0F;
        int moonPhase = this.level.getMoonPhase();
        int uIndex = moonPhase % 4;
        int vIndex = moonPhase / 4 % 2;
        float u0 = (float) uIndex / 4.0F;
        float v0 = (float) vIndex / 2.0F;
        float u1 = (float) (uIndex + 1) / 4.0F;
        float v1 = (float) (vIndex + 1) / 2.0F;

        RenderSystem.setShaderTexture(0, MOON_LOCATION);
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bufferBuilder.vertex(matrix, -moonSize, -100.0F, moonSize).uv(u1, v1).endVertex();
        bufferBuilder.vertex(matrix, moonSize, -100.0F, moonSize).uv(u0, v1).endVertex();
        bufferBuilder.vertex(matrix, moonSize, -100.0F, -moonSize).uv(u0, v0).endVertex();
        bufferBuilder.vertex(matrix, -moonSize, -100.0F, -moonSize).uv(u1, v0).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());

        poseStack.popPose();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void vulkanmod$drawStars(PoseStack poseStack, Matrix4f projectionMatrix, float partialTick, float rainAlpha) {
        float starBrightness = this.level.getStarBrightness(partialTick) * rainAlpha;
        if (starBrightness <= 0.0F || this.starBuffer == null || this.starBuffer.isInvalid()) {
            return;
        }

        RenderSystem.setShader(GameRenderer::getPositionShader);
        RenderSystem.setShaderColor(starBrightness, starBrightness, starBrightness, starBrightness);
        FogRenderer.setupNoFog();
        this.starBuffer.drawWithShader(poseStack.last().pose(), projectionMatrix, GameRenderer.getPositionShader());
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

}
