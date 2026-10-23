package net.vulkanmod.internal.extension;

import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.vulkanmod.api.rendering.WorldRenderContext;

record ForgeWorldRenderContext(String stageId, float partialTick) implements WorldRenderContext {
    static ForgeWorldRenderContext from(RenderLevelStageEvent event) {
        return new ForgeWorldRenderContext(event.getStage().toString(), event.getPartialTick());
    }
}
