#include "light.glsl"
#include "fog.glsl"

// terrain.vsh plus Shimmer's colored point lights (its shimmer.glsl, color_light / color_light_uv), read from a
// storage buffer the integration fills each frame from Shimmer's "Env" and "Lights" uniform blocks.
// Shared by terrain_shimmer.vsh and, with SHIMMER_BLOOM defined, terrain_shimmer_bloom.vsh: that pass redraws the
// opaque layers over a copy of the main depth, so gl_Position is invariant to match the first pass exactly.

invariant gl_Position;

layout (binding = 0) uniform UniformBufferObject {
    mat4 MVP;
};

layout (push_constant) uniform pushConstant {
    vec3 ModelOffset;
};

layout (binding = 3) uniform sampler2D Sampler2;

struct ShimmerLight {
    vec4 color;
    vec3 position;
    float radius;
};

// The header is Shimmer's Env block (std140) with useLightMap in its padding.
layout (std430, binding = 4) readonly buffer ShimmerLights {
    int uvLightCount;
    int noUvLightCount;
    int useLightMap;
    int headerPad;
    vec3 camPos;
    float camPad;
    ShimmerLight lights[];
};

layout (location = 0) out vec4 vertexColor;
layout (location = 1) out vec2 texCoord0;
layout (location = 2) out float sphericalVertexDistance;
layout (location = 3) out float cylindricalVertexDistance;

layout (location = 0) in ivec4 Position;
layout (location = 1) in uvec2 UV0;
layout (location = 2) in uint PackedColor;

const float UV_INV = 1.0 / 32768.0;
const vec3 POSITION_INV = vec3(1.0 / 2048.0);

vec3 getVertexPosition() {
    const vec3 baseOffset = bitfieldExtract(ivec3(gl_InstanceIndex) >> ivec3(0, 16, 8), 0, 8);
    return fma(Position.xyz, POSITION_INV, ModelOffset + baseOffset);
}

vec3 jodieReinhardTonemap(vec3 c) {
    float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
    vec3 tc = c / (c + 1.0);
    return mix(c / (l + 1.0), tc, tc);
}

vec3 collect_light(vec3 fragPos, int begin, int end) {
    vec3 lightColor = vec3(0.0);
    for (int i = begin; i < end; i++) {
        ShimmerLight l = lights[i];
        float intensity = smoothstep(0.0, 1.0, 1.0 - distance(l.position, fragPos) / l.radius);
        lightColor = max(lightColor, l.color.rgb * l.color.a * intensity);
    }
    return lightColor;
}

vec4 color_light(vec3 pos, vec4 color) {
    vec3 fragPos = pos + camPos;
    vec3 lightColor = collect_light(fragPos, 0, uvLightCount)
            + collect_light(fragPos, uvLightCount, uvLightCount + noUvLightCount);
    lightColor = jodieReinhardTonemap(lightColor);
    return vec4(color.rgb + clamp(lightColor, 0.0, 1.0), color.a);
}

vec4 color_light_uv(vec3 pos, vec4 color, ivec2 uv) {
    float blockLight = smoothstep(0.5 / 16.0, 20.5 / 16.0, uv.x / 256.0);
    vec3 fragPos = pos + camPos;
    vec3 noUvLightColor = jodieReinhardTonemap(collect_light(fragPos, uvLightCount, uvLightCount + noUvLightCount));
    if (blockLight > 0.0 && uv.x < 255) {
        vec3 uvLightColor = jodieReinhardTonemap(collect_light(fragPos, 0, uvLightCount));
        return vec4(color.rgb + clamp(uvLightColor * blockLight * 3.5 + noUvLightColor, 0.0, 1.0), color.a);
    }
    return color + vec4(noUvLightColor, 0.0);
}

void main() {
    const vec3 pos = getVertexPosition();
    gl_Position = MVP * vec4(pos, 1.0);

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);

    const vec4 Color = unpackUnorm4x8(PackedColor);
    const uint packedLight = uint(Position.a) & 0xFFFFu;
    vertexColor = Color * sample_lightmap2(Sampler2, packedLight);
    texCoord0 = UV0 * UV_INV;

    if (uvLightCount + noUvLightCount > 0) {
        const ivec2 uv2 = ivec2(packedLight & 0xFFu, packedLight >> 8);
        vertexColor = useLightMap != 0 ? color_light_uv(pos, vertexColor, uv2) : color_light(pos, vertexColor);
    }

#ifdef SHIMMER_BLOOM
    // Bit 0 of the block light byte marks bloom geometry (SectionBloom); move the rest outside the clip volume.
    if ((packedLight & 1u) == 0u) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    }
#endif
}
