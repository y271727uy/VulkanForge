package net.vulkanmod.gpu.blaze3d.vulkan;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.gpu.blaze3d.systems.RenderPass;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.util.MappedBuffer;

/** Read-only bridge from VulkanMod's world lighting/fog mirrors to explicit GPU API draw uniforms. */
public final class VulkanWorldUniforms {
    private VulkanWorldUniforms() {
    }

    /**
     * Captures values, not mutable buffers. World draws must retain world fog even if an earlier GUI scope left
     * its marker set; unlike legacy uniform suppliers this bridge deliberately does not inspect that marker.
     * Matrices and ColorModulator remain the render pass's projection and transforms, supplied through its
     * ordinary defaults rather than captured or overridden here.
     */
    public static Snapshot capture() {
        MappedBuffer light0 = VRenderSystem.lightDirection0;
        MappedBuffer light1 = VRenderSystem.lightDirection1;
        MappedBuffer fogColor = VRenderSystem.getShaderFogColor();
        var fog = VRenderSystem.getFogData();
        return new Snapshot(
                light0.getFloat(0), light0.getFloat(4), light0.getFloat(8),
                light1.getFloat(0), light1.getFloat(4), light1.getFloat(8),
                fog != null ? fog.renderDistanceStart : RenderSystem.getShaderFogStart(),
                fog != null ? fog.renderDistanceEnd : RenderSystem.getShaderFogEnd(),
                fogColor.getFloat(0), fogColor.getFloat(4), fogColor.getFloat(8), fogColor.getFloat(12));
    }

    public record Snapshot(float light0X, float light0Y, float light0Z,
                           float light1X, float light1Y, float light1Z,
                           float fogStart, float fogEnd,
                           float fogR, float fogG, float fogB, float fogA) {
        /** Writes only pass-local overrides; no RenderSystem/VRenderSystem state is modified. */
        public void apply(RenderPass pass) {
            pass.setUniform("Light0_Direction", light0X, light0Y, light0Z);
            pass.setUniform("Light1_Direction", light1X, light1Y, light1Z);
            pass.setUniform("FogStart", fogStart);
            pass.setUniform("FogEnd", fogEnd);
            pass.setUniform("FogColor", fogR, fogG, fogB, fogA);
        }
    }
}
