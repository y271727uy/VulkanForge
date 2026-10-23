#version 450

layout(location = 0) in vec4 vertexColor;
layout(binding = 1) uniform UBO {
    vec4 ColorModulator;
};

layout(binding = 2) uniform sampler2D Sampler2;

layout(location = 0) out vec4 fragColor;

void main() {
    fragColor = vertexColor * ColorModulator;
}
