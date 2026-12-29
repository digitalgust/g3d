#version 330
uniform mat4 projection;
uniform mat4 view;
uniform vec3 camera;
uniform vec3 anchor;
uniform vec4 mapLightParams[4];
uniform int beamCount;
uniform vec4 lampPos[10];
uniform vec4 lampColor[10];
out vec2 uv;
out vec3 tint;
out vec2 cloudUV;
flat out int beam;

void main() {
    uv = vec2(float(gl_VertexID % 2), float(gl_VertexID / 2));
    vec2 corner = uv * 2.0 - 1.0;
    int id = gl_InstanceID;
    beam = id < beamCount ? 1 : 0;
    vec3 pos;
    cloudUV = vec2(0.0);
    if (beam == 1) {
        // Stable world cells follow the cloud projection. Fade to zero before a cell wraps.
        vec2 slope = mapLightParams[1].zw;
        vec2 drift = mapLightParams[1].xy / mapLightParams[0].z;
        vec2 target = anchor.xz - anchor.y * slope + drift;
        float spacing = 12.0;
        vec2 cell = floor(target / spacing) + vec2(float(id % 3), float(id / 3)) - 1.0;
        vec2 jitter = fract(vec2(dot(cell, vec2(0.37, 0.51)), dot(cell, vec2(0.43, 0.17)))) - 0.5;
        vec2 center = (cell + 0.5 + 0.55 * jitter) * spacing;
        float fade = 1.0 - smoothstep(0.50, 1.19, length(center - target) / spacing);
        vec3 light = normalize(vec3(slope.x, 1.0, slope.y));
        vec2 foot = center - drift + anchor.y * slope;
        vec3 origin = vec3(foot.x, anchor.y, foot.y);
        vec3 side = cross(light, camera - origin);
        float span = length(side);
        side /= max(0.001, span);
        float width = (2.05 + jitter.x) * (1.0 - 0.36 * uv.y);
        pos = origin + vec3(slope.x, 1.0, slope.y) * (uv.y * 14.0 - 0.55) + side * corner.x * width;
        cloudUV = (pos.xz - pos.y * slope) * mapLightParams[0].z + mapLightParams[1].xy;
        tint = vec3(1.0, 0.91, 0.68) * (mapLightParams[2].w * fade * smoothstep(0.0, 4.0, span));
    } else {
        int i = id - beamCount;
        vec3 center = lampPos[i].xyz;
        vec3 toEye = camera - center;
        float size = clamp(lampPos[i].w * 0.14, 0.35, 1.7);
        pos = center + transpose(mat3(view)) * vec3(corner * size, 0.0)
            + toEye * (0.37 / max(length(toEye), 0.01));
        tint = sqrt(lampColor[i].rgb) * (lampColor[i].a * mapLightParams[0].y);
    }
    gl_Position = projection * view * vec4(pos, 1.0);
}
