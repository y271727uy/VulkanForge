package net.vulkanmod.integration.frapi.api.client.render.fluid.v1;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

import java.util.IdentityHashMap;
import java.util.Map;

public final class FluidRenderHandlerRegistry {
    public static final FluidRenderHandlerRegistry INSTANCE = new FluidRenderHandlerRegistry();

    private final Map<Fluid, FluidRenderHandler> handlers = new IdentityHashMap<>();

    private FluidRenderHandlerRegistry() {
    }

    public FluidRenderHandler get(Fluid fluid) {
        return handlers.get(fluid);
    }

    public void register(Fluid fluid, FluidRenderHandler handler) {
        handlers.put(fluid, handler);
    }

    public boolean isBlockTransparent(Block block) {
        return !block.defaultBlockState().canOcclude();
    }
}
