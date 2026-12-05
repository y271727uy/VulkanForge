package net.vulkanmod.gpu.backend;

import net.vulkanmod.gpu.DynamicTransforms;
import net.vulkanmod.gpu.UniformValue;
import org.joml.Matrix4fc;

import java.util.Map;

/** Values resolved by the render pass for a single draw. */
public record DrawUniforms(Matrix4fc projection, DynamicTransforms transforms, Map<String, UniformValue> custom) {
}
