#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec4 Normal;

uniform mat4 ProjMat;
uniform mat4 ModelViewMat;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
uniform int InstanceBase;
uniform sampler2D Lightmap;

// std430 offsets: transform=0, color=64, light=80; the array stride is 96 bytes.
struct CreateInstance {
    mat4 ObjectTransform;
    vec4 InstanceColor;
    ivec2 InstanceLight;
};

layout(std430) readonly buffer CreateInstances {
    CreateInstance instances[];
};

out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;

float wheelDiffuse(vec3 normal) {
    float primary = max(0.0, dot(normalize(Light0_Direction), normal));
    float secondary = max(0.0, dot(normalize(Light1_Direction), normal));
    return min(1.0, 0.4 + (primary + secondary) * 0.6);
}

vec4 wheelLightmap(ivec2 packedLight) {
    // Match the existing Create path's full-bright bypass, including its alpha.
    if (packedLight.x >= 240 && packedLight.y >= 240) {
        return vec4(1.0);
    }
    return texelFetch(Lightmap, bitfieldExtract(packedLight, 4, 8), 0);
}

void main() {
    CreateInstance instance = instances[InstanceBase + gl_InstanceID];
    vec3 objectPosition = (instance.ObjectTransform * vec4(Position, 1.0)).xyz;
    gl_Position = ProjMat * ModelViewMat * vec4(objectPosition, 1.0);
    // The old water-wheel shader uses spherical distance before the outer model-view transform.
    vertexDistance = length(objectPosition);

    vec3 objectNormal = normalize(mat3(instance.ObjectTransform) * Normal.xyz);
    // The fourth signed-normal byte preserves Catnip's per-vertex diffuse-enabled flag.
    vec3 shadingNormal = Normal.w > 0.5 ? objectNormal : vec3(0.0, 1.0, 0.0);
    vertexColor = Color * instance.InstanceColor;
    vertexColor.rgb *= wheelDiffuse(shadingNormal);
    vertexColor *= wheelLightmap(max(UV2, instance.InstanceLight));
    texCoord0 = UV0;
}
