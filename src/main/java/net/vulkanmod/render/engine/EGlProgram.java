package net.vulkanmod.render.engine;

import com.google.common.collect.Sets;
import net.vulkanmod.integration.blaze3d.opengl.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.integration.blaze3d.textures.TextureFormat;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.descriptor.UBO;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class EGlProgram {
    public static Set<String> BUILT_IN_UNIFORMS = Sets.<String>newHashSet("Projection", "Lighting", "Fog", "Globals");
    public static EGlProgram INVALID_PROGRAM = new EGlProgram(-1, "invalid");
    private final Map<String, Uniform> uniformsByName = new HashMap<>();
    private final int programId;
    private final String debugLabel;

    public EGlProgram(int i, String string) {
        this.programId = i;
        this.debugLabel = string;
    }

    public void setupUniforms(Pipeline pipeline, List<?> uniformDescriptions, List<String> samplers) {
        int i = 0;

        for (Object uniformDescription : uniformDescriptions) {
            String name = invokeString(uniformDescription, "name");
            String typeName = invokeString(invoke(uniformDescription, "type"), "name");
            Object textureFormat = invoke(uniformDescription, "textureFormat");

            Uniform uniform = switch (typeName) {
                case "UNIFORM_BUFFER" -> {
                    UBO ubo = pipeline.getUBO(name);

                    if (ubo == null) {
                        yield null;
                    }

                    int binding = ubo.binding;
                    yield new Uniform.Ubo(binding);
                }
                case "TEXEL_BUFFER" -> {
                    int binding = i++;
                    yield new Uniform.Utb(binding, 0, (TextureFormat) Objects.requireNonNull(textureFormat));
                }
                default -> null;
            };

            this.uniformsByName.put(name, uniform);
        }

        for (String samplerName : samplers) {
            var imageDescriptor = pipeline.getImageDescriptor(samplerName);
            int binding = imageDescriptor.getBinding();
            int imageIdx = imageDescriptor.imageIdx;
            this.uniformsByName.put(samplerName, new Uniform.Sampler(binding, imageIdx));
        }

    }

    @Nullable
    public Uniform getUniform(String string) {
        RenderSystem.assertOnRenderThread();
        return this.uniformsByName.get(string);
    }

    public int getProgramId() {
        return this.programId;
    }

    public String toString() {
        return this.debugLabel;
    }

    public String getDebugLabel() {
        return this.debugLabel;
    }

    public Map<String, Uniform> getUniforms() {
        return this.uniformsByName;
    }

    private static Object invoke(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to query " + method + " from " + target.getClass().getName(), e);
        }
    }

    private static String invokeString(Object target, String method) {
        Object result = invoke(target, method);
        return result == null ? null : result.toString();
    }

}
