package com.mojang.blaze3d.vertex;
public final class VertexFormat {
    public enum Mode { TRIANGLES(4), LINES(1); public final int asGLMode; Mode(int value){asGLMode=value;} }
    public enum IndexType { SHORT, INT }
}
