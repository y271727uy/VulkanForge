package net.vulkanmod.integration.minecraft.client.renderer.feature;

import com.mojang.blaze3d.vertex.PoseStack;

public class ModelFeatureRenderer {
    public record CrumblingOverlay(int progress, PoseStack.Pose pose) {
    }
}
