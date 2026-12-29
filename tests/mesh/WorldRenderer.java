package net.vulkanmod.render.chunk;

import net.minecraft.world.phys.Vec3;

public final class WorldRenderer {
    private static final WorldRenderer INSTANCE = new WorldRenderer();
    private final ChunkAreaManager manager = new ChunkAreaManager(8, 8, 0);

    public static WorldRenderer getInstance() { return INSTANCE; }
    public static Vec3 camera = Vec3.ZERO;
    public static Vec3 getCameraPos() { return camera; }
    public ChunkAreaManager getChunkAreaManager() { return manager; }
}
