#version 150

in vec2 texCoord;

uniform sampler2D Sampler0;
uniform vec4 Tint;

out vec4 fragColor;

void main() {
    fragColor = texture(Sampler0, texCoord) * Tint;
}
