package net.vulkanmod.api.gpu.shader;

import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix4fc;

import java.nio.ByteBuffer;

/** A snapshot of a single pass uniform value. */
@ApiStatus.Experimental
public final class UniformValue {
    private final UniformType type;
    private final float[] floats;
    private final int integer;

    private UniformValue(UniformType type, float[] floats, int integer) {
        this.type = type;
        this.floats = floats;
        this.integer = integer;
    }

    public static UniformValue of(float... values) {
        UniformType type = switch (values.length) {
            case 1 -> UniformType.FLOAT;
            case 2 -> UniformType.VEC2;
            case 3 -> UniformType.VEC3;
            case 4 -> UniformType.VEC4;
            case 16 -> UniformType.MAT4;
            default -> throw new IllegalArgumentException("Expected 1, 2, 3, 4 or 16 floats, got " + values.length);
        };
        return new UniformValue(type, values.clone(), 0);
    }

    public static UniformValue of(int value) {
        return new UniformValue(UniformType.INT, null, value);
    }

    public static UniformValue of(Matrix4fc matrix) {
        return new UniformValue(UniformType.MAT4, matrix.get(new float[16]), 0);
    }

    public UniformType type() {
        return this.type;
    }

    public float component(int index) {
        return this.floats[index];
    }

    public int integer() {
        return this.integer;
    }

    public void writeTo(ByteBuffer buffer) {
        if (this.type == UniformType.INT) {
            buffer.putInt(0, this.integer);
            return;
        }
        buffer.asFloatBuffer().put(this.floats);
    }
}
