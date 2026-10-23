package net.vulkanmod.internal.extension;

import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.render.RenderEvent;
import net.vulkanmod.api.render.RenderStage;
import net.vulkanmod.api.rendering.RenderAccess;
import net.vulkanmod.vulkan.Renderer;

import java.util.function.Consumer;

final class RenderAccessImpl implements RenderAccess {
    private final RenderHooksImpl hooks;

    RenderAccessImpl(RenderHooksImpl hooks) {
        this.hooks = hooks;
    }

    @Override
    public boolean isAvailable() {
        return Renderer.getInstance() != null;
    }

    @Override
    public EventSubscription registerStage(RenderStage stage, Consumer<RenderEvent> callback) {
        return hooks.registerStage(stage, callback);
    }

    @Override
    public boolean isStageSupported(RenderStage stage) {
        return hooks.isStageSupported(stage);
    }
}
