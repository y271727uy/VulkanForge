#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ProjMat;
uniform mat4 ModelViewMat;
uniform int InstanceBase;

struct OverlayInstance {
    vec4 Rect;
    vec4 UvRect;
    vec4 Color;
    vec4 Transform;
};

layout(std430) readonly buffer OverlayInstances {
    OverlayInstance instances[];
};

out vec4 vertexColor;
out vec2 texCoord0;

void main() {
    OverlayInstance instance = instances[InstanceBase + gl_InstanceID];
    vec2 position = instance.Rect.xy + Position.xy * instance.Rect.zw;
    vec2 relative = position - instance.Transform.yz;
    float cosine = cos(instance.Transform.x);
    float sine = sin(instance.Transform.x);
    position = vec2(cosine * relative.x - sine * relative.y,
                    sine * relative.x + cosine * relative.y) + instance.Transform.yz;
    gl_Position = ProjMat * ModelViewMat * vec4(position, 0.0, 1.0);
    vertexColor = Color * instance.Color;
    texCoord0 = mix(instance.UvRect.xy, instance.UvRect.zw, UV0);
}
