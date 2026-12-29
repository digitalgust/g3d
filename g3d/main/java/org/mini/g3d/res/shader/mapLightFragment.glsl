#version 330
uniform sampler2D cloudMask;
in vec2 uv;
in vec3 tint;
in vec2 cloudUV;
flat in int beam;
out vec4 outColor;

void main() {
    vec2 delta = uv * 2.0 - 1.0;
    float weight;
    if (beam == 1) {
        float gap = 1.0 - smoothstep(0.415, 0.58, texture(cloudMask, cloudUV).r);
        float edge = 1.0 - smoothstep(0.0, 1.0, abs(delta.x));
        float streak = 0.72 + 0.245 * sin(uv.x * 19.0) + 0.19 * cos(uv.x * 41.0);
        weight = gap * edge * streak * smoothstep(0.025, 0.22, uv.y) * (1.0 - smoothstep(0.45, 1.0, uv.y));
    } else {
        float r2 = dot(delta, delta);
        float edge = max(0.0, 1.0 - r2);
        weight = edge * edge / (1.0 + 15.0 * r2);
    }
    outColor = vec4(tint * weight, 0.0);
}
