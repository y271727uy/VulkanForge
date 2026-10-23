#version 450

layout(binding = 0) uniform UBO {
    mat4 MVP;
    vec4 ColorModulator;
};

layout(location = 0) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 color = vertexColor * ColorModulator;
    if (color.a <= 0.0) {
        discard;
    }

    fragColor = color;
}
