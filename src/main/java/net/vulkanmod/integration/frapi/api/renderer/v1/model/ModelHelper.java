package net.vulkanmod.integration.frapi.api.renderer.v1.model;

import net.minecraft.core.Direction;

public final class ModelHelper {
    public static final int NULL_FACE_ID = 6;

    private ModelHelper() {
    }

    public static Direction faceFromIndex(int index) {
        return index >= 0 && index < 6 ? Direction.from3DDataValue(index) : null;
    }

    public static int toFaceIndex(Direction face) {
        return face == null ? NULL_FACE_ID : face.get3DDataValue();
    }
}
