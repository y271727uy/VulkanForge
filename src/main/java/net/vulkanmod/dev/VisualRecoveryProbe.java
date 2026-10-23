package net.vulkanmod.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.WorldRenderer;

/** Development-only readiness gate for real-world Phase 7.6 captures. */
public final class VisualRecoveryProbe {
    private static int stableTicks;
    private static boolean announced;
    private static boolean sceneLocked;

    private VisualRecoveryProbe() {
    }

    public static void tick(Minecraft minecraft) {
        String target = System.getProperty("vulkanmod.devScreenCaptureTarget", "").trim();
        boolean cloudsTarget = "CLOUDS".equalsIgnoreCase(target);
        if (!Boolean.getBoolean("vulkanmod.devMode")
                || !Boolean.getBoolean("vulkanmod.devScreenCapture")
                || !("WORLD".equalsIgnoreCase(target) || cloudsTarget)) {
            return;
        }

        if (minecraft.level == null || minecraft.player == null || minecraft.screen != null
                || WorldRenderer.getInstance() == null
                || WorldRenderer.getLevel() != minecraft.level
                || WorldRenderer.getInstance().getSectionGrid() == null) {
            stableTicks = 0;
            return;
        }

        if (!sceneLocked) {
            sceneLocked = true;
            if (cloudsTarget) {
                minecraft.player.setPos(0.5D, 204.0D, 13.5D);
                minecraft.player.setYRot(180.0F);
                minecraft.player.setXRot(18.0F);
            }
            minecraft.level.setDayTime(6000L);
            minecraft.level.setRainLevel(0.0F);
            minecraft.level.setThunderLevel(0.0F);
            MinecraftServer server = minecraft.getSingleplayerServer();
            if (server != null) {
                server.execute(() -> {
                    ServerLevel level = server.getLevel(minecraft.level.dimension());
                    if (level != null) {
                        if (cloudsTarget) {
                            net.minecraft.server.level.ServerPlayer serverPlayer = server.getPlayerList()
                                    .getPlayer(minecraft.player.getUUID());
                            if (serverPlayer != null) {
                                serverPlayer.teleportTo(level, 0.5D, 204.0D, 13.5D, 180.0F, 18.0F);
                            }
                        }
                        level.setDayTime(6000L);
                        level.setWeatherParameters(600000, 0, false, false);
                        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                    }
                });
            }
            Initializer.LOGGER.info("VULKANMOD_VISUAL_RECOVERY_SCENE_LOCK target={} time=6000 weather=clear cameraLocked={}",
                    target, cloudsTarget);
        }

        stableTicks++;
        int requiredTicks = Integer.getInteger("vulkanmod.devScreenCaptureStableTicks", 30);
        if (!announced && stableTicks >= requiredTicks) {
            announced = true;
            System.setProperty("vulkanmod.devScreenCaptureReady", "true");
            Initializer.LOGGER.info("VULKANMOD_VISUAL_RECOVERY_CAPTURE_READY target={} stableTicks={} sectionGrid=true",
                    target, stableTicks);
        }
    }
}
