package net.vulkanmod.api.render;

import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * Read-only camera snapshot in Minecraft world coordinates.
 * Matrix and quaternion accessors return copies.
 */
public final class CameraInfo {
    private final double x;
    private final double y;
    private final double z;
    private final float xRotation;
    private final float yRotation;
    private final Quaternionf rotation;
    private final Matrix4f viewMatrix;
    private final Matrix4f projectionMatrix;

    public CameraInfo(double x, double y, double z, float xRotation, float yRotation,
                      Quaternionf rotation, Matrix4f viewMatrix, Matrix4f projectionMatrix) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.xRotation = xRotation;
        this.yRotation = yRotation;
        this.rotation = new Quaternionf(rotation);
        this.viewMatrix = new Matrix4f(viewMatrix);
        this.projectionMatrix = new Matrix4f(projectionMatrix);
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public float xRotation() {
        return xRotation;
    }

    public float yRotation() {
        return yRotation;
    }

    public Quaternionf rotation() {
        return new Quaternionf(rotation);
    }

    public Matrix4f viewMatrix() {
        return new Matrix4f(viewMatrix);
    }

    public Matrix4f projectionMatrix() {
        return new Matrix4f(projectionMatrix);
    }
}
