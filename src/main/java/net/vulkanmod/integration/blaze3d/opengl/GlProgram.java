package net.vulkanmod.integration.blaze3d.opengl;

import java.util.Set;

public class GlProgram implements AutoCloseable {
    public static final Set<String> BUILT_IN_UNIFORMS = Set.of("Projection", "Lighting", "Fog", "Globals");
    public static final GlProgram INVALID_PROGRAM = new GlProgram();

    @Override
    public void close() {
    }
}


