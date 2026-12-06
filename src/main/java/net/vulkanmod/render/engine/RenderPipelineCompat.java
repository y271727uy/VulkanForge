package net.vulkanmod.render.engine;

import net.vulkanmod.integration.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.vulkanmod.integration.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.vulkanmod.integration.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

final class RenderPipelineCompat {
    private RenderPipelineCompat() {
    }

    static ResourceLocation location(RenderPipeline pipeline) {
        return getValue(pipeline, ResourceLocation.class, List.of("getLocation", "location"), List.of("location", "name"));
    }

    static VertexFormat vertexFormat(RenderPipeline pipeline) {
        return getValue(pipeline, VertexFormat.class, List.of("getVertexFormat", "vertexFormat"), List.of("vertexFormat", "format"));
    }

    static VertexFormat.Mode vertexFormatMode(RenderPipeline pipeline) {
        VertexFormat.Mode mode = getValue(pipeline, VertexFormat.Mode.class, List.of("getVertexFormatMode", "vertexFormatMode"), List.of("vertexFormatMode", "mode"));
        return mode != null ? mode : VertexFormat.Mode.TRIANGLES;
    }

    static ResourceLocation vertexShader(RenderPipeline pipeline) {
        return getValue(pipeline, ResourceLocation.class, List.of("getVertexShader", "vertexShader"), List.of("vertexShader"));
    }

    static ResourceLocation fragmentShader(RenderPipeline pipeline) {
        return getValue(pipeline, ResourceLocation.class, List.of("getFragmentShader", "fragmentShader"), List.of("fragmentShader"));
    }

    static ShaderDefines shaderDefines(RenderPipeline pipeline) {
        ShaderDefines defines = getValue(pipeline, ShaderDefines.class, List.of("getShaderDefines", "shaderDefines"), List.of("shaderDefines"));
        return defines != null ? defines : new ShaderDefines();
    }

    static List<?> uniforms(RenderPipeline pipeline) {
        Object value = getValue(pipeline, Object.class, List.of("getUniforms", "uniforms"), List.of("uniforms"));
        if (value instanceof List<?> list) {
            return list;
        }

        if (value instanceof Collection<?> collection) {
            return List.copyOf(collection);
        }

        return Collections.emptyList();
    }

    static List<String> samplers(RenderPipeline pipeline) {
        Object value = getValue(pipeline, Object.class, List.of("getSamplers", "samplers"), List.of("samplers"));
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }

        if (value instanceof Collection<?> collection) {
            return collection.stream().map(String::valueOf).toList();
        }

        return Collections.emptyList();
    }

    static DepthTestFunction depthTestFunction(RenderPipeline pipeline) {
        DepthTestFunction function = getValue(pipeline, DepthTestFunction.class, List.of("getDepthTestFunction", "depthTestFunction"), List.of("depthTestFunction"));
        return function != null ? function : DepthTestFunction.LEQUAL_DEPTH_TEST;
    }

    static boolean cull(RenderPipeline pipeline) {
        Boolean value = getValue(pipeline, Boolean.class, List.of("isCull", "getCull", "cull"), List.of("cull"));
        return Boolean.TRUE.equals(value);
    }

    static Optional<BlendFunction> blendFunction(RenderPipeline pipeline) {
        Object value = getValue(pipeline, Object.class, List.of("getBlendFunction", "blendFunction"), List.of("blendFunction"));
        if (value instanceof Optional<?> optional) {
            Object nested = optional.orElse(null);
            return nested instanceof BlendFunction blendFunction ? Optional.of(blendFunction) : Optional.empty();
        }

        return value instanceof BlendFunction blendFunction ? Optional.of(blendFunction) : Optional.empty();
    }

    static Object polygonMode(RenderPipeline pipeline) {
        return getValue(pipeline, Object.class, List.of("getPolygonMode", "polygonMode"), List.of("polygonMode"));
    }

    static boolean writeDepth(RenderPipeline pipeline) {
        Boolean value = getValue(pipeline, Boolean.class, List.of("isWriteDepth", "writeDepth"), List.of("writeDepth"));
        return value == null || value;
    }

    static boolean writeColor(RenderPipeline pipeline) {
        Boolean value = getValue(pipeline, Boolean.class, List.of("isWriteColor", "writeColor"), List.of("writeColor"));
        return value == null || value;
    }

    static boolean writeAlpha(RenderPipeline pipeline) {
        Boolean value = getValue(pipeline, Boolean.class, List.of("isWriteAlpha", "writeAlpha"), List.of("writeAlpha"));
        return value == null || value;
    }

    static float depthBiasScaleFactor(RenderPipeline pipeline) {
        Number value = getValue(pipeline, Number.class, List.of("getDepthBiasScaleFactor", "depthBiasScaleFactor"), List.of("depthBiasScaleFactor"));
        return value == null ? 0.0F : value.floatValue();
    }

    static float depthBiasConstant(RenderPipeline pipeline) {
        Number value = getValue(pipeline, Number.class, List.of("getDepthBiasConstant", "depthBiasConstant"), List.of("depthBiasConstant"));
        return value == null ? 0.0F : value.floatValue();
    }

    static String colorLogic(RenderPipeline pipeline) {
        Object value = getValue(pipeline, Object.class, List.of("getColorLogic", "colorLogic"), List.of("colorLogic"));
        return value == null ? "NONE" : value.toString();
    }

    private static <T> T getValue(Object instance, Class<T> type, List<String> methodNames, List<String> fieldNames) {
        for (String methodName : methodNames) {
            Object value = invoke(instance, methodName);
            if (value != null && type.isInstance(value)) {
                return type.cast(value);
            }
        }

        for (String fieldName : fieldNames) {
            Object value = readField(instance, fieldName);
            if (value != null && type.isInstance(value)) {
                return type.cast(value);
            }
        }

        return null;
    }

    private static Object invoke(Object instance, String methodName) {
        try {
            Method method = instance.getClass().getMethod(methodName);
            method.setAccessible(true);
            return method.invoke(instance);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Object readField(Object instance, String fieldName) {
        Class<?> type = instance.getClass();

        while (type != null) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field.get(instance);
            } catch (ReflectiveOperationException ignored) {
                type = type.getSuperclass();
            }
        }

        return null;
    }
}
