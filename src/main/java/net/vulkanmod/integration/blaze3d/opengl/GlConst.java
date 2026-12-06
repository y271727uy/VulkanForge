package net.vulkanmod.integration.blaze3d.opengl;

import net.vulkanmod.integration.blaze3d.pipeline.BlendFunction;
import net.vulkanmod.integration.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.NativeImage;
import net.vulkanmod.integration.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

public final class GlConst {
    private GlConst() {
    }

    public static int toGl(Object value) {
        if (value instanceof ShaderType shaderType) {
            return shaderType == ShaderType.VERTEX ? GL20.GL_VERTEX_SHADER : GL20.GL_FRAGMENT_SHADER;
        }

        if (value instanceof DepthTestFunction depthTestFunction) {
            return switch (depthTestFunction) {
                case NO_DEPTH_TEST -> GL11.GL_ALWAYS;
                case EQUAL_DEPTH_TEST -> GL11.GL_EQUAL;
                case LESS_DEPTH_TEST -> GL11.GL_LESS;
                case LEQUAL_DEPTH_TEST -> GL11.GL_LEQUAL;
                case GREATER_DEPTH_TEST -> GL11.GL_GREATER;
            };
        }

        if (value instanceof BlendFunction.SourceFactor sourceFactor) {
            return switch (sourceFactor) {
                case ZERO -> GL11.GL_ZERO;
                case ONE -> GL11.GL_ONE;
                case SRC_ALPHA -> GL11.GL_SRC_ALPHA;
            };
        }

        if (value instanceof BlendFunction.DestFactor destFactor) {
            return switch (destFactor) {
                case ZERO -> GL11.GL_ZERO;
                case ONE -> GL11.GL_ONE;
                case ONE_MINUS_SRC_ALPHA -> GL11.GL_ONE_MINUS_SRC_ALPHA;
            };
        }

        if (value instanceof NativeImage.Format) {
            return GL11.GL_RGBA;
        }

        if (value instanceof VertexFormat.Mode mode) {
            return switch (mode) {
                case TRIANGLES -> GL11.GL_TRIANGLES;
                case TRIANGLE_STRIP -> GL11.GL_TRIANGLE_STRIP;
                case TRIANGLE_FAN -> GL11.GL_TRIANGLE_FAN;
                case QUADS -> GL11.GL_TRIANGLES;
                case LINES -> GL11.GL_LINES;
                case LINE_STRIP, DEBUG_LINE_STRIP -> GL11.GL_LINE_STRIP;
                case DEBUG_LINES -> GL11.GL_LINES;
            };
        }

        return 0;
    }
}



