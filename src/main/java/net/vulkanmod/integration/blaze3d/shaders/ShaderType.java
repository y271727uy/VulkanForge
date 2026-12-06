package net.vulkanmod.integration.blaze3d.shaders;

public enum ShaderType {
    VERTEX("vertex"),
    FRAGMENT("fragment");

    private final String name;

    ShaderType(String name) {
        this.name = name;
    }

    public String getName() {
        return this.name;
    }
}


