package net.vulkanmod.mixin.profiling;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.render.profiling.Profiler;
import net.vulkanmod.Initializer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
    private static boolean vulkanmod$loggedWeatherEnter;
    private static boolean vulkanmod$loggedActiveWeatherEnter;
    private static boolean vulkanmod$loggedRainAtCamera;

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"))
    private void pushEntities(CallbackInfo ci) {
        Profiler.getMainProfiler().push("entities");
    }

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endLastBatch()V",
                    ordinal = 0,
                    shift = At.Shift.BEFORE))
    private void popEntities(CallbackInfo ci) {
        Profiler.getMainProfiler().pop();
    }

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/particle/ParticleEngine;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;)V",
                    remap = false,
                    shift = At.Shift.BEFORE))
    private void pushParticles(CallbackInfo ci) {
        Profiler.getMainProfiler().push("Particles");
    }

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/particle/ParticleEngine;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;)V",
                    remap = false,
                    shift = At.Shift.AFTER))
    private void popParticles(CallbackInfo ci) {
        Profiler.getMainProfiler().pop();
    }

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FDDD)V",
                    shift = At.Shift.BEFORE))
    private void pushClouds(CallbackInfo ci) {
        Profiler.getMainProfiler().push("Clouds");
    }

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FDDD)V",
                    shift = At.Shift.AFTER))
    private void popClouds(CallbackInfo ci) {
        Profiler.getMainProfiler().pop();
    }

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V",
                    shift = At.Shift.BEFORE))
    private void pushWeather(CallbackInfo ci) {
        Profiler.getMainProfiler().push("weather");
    }

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V",
                    shift = At.Shift.AFTER))
    private void popWeather(CallbackInfo ci) {
        Profiler.getMainProfiler().pop();
    }

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"))
    private void vulkanmod$weatherRenderEnter(LightTexture lightTexture, float partialTick,
                                              double cameraX, double cameraY, double cameraZ,
                                              CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        BlockPos cameraPos = BlockPos.containing(cameraX, cameraY, cameraZ);
        float rainStrength = level == null ? 0.0F : level.getRainLevel(partialTick);
        float thunderStrength = level == null ? 0.0F : level.getThunderLevel(partialTick);
        boolean canRainAtCamera = level != null && level.isRainingAt(cameraPos);
        boolean canSeeSky = level != null && level.canSeeSky(cameraPos);
        int heightmapY = level == null ? Integer.MIN_VALUE
                : level.getHeight(Heightmap.Types.MOTION_BLOCKING, cameraPos.getX(), cameraPos.getZ());
        String biome = "<no-level>";
        if (level != null) {
            ResourceLocation key = level.registryAccess()
                    .registryOrThrow(Registries.BIOME)
                    .getKey(level.getBiome(cameraPos).value());
            biome = key == null ? "<unknown>" : key.toString();
        }
        boolean activeWeather = rainStrength > 0.0F || thunderStrength > 0.0F;
        if (!vulkanmod$loggedWeatherEnter
                || (activeWeather && !vulkanmod$loggedActiveWeatherEnter)
                || (activeWeather && canRainAtCamera && !vulkanmod$loggedRainAtCamera)) {
            vulkanmod$loggedWeatherEnter = true;
            if (activeWeather) {
                vulkanmod$loggedActiveWeatherEnter = true;
            }
            if (activeWeather && canRainAtCamera) {
                vulkanmod$loggedRainAtCamera = true;
            }
            Initializer.LOGGER.info("WEATHER_RENDER_ENTER camera=({}, {}, {}) rainStrength={} thunderStrength={} biome={} canRainAtCamera={} canSeeSky={} heightmapY={}",
                    cameraX, cameraY, cameraZ, rainStrength, thunderStrength, biome, canRainAtCamera, canSeeSky, heightmapY);
        }
    }
}
