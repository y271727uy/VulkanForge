package net.vulkanmod.internal.extension;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.vulkanmod.api.render.CameraInfo;
import net.vulkanmod.api.render.EntityInfo;
import net.vulkanmod.api.render.FrameContext;
import net.vulkanmod.api.render.RenderCapabilities;
import net.vulkanmod.api.render.RenderContext;
import net.vulkanmod.api.render.RenderEvent;
import net.vulkanmod.api.render.RenderPassType;
import net.vulkanmod.api.render.RenderStage;
import net.vulkanmod.api.render.RenderTarget;
import net.vulkanmod.api.render.RenderTargetInfo;
import net.vulkanmod.api.render.WindowSize;
import net.vulkanmod.api.render.WorldInfo;
import org.joml.Matrix4f;

import java.util.Optional;
import java.util.UUID;

final class ForgeRenderEventFactory {
    private ForgeRenderEventFactory() {
    }

    static RenderEvent fromLevel(RenderLevelStageEvent event, long frameNumber) {
        RenderStage stage = mapLevelStage(event.getStage());
        if (stage == null) {
            return null;
        }

        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = event.getCamera();
        CameraInfo cameraInfo = new CameraInfo(
                camera.getPosition().x,
                camera.getPosition().y,
                camera.getPosition().z,
                camera.getXRot(),
                camera.getYRot(),
                camera.rotation(),
                new Matrix4f(event.getPoseStack().last().pose()),
                new Matrix4f(event.getProjectionMatrix()));
        FrameContext frame = frameContext(minecraft, frameNumber, event.getPartialTick(),
                Optional.of(cameraInfo));
        return event(stage, passType(stage), frame, true);
    }

    static RenderEvent fromGui(RenderGuiEvent event, RenderStage stage, long frameNumber) {
        Minecraft minecraft = Minecraft.getInstance();
        FrameContext frame = frameContext(minecraft, frameNumber, event.getPartialTick(), Optional.empty());
        return event(stage, passType(stage), frame, false);
    }

    static RenderEvent fromFinalComposite(long frameNumber, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        FrameContext frame = frameContext(minecraft, frameNumber, partialTick, Optional.empty());
        return event(RenderStage.FINAL_COMPOSITE, RenderPassType.COMPOSITE, frame, false);
    }

    private static RenderEvent event(RenderStage stage, RenderPassType passType,
                                     FrameContext frame, boolean hasCameraMatrices) {
        RenderTarget target = new MainRenderTarget(frame.windowSize());
        RenderCapabilities capabilities = new ForgeRenderCapabilities(
                stage, hasCameraMatrices, frame.world().isPresent(), true);
        RenderContext context = new RenderContext(frame, stage, passType, target, capabilities);
        return new RenderEvent(context);
    }

    private static FrameContext frameContext(Minecraft minecraft, long frameNumber, float partialTick,
                                              Optional<CameraInfo> camera) {
        WindowSize windowSize = new WindowSize(
                minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight());
        ClientLevel level = minecraft.level;
        Optional<WorldInfo> world = level == null
                ? Optional.empty()
                : Optional.of(new ForgeWorldInfo(
                        level.dimension().location().toString(), level.getGameTime()));
        Optional<EntityInfo> player = minecraft.player == null
                ? Optional.empty()
                : Optional.of(ForgeEntityInfo.from(minecraft.player));
        return new ForgeFrameContext(frameNumber, partialTick, camera, windowSize, world, player);
    }

    static boolean supportsStage(RenderStage stage) {
        return switch (stage) {
            case BEFORE_WORLD, AFTER_WORLD, BEFORE_PARTICLES, AFTER_PARTICLES,
                    BEFORE_UI, AFTER_UI, FINAL_COMPOSITE -> true;
        };
    }

    static RenderStage mapLevelStage(RenderLevelStageEvent.Stage stage) {
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            return mapLevelStageName("AFTER_SKY");
        }
        if (stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return mapLevelStageName("AFTER_TRANSLUCENT_BLOCKS");
        }
        if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return mapLevelStageName("AFTER_PARTICLES");
        }
        if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return mapLevelStageName("AFTER_LEVEL");
        }
        return null;
    }

    static RenderStage mapLevelStageName(String stageName) {
        if ("AFTER_SKY".equals(stageName)) {
            return RenderStage.BEFORE_WORLD;
        }
        if ("AFTER_TRANSLUCENT_BLOCKS".equals(stageName)) {
            return RenderStage.BEFORE_PARTICLES;
        }
        if ("AFTER_PARTICLES".equals(stageName)) {
            return RenderStage.AFTER_PARTICLES;
        }
        if ("AFTER_LEVEL".equals(stageName)) {
            return RenderStage.AFTER_WORLD;
        }
        return null;
    }

    private static RenderPassType passType(RenderStage stage) {
        return switch (stage) {
            case BEFORE_PARTICLES, AFTER_PARTICLES -> RenderPassType.PARTICLES;
            case BEFORE_UI, AFTER_UI -> RenderPassType.UI;
            case FINAL_COMPOSITE -> RenderPassType.COMPOSITE;
            case BEFORE_WORLD, AFTER_WORLD -> RenderPassType.WORLD;
        };
    }

    private record ForgeFrameContext(
            long frameNumber,
            float partialTick,
            Optional<CameraInfo> camera,
            WindowSize windowSize,
            Optional<WorldInfo> world,
            Optional<EntityInfo> player) implements FrameContext {
    }

    private record ForgeWorldInfo(String dimensionId, long gameTime) implements WorldInfo {
    }

    private record ForgeEntityInfo(
            UUID id, String typeId, double x, double y, double z, boolean alive) implements EntityInfo {
        private static ForgeEntityInfo from(Entity entity) {
            ResourceLocation type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                    .getKey(entity.getType());
            return new ForgeEntityInfo(entity.getUUID(), type == null ? "unknown" : type.toString(),
                    entity.getX(), entity.getY(), entity.getZ(), entity.isAlive());
        }
    }

    private record MainRenderTarget(WindowSize windowSize) implements RenderTarget {
        @Override
        public String id() {
            return "main";
        }

        @Override
        public RenderTargetInfo info() {
            return new RenderTargetInfo(windowSize.width(), windowSize.height(), "unknown", 1);
        }
    }

    private record ForgeRenderCapabilities(
            RenderStage currentStage,
            boolean cameraMatrices,
            boolean worldInfo,
            boolean renderTargetInfo) implements RenderCapabilities {
        @Override
        public boolean supportsStage(RenderStage stage) {
            return stage == currentStage;
        }

        @Override
        public boolean hasCameraMatrices() {
            return cameraMatrices;
        }

        @Override
        public boolean hasWorldInfo() {
            return worldInfo;
        }

        @Override
        public boolean hasRenderTargetInfo() {
            return renderTargetInfo;
        }
    }
}
