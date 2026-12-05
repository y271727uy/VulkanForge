#version 150

in vec3 Position;
in vec4 Color;

uniform mat4 ProjMat;
uniform mat4 ModelViewMat;

out vec2 wavePosition;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    wavePosition = Position.xy;
    vertexColor = Color;
}
