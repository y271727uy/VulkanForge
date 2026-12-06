package net.vulkanmod.integration.create;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Exact Create 6.0.8/Catnip 1.0.91 proof adapter for the cached shaded SBB
 * representation.  Create owns the model cache; this adapter only separates
 * immutable TemplateMesh extraction from per-draw state extraction.
 */
final class CreateRawGeometryAccess {
    private static final int TEMPLATE_STRIDE = 9;
    private static final int BLOCK_STRIDE = 32;

    private final Class<?> shadedSbbClass;
    private final Field templateField;
    private final Field shadeSwapVerticesField;
    private final Field templateDataField;
    private final Method vertexCountMethod;
    private final Method transformsMethod;
    private final Method resetMethod;
    private final Field redField;
    private final Field greenField;
    private final Field blueField;
    private final Field alphaField;
    private final Field disableDiffuseField;
    private final Field hasCustomLightField;
    private final Field packedLightField;
    private final Field useLevelLightField;
    private final Field spriteShiftFuncField;
    private final ThreadLocal<ByteBuffer> transientBytes = new ThreadLocal<>();

    private CreateRawGeometryAccess(Class<?> shadedSbbClass,
                                    Field templateField, Field shadeSwapVerticesField,
                                    Field templateDataField, Method vertexCountMethod,
                                    Method transformsMethod, Method resetMethod,
                                    Field redField, Field greenField, Field blueField, Field alphaField,
                                    Field disableDiffuseField, Field hasCustomLightField, Field packedLightField,
                                    Field useLevelLightField, Field spriteShiftFuncField) {
        this.shadedSbbClass = shadedSbbClass;
        this.templateField = templateField;
        this.shadeSwapVerticesField = shadeSwapVerticesField;
        this.templateDataField = templateDataField;
        this.vertexCountMethod = vertexCountMethod;
        this.transformsMethod = transformsMethod;
        this.resetMethod = resetMethod;
        this.redField = redField;
        this.greenField = greenField;
        this.blueField = blueField;
        this.alphaField = alphaField;
        this.disableDiffuseField = disableDiffuseField;
        this.hasCustomLightField = hasCustomLightField;
        this.packedLightField = packedLightField;
        this.useLevelLightField = useLevelLightField;
        this.spriteShiftFuncField = spriteShiftFuncField;
    }

    static CreateRawGeometryAccess create() throws ReflectiveOperationException {
        ClassLoader loader = CreateRawGeometryAccess.class.getClassLoader();
        Class<?> sbb = Class.forName("net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer", false, loader);
        Class<?> template = Class.forName("net.createmod.catnip.render.TemplateMesh", false, loader);

        return new CreateRawGeometryAccess(
                sbb,
                field(sbb, "template"),
                field(sbb, "shadeSwapVertices"),
                field(template, "data"),
                template.getMethod("vertexCount"),
                sbb.getMethod("getTransforms"),
                sbb.getMethod("reset"),
                field(sbb, "r"), field(sbb, "g"), field(sbb, "b"), field(sbb, "a"),
                field(sbb, "disableDiffuse"), field(sbb, "hasCustomLight"), field(sbb, "packedLight"),
                field(sbb, "useLevelLight"), field(sbb, "spriteShiftFunc"));
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    boolean supports(Object superBuffer) {
        return superBuffer != null && shadedSbbClass.isInstance(superBuffer);
    }

    GeometrySnapshot snapshotGeometry(Object superBuffer) throws ReflectiveOperationException {
        if (!supports(superBuffer) || !supportsStaticState(superBuffer)) {
            return null;
        }

        Object template = templateField.get(superBuffer);
        int[] data = (int[]) templateDataField.get(template);
        int vertexCount = (Integer) vertexCountMethod.invoke(template);
        if (vertexCount <= 0 || data.length < vertexCount * TEMPLATE_STRIDE) {
            return null;
        }

        int[] shadeSwapVertices = (int[]) shadeSwapVerticesField.get(superBuffer);
        ByteBuffer bytes = transientBuffer(vertexCount * BLOCK_STRIDE);
        bytes.clear();
        bytes.limit(vertexCount * BLOCK_STRIDE);

        long packingStart = System.nanoTime();
        boolean shaded = true;
        int shadeIndex = 0;
        int nextShadeSwapVertex = shadeIndex < shadeSwapVertices.length ? shadeSwapVertices[shadeIndex] : -1;
        for (int vertex = 0; vertex < vertexCount; vertex++) {
            if (vertex == nextShadeSwapVertex) {
                shaded = !shaded;
                shadeIndex++;
                nextShadeSwapVertex = shadeIndex < shadeSwapVertices.length
                        ? shadeSwapVertices[shadeIndex] : -1;
            }

            int source = vertex * TEMPLATE_STRIDE;
            bytes.putFloat(Float.intBitsToFloat(data[source]));
            bytes.putFloat(Float.intBitsToFloat(data[source + 1]));
            bytes.putFloat(Float.intBitsToFloat(data[source + 2]));
            bytes.putInt(data[source + 3]);
            bytes.putFloat(Float.intBitsToFloat(data[source + 4]));
            bytes.putFloat(Float.intBitsToFloat(data[source + 5]));
            bytes.putInt(data[source + 7]);
            // BLOCK's fourth normal byte is unused by the stock shader.  It
            // carries Catnip's per-face shade state for this proof shader.
            bytes.putInt((data[source + 8] & 0x00FFFFFF) | (shaded ? 0x7F000000 : 0));
        }
        bytes.flip();
        return new GeometrySnapshot(bytes, vertexCount, template,
                System.nanoTime() - packingStart);
    }

    GeometryReference geometryReference(Object superBuffer) throws ReflectiveOperationException {
        if (!supports(superBuffer) || !supportsStaticState(superBuffer)) {
            return null;
        }
        Object template = templateField.get(superBuffer);
        int vertexCount = (Integer) vertexCountMethod.invoke(template);
        int[] data = (int[]) templateDataField.get(template);
        if (vertexCount <= 0 || data.length < vertexCount * TEMPLATE_STRIDE) {
            return null;
        }
        return new GeometryReference(template, vertexCount);
    }

    DynamicState snapshotDynamicState(Object superBuffer, PoseStack inputPose)
            throws ReflectiveOperationException {
        if (!supports(superBuffer) || !supportsStaticState(superBuffer) || inputPose == null) {
            return null;
        }

        PoseStack transforms = (PoseStack) transformsMethod.invoke(superBuffer);
        Matrix4f objectTransform = new Matrix4f(inputPose.last().pose()).mul(transforms.last().pose());
        boolean customLight = Boolean.TRUE.equals(hasCustomLightField.get(superBuffer));
        int packedLight = customLight ? (Integer) packedLightField.get(superBuffer) : 0;
        return new DynamicState(objectTransform,
                (Float) redField.get(superBuffer), (Float) greenField.get(superBuffer),
                (Float) blueField.get(superBuffer), (Float) alphaField.get(superBuffer),
                packedLight, !Boolean.TRUE.equals(disableDiffuseField.get(superBuffer)));
    }

    Snapshot snapshot(Object superBuffer, PoseStack inputPose) throws ReflectiveOperationException {
        GeometrySnapshot geometry = snapshotGeometry(superBuffer);
        DynamicState dynamic = snapshotDynamicState(superBuffer, inputPose);
        if (geometry == null || dynamic == null) {
            return null;
        }
        return new Snapshot(geometry.bytes(), geometry.vertexCount(), geometry.geometryIdentity(),
                dynamic.objectTransform(), dynamic.colorR(), dynamic.colorG(), dynamic.colorB(),
                dynamic.colorA(), dynamic.packedLight(), dynamic.diffuseEnabled(), geometry.packingNanos());
    }

    private boolean supportsStaticState(Object superBuffer) throws ReflectiveOperationException {
        return !Boolean.TRUE.equals(disableDiffuseField.get(superBuffer))
                && !Boolean.TRUE.equals(useLevelLightField.get(superBuffer))
                && spriteShiftFuncField.get(superBuffer) == null;
    }

    void reset(Object superBuffer) throws ReflectiveOperationException {
        if (supports(superBuffer)) {
            resetMethod.invoke(superBuffer);
        }
    }

    private ByteBuffer transientBuffer(int required) {
        ByteBuffer buffer = transientBytes.get();
        if (buffer == null || buffer.capacity() < required) {
            buffer = ByteBuffer.allocateDirect(required).order(ByteOrder.nativeOrder());
            transientBytes.set(buffer);
        }
        return buffer;
    }

    record Snapshot(ByteBuffer bytes, int vertexCount, Object geometryIdentity,
                    Matrix4f objectTransform,
                    float colorR, float colorG, float colorB, float colorA,
                    int packedLight, boolean diffuseEnabled, long packingNanos) {
        int byteCount() {
            return bytes.remaining();
        }
    }

    record GeometrySnapshot(ByteBuffer bytes, int vertexCount, Object geometryIdentity,
                            long packingNanos) {
        int byteCount() {
            return bytes.remaining();
        }
    }

    record GeometryReference(Object geometryIdentity, int vertexCount) {
    }

    record DynamicState(Matrix4f objectTransform,
                        float colorR, float colorG, float colorB, float colorA,
                        int packedLight, boolean diffuseEnabled) {
    }
}
