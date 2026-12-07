#version 150

uniform sampler2D BlockAtlas;
uniform vec4 ColorModulator;
uniform vec4 FogColor;
uniform float FogStart;
uniform float FogEnd;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 surface = texture(BlockAtlas, texCoord0) * vertexColor * ColorModulator;
    // Preserve the existing wheel pipeline's smooth distance fog and fog-color alpha weighting.
    if (vertexDistance <= FogStart) {
        fragColor = surface;
    } else {
        float opacity = smoothstep(FogStart, FogEnd, vertexDistance) * FogColor.a;
        fragColor = mix(surface, FogColor, opacity);
    }
}
