package net.vulkanmod.gpu.blaze3d.backend;

import net.vulkanmod.gpu.blaze3d.systems.DynamicTransforms;
import net.vulkanmod.gpu.blaze3d.shaders.UniformValue;
import org.joml.Matrix4fc;

import java.util.Map;

/**
 * Values resolved by the render pass for a single draw.
 *
 * @param storageBuffers buffers for the pipeline's storage blocks, in declaration order
 */
public record DrawUniforms(Matrix4fc projection, DynamicTransforms transforms, Map<String, UniformValue> custom,
                           java.util.List<net.vulkanmod.gpu.blaze3d.buffers.GpuBuffer> storageBuffers) {
}
