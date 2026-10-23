package net.vulkanmod.render.vertex;

import org.joml.Matrix3f;
import org.joml.Vector3f;

public final class BakedQuadUtil {
    private BakedQuadUtil() {
    }

    public static int applyBakedLighting(int light, int bakedUv2) {
        int block = light & 0xFFFF;
        int sky = (light >>> 16) & 0xFFFF;
        int bakedBlock = bakedUv2 & 0xFFFF;
        int bakedSky = (bakedUv2 >>> 16) & 0xFFFF;
        return Math.max(block, bakedBlock) | (Math.max(sky, bakedSky) << 16);
    }

    public static Vector3f applyBakedNormal(Vector3f fallbackNormal, int packedNormal, Matrix3f normalPose) {
        byte x = (byte) (packedNormal & 0xFF);
        byte y = (byte) ((packedNormal >>> 8) & 0xFF);
        byte z = (byte) ((packedNormal >>> 16) & 0xFF);

        if (x == 0 && y == 0 && z == 0) {
            return fallbackNormal;
        }

        Vector3f normal = new Vector3f(x / 127.0f, y / 127.0f, z / 127.0f);
        normal.mul(normalPose);
        return normal;
    }
}
