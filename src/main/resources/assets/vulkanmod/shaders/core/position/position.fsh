#version 450

layout(binding = 0) uniform UBO {
    mat4 MVP;
    vec4 ColorModulator;
};

layout(location = 0) out vec4 fragColor;

void main() {
    fragColor = ColorModulator;
}
