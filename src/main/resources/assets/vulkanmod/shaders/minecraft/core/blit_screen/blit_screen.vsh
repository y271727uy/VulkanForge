#version 450

// Vanilla blit_screen semantics: callers (RenderTarget._blitToScreen, mods compositing offscreen
// UI) set ProjMat/ModelViewMat on this ShaderInstance itself, not on RenderSystem, and pass
// positions in window pixels. Shader_* fields read the instance's own uniform objects.
layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV;
layout(location = 2) in vec4 Color;

layout(binding = 0) uniform UniformBufferObject {
    mat4 Shader_ProjMat;
    mat4 Shader_ModelViewMat;
};

layout(location = 0) out vec2 texCoord;
layout(location = 1) out vec4 vertexColor;

void main() {
    gl_Position = Shader_ProjMat * Shader_ModelViewMat * vec4(Position, 1.0);

    texCoord = UV;
    vertexColor = Color;
}
