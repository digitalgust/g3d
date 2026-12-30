#version 330
in vec3 eyePosition;
in vec2 edge;
in vec4 tint;
out vec2 uv;
out vec4 color;
uniform mat4 projectionMatrix;
void main() {
    uv = edge;
    color = tint;
    gl_Position = projectionMatrix * vec4(eyePosition, 1.0);
}
