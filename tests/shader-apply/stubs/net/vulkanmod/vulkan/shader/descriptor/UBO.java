package net.vulkanmod.vulkan.shader.descriptor;
public class UBO {
    public final java.util.List<net.vulkanmod.vulkan.shader.layout.Uniform> uniforms;
    public UBO(net.vulkanmod.vulkan.shader.layout.Uniform... uniforms) { this.uniforms=java.util.Arrays.asList(uniforms); }
    public java.util.List<net.vulkanmod.vulkan.shader.layout.Uniform> getUniforms() { return uniforms; }
}
