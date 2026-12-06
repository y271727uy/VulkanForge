package net.vulkanmod.integration.minecraft.client.renderer.state;

import net.vulkanmod.integration.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public class LevelRenderState {
    public final CameraRenderState cameraRenderState = new CameraRenderState();
    public final List<BlockEntityRenderState> blockEntityRenderStates = new ArrayList<>();

    public static class CameraRenderState {
        public Vec3 pos = Vec3.ZERO;
    }
}
