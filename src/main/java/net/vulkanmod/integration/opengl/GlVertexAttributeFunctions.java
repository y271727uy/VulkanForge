package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlVertexArray;
import net.vulkanmod.vulkan.VRenderSystem;

/** Scalar conveniences over context constants and the shared VAO query semantics. */
public final class GlVertexAttributeFunctions {
    private GlVertexAttributeFunctions() { }
    public static void normalizedBytes(int index,int x,int y,int z,int w) {
        VRenderSystem.getCompatState().vertexAttributes().setNormalized(index,
                GlVertexAttributeConstants.UNSIGNED_BYTE,x & 255,y & 255,z & 255,w & 255);
    }
    public static int integer(int index,int pname,int kind) {
        int[] output=new int[4];
        VkGlVertexArray.query(index,pname,kind,output);
        return output[0];
    }
}
