#version 330 

//${MAX_LIGHT_DEFINE_IN_PROGRAM}
#ifndef MAX_LIGHT
#define MAX_LIGHT  4
#endif


in vec2 pass_textureCoordinates;
in vec3 surfaceNormal;
in vec3 pass_pos;
in vec3 toCameraVector;
in float visibility;
in float distanceToCam;
flat in float pass_opacity;

out vec4 out_Color;

uniform sampler2D modelTexture;
uniform sampler2D materialMap;
#ifdef LEGACY_SURFACE
const vec4 material = vec4(0.0);
#else
uniform vec4 material; // roughness, metallic, emission, map format
#endif
uniform vec2 trimParams; // secondary material roughness and metallic
uniform vec3 tileParams; // tile roughness, metallic, night factor
uniform vec3 lightPosition[MAX_LIGHT];
uniform vec3 lightColour[MAX_LIGHT];
uniform vec3 attenuation[MAX_LIGHT];
uniform float shineDamper;
uniform float reflectivity;
uniform vec3 skyColour;
uniform float transparencyDistance;//离摄像机多远的物体进行透明处理
uniform float transparentPass;

const float ENTITY_BRIGHTNESS = 1.10;

//include surface.glsl

// PLY meshes have no tangents. Derive the frame from the transformed instance
// and its atlas UVs. Preserve mirrored islands and ignore collapsed triangles.
vec3 objectNormal(vec3 n, vec3 detail) {
    vec3 dx = dFdx(pass_pos), dy = dFdy(pass_pos);
    vec2 du = dFdx(pass_textureCoordinates), dv = dFdy(pass_textureCoordinates);
    float det = du.x * dv.y - du.y * dv.x;
    vec3 t = (dx * dv.y - dy * du.y) * sign(det);
    vec3 b = (dy * du.x - dx * dv.x) * sign(det);
    t -= n * dot(n, t);
    float len2 = dot(t, t);
    if (len2 < 1e-20) return n;
    t *= inversesqrt(len2);
    vec3 axis = cross(n, t);
    float orientation = dot(axis, b);
    if (abs(orientation) < 1e-12) return n;
    return normalize(t * detail.x + axis * (sign(orientation) * detail.y) + n * detail.z);
}

void main(void){
    vec4 textureColour = texture(modelTexture, pass_textureCoordinates);
    float normalLength2 = dot(surfaceNormal, surfaceNormal);
    vec3 unitNormal = normalLength2 > 1e-12 ? surfaceNormal * inversesqrt(normalLength2) : vec3(0.0, 1.0, 0.0);
    Surface s = Surface(vec3(0.0), vec3(0.0), vec3(0.0), 0.0, 0.0, 0.0);
    // This branch is uniform across the batch. Evaluate UV derivatives before alpha testing.
    float moon = 0.0;
    float brightness = ENTITY_BRIGHTNESS;
    if (material.w > 0.5) {
        float blue = addLayer(s, textureColour.rgb, materialMap, pass_textureCoordinates, material, 1.0, true);
        if (material.w > 2.5) {
            // Format 3 reserves the two ends of the blue channel. Ordinary texels use 57..220.
            float mask = tileParams.x > 0.0 ? 1.0 - smoothstep(8.0, 56.0, blue * 255.0) : 0.0;
            float trim = trimParams.x > 0.0 ? smoothstep(220.0, 250.0, blue * 255.0) : 0.0;
            vec2 mr = mix(vec2(s.roughness, s.metallic), tileParams.xy, mask);
            mr = mix(mr, trimParams, trim);
            s.roughness = max(mr.x, 0.18);
            s.metallic = mr.y;
            moon = mask * tileParams.z;
            // The existing post-lighting boost clips glazed highlights in the LDR buffer.
            brightness = mix(ENTITY_BRIGHTNESS, 1.0, mask);
        }
        unitNormal = objectNormal(unitNormal, s.detail);
    }
    if (textureColour.a < (transparentPass > 0.5 ? 0.01 : 0.5)) discard;

    vec3 unitVectorToCamera = normalize(toCameraVector);
    float hemisphere = unitNormal.y * 0.5 + 0.5;
    vec3 ambientTint = mix(vec3(0.86, 0.84, 0.80), vec3(0.90, 0.96, 1.06), hemisphere);
    vec3 litColour;
    if (material.w > 0.5) {
        litColour = shadeMaterial(s, unitNormal, unitVectorToCamera, ambientTint, hemisphere, 1.0, moon);
    } else {
        litColour = shadeLegacy(textureColour.rgb, unitNormal, unitVectorToCamera, ambientTint, hemisphere, 1.0);
    }
    litColour *= brightness;
    vec3 surfaceColour = mix(skyColour, litColour, visibility);
    if (transparentPass > 0.5) {
        float alpha = textureColour.a * pass_opacity;
        if (alpha <= 0.001) discard;
        float rim = pow(1.0 - clamp(abs(dot(unitNormal, unitVectorToCamera)), 0.0, 1.0), 3.0);
        // Premultiplied surface + emission: see through the crystal while its own color stays bright at night.
        vec3 emission = textureColour.rgb * (1.40 + 0.60 * rim) * visibility * ENTITY_BRIGHTNESS;
        out_Color = vec4((surfaceColour + emission) * alpha, alpha);
    } else {
        out_Color = vec4(surfaceColour, textureColour.a);
    }

    if (transparentPass < 0.5 && distanceToCam < transparencyDistance){
        int mx = int(mod(gl_FragCoord.x, 2.0));
        int my = int(mod(gl_FragCoord.y, 2.0));
        if (mx+my!=1){//网格状透明
            discard;
        }
    }

}
