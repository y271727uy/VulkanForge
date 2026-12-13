package net.vulkanmod.api.gpu.shader;

import org.jetbrains.annotations.ApiStatus;

/** Types supported by the custom GLSL pipeline interface. */
@ApiStatus.Experimental
public enum UniformType {
    FLOAT, INT, VEC2, VEC3, VEC4, MAT4
}
