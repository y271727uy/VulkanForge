#version 450

#include "light.glsl"
#include "fog.glsl"

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV2;
layout(location = 4) in vec4 Normal;

layout(binding = 0) uniform UniformBufferObject {
    mat4 MVP;
    vec3 Light0_Direction;
    vec3 Light1_Direction;
};

layout(binding = 3) uniform sampler2D Sampler2;

struct CreateInstance {
    mat4 ObjectTransform;
    vec4 InstanceColor;
    ivec2 InstanceLight;
};

layout(std430, binding = 4) readonly buffer CreateInstances {
    CreateInstance instances[];
};

layout(location = 0) out float vertexDistance;
layout(location = 1) out vec4 vertexColor;
layout(location = 2) out vec2 texCoord0;

float create_diffuse(vec3 normal) {
    vec3 light0 = normalize(Light0_Direction);
    vec3 light1 = normalize(Light1_Direction);
    float light0Amount = max(0.0, dot(light0, normal));
    float light1Amount = max(0.0, dot(light1, normal));
    return min(1.0, (light0Amount + light1Amount) * 0.6 + 0.4);
}

void main() {
    CreateInstance instance = instances[gl_InstanceIndex];
    vec3 transformedPosition = (instance.ObjectTransform * vec4(Position, 1.0)).xyz;
    gl_Position = MVP * vec4(transformedPosition, 1.0);

    vertexDistance = fog_distance(transformedPosition, 0);
    ivec2 effectiveLight = max(UV2, instance.InstanceLight);
    vertexColor = Color * instance.InstanceColor;

    vec3 transformedNormal = normalize(mat3(instance.ObjectTransform) * Normal.xyz);
    vec3 diffuseNormal = Normal.w > 0.5 ? transformedNormal : vec3(0.0, 1.0, 0.0);
    vertexColor.rgb *= create_diffuse(diffuseNormal);

    vertexColor *= minecraft_sample_lightmap(Sampler2, effectiveLight);
    texCoord0 = UV0;
}
