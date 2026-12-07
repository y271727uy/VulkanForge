package org.lwjgl.opengl;
/** Records like the program-runtime stub so strict-service assertions cover getCapabilities too. */
public final class GL {
    public static final GLCapabilities CURRENT = new GLCapabilities();
    public static GLCapabilities getCapabilities() {
        net.vulkanmod.integration.opengl.GlProgramRuntime.lastFunction = "getCapabilities";
        net.vulkanmod.integration.opengl.GlProgramRuntime.lastArgs = new Object[0];
        if (net.vulkanmod.integration.opengl.GlProgramRuntime.failure != null) throw net.vulkanmod.integration.opengl.GlProgramRuntime.failure;
        if (net.vulkanmod.integration.opengl.GlProgramRuntime.linkageFailure != null) throw net.vulkanmod.integration.opengl.GlProgramRuntime.linkageFailure;
        return CURRENT;
    }
}
