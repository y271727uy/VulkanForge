package net.vulkanmod.integration.create;

import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Explicit std430-compatible representation for the narrow Create batch
 * path. This is deliberately separate from the validated 88-byte push
 * payload: the matrix/color/light fields retain their offsets, while the
 * struct is rounded to a 16-byte stride for an array in an SSBO.
 */
public final class CreateInstanceData {
    public static final int OBJECT_TRANSFORM_OFFSET = 0;
    public static final int OBJECT_TRANSFORM_SIZE = 64;
    public static final int INSTANCE_COLOR_OFFSET = 64;
    public static final int INSTANCE_COLOR_SIZE = 16;
    public static final int INSTANCE_LIGHT_OFFSET = 80;
    public static final int INSTANCE_LIGHT_SIZE = 8;
    public static final int STRUCT_ALIGNMENT = 16;
    public static final int STRIDE = 96;

    private final Matrix4f objectTransform;
    private final float colorR;
    private final float colorG;
    private final float colorB;
    private final float colorA;
    private final int blockLight;
    private final int skyLight;

    public CreateInstanceData(Matrix4f objectTransform,
                              float colorR, float colorG, float colorB, float colorA,
                              int blockLight, int skyLight) {
        this.objectTransform = new Matrix4f(objectTransform);
        this.colorR = colorR;
        this.colorG = colorG;
        this.colorB = colorB;
        this.colorA = colorA;
        this.blockLight = blockLight;
        this.skyLight = skyLight;
    }

    public static CreateInstanceData from(DynamicObjectDrawData data) {
        return new CreateInstanceData(data.objectTransform(), data.colorR(), data.colorG(),
                data.colorB(), data.colorA(), DynamicObjectDrawData.blockLight(data.packedLight()),
                DynamicObjectDrawData.skyLight(data.packedLight()));
    }

    public static int stride() {
        return STRIDE;
    }

    public Matrix4f objectTransform() {
        return new Matrix4f(objectTransform);
    }

    public float colorR() {
        return colorR;
    }

    public float colorG() {
        return colorG;
    }

    public float colorB() {
        return colorB;
    }

    public float colorA() {
        return colorA;
    }

    public int blockLight() {
        return blockLight;
    }

    public int skyLight() {
        return skyLight;
    }

    /** Writes one record into caller-owned mapped storage at its current position. */
    public void writeTo(ByteBuffer target) {
        if (target == null || target.remaining() < STRIDE) {
            throw new IllegalArgumentException("Create instance record requires " + STRIDE + " bytes");
        }
        target.order(ByteOrder.nativeOrder());
        target.putFloat(objectTransform.m00()).putFloat(objectTransform.m01())
                .putFloat(objectTransform.m02()).putFloat(objectTransform.m03())
                .putFloat(objectTransform.m10()).putFloat(objectTransform.m11())
                .putFloat(objectTransform.m12()).putFloat(objectTransform.m13())
                .putFloat(objectTransform.m20()).putFloat(objectTransform.m21())
                .putFloat(objectTransform.m22()).putFloat(objectTransform.m23())
                .putFloat(objectTransform.m30()).putFloat(objectTransform.m31())
                .putFloat(objectTransform.m32()).putFloat(objectTransform.m33())
                .putFloat(colorR).putFloat(colorG).putFloat(colorB).putFloat(colorA)
                .putInt(blockLight).putInt(skyLight)
                .putLong(0L);
    }
}
