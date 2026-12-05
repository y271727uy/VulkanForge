#version 150

#moj_import <vulkanmod:smoke_util.glsl>

in vec2 wavePosition;
in vec4 vertexColor;

uniform float Time;
uniform vec4 Tint;

out vec4 fragColor;

void main() {
    fragColor = vertexColor * Tint * vec4(vec3(smokeWave(wavePosition, Time)), 1.0);
}
