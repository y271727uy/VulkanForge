package net.vulkanmod.integration.create;

import net.minecraft.client.renderer.LightTexture;
import net.vulkanmod.dev.CreateFallbackPerfProbe;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Internal Create proof-contract payload.  The offsets are produced by the
 * same scalar alignment rules used by the VulkanMod push-constant layout
 * builder: four-byte words, with vec2 aligned to two words and vec4/mat4
 * aligned to four words.
 *
 */
public final class DynamicObjectDrawData {
    public static final int OBJECT_TRANSFORM_OFFSET = 0;
    public static final int OBJECT_TRANSFORM_SIZE = 64;
    public static final int INSTANCE_COLOR_OFFSET = 64;
    public static final int INSTANCE_COLOR_SIZE = 16;
    public static final int INSTANCE_LIGHT_OFFSET = 80;
    public static final int INSTANCE_LIGHT_SIZE = 8;
    public static final int CONTRACT_SIZE = 88;

    private final Matrix4f objectTransform;
    private final float colorR;
    private final float colorG;
    private final float colorB;
    private final float colorA;
    private final int packedLight;
    public DynamicObjectDrawData(Matrix4f objectTransform,
                                 float colorR, float colorG, float colorB, float colorA,
                                 int packedLight) {
        this.objectTransform = new Matrix4f(objectTransform);
        this.colorR = colorR;
        this.colorG = colorG;
        this.colorB = colorB;
        this.colorA = colorA;
        this.packedLight = packedLight;
    }

    public static int contractSize() {
        return CONTRACT_SIZE;
    }

    public static int blockLight(int packedLight) {
        // DefaultVertexFormat.UV2 stores the packed light as two 16-bit
        // coordinates. The stock shader extracts the light nibble from bit
        // four, so preserve the exact VertexConsumer.uv2 representation.
        return LightTexture.block(packedLight) << 4;
    }

    public static int skyLight(int packedLight) {
        return LightTexture.sky(packedLight) << 4;
    }

    /** Returns a defensive copy for alternate GPU storage serializers. */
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

    public int packedLight() {
        return packedLight;
    }

    private static final ThreadLocal<ByteBuffer> THREAD_LOCAL_PAYLOAD = ThreadLocal.withInitial(() -> {
        CreateFallbackPerfProbe.pushPayloadBufferAllocation();
        return ByteBuffer.allocateDirect(CONTRACT_SIZE).order(ByteOrder.nativeOrder());
    });

    /**
     * Serializes into caller-owned storage. The caller may provide heap or
     * direct storage; pushConstantsExplicit performs the direct-buffer check
     * at the Vulkan boundary. The returned view is normalized for that API.
     */
    public ByteBuffer writeTo(ByteBuffer target) {
        if (target == null || target.capacity() < CONTRACT_SIZE) {
            throw new IllegalArgumentException("dynamic object payload requires " + CONTRACT_SIZE + " bytes");
        }
        target.order(ByteOrder.nativeOrder());
        target.clear();
        // Write the column-major JOML layout explicitly. Matrix4f.get uses
        // Unsafe for its fast path and is not safe for caller-owned heap
        // buffers; explicit puts keep this serializer valid for both heap and
        // direct test targets.
        target.putFloat(objectTransform.m00()).putFloat(objectTransform.m01())
                .putFloat(objectTransform.m02()).putFloat(objectTransform.m03())
                .putFloat(objectTransform.m10()).putFloat(objectTransform.m11())
                .putFloat(objectTransform.m12()).putFloat(objectTransform.m13())
                .putFloat(objectTransform.m20()).putFloat(objectTransform.m21())
                .putFloat(objectTransform.m22()).putFloat(objectTransform.m23())
                .putFloat(objectTransform.m30()).putFloat(objectTransform.m31())
                .putFloat(objectTransform.m32()).putFloat(objectTransform.m33());
        target.position(OBJECT_TRANSFORM_SIZE);
        target.putFloat(colorR).putFloat(colorG).putFloat(colorB).putFloat(colorA);
        target.putInt(blockLight(packedLight)).putInt(skyLight(packedLight));
        target.limit(CONTRACT_SIZE).position(0);
        CreateFallbackPerfProbe.pushPayloadWrite();
        return target;
    }

    /** Returns a bounded render-thread temporary for the push-constant call. */
    public ByteBuffer writeToThreadLocal() {
        return writeTo(THREAD_LOCAL_PAYLOAD.get());
    }
}
