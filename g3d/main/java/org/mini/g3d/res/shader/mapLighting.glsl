// Shared by terrain, instanced objects and skinned meshes. Parameters are packed in MapLightRenderer.
// shadow, night, scale, ambient reduction / drift.xy, sun slope.xy / volume min.xzy, shafts / inverse size.xzy, lamp color strength
uniform vec4 mapLightParams[4];
uniform sampler2D cloudMask;
uniform highp sampler3D irradianceMap;
uniform highp sampler3D directionMap;

float mapAmbient() {
    return 1.0 - mapLightParams[0].w;
}

float cloudTransmission(vec3 pos) {
    if (mapLightParams[0].x <= 0.0) return 1.0;
    vec2 uv = (pos.xz - pos.y * mapLightParams[1].zw) * mapLightParams[0].z + mapLightParams[1].xy;
    float density = smoothstep(0.415, 0.58, texture(cloudMask, uv).r);
    return 1.0 - density * mapLightParams[0].x;
}

vec3 mapLight(vec3 pos, vec3 n, vec3 v, vec3 diffuse, vec3 f0, float roughness) {
    if (mapLightParams[0].y <= 0.0) return vec3(0.0);
    vec3 uvw = (pos.xzy - mapLightParams[2].xyz) * mapLightParams[3].xyz;
    if (any(greaterThan(abs(uvw - 0.5), vec3(0.5)))) return vec3(0.0);
    vec3 energy = textureLod(irradianceMap, uvw, 0.0).rgb * (2.0 * mapLightParams[0].y);
    float peak = max(max(energy.r, energy.g), energy.b);
    if (peak <= 0.0) return vec3(0.0);
    vec4 packedDir = textureLod(directionMap, uvw, 0.0);
    vec3 moment = 2.0 * packedDir.rgb - packedDir.a;
    float len = length(moment);
    vec3 l = moment / max(len, 0.00001);
    float coherence = clamp(len / max(packedDir.a, 0.01), 0.0, 1.0);
    float nl = max(dot(n, l), 0.0);
    // Opposing lamps cancel direction, not energy. Keep some diffuse bounce on back faces.
    float wrap = mix(0.55, 0.16 + 0.84 * nl, coherence);
    vec3 h = v + l;
    float nh = clamp(dot(n, h) * inversesqrt(max(dot(h,h), 0.00001)), 0.0, 1.0);
    float spec = pow(nh, mix(76.0, 6.0, roughness)) * (1.0 - roughness) * nl * coherence;
    // Painted albedo can have an almost missing channel (e.g. blue on red clay).
    // Let colored lamps pick up texture detail from the other channels too.
    float strength = mapLightParams[3].w;
    vec3 tint = energy / peak;
    float chroma = 1.0 - min(tint.r, min(tint.g, tint.b));
    float luminance = dot(diffuse, vec3(0.2126, 0.7152, 0.0722));
    float value = 0.5 * (luminance + max(max(diffuse.r, diffuse.g), diffuse.b));
    vec3 response = mix(diffuse, max(diffuse, vec3(value)), tint * (strength * chroma));
    vec3 light = mix(energy, peak * smoothstep(vec3(0.0), vec3(1.0), tint), strength);
    return light * response * wrap + energy * f0 * spec * 3.0;
}
