#version 330
in vec2 uv;
in vec4 color;
out vec4 out_colour;
void main() {
    float d = dot(uv, uv);
    float glow = max(0.0, 1.0 - d);
    float core = max(0.0, 1.0 - 12.0 * d);
    out_colour = vec4(mix(color.rgb, vec3(1.0), core * core * 0.82),
                      color.a * glow * glow);
}
