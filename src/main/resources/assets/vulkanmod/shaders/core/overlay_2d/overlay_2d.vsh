#version 450

layout(binding = 0) uniform UBO {
    mat4 MVP;
    vec4 ColorModulator;
};

struct OverlayInstance {
    vec4 Rect;
    vec4 UvRect;
    vec4 Color;
    vec4 Transform;
};

layout(std430, binding = 4) readonly buffer OverlayInstances {
    OverlayInstance instances[];
};

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord0;

void main() {
    OverlayInstance instance = instances[gl_InstanceIndex];
    vec2 position = instance.Rect.xy + Position.xy * instance.Rect.zw;
    vec2 relative = position - instance.Transform.yz;
    float cosine = cos(instance.Transform.x);
    float sine = sin(instance.Transform.x);
    position = vec2(cosine * relative.x - sine * relative.y,
                    sine * relative.x + cosine * relative.y) + instance.Transform.yz;
    gl_Position = MVP * vec4(position, 0.0, 1.0);
    vertexColor = Color * instance.Color;
    texCoord0 = mix(instance.UvRect.xy, instance.UvRect.zw, UV0);
}
