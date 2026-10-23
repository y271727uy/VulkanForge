#version 450

layout(binding = 0) uniform UBO {
    mat4 MVP;
    vec4 ColorModulator;
};

layout(location = 0) in vec3 Position;

void main() {
    gl_Position = MVP * vec4(Position, 1.0);
}
